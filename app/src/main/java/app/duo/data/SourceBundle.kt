package app.duo.data

import android.content.Context

/** Eine vorgeschlagene Änderung an einer Datei: entweder ganzer neuer Inhalt oder Such-/Ersetze-Paare. */
data class FileChange(val path: String, val full: String?, val edits: List<Pair<String, String>>)

object SourceBundle {
    private val FILE = Regex("(?s)=== DATEI: (.+?) ===\\R(.*?)\\R=== ENDE ===")
    private val EDIT = Regex("(?s)<<<<<<< SUCHE\\R(.*?)\\R=======\\R(.*?)>>>>>>> ERSETZE")

    /** Der eigene Quellcode, beim Bauen als Asset eingepackt. Leer, falls nicht vorhanden. */
    fun load(ctx: Context): String =
        runCatching { ctx.assets.open("duo-source.txt").bufferedReader().use { it.readText() } }.getOrDefault("")

    /** Nur App-Code und README. Workflow, Schlüssel und Build-Skripte bleiben tabu. */
    fun isAllowed(path: String): Boolean =
        !path.contains("..") && !path.startsWith("/") &&
            (path.startsWith("app/src/") || path == "README.md") &&
            listOf(".kt", ".xml", ".md", ".txt").any { path.endsWith(it) }

    fun parse(text: String): List<FileChange> = FILE.findAll(text).mapNotNull { m ->
        val path = m.groupValues[1].trim().trim('`')
        if (!isAllowed(path)) return@mapNotNull null
        val body = m.groupValues[2]
        val edits = EDIT.findAll(body).map { it.groupValues[1] to it.groupValues[2].removeSuffix("\n") }.toList()
        if (edits.isNotEmpty()) FileChange(path, null, edits)
        else {
            var b = body
            val lines = b.lines()
            if (lines.size >= 2 && lines.first().trim().startsWith("```") && lines.last().trim() == "```")
                b = lines.drop(1).dropLast(1).joinToString("\n")
            FileChange(path, b.trimEnd('\n') + "\n", emptyList())
        }
    }.toList()

    fun hasBlocks(text: String) = FILE.containsMatchIn(text)

    /** Kurzfassung für die Chat-Blase: Dateiblöcke werden durch eine Zeile ersetzt. */
    fun summarize(text: String): String =
        FILE.replace(text) { "📝 Änderungsvorschlag für ${it.groupValues[1].trim().trim('`')}" }
            .replace(Regex("\\n{3,}"), "\n\n").trim()

    /** Wendet eine Änderung auf den aktuellen Dateiinhalt an. Wirft eine deutsche Fehlermeldung, wenn es nicht passt. */
    fun apply(original: String?, c: FileChange): String {
        if (c.edits.isEmpty()) return c.full ?: error("Leere Änderung für ${c.path}.")
        var t = (original ?: throw IllegalArgumentException("${c.path} gibt es nicht, die Änderung passt nicht.")).replace("\r\n", "\n")
        for ((s, r) in c.edits) {
            val i = t.indexOf(s)
            require(i >= 0) { "Der Suchtext in ${c.path} wurde im Code nicht gefunden: „${s.lineSequence().first().trim().take(60)}“" }
            require(t.indexOf(s, i + 1) < 0) { "Der Suchtext in ${c.path} kommt mehrfach vor: „${s.lineSequence().first().trim().take(60)}“" }
            t = t.replaceRange(i, i + s.length, r)
        }
        return t
    }
}
