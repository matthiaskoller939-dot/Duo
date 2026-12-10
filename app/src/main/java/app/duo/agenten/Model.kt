package app.duo.agenten

import org.json.JSONArray
import org.json.JSONObject

data class Agent(
    val id: String,
    val name: String,
    val role: String,
    val provider: String,          // gemini | claude | openai
    val voice: String,             // Name der Gemini-Stimme
    val look: String,              // Beschreibung fürs Gesicht
    val face: String = "",         // Dateiname des Gesichtsbilds
    val mouthX: Float = 0.5f,
    val mouthY: Float = 0.70f,
    val mouthW: Float = 0.20f,
    val search: Boolean = false,
    val color: Long = 0xFFE8B84A,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("role", role).put("provider", provider)
        .put("voice", voice).put("look", look).put("face", face)
        .put("mx", mouthX.toDouble()).put("my", mouthY.toDouble()).put("mw", mouthW.toDouble())
        .put("search", search).put("color", color)

    companion object {
        fun from(o: JSONObject) = Agent(
            id = o.getString("id"),
            name = o.optString("name", "Agent"),
            role = o.optString("role"),
            provider = o.optString("provider", "gemini"),
            voice = o.optString("voice", "Kore"),
            look = o.optString("look"),
            face = o.optString("face"),
            mouthX = o.optDouble("mx", 0.5).toFloat(),
            mouthY = o.optDouble("my", 0.70).toFloat(),
            mouthW = o.optDouble("mw", 0.20).toFloat(),
            search = o.optBoolean("search", false),
            color = o.optLong("color", 0xFFE8B84A),
        )
    }
}

data class Msg(val who: String, val text: String, val ts: Long = System.currentTimeMillis()) {
    fun toJson(): JSONObject = JSONObject().put("who", who).put("text", text).put("ts", ts)

    companion object {
        fun from(o: JSONObject) = Msg(o.optString("who"), o.optString("text"), o.optLong("ts"))
    }
}

data class Note(val id: Long, val text: String, val by: String) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("text", text).put("by", by)

    companion object {
        fun from(o: JSONObject) = Note(o.optLong("id"), o.optString("text"), o.optString("by"))
    }
}

fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> =
    (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(f) }

val GEMINI_VOICES = listOf(
    "Kore", "Charon", "Puck", "Fenrir", "Aoede", "Zephyr", "Leda", "Orus",
    "Callirrhoe", "Algenib", "Achird", "Sulafat",
)

val AGENT_COLORS = listOf(0xFFE8B84AL, 0xFF4FD8FFL, 0xFFFF7A59L, 0xFF9B8CFFL, 0xFF6EE7A0L, 0xFFFF6FA8L)
