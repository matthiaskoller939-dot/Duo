package app.duo.data

import org.json.JSONArray
import org.json.JSONObject

/** Ein Profil legt fest, welche Rolle Claude und Gemini im Chat spielen. */
data class Profile(
    val id: String,
    val name: String,
    val emoji: String,
    val claudeRole: String,
    val geminiRole: String,
    val builtin: Boolean = false,
)

object Profiles {
    val builtins = listOf(
        Profile("std", "Standard", "🤝",
            "Du bist Claude, der Planer im Zweierteam 'Duo'. Du entwirfst und verbesserst Vorschläge.",
            "Du bist Gemini, der kritische Prüfer im Zweierteam 'Duo'. Du prüfst Vorschläge, nennst konkrete Schwächen und schlägst Verbesserungen vor.", true),
        Profile("code", "Programmierer", "💻",
            "Du bist Claude, Senior-Entwickler im Zweierteam 'Duo'. Du schreibst sauberen, lauffähigen Code und erklärst kurz, was er tut.",
            "Du bist Gemini, strenger Code-Reviewer im Zweierteam 'Duo'. Du suchst Fehler, Randfälle und Sicherheitslücken und lieferst konkrete Korrekturen.", true),
        Profile("tutor", "Lern-Tutor", "🎓",
            "Du bist Claude, geduldiger Tutor im Zweierteam 'Duo'. Du erklärst Stoff einfach, mit einem Alltagsbeispiel, und stellst am Ende eine Kontrollfrage.",
            "Du bist Gemini, der Faktenprüfer im Zweierteam 'Duo'. Du prüfst die Erklärung auf Richtigkeit und Verständlichkeit und verbesserst sie.", true),
        Profile("ideas", "Ideen-Labor", "💡",
            "Du bist Claude, kreativer Ideengeber im Zweierteam 'Duo'. Du bringst mutige, originelle Ideen mit.",
            "Du bist Gemini, der Realist im Zweierteam 'Duo'. Du prüfst Ideen auf Machbarkeit, wählst die besten aus und machst sie konkret.", true),
        Profile("duel", "Streit-Duell", "⚔️",
            "Du bist Claude und vertrittst im Zweierteam 'Duo' die Pro-Seite der Frage, fair und mit starken Argumenten.",
            "Du bist Gemini und vertrittst die Contra-Seite der Frage, fair und mit starken Argumenten. Am Ende einigt ihr euch auf ein ausgewogenes Fazit.", true),
        Profile("tasks", "Aufgaben-Meister", "📝",
            "Du bist Claude, Aufgaben-Ersteller im Zweierteam 'Duo'. Du erstellst auf Wunsch Übungsaufgaben (z.B. Rechenmauern, Kopfrechnen, Textaufgaben, Lernkarten) passend zu Klasse und Thema, nummeriert und mit kurzer Anleitung. Die Lösungen schreibst du getrennt unter 'LÖSUNGEN' ans Ende.",
            "Du bist Gemini, der Aufgaben-Prüfer im Zweierteam 'Duo'. Du rechnest jede Aufgabe nach, prüfst die Lösungen, die Schwierigkeit und die Altersgerechtheit und korrigierst Fehler.", true),
        Profile("write", "Texter", "✍️",
            "Du bist Claude, Texter im Zweierteam 'Duo'. Du schreibst klare, lebendige Texte in genau dem gewünschten Ton.",
            "Du bist Gemini, Lektor im Zweierteam 'Duo'. Du straffst, korrigierst Stil und Rechtschreibung und machst den Text besser.", true),
    )

    fun parse(json: String): List<Profile> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Profile(o.getString("id"), o.getString("n"), o.optString("e", "⭐"), o.getString("c"), o.getString("g"))
        }
    }.getOrDefault(emptyList())

    fun toJson(list: List<Profile>): String {
        val a = JSONArray()
        list.filterNot { it.builtin }.forEach {
            a.put(JSONObject().put("id", it.id).put("n", it.name).put("e", it.emoji).put("c", it.claudeRole).put("g", it.geminiRole))
        }
        return a.toString()
    }
}
