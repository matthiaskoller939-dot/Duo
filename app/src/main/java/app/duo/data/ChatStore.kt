package app.duo.data

import android.content.Context
import app.duo.Msg
import app.duo.ui.components.Author
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ChatMeta(val id: String, val title: String, val profileId: String, val updated: Long, val pinned: Boolean = false)

/** Speichert jeden Chat als eigene kleine Datei im App-Speicher. */
class ChatStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "chats").apply { mkdirs() }

    private fun file(id: String) = File(dir, "$id.json")

    fun list(): List<ChatMeta> = (dir.listFiles() ?: emptyArray()).mapNotNull { f ->
        runCatching { meta(JSONObject(f.readText())) }.getOrNull()
    }.sortedWith(compareByDescending<ChatMeta> { it.pinned }.thenByDescending { it.updated })

    private fun meta(o: JSONObject) = ChatMeta(o.getString("id"), o.optString("title", "Chat"), o.optString("profile", "std"), o.optLong("updated"), o.optBoolean("pinned"))

    fun load(id: String): Pair<ChatMeta, List<Msg>>? = runCatching {
        val o = JSONObject(file(id).readText())
        val arr = o.getJSONArray("msgs")
        val msgs = (0 until arr.length()).map { i ->
            val m = arr.getJSONObject(i)
            Msg(m.getLong("id"), Author.valueOf(m.getString("a")), m.getString("t"), objection = m.optBoolean("o"))
        }
        meta(o) to msgs
    }.getOrNull()

    fun save(meta: ChatMeta, msgs: List<Msg>) {
        val arr = JSONArray()
        msgs.forEach { arr.put(JSONObject().put("id", it.id).put("a", it.author.name).put("t", it.text).put("o", it.objection)) }
        val o = JSONObject().put("id", meta.id).put("title", meta.title).put("profile", meta.profileId)
            .put("updated", meta.updated).put("pinned", meta.pinned).put("msgs", arr)
        runCatching { file(meta.id).writeText(o.toString()) }
    }

    /** Volltextsuche über alle Chats: liefert Chat und einen Ausschnitt um die Fundstelle. */
    fun search(q: String): List<Pair<ChatMeta, String>> {
        val needle = q.trim().lowercase()
        if (needle.length < 2) return emptyList()
        return (dir.listFiles() ?: emptyArray()).mapNotNull { f ->
            runCatching {
                val o = JSONObject(f.readText())
                val m = meta(o)
                val arr = o.getJSONArray("msgs")
                var hit: String? = if (m.title.lowercase().contains(needle)) m.title else null
                var i = 0
                while (hit == null && i < arr.length()) {
                    val t = arr.getJSONObject(i).getString("t")
                    val at = t.lowercase().indexOf(needle)
                    if (at >= 0) hit = "…" + t.substring((at - 30).coerceAtLeast(0), (at + 60).coerceAtMost(t.length)).replace("\n", " ") + "…"
                    i++
                }
                hit?.let { m to it }
            }.getOrNull()
        }.sortedByDescending { it.first.updated }
    }

    fun setPinned(id: String, v: Boolean) {
        runCatching { file(id).writeText(JSONObject(file(id).readText()).put("pinned", v).toString()) }
    }

    fun delete(id: String) { file(id).delete() }
}
