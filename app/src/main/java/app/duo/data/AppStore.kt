package app.duo.data

import android.content.Context
import org.json.JSONObject
import java.io.File

data class AppMeta(val id: String, val name: String, val updated: Long)
data class AppPreview(val id: String, val name: String, val html: String)

/** Speichert die von den KIs gebauten Web-Apps als kleine Dateien im App-Speicher. */
class AppStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "apps").apply { mkdirs() }
    private fun file(id: String) = File(dir, "$id.json")

    fun list(): List<AppMeta> = (dir.listFiles() ?: emptyArray()).mapNotNull { f ->
        runCatching { JSONObject(f.readText()).let { AppMeta(it.getString("id"), it.getString("name"), it.optLong("updated")) } }.getOrNull()
    }.sortedByDescending { it.updated }

    fun load(id: String): AppPreview? = runCatching {
        val o = JSONObject(file(id).readText())
        AppPreview(id, o.getString("name"), o.getString("html"))
    }.getOrNull()

    fun save(id: String, name: String, html: String) {
        runCatching { file(id).writeText(JSONObject().put("id", id).put("name", name).put("html", html).put("updated", System.currentTimeMillis()).toString()) }
    }

    fun delete(id: String) { file(id).delete() }

    companion object {
        /** Holt die letzte vollständige HTML-Datei aus einem KI-Text. */
        fun extractHtml(text: String): String? {
            val closed = Regex("```html\\s*([\\s\\S]*?)```").findAll(text).lastOrNull()?.groupValues?.get(1)
            val open = Regex("```html\\s*([\\s\\S]*)$").find(text)?.groupValues?.get(1)
            val h = (closed ?: open)?.trim() ?: return null
            return h.takeIf { it.contains("</html>", true) && it.length > 80 }
        }

        fun titleOf(html: String): String =
            Regex("<title>(.*?)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.trim()?.take(40)?.ifBlank { null } ?: "Neue App"
    }
}
