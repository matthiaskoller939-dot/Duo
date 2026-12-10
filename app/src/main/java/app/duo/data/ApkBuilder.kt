package app.duo.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Macht aus einer Web-App eine echte Android-APK: legt die HTML-Datei auf einem eigenen Zweig im GitHub-Repo ab,
 * der Workflow "Web-App als APK bauen" baut daraus eine APK und veröffentlicht sie als Release (app-<id>-<n>).
 * Der Hauptzweig bleibt unberührt, es entsteht also kein neues Duo-Update.
 */
object ApkBuilder {
    private class Http(val code: Int, val text: String)

    private fun call(method: String, url: String, token: String?, body: JSONObject? = null): Http {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000; c.readTimeout = 60_000
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "Duo-App")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Http(code, text)
        } finally { c.disconnect() }
    }

    private fun err(r: Http, what: String): Nothing = throw IllegalStateException(
        when (r.code) {
            401 -> "GitHub lehnt den Token ab (401). Bitte in den Einstellungen einen gültigen Token eintragen."
            403 -> "GitHub verweigert den Zugriff (403). Der Token braucht Schreibrechte für Inhalte."
            404 -> "$what nicht gefunden (404). Repo-Name und Token-Rechte prüfen."
            else -> "GitHub-Fehler ${r.code} bei: $what ${r.text.take(120)}"
        }
    )

    /** Stößt den Bau an und wartet auf die fertige APK. Gibt den Download-Link zurück. */
    suspend fun build(repo: String, token: String, appId: String, html: String, status: (String) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(repo.contains('/')) { "Repo fehlt (Einstellungen)." }
            require(token.isNotBlank()) { "Bitte zuerst einen GitHub-Token mit Schreibrechten in den Einstellungen eintragen." }
            require(appId.matches(Regex("[a-z0-9]+"))) { "Ungültige App-ID." }
            val api = "https://api.github.com/repos/$repo"
            status("Verbinde mit GitHub …")
            val info = call("GET", api, token).also { if (it.code != 200) err(it, "Repo") }
            val base = JSONObject(info.text).getString("default_branch")
            val ref = call("GET", "$api/git/ref/heads/$base", token).also { if (it.code != 200) err(it, "Hauptzweig") }
            val sha = JSONObject(ref.text).getJSONObject("object").getString("sha")

            val tpl = call("GET", "$api/contents/apptemplate/app/build.gradle.kts?ref=$base", token)
            check(tpl.code == 200) { "Die App-Vorlage fehlt im Repo (Ordner apptemplate). Bitte auf die neueste Duo-Version bringen." }
            val wf = call("GET", "$api/contents/.github/workflows/apps.yml?ref=$base", token)
            check(wf.code == 200) { "Der Build-Workflow fehlt noch: Datei .github/workflows/apps.yml einmalig im Repo anlegen (Anleitung im Chat)." }

            val before = releaseTags(api, token)
            val branch = "appbuild/$appId-${System.currentTimeMillis() / 1000}"
            status("Lege Build-Zweig an …")
            call("POST", "$api/git/refs", token, JSONObject().put("ref", "refs/heads/$branch").put("sha", sha)).also { if (it.code != 201) err(it, "Zweig") }
            delay(3000)
            status("Lade die App hoch …")
            val put = JSONObject().put("message", "Duo: Web-App $appId").put("branch", branch)
                .put("content", android.util.Base64.encodeToString(html.toByteArray(), android.util.Base64.NO_WRAP))
            call("PUT", "$api/contents/apps/$appId/index.html", token, put).also { if (it.code !in 200..201) err(it, "App-Datei") }

            val started = System.currentTimeMillis()
            var url: String? = null
            while (url == null && System.currentTimeMillis() - started < 10 * 60_000) {
                val secs = ((System.currentTimeMillis() - started) / 1000).toInt()
                status("GitHub baut die APK … ${secs / 60}:${"%02d".format(secs % 60)} (dauert meist 2 bis 4 Minuten)")
                delay(15_000)
                url = findApk(api, token, appId, before)
            }
            runCatching { call("DELETE", "$api/git/refs/heads/$branch", token) }
            url ?: throw IllegalStateException("Die APK ist nach 10 Minuten noch nicht fertig. Schau im Repo unter Actions nach, ob der Bau fehlgeschlagen ist.")
        }
    }

    private fun releaseTags(api: String, token: String): Set<String> {
        val r = call("GET", "$api/releases?per_page=30", token)
        if (r.code != 200) return emptySet()
        val a = JSONArray(r.text)
        return (0 until a.length()).map { a.getJSONObject(it).getString("tag_name") }.toSet()
    }

    private fun findApk(api: String, token: String, appId: String, known: Set<String>): String? {
        val r = call("GET", "$api/releases?per_page=30", token)
        if (r.code != 200) return null
        val a = JSONArray(r.text)
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val tag = o.getString("tag_name")
            if (tag.startsWith("app-$appId-") && tag !in known) {
                val assets = o.getJSONArray("assets")
                for (k in 0 until assets.length()) {
                    val x = assets.getJSONObject(k)
                    if (x.getString("name").endsWith(".apk")) return x.getString("browser_download_url")
                }
            }
        }
        return null
    }

    /** Lädt die fertige APK in den Zwischenspeicher, damit man sie als Datei teilen kann. */
    suspend fun download(ctx: Context, url: String, name: String): File = withContext(Dispatchers.IO) {
        val f = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, name.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifBlank { "App" } + ".apk")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000; c.readTimeout = 120_000
            c.setRequestProperty("User-Agent", "Duo-App")
            check(c.responseCode == 200) { "Download fehlgeschlagen (${c.responseCode})." }
            c.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        } finally { c.disconnect() }
        f
    }

    /** Öffnet den Android-Installer für die fertige APK (einmalig "Unbekannte Quellen" erlauben). */
    fun install(ctx: Context, file: File) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${ctx.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
