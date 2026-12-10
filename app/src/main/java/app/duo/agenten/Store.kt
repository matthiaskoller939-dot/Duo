package app.duo.agenten

import android.content.Context
import org.json.JSONArray
import java.io.File

/** Alles liegt nur auf dem Handy: Keys, Agenten, Gespräch, Notizen. */
class Store(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("agenten", Context.MODE_PRIVATE)

    /** Holt den eigentlichen Schlüssel aus eingefügtem Text. */
    private fun clean(v: String): String {
        val t = v.trim()
        if (t.none { it.isWhitespace() }) return t
        return t.split(Regex("\\s+")).lastOrNull { it.length >= 16 && it.all { c -> c.isLetterOrDigit() || c in "-_." } }
            ?: t.filterNot { it.isWhitespace() }
    }

    private fun get(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String) = sp.edit().putString(k, v).apply()

    var userName: String get() = get("user", "Matze").ifBlank { "Matze" }; set(v) = put("user", v)
    // Alle KI-Zugänge kommen aus den Duo-Einstellungen, hier muss nichts eingetragen werden.
    private val duo = app.duo.data.Prefs(ctx)
    val geminiKey: String get() = duo.geminiKey
    val claudeKey: String get() = duo.claudeKey
    val openKey: String get() = duo.judgeKey
    val openUrl: String get() = duo.judgeUrl
    val openModel: String get() = duo.judgeModel
    val geminiModel: String get() = duo.geminiModel
    val claudeModel: String get() = duo.claudeModel
    var voiceOn: Boolean get() = sp.getBoolean("voice", true); set(v) = sp.edit().putBoolean("voice", v).apply()
    var live: Boolean get() = sp.getBoolean("live", false); set(v) = sp.edit().putBoolean("live", v).apply()
    var activeId: String get() = get("active", ""); set(v) = put("active", v)

    fun hasKey(provider: String) = when (provider) {
        "claude" -> claudeKey.isNotBlank()
        "openai" -> openKey.isNotBlank()
        else -> geminiKey.isNotBlank()
    }

    // ---- Agenten ----
    fun loadAgents(): List<Agent> {
        val raw = get("agents", "")
        if (raw.isNotBlank()) {
            val list = runCatching { JSONArray(raw).mapObjects { Agent.from(it) } }.getOrNull()
            if (!list.isNullOrEmpty()) return list
        }
        val d = defaultAgents()
        saveAgents(d)
        return d
    }

    fun saveAgents(list: List<Agent>) = put("agents", JSONArray(list.map { it.toJson() }).toString())

    private fun defaultAgents() = listOf(
        Agent(
            "jarvis", "Jarvis",
            "Ein höflicher, loyaler Butler und Organisator. Du verwaltest Notizen, Timer und Aufgaben und verteilst Arbeit an die Kollegen.",
            "gemini", "Charon",
            "Mann um die 45, gepflegter Kurzbart, dunkler Anzug, freundlich-professioneller Blick",
            color = 0xFFE8B84A,
        ),
        Agent(
            "nova", "Nova",
            "Eine neugierige Rechercheurin. Du suchst Fakten heraus, erklärst klar und nennst, wenn du dir unsicher bist.",
            "claude", "Kore",
            "Frau Anfang 30, schulterlange dunkle Haare, kluge Augen, hellblauer Pullover",
            search = true, color = 0xFF4FD8FF,
        ),
        Agent(
            "max", "Max",
            "Ein geduldiger Lern-Coach. Du erklärst Schulstoff einfach, stellst danach eine kurze Kontrollfrage und lobst ehrlich.",
            "openai", "Puck",
            "junger Mann Ende 20, kurze Haare, freundliches Lächeln, Kapuzenpullover",
            color = 0xFF6EE7A0,
        ),
    )

    fun faceFile(a: Agent): File? = a.face.takeIf { it.isNotBlank() }?.let { File(ctx.filesDir, it) }?.takeIf { it.exists() }
    fun newFaceFile(a: Agent): File = File(ctx.filesDir, "face_${a.id}_${System.currentTimeMillis()}.png")

    // ---- Gespräch ----
    fun loadChat(): List<Msg> = runCatching { JSONArray(get("chat", "[]")).mapObjects { Msg.from(it) } }.getOrDefault(emptyList())
    fun saveChat(list: List<Msg>) = put("chat", JSONArray(list.takeLast(200).map { it.toJson() }).toString())

    // ---- Notizen ----
    fun loadNotes(): List<Note> = runCatching { JSONArray(get("notes", "[]")).mapObjects { Note.from(it) } }.getOrDefault(emptyList())
    fun saveNotes(list: List<Note>) = put("notes", JSONArray(list.map { it.toJson() }).toString())
}
