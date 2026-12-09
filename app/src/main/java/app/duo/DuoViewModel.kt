package app.duo

import android.app.Application
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.duo.data.Ai
import app.duo.data.ClaudeAi
import app.duo.data.GeminiAi
import app.duo.data.IconSpec
import app.duo.data.Prefs
import app.duo.data.UpdateInfo
import app.duo.data.Updater
import app.duo.ui.components.Author
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class Mode { Project, Icon }

data class Msg(val id: Long, val author: Author, val text: String, val thinking: Boolean = false, val objection: Boolean = false)

data class UiState(
    val msgs: List<Msg> = emptyList(),
    val round: Int = 0,
    val maxRounds: Int = 5,
    val claudeAgree: Boolean = false,
    val geminiAgree: Boolean = false,
    val running: Boolean = false,
    val agreed: Boolean = false,
    val mode: Mode = Mode.Project,
    val error: String? = null,
    val info: String? = null,
    val iconBitmap: ImageBitmap? = null,
    val update: UpdateInfo? = null,
    val updateProgress: Float? = null,
    val wantListen: Boolean = false,
)

class DuoViewModel(private val app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    private var ttsReady = false
    private val tts: TextToSpeech = TextToSpeech(app) { st ->
        if (st == TextToSpeech.SUCCESS) { ttsReady = true; ttsEngine().language = Locale.GERMAN }
    }
    private fun ttsEngine() = tts
    private val _ui = MutableStateFlow(UiState(iconBitmap = loadIcon()))
    val ui: StateFlow<UiState> = _ui.asStateFlow()
    private var job: Job? = null
    private var nextId = 0L
    private var started = false

    private fun loadIcon(): ImageBitmap? =
        prefs.iconSpec.takeIf { it.isNotBlank() }?.let { runCatching { IconSpec.render(it, 256).asImageBitmap() }.getOrNull() }

    /** Beim Start: automatisch nach Updates suchen und, falls noch kein Icon da ist, die KIs es entwerfen lassen. */
    fun onAppStart() {
        if (started) return
        started = true
        checkUpdate()
        if (prefs.hasKeys && prefs.iconSpec.isBlank()) startIcon()
    }

    fun checkUpdate(manual: Boolean = false) {
        viewModelScope.launch {
            runCatching { Updater.check(prefs.repo, BuildConfig.VERSION_CODE) }
                .onSuccess { u ->
                    _ui.update { it.copy(update = u, info = if (manual && u == null) "Du hast die neueste Version." else it.info) }
                }
                .onFailure { if (manual) _ui.update { s -> s.copy(error = "Update-Suche fehlgeschlagen: ${it.message}") } }
        }
    }

    fun installUpdate() {
        val u = _ui.value.update ?: return
        viewModelScope.launch {
            _ui.update { it.copy(updateProgress = 0f) }
            runCatching { Updater.downloadAndInstall(app, u) { p -> _ui.update { s -> s.copy(updateProgress = p) } } }
                .onFailure { e -> _ui.update { it.copy(error = "Update fehlgeschlagen: ${e.message}") } }
            _ui.update { it.copy(updateProgress = null) }
        }
    }

    fun buildOwnApk() {
        viewModelScope.launch {
            Updater.triggerBuild(prefs.repo, prefs.githubToken)
                .onSuccess { _ui.update { it.copy(info = "Build gestartet. In ein paar Minuten erscheint die neue APK als Update.") } }
                .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        }
    }

    fun clearMessages() = _ui.update { it.copy(error = null, info = null) }

    fun consumeListen() = _ui.update { it.copy(wantListen = false) }

    /** Alle Einstellungen als ein Text zum Übertragen aufs nächste Handy (enthält die Keys!). */
    fun exportConfig(): String {
        val o = org.json.JSONObject()
            .put("ck", prefs.claudeKey).put("gk", prefs.geminiKey)
            .put("cm", prefs.claudeModel).put("gm", prefs.geminiModel)
            .put("repo", prefs.repo).put("rounds", prefs.maxRounds)
            .put("voice", prefs.voiceOut).put("loop", prefs.voiceLoop)
        return "DUO1:" + android.util.Base64.encodeToString(o.toString().toByteArray(), android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE)
    }

    fun importConfig(text: String): Boolean = runCatching {
        val t = text.trim()
        require(t.startsWith("DUO1:"))
        val o = org.json.JSONObject(String(android.util.Base64.decode(t.removePrefix("DUO1:"), android.util.Base64.URL_SAFE)))
        prefs.claudeKey = o.optString("ck"); prefs.geminiKey = o.optString("gk")
        prefs.claudeModel = o.optString("cm", prefs.claudeModel); prefs.geminiModel = o.optString("gm", prefs.geminiModel)
        o.optString("repo").takeIf { it.contains('/') }?.let { prefs.repo = it }
        prefs.maxRounds = o.optInt("rounds", 5)
        prefs.voiceOut = o.optBoolean("voice", true); prefs.voiceLoop = o.optBoolean("loop", false)
        _ui.update { it.copy(info = "Einstellungen übernommen. Beide Keys sind jetzt eingetragen.", error = null) }
        true
    }.getOrElse {
        _ui.update { s -> s.copy(error = "Import fehlgeschlagen. Der Text in der Zwischenablage stammt nicht aus Duo.") }
        false
    }

    fun showError(msg: String) = _ui.update { it.copy(error = msg) }

    /** Liest Antworten vor: Claude mit tieferer, Gemini mit hellerer Stimmlage. */
    private fun speak(who: Author, id: Long, text: String) {
        if (!prefs.voiceOut || !ttsReady) return
        val clean = text.replace(Regex("[^\\p{L}\\p{N}\\p{P}\\s]"), "").trim()
        if (clean.isEmpty()) return
        tts.setPitch(if (who == Author.Claude) 0.9f else 1.15f)
        tts.setSpeechRate(1.05f)
        tts.speak(clean, TextToSpeech.QUEUE_ADD, null, "m$id")
    }

    override fun onCleared() {
        tts.stop(); tts.shutdown()
        super.onCleared()
    }

    fun stop() {
        tts.stop()
        job?.cancel()
        _ui.update { it.copy(running = false, msgs = it.msgs.filterNot { m -> m.thinking }) }
    }

    fun startIcon() = start(
        "Entwerft gemeinsam ein App-Icon für die App 'Duo'. In Duo arbeiten zwei KIs zusammen: Claude (Gold, #FFB547) und Gemini (Cyan, #3DDCFF). " +
            "Dunkler Hintergrund, modern, einfach, auch klein gut erkennbar, kein Text.",
        Mode.Icon,
    )

    fun start(task: String, mode: Mode = Mode.Project, keepChat: Boolean = false) {
        if (job?.isActive == true || task.isBlank()) return
        job = viewModelScope.launch {
            if (!prefs.hasKeys) {
                _ui.update { it.copy(error = "Bitte zuerst beide API-Keys in den Einstellungen eintragen.") }
                return@launch
            }
            tts.stop()
            val claude: Ai = ClaudeAi(prefs.claudeKey.trim(), prefs.claudeModel.trim())
            val gemini: Ai = GeminiAi(prefs.geminiKey.trim(), prefs.geminiModel.trim())
            val max = prefs.maxRounds
            val carry = if (keepChat) _ui.value.msgs.filterNot { it.thinking || it.text.isBlank() }.takeLast(6)
                .joinToString("\n") { "[${it.author.name}] ${it.text}" } else ""
            val goal = if (carry.isNotBlank()) "Frühere Unterhaltung:\n$carry\n\nNeue Nachricht des Nutzers: $task" else task
            _ui.update {
                it.copy(
                    msgs = if (keepChat) it.msgs + Msg(nextId++, Author.User, task) else emptyList(),
                    round = 1, maxRounds = max, running = true, agreed = false, mode = mode,
                    claudeAgree = false, geminiAgree = false, error = null, info = null, wantListen = false,
                )
            }
            val log = mutableListOf<Pair<Author, String>>()
            var cA = false
            var gA = false
            var agreed = false
            var current = Author.Claude
            try {
                loop@ for (round in 1..max) {
                    _ui.update { it.copy(round = round) }
                    for (who in listOf(Author.Claude, Author.Gemini)) {
                        current = who
                        val id = nextId++
                        _ui.update { it.copy(msgs = it.msgs + Msg(id, who, "", thinking = true)) }
                        val raw = (if (who == Author.Claude) claude else gemini).ask(systemFor(who, mode), userPrompt(goal, log, mode))
                        val (body, agree) = splitStatus(raw)
                        log += who to body
                        if (agree) { if (who == Author.Claude) cA = true else gA = true } else { cA = false; gA = false }
                        val shown = display(body, mode)
                        speak(who, id, shown)
                        reveal(id, who, shown, objection = !agree && log.size > 1)
                        _ui.update { it.copy(claudeAgree = cA, geminiAgree = gA) }
                        if (cA && gA) { agreed = true; break@loop }
                    }
                }
                finish(mode, log, agreed)
                if (mode == Mode.Project && prefs.voiceLoop) {
                    if (prefs.voiceOut) {
                        delay(400)
                        var n = 0
                        while (tts.isSpeaking && n < 1800) { delay(100); n++ }
                    }
                    _ui.update { it.copy(wantListen = true) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(running = false, msgs = it.msgs.filterNot { m -> m.thinking }, error = friendly(current, e)) }
            }
        }
    }

    private fun finish(mode: Mode, log: List<Pair<Author, String>>, agreed: Boolean) {
        var err: String? = null
        var info: String? = if (agreed) "Beide sind sich einig!" else "Rundenlimit erreicht, letzter Stand steht oben."
        if (mode == Mode.Icon) {
            val json = log.asReversed().firstNotNullOfOrNull { (_, t) -> IconSpec.extract(t)?.takeIf { IconSpec.isValid(it) } }
            if (json != null) {
                prefs.iconSpec = json
                _ui.update { it.copy(iconBitmap = loadIcon()) }
                pinIcon()
                info = "Icon fertig und gespeichert. Android fragt dich, ob es auf den Startbildschirm soll."
            } else err = "Kein gültiger Icon-Entwurf erhalten. Nochmal versuchen?"
        }
        _ui.update { it.copy(running = false, agreed = agreed, info = info, error = err) }
    }

    /** Legt das KI-Icon als Verknüpfung auf den Startbildschirm. Das Launcher-Icon der App selbst ist fest eingebaut. */
    fun pinIcon() {
        val spec = prefs.iconSpec.takeIf { it.isNotBlank() } ?: return
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(app)) return
        runCatching {
            val bmp = IconSpec.render(spec, 432)
            val intent = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
            val sc = ShortcutInfoCompat.Builder(app, "duo-ai-icon")
                .setShortLabel("Duo")
                .setIcon(IconCompat.createWithAdaptiveBitmap(bmp))
                .setIntent(intent)
                .build()
            ShortcutManagerCompat.requestPinShortcut(app, sc, null)
        }
    }

    private fun friendly(who: Author, e: Exception): String {
        val name = if (who == Author.Claude) "Claude" else "Gemini"
        val m = e.message.orEmpty()
        return when {
            e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.net.ConnectException ->
                "Keine Verbindung zum Internet oder $name antwortet nicht. Bitte Netz prüfen und nochmal versuchen."
            m.startsWith("HTTP 401") || m.startsWith("HTTP 403") ->
                "$name-Key ungültig. Bitte in den Einstellungen neu eintragen, ohne Leerzeichen, und auf Speichern tippen."
            m.startsWith("HTTP 402") || m.contains("credit", true) || m.contains("billing", true) ->
                "$name-Guthaben ist leer. Bitte beim Anbieter aufladen, danach nochmal versuchen."
            m.startsWith("HTTP 404") ->
                "$name-Modell nicht gefunden. Bitte den Modellnamen in den Einstellungen prüfen."
            m.startsWith("HTTP 429") ->
                "$name ist gerade überlastet oder das Limit ist erreicht. Bitte ein paar Minuten warten."
            m.startsWith("HTTP 5") || m.startsWith("HTTP 529") ->
                "$name hat gerade ein Problem. Bitte später nochmal versuchen."
            else -> "Fehler bei $name: ${m.take(160)}"
        }
    }

    private suspend fun reveal(id: Long, who: Author, text: String, objection: Boolean) {
        val words = text.split(" ")
        val d = (2500L / maxOf(words.size, 1)).coerceIn(5L, 40L)
        val sb = StringBuilder()
        words.forEachIndexed { i, w ->
            if (i > 0) sb.append(' ')
            sb.append(w)
            setMsg(Msg(id, who, sb.toString(), thinking = false, objection = objection))
            delay(d)
        }
    }

    private fun setMsg(m: Msg) = _ui.update { s -> s.copy(msgs = s.msgs.map { if (it.id == m.id) m else it }) }

    private fun systemFor(who: Author, mode: Mode): String {
        val role = if (who == Author.Claude)
            "Du bist Claude, der Planer im Zweierteam 'Duo'. Du entwirfst und verbesserst Vorschläge."
        else
            "Du bist Gemini, der kritische Prüfer im Zweierteam 'Duo'. Du prüfst Vorschläge, nennst konkrete Schwächen und schlägst Verbesserungen vor."
        return role + " Antworte auf Deutsch, locker und kurz (maximal 120 Wörter" + (if (mode == Mode.Icon) ", das JSON zählt nicht mit" else "") + "). " +
            "Beende jede Antwort mit einer letzten Zeile 'STATUS: EINIG' (du bist mit dem aktuellen Stand voll einverstanden) oder 'STATUS: OFFEN' (es gibt noch etwas zu verbessern)."
    }

    private fun userPrompt(task: String, log: List<Pair<Author, String>>, mode: Mode): String {
        val transcript = if (log.isEmpty()) "(noch nichts, du beginnst)" else log.joinToString("\n\n") { "[${it.first.name}]: ${it.second}" }
        val extra = if (mode == Mode.Icon)
            "\n\nJede Antwort enthält den aktuellen Icon-Entwurf als JSON in einem ```json Block. Stimmst du zu, wiederhole den Entwurf unverändert.\n" + IconSpec.FORMAT_HELP
        else ""
        return "Aufgabe: $task\n\nVerlauf bisher:\n$transcript\n\nDu bist dran.$extra"
    }

    private fun splitStatus(raw: String): Pair<String, Boolean> {
        val re = Regex("(?im)^\\s*\\**STATUS:\\s*(EINIG|OFFEN)\\**\\s*$")
        val m = re.findAll(raw).lastOrNull() ?: return raw.trim() to false
        return raw.removeRange(m.range).trim() to (m.groupValues[1].uppercase() == "EINIG")
    }

    private fun display(body: String, mode: Mode) =
        if (mode == Mode.Icon) body.replace(Regex("```[\\s\\S]*?```"), "🎨 (Icon-Entwurf aktualisiert)").trim() else body
}
