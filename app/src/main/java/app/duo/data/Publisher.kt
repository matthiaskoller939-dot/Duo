package app.duo.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class PublishResult(val url: String, val merged: Boolean)

/** Schickt die Änderungen der KIs als Pull Request an GitHub (optional gleich live schalten). */
object Publisher {
    private class Http(val code: Int, val text: String)

    private fun call(method: String, url: String, token: String, body: JSONObject? = null): Http {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000; c.readTimeout = 60_000
            c.setRequestProperty("Authorization", "Bearer $token")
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

    private fun fail(r: Http, what: String): Nothing = throw IllegalStateException(
        when (r.code) {
            401 -> "GitHub lehnt den Token ab (401). Bitte in den Einstellungen einen gültigen Token eintragen."
            403 -> "GitHub verweigert den Zugriff (403). Der Token braucht Schreibrechte für Inhalte und Pull Requests."
            404 -> "$what nicht gefunden (404). Repo-Name und Token-Rechte prüfen."
            422 -> "GitHub lehnt die Änderung ab (422): ${r.text.take(160)}"
            else -> "GitHub-Fehler ${r.code} bei: $what"
        }
    )

    suspend fun publish(repo: String, token: String, changes: List<FileChange>, title: String, body: String, merge: Boolean): Result<PublishResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(token.isNotBlank()) { "Bitte zuerst einen GitHub-Token mit Schreibrechten in den Einstellungen eintragen." }
                val api = "https://api.github.com/repos/$repo"
                val repoInfo = call("GET", api, token).also { if (it.code != 200) fail(it, "Repo") }
                val base = JSONObject(repoInfo.text).getString("default_branch")
                val ref = call("GET", "$api/git/ref/heads/$base", token).also { if (it.code != 200) fail(it, "Hauptzweig") }
                val sha = JSONObject(ref.text).getJSONObject("object").getString("sha")
                val branch = "duo/ki-" + System.currentTimeMillis() / 1000
                call("POST", "$api/git/refs", token, JSONObject().put("ref", "refs/heads/$branch").put("sha", sha))
                    .also { if (it.code != 201) fail(it, "Neuer Zweig") }

                // Erst alles anwenden, dann schreiben: passt eine Änderung nicht, wird nichts hochgeladen.
                val prepared = changes.map { c ->
                    val cur = call("GET", "$api/contents/${c.path}?ref=$branch", token)
                    val (old, fileSha) = if (cur.code == 200) {
                        val j = JSONObject(cur.text)
                        String(android.util.Base64.decode(j.getString("content"), android.util.Base64.DEFAULT)) to j.getString("sha")
                    } else null to null
                    Triple(c.path, SourceBundle.apply(old, c), fileSha)
                }
                for ((path, text, fileSha) in prepared) {
                    val b = JSONObject().put("message", "Duo-KIs: $path").put("branch", branch)
                        .put("content", android.util.Base64.encodeToString(text.toByteArray(), android.util.Base64.NO_WRAP))
                    if (fileSha != null) b.put("sha", fileSha)
                    call("PUT", "$api/contents/$path", token, b).also { if (it.code !in 200..201) fail(it, "Datei $path") }
                }
                val pr = call("POST", "$api/pulls", token, JSONObject().put("title", title).put("head", branch).put("base", base).put("body", body))
                    .also { if (it.code != 201) fail(it, "Pull Request") }
                val pj = JSONObject(pr.text)
                var merged = false
                if (merge) {
                    val m = call("PUT", "$api/pulls/${pj.getInt("number")}/merge", token, JSONObject().put("merge_method", "squash"))
                    if (m.code != 200) fail(m, "Zusammenführen")
                    merged = true
                }
                PublishResult(pj.getString("html_url"), merged)
            }
        }
}
