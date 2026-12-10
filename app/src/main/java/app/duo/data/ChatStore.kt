package app.duo.data

import android.content.Context
import app.duo.Msg
import app.duo.ui.components.Author
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ChatMeta(val id: String, val title: String, val profileId: String, val updated: Long)

/** Speichert jeden Chat als eigene kleine Datei im App-Speicher. */
class ChatStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "chats").apply { mkdirs() }

    private fun file(id: String) = File(dir, "$id.json")

    fun list(): List<ChatMeta> = (dir.listFiles() ?: emptyArray()).mapNotNull { f ->
        runCatching { meta(JSONObject(f.readText())) }.getOrNull()
    }.sortedByDescending { it.updated }

    private fun meta(o: JSONObject) = ChatMeta(o.getString("id"), o.optString("title", "Chat"), o.optString("profile", "std"), o.optLong("updated"))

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
            .put("updated", meta.updated).put("msgs", arr)
        runCatching { file(meta.id).writeText(o.toString()) }
    }

    fun delete(id: String) { file(id).delete() }
}
