package app.duo.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: Int, val url: String)

/** Sucht in den GitHub Releases nach einer neueren APK. Tag-Format: v<Buildnummer>. Repo muss öffentlich sein. */
object Updater {
    suspend fun check(repo: String, current: Int): UpdateInfo? = withContext(Dispatchers.IO) {
        if (!repo.contains('/')) return@withContext null
        val c = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "Duo-App")
            if (c.responseCode != 200) return@withContext null
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val v = o.getString("tag_name").trimStart('v', 'V').toIntOrNull() ?: return@withContext null
            val assets = o.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk") && v > current) return@withContext UpdateInfo(v, a.getString("browser_download_url"))
            }
            null
        } finally { c.disconnect() }
    }

    /** Stößt den Build-Workflow im eigenen Repo/Fork an (Token mit Actions-Schreibrecht nötig). */
    suspend fun triggerBuild(repo: String, token: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(repo.contains('/')) { "Repo fehlt (Einstellungen)" }
            require(token.isNotBlank()) { "GitHub-Token fehlt (Einstellungen)" }
            val c = URL("https://api.github.com/repos/$repo/actions/workflows/build.yml/dispatches").openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 15_000; c.readTimeout = 15_000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("Authorization", "Bearer $token")
                c.setRequestProperty("User-Agent", "Duo-App")
                c.outputStream.use { it.write("""{"ref":"main"}""".toByteArray()) }
                val code = c.responseCode
                check(code == 204) {
                    when (code) {
                        401 -> "GitHub-Token ungültig oder leer. Bitte neuen Token in den Einstellungen eintragen."
                        403 -> "Dem GitHub-Token fehlt das Recht 'Actions: Read and write' für dieses Repo."
                        404 -> "Repo oder Build-Workflow nicht gefunden. Repo-Name und Token-Zugriff prüfen."
                        else -> "GitHub antwortete mit Fehler $code."
                    }
                }
            } finally { c.disconnect() }
        }
    }

    /** Lädt die APK in den App-Cache (mit Fortschritt) und startet die Installation. */
    suspend fun downloadAndInstall(ctx: Context, info: UpdateInfo, onProgress: (Float) -> Unit) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val f = File(dir, "Duo-${info.version}.apk")
            val c = URL(info.url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 20_000; c.readTimeout = 60_000
                c.setRequestProperty("User-Agent", "Duo-App")
                val total = c.contentLengthLong.coerceAtLeast(1)
                var done = 0L
                c.inputStream.use { input ->
                    f.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); done += n
                            onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally { c.disconnect() }
            f
        }
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            // Einmalig erlauben, dann Update erneut antippen.
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
