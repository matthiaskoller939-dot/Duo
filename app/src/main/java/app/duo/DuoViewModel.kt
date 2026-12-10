package app.duo

import app.duo.data.HtmlTester
import app.duo.data.ApkBuilder
import app.duo.data.AppStore
import app.duo.data.AppMeta
import app.duo.data.AppPreview
import android.app.Application
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.speech.tts.TextToSpeech
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.duo.data.Ai
import app.duo.data.ChatMeta
import app.duo.data.ChatStore
import app.duo.data.Profile
import app.duo.data.Profiles
import app.duo.data.ClaudeAi
import app.duo.data.GeminiAi
import app.duo.data.ImageUtil
import app.duo.data.OpenAiCompatAi
import app.duo.data.IconSpec
import app.duo.data.FileChange
import app.duo.data.Prefs
import app.duo.data.Publisher
import app.duo.data.SourceBundle
import app.duo.data.UpdateInfo
import app.duo.data.Updater
import app.duo.ui.components.Author
import app.duo.ui.components.thirdName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class Mode { Project, Icon, Dev, App }

data class Msg(val id: Long, val author: Author, val text: String, val thinking: Boolean = false, val objection: Boolean = false)

data class UiState(
    val msgs: List<Msg> = emptyList(),
    val round: Int = 0,
    val maxRounds: Int = 5,
    val claudeAgree: Boolean = false,
    val thirdAgree: Boolean = false,
    val thirdActive: Boolean = false,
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
    val pending: List<FileChange> = emptyList(),
    val publishing: Boolean = false,
    val chats: List<ChatMeta> = emptyList(),
    val chatId: String = "",
    val chatTitle: String = "Neuer Chat",
    val profiles: List<Profile> = Profiles.builtins,
    val profileId: String = "std",
    val image: String? = null,
    val imageThumb: ImageBitmap? = null,
    val judged: Boolean = false,
    val theme: Int = 1,
    val apps: List<AppMeta> = emptyList(),
    val preview: AppPreview? = null,
    val apkStatus: String? = null,
    val apkUrl: String? = null,
    val apkFile: String? = null,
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
    private var lastTask = ""
    private val store = ChatStore(app)
    private val appStore = AppStore(app)
    private var appBase: String? = null
    private var appId: String? = null
    private var chatId = newId()
    private var chatTitle = "Neuer Chat"
    private var chatPinned = false
    private var profileId = prefs.lastProfile
    private fun newId() = java.util.UUID.randomUUID().toString().take(12)
    private fun allProfiles() = Profiles.builtins + Profiles.parse(prefs.profilesJson)
    private fun profile(id: String = profileId) = allProfiles().firstOrNull { it.id == id } ?: Profiles.builtins.first()
    private val source: String by lazy { SourceBundle.load(app) }

    init {
        thirdName = prefs.judgeName
        val last = store.list().let { l -> l.firstOrNull { it.id == prefs.lastChat } ?: l.firstOrNull() }
        if (last != null) openChat(last.id) else syncMeta()
    }

    private fun loadIcon(): ImageBitmap? =
        prefs.iconSpec.takeIf { it.isNotBlank() }?.let { runCatching { IconSpec.render(it, 256).asImageBitmap() }.getOrNull() }

    /** Beim Start: automatisch nach Updates suchen und, falls noch kein Icon da ist, die KIs es entwerfen lassen. */
    fun onAppStart() {
        if (started) return
        started = true
        checkUpdate()
        if (prefs.hasKeys && prefs.iconSpec.isBlank()) startIcon()
    }

    private fun syncMeta() = _ui.update {
        it.copy(thirdActive = prefs.hasJudge && prefs.thirdMode == 1, chats = store.list(), chatId = chatId, chatTitle = chatTitle, profiles = allProfiles(), profileId = profileId, theme = prefs.theme)
    }

    private fun persist() {
        val msgs = _ui.value.msgs.filterNot { it.thinking || it.text.isBlank() }
        if (msgs.isNotEmpty()) store.save(ChatMeta(chatId, chatTitle, profileId, System.currentTimeMillis(), chatPinned), msgs)
        prefs.lastChat = chatId
        syncMeta()
    }

    fun newChat() {
        if (_ui.value.running) stop() else persist()
        chatId = newId(); chatTitle = "Neuer Chat"; chatPinned = false; profileId = prefs.lastProfile
        _ui.update { it.copy(msgs = emptyList(), round = 0, agreed = false, claudeAgree = false, geminiAgree = false, pending = emptyList(), error = null, info = null) }
        syncMeta()
    }

    fun openChat(id: String) {
        if (id == chatId && _ui.value.msgs.isNotEmpty()) return
        if (_ui.value.running) stop() else persist()
        val (meta, msgs) = store.load(id) ?: return
        chatId = meta.id; chatTitle = meta.title; profileId = meta.profileId; chatPinned = meta.pinned
        nextId = (msgs.maxOfOrNull { it.id } ?: 0L) + 1
        _ui.update { it.copy(msgs = msgs, round = 0, agreed = false, claudeAgree = false, geminiAgree = false, pending = emptyList(), error = null, info = null) }
        prefs.lastChat = chatId
        syncMeta()
    }

    fun deleteChat(id: String) {
        store.delete(id)
        if (id == chatId) { chatId = newId(); chatTitle = "Neuer Chat"; _ui.update { it.copy(msgs = emptyList(), round = 0, agreed = false, pending = emptyList()) } }
        syncMeta()
    }

    fun togglePin(id: String) {
        val cur = store.list().firstOrNull { it.id == id } ?: return
        store.setPinned(id, !cur.pinned)
        if (id == chatId) chatPinned = !cur.pinned
        syncMeta()
    }

    fun setTheme(v: Int) { prefs.theme = v; syncMeta() }

    /** Unterbricht die laufende Antwort sofort und hört dir zu. */
    fun interrupt() {
        tts.stop()
        job?.cancel()
        _ui.update { it.copy(running = false, msgs = it.msgs.filterNot { m -> m.thinking }, wantListen = true) }
        persist()
    }

    fun setProfile(id: String) { profileId = id; prefs.lastProfile = id; persist(); syncMeta() }

    fun saveProfile(p: Profile) {
        val custom = Profiles.parse(prefs.profilesJson).filterNot { it.id == p.id } + p.copy(builtin = false)
        prefs.profilesJson = Profiles.toJson(custom)
        setProfile(p.id)
    }

    fun deleteProfile(id: String) {
        prefs.profilesJson = Profiles.toJson(Profiles.parse(prefs.profilesJson).filterNot { it.id == id })
        if (profileId == id) { profileId = "std"; prefs.lastProfile = "std" }
        syncMeta()
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { ImageUtil.load(app, uri) }
            if (r == null) _ui.update { it.copy(error = "Das Foto konnte nicht gelesen werden. Bitte ein anderes versuchen.") }
            else _ui.update { it.copy(image = r.first, imageThumb = r.second.asImageBitmap(), error = null) }
        }
    }

    fun clearImage() = _ui.update { it.copy(image = null, imageThumb = null) }

    fun newProfileId() = "p" + newId()

    /** Letzte Antwort der KIs, zum Kopieren. */
    fun renameChat(title: String) {
        val t = title.trim().take(40)
        if (t.isBlank()) return
        chatTitle = t
        persist()
    }

    fun continueDiscussion() = start("Diskutiert weiter: prüft euer bisheriges Ergebnis noch einmal kritisch und verbessert es, wo es geht.")

    fun searchChats(q: String) = store.search(q)

    fun lastAnswer(): String = _ui.value.msgs.lastOrNull { it.author != Author.User && it.text.isNotBlank() }?.text.orEmpty()

    /** Ganzer Chat als Text, zum Teilen. */
    fun chatText(): String = _ui.value.msgs.filter { it.text.isNotBlank() }.joinToString("\n\n") {
        (when (it.author) { Author.Claude -> "Claude"; Author.Gemini -> "Gemini"; Author.User -> "Ich"; Author.Judge -> prefs.judgeName }) + ": " + it.text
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

    fun startApp(task: String) {
        if (task.isBlank()) { showError("Beschreibe zuerst, welche App gebaut werden soll."); return }
        start(task, Mode.App)
    }

    fun refreshApps() = _ui.update { it.copy(apps = appStore.list()) }

    fun openApp(id: String) { appStore.load(id)?.let { p -> appId = id; appBase = p.html; _ui.update { it.copy(preview = p) } } }

    fun closePreview() { appBase = null; appId = null; _ui.update { it.copy(preview = null, apkStatus = null, apkUrl = null, apkFile = null) } }

    /** Öffnet die zuletzt gebaute App nochmal in der Vorschau. */
    fun reopenPreview() { appStore.list().firstOrNull()?.let { openApp(it.id) } }

    private var apkJob: Job? = null
    private var dropNote: String? = null
    private var testNote: String? = null

    /** Baut aus der Vorschau-App eine echte APK (über GitHub) und lädt sie zum Teilen herunter. */
    fun buildApk() {
        val p = _ui.value.preview ?: return
        if (apkJob?.isActive == true) return
        apkJob = viewModelScope.launch {
            _ui.update { it.copy(apkStatus = "Starte …", apkUrl = null, apkFile = null, error = null) }
            val r = ApkBuilder.build(prefs.repo.trim(), prefs.githubToken.trim(), p.id, p.html) { st -> _ui.update { it.copy(apkStatus = st) } }
            r.onSuccess { url ->
                _ui.update { it.copy(apkStatus = "APK fertig, lade sie herunter …", apkUrl = url) }
                runCatching { ApkBuilder.download(app, url, p.name) }
                    .onSuccess { f -> _ui.update { it.copy(apkStatus = "APK ist fertig und bereit zum Teilen.", apkFile = f.absolutePath) } }
                    .onFailure { e -> _ui.update { it.copy(apkStatus = "APK ist gebaut, aber der Download hat nicht geklappt: ${e.message}") } }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _ui.update { it.copy(apkStatus = "Fehler: ${e.message ?: "unbekannt"}") }
            }
        }
    }

    /** Die geöffnete App wird die Basis für den nächsten Änderungswunsch. */
    fun improveApp() {
        val p = _ui.value.preview ?: return
        appId = p.id; appBase = p.html
        _ui.update { it.copy(preview = null, info = "Beschreibe jetzt, was an der App geändert werden soll, und tippe auf 📱 App.", error = null) }
    }

    fun newAppFresh() { appId = null; appBase = null; _ui.update { it.copy(info = "Die nächste App wird ganz neu gebaut.") } }

    fun deleteApp(id: String) { appStore.delete(id); if (appId == id) { appId = null; appBase = null }; refreshApps() }

    fun clearMessages() = _ui.update { it.copy(error = null, info = null) }

    fun consumeListen() = _ui.update { it.copy(wantListen = false) }

    /** Alle Einstellungen als ein Text zum Übertragen aufs nächste Handy (enthält die Keys!). */
    fun exportConfig(): String {
        val o = org.json.JSONObject()
            .put("ck", prefs.claudeKey).put("gk", prefs.geminiKey)
            .put("cm", prefs.claudeModel).put("gm", prefs.geminiModel)
            .put("repo", prefs.repo).put("rounds", prefs.maxRounds)
            .put("voice", prefs.voiceOut).put("loop", prefs.voiceLoop).put("pf", prefs.profilesJson).put("jn", prefs.judgeName).put("tm", prefs.thirdMode).put("ju", prefs.judgeUrl).put("jk", prefs.judgeKey).put("jm", prefs.judgeModel)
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
        o.optString("jn").takeIf { it.isNotBlank() }?.let { prefs.judgeName = it }
        prefs.thirdMode = o.optInt("tm", 1)
        o.optString("ju").takeIf { it.startsWith("http") }?.let { prefs.judgeUrl = it }
        prefs.judgeKey = o.optString("jk"); o.optString("jm").takeIf { it.isNotBlank() }?.let { prefs.judgeModel = it }
        o.optString("pf").takeIf { it.startsWith("[") }?.let { prefs.profilesJson = it; syncMeta() }
        _ui.update { it.copy(info = "Einstellungen übernommen. Beide Keys sind jetzt eingetragen.", error = null) }
        true
    }.getOrElse {
        _ui.update { s -> s.copy(error = "Import fehlgeschlagen. Der Text in der Zwischenablage stammt nicht aus Duo.") }
        false
    }

    fun showError(msg: String) = _ui.update { it.copy(error = msg) }

    private var ttsCounter = 0

    /** Liest ein Textstück vor: Claude mit tieferer, Gemini mit hellerer Stimmlage. */
    private fun speakChunk(who: Author, text: String) {
        if (!prefs.voiceOut || !ttsReady) return
        val clean = text.replace(Regex("[^\\p{L}\\p{N}\\p{P}\\s]"), "").trim()
        if (clean.isEmpty()) return
        tts.setPitch(when (who) { Author.Claude -> 0.9f; Author.Gemini -> 1.15f; else -> 1.0f })
        tts.setSpeechRate(1.05f)
        tts.speak(clean, TextToSpeech.QUEUE_ADD, null, "m${ttsCounter++}")
    }

    private fun lastSentenceEnd(s: String): Int {
        for (i in s.indices.reversed()) {
            if (s[i] in ".!?:\n" && (i == s.lastIndex || s[i + 1].isWhitespace())) return i + 1
        }
        return 0
    }

    /** Blendet eine noch unfertige STATUS-Zeile am Ende aus, solange die Antwort eintrifft. */
    private fun stripStatusTail(t: String): String {
        val i = t.lastIndexOf('\n')
        val last = (if (i < 0) t else t.substring(i + 1)).trim().trim('*').uppercase()
        val hide = last.isNotEmpty() && (last.startsWith("STATUS") || "STATUS: EINIG".startsWith(last) || "STATUS: OFFEN".startsWith(last))
        return if (hide) (if (i < 0) "" else t.substring(0, i)) else t
    }

    /** Fragt eine KI, zeigt die Antwort live in der Blase und liest sie satzweise vor. Liefert den Rohtext. */
    private suspend fun streamAsk(ai: Ai, who: Author, id: Long, system: String, user: String, mode: Mode, big: Boolean, img: String?, allowObjection: Boolean): String {
        var spoken = 0
        var lastUi = 0L
        var got = false
        var attempt = 0
        var rawOrNull: String? = null
        while (rawOrNull == null) {
            try {
                rawOrNull = ai.ask(system, user, big, img) { full ->
                    got = true
                    val live = display(stripStatusTail(splitStatus(full).first), mode, live = true)
                    val now = System.currentTimeMillis()
                    if (now - lastUi >= 60 || live.length < 3) { lastUi = now; setMsg(Msg(id, who, live, thinking = live.isBlank())) }
                    if (mode == Mode.Project) {
                        val end = lastSentenceEnd(live)
                        if (end > spoken) { speakChunk(who, live.substring(spoken, end)); spoken = end }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message.orEmpty()
                val transient = e is java.net.SocketTimeoutException || e is java.net.ConnectException || m.startsWith("HTTP 429") || m.startsWith("HTTP 5") || m.startsWith("HTTP 529")
                if (got || attempt >= 3 || !transient) throw e
                delay(longArrayOf(3000, 8000, 15000)[attempt])
                attempt++
            }
        }
        val raw = rawOrNull
        val (body, agree) = splitStatus(raw, lenient = who == Author.Judge)
        val shown = display(body, mode)
        setMsg(Msg(id, who, shown, thinking = false, objection = allowObjection && !agree))
        speakChunk(who, if (mode == Mode.Project) shown.substring(minOf(spoken, shown.length)) else shown)
        return raw
    }

    override fun onCleared() {
        tts.stop(); tts.shutdown()
        super.onCleared()
    }

    fun stop() {
        tts.stop()
        job?.cancel()
        _ui.update { it.copy(running = false, msgs = it.msgs.filterNot { m -> m.thinking }) }
        persist()
    }

    fun startIcon() = start(
        "Entwerft gemeinsam ein App-Icon für die App 'Duo'. In Duo arbeiten zwei KIs zusammen: Claude (Gold, #FFB547) und Gemini (Cyan, #3DDCFF). " +
            "Dunkler Hintergrund, modern, einfach, auch klein gut erkennbar, kein Text.",
        Mode.Icon,
    )

    fun start(task: String, mode: Mode = Mode.Project) {
        if (job?.isActive == true) return
        val img = if (mode == Mode.Project) _ui.value.image else null
        val task = task.ifBlank { if (img != null) "Schaut euch das Foto an und hilft mir damit." else return }
        job = viewModelScope.launch {
            if (!prefs.hasKeys) {
                _ui.update { it.copy(error = "Bitte zuerst beide API-Keys in den Einstellungen eintragen.") }
                return@launch
            }
            if (mode == Mode.Dev && source.isBlank()) {
                _ui.update { it.copy(error = "Der eigene Quellcode ist in dieser Version nicht eingebaut. Bitte auf die neueste Version aktualisieren.") }
                return@launch
            }
            lastTask = task
            if (chatTitle == "Neuer Chat") chatTitle = when (mode) { Mode.Icon -> "🎨 App-Icon"; Mode.Dev -> "🛠 Weiterentwicklung"; Mode.App -> "📱 " + task.trim().replace("\n", " ").take(28); else -> task.trim().replace("\n", " ").take(32) }
            tts.stop()
            val ws = prefs.webSearch && mode == Mode.Project
            val claude: Ai = ClaudeAi(prefs.claudeKey.trim(), prefs.claudeModel.trim(), ws)
            val gemini: Ai = GeminiAi(prefs.geminiKey.trim(), prefs.geminiModel.trim(), ws)
            val max = prefs.maxRounds
            val thirdIn = mode == Mode.Project && prefs.hasJudge && prefs.thirdMode == 1
            val third: Ai = OpenAiCompatAi(prefs.judgeUrl.trim(), prefs.judgeKey.trim(), prefs.judgeModel.trim())
            val team = mutableListOf(Author.Claude, Author.Gemini).also { if (thirdIn) it.add(Author.Judge) }
            val carry = if (mode == Mode.Project) _ui.value.msgs.filterNot { it.thinking || it.text.isBlank() }.takeLast(6)
                .joinToString("\n") { "[${nameOf(it.author)}] ${it.text}" } else ""
            val base = if (mode == Mode.App) appBase else null
            val goal = if (base != null) "$task\n\nBESTEHENDE APP (ändere sie nach dem Wunsch, liefere die komplette neue Datei):\n```html\n$base\n```" else if (carry.isNotBlank()) "Frühere Unterhaltung:\n$carry\n\nNeue Nachricht des Nutzers: $task" else task
            _ui.update {
                it.copy(
                    msgs = it.msgs + Msg(nextId++, Author.User, (if (img != null) "📷 " else "") + task),
                    image = null, imageThumb = null, judged = false,
                    round = 1, maxRounds = max, running = true, agreed = false, mode = mode,
                    claudeAgree = false, geminiAgree = false, thirdAgree = false, thirdActive = thirdIn, error = null, info = null, wantListen = false, pending = emptyList(),
                )
            }
            dropNote = null; testNote = null
            val log = mutableListOf<Pair<Author, String>>()
            val ok = mutableSetOf<Author>()
            var agreed = false
            var current = Author.Claude
            try {
                loop@ for (round in 1..max) {
                    _ui.update { it.copy(round = round) }
                    for (who in team.toList()) {
                        current = who
                        val id = nextId++
                        _ui.update { it.copy(msgs = it.msgs + Msg(id, who, "", thinking = true)) }
                        val raw = try {
                            val ai = when (who) { Author.Claude -> claude; Author.Gemini -> gemini; else -> third }
                            try {
                                streamAsk(ai, who, id, systemFor(who, mode), userPrompt(goal, log, mode), mode, mode == Mode.Dev || mode == Mode.App, img, log.isNotEmpty())
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                // Dritt-KI ohne Bild-Unterstützung (z.B. reines Text-Modell): ohne Foto nochmal versuchen
                                if (who == Author.Judge && img != null && e.message.orEmpty().startsWith("HTTP 400"))
                                    streamAsk(ai, who, id, systemFor(who, mode) + " Der Nutzer hat ein Foto angehängt, das du nicht sehen kannst. Verlasse dich auf die Beschreibung von Claude und Gemini.", userPrompt(goal, log, mode), mode, false, null, log.isNotEmpty())
                                else throw e
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (who == Author.Claude || mode == Mode.Dev) throw e
                            dropNote = friendly(who, e) + " " + nameOf(who) + " ist raus, die anderen machen allein weiter."
                            _ui.update { st -> st.copy(msgs = st.msgs.filterNot { it.id == id }, thirdActive = if (who == Author.Judge) false else st.thirdActive, thirdAgree = if (who == Author.Judge) false else st.thirdAgree, geminiAgree = if (who == Author.Gemini) false else st.geminiAgree) }
                            team.remove(who); ok.remove(who)
                            if (ok.containsAll(team)) { agreed = true; break@loop }
                            continue
                        }
                        val (body, agree) = splitStatus(raw, lenient = who == Author.Judge)
                        log += who to body
                        if (agree) ok += who else if (who == Author.Judge) ok.remove(who) else ok.clear()
                        _ui.update { it.copy(claudeAgree = Author.Claude in ok, geminiAgree = Author.Gemini in ok, thirdAgree = Author.Judge in ok) }
                        if (ok.containsAll(team)) { agreed = true; break@loop }
                    }
                }
                var judged = false
                if (mode == Mode.Project && !agreed && prefs.hasJudge && !thirdIn && log.isNotEmpty()) {
                    current = Author.Judge
                    val id = nextId++
                    _ui.update { it.copy(msgs = it.msgs + Msg(id, Author.Judge, "", thinking = true)) }
                    val judge: Ai = OpenAiCompatAi(prefs.judgeUrl.trim(), prefs.judgeKey.trim(), prefs.judgeModel.trim())
                    streamAsk(judge, Author.Judge, id, judgeSystem, userPrompt(goal, log, mode) + "\n\nClaude und Gemini haben sich nicht geeinigt. Entscheide jetzt.", mode, false, img, false)
                    judged = true
                    _ui.update { it.copy(judged = true) }
                }
                if (mode == Mode.App) {
                    val html0 = log.asReversed().firstNotNullOfOrNull { (_, t) -> AppStore.extractHtml(t) }
                    if (html0 != null) {
                        val fixed = testAndRepair(claude, task, html0)
                        if (fixed != html0) log += Author.Claude to "```html\n$fixed\n```"
                    }
                }
                finish(mode, log, agreed, judged)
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
                persist()
            }
        }
    }

    private fun finish(mode: Mode, log: List<Pair<Author, String>>, agreed: Boolean, judged: Boolean = false) {
        var err: String? = null
        var info: String? = if (agreed) (if (_ui.value.thirdActive) "Alle drei sind sich einig!" else "Beide sind sich einig!") else if (judged) "Claude und Gemini waren uneins. Der Schiedsrichter hat entschieden." else "Rundenlimit erreicht, letzter Stand steht oben."
        if (mode == Mode.Icon) {
            val json = log.asReversed().firstNotNullOfOrNull { (_, t) -> IconSpec.extract(t)?.takeIf { IconSpec.isValid(it) } }
            if (json != null) {
                prefs.iconSpec = json
                _ui.update { it.copy(iconBitmap = loadIcon()) }
                pinIcon()
                info = "Icon fertig und gespeichert. Android fragt dich, ob es auf den Startbildschirm soll."
            } else err = "Kein gültiger Icon-Entwurf erhalten. Nochmal versuchen?"
        }
        if (mode == Mode.App) {
            val html = log.asReversed().firstNotNullOfOrNull { (_, t) -> AppStore.extractHtml(t) }
            if (html != null) {
                val id = appId ?: ("a" + System.currentTimeMillis()).also { appId = it }
                val name = AppStore.titleOf(html)
                appStore.save(id, name, html)
                appBase = null; appId = null
                _ui.update { it.copy(preview = AppPreview(id, name, html), apps = appStore.list()) }
                info = "App fertig und in 'Meine Apps' gespeichert. Die Vorschau ist offen."
            } else err = "Es kam keine vollständige App an. Nochmal versuchen, am besten mit einem etwas kürzeren Wunsch."
        }
        var pending = emptyList<FileChange>()
        if (mode == Mode.Dev) {
            if (agreed) {
                pending = log.asReversed().firstNotNullOfOrNull { (_, t) -> SourceBundle.parse(t).takeIf { it.isNotEmpty() } }.orEmpty()
                if (pending.isNotEmpty()) info = "Einig! Änderungen an ${pending.size} Datei(en) liegen bereit. Unten kannst du sie an GitHub schicken."
                else err = "Beide sind einig, aber es gibt keinen gültigen Änderungsvorschlag. Nochmal versuchen?"
            } else info = "Keine Einigung. Es wird nichts verändert."
        }
        _ui.update { it.copy(running = false, agreed = agreed, info = listOfNotNull(info, dropNote, testNote).joinToString("\n").ifBlank { null }, error = err, pending = pending) }
        persist()
    }

    fun discardPending() = _ui.update { it.copy(pending = emptyList(), info = "Vorschlag verworfen.") }

    /** Schickt den gemeinsamen Vorschlag als Pull Request an GitHub (bei Auto-Modus gleich live). */
    fun publishPending() {
        val ch = _ui.value.pending
        if (ch.isEmpty() || _ui.value.publishing) return
        viewModelScope.launch {
            _ui.update { it.copy(publishing = true, error = null, info = null) }
            val talk = _ui.value.msgs.filterNot { it.thinking }.takeLast(4).joinToString("\n\n") { "**${nameOf(it.author)}:** ${it.text}" }
            val res = Publisher.publish(
                prefs.repo, prefs.githubToken.trim(), ch,
                "Duo-KIs: " + lastTask.take(60), "Von Claude und Gemini gemeinsam vorgeschlagen.\n\n$talk", prefs.autoMerge,
            )
            res.onSuccess { r ->
                _ui.update {
                    it.copy(publishing = false, pending = emptyList(), info = if (r.merged)
                        "Änderung ist live geschaltet. GitHub baut jetzt die neue APK, in wenigen Minuten kommt sie als Update."
                    else "Vorschlag liegt auf GitHub: ${r.url}\nDort prüfen und auf Merge tippen, dann baut GitHub die neue APK.")
                }
            }.onFailure { e ->
                _ui.update { it.copy(publishing = false, error = e.message ?: "Senden fehlgeschlagen.") }
            }
        }
    }

    fun startDev(wish: String) = start(
        wish.ifBlank { "Findet selbst die wichtigste kleine Verbesserung für die App und setzt sie um." },
        Mode.Dev,
    )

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

    private fun nameOf(a: Author) = when (a) { Author.Claude -> "Claude"; Author.Gemini -> "Gemini"; Author.User -> "Nutzer"; Author.Judge -> prefs.judgeName }

    private fun friendly(who: Author, e: Exception): String {
        val name = when (who) { Author.Claude -> "Claude"; Author.Gemini -> "Gemini"; else -> prefs.judgeName }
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

    /** Testet die fertige App automatisch (Start, Knöpfe antippen) und lässt Claude gefundene Fehler bis zu zweimal reparieren. */
    private suspend fun testAndRepair(claude: Ai, task: String, html0: String): String {
        var html = html0
        var repaired = false
        for (round in 0..2) {
            _ui.update { it.copy(info = if (round == 0) "🧪 Die App wird getestet …" else "🧪 Test nach Reparatur $round …") }
            val errs = HtmlTester.test(app, html)
            if (errs.isEmpty()) {
                testNote = if (repaired) "🧪 Test: Fehler gefunden, Claude hat sie repariert, jetzt läuft alles." else "🧪 Test bestanden: Start und Knöpfe laufen ohne Fehler."
                return html
            }
            if (round == 2) { testNote = "🧪 Test: ${errs.size} kleine Fehler sind geblieben (${errs.first().take(70)}). Bitte mit ✏️ Ändern nachbessern lassen."; return html }
            _ui.update { it.copy(info = "🧪 ${errs.size} Fehler gefunden, Claude repariert …") }
            val id = nextId++
            _ui.update { it.copy(msgs = it.msgs + Msg(id, Author.Claude, "", thinking = true)) }
            val prompt = "Aufgabe des Nutzers: $task\n\nDie App wurde automatisch getestet (Start und Antippen aller Knöpfe) und hat diese Fehler:\n- " +
                errs.take(6).joinToString("\n- ") + "\n\nAktuelle App:\n```html\n$html\n```\n\nBehebe die Fehler, ändere sonst nichts, und liefere die KOMPLETTE korrigierte Datei in einem ```html Block. Beende mit 'STATUS: EINIG'."
            val raw = try {
                streamAsk(claude, Author.Claude, id, appSystem(Author.Claude), prompt, Mode.App, true, null, false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(msgs = it.msgs.filterNot { m -> m.id == id }) }
                testNote = "🧪 Test fand Fehler, die Reparatur ging nicht (${friendly(Author.Claude, e)})"
                return html
            }
            val fixed = AppStore.extractHtml(raw)
            if (fixed == null) { testNote = "🧪 Test fand Fehler, Claude lieferte keine neue Datei."; return html }
            html = fixed; repaired = true
        }
        return html
    }

    private fun setMsg(m: Msg) = _ui.update { s -> s.copy(msgs = s.msgs.map { if (it.id == m.id) m else it }) }

    private fun thirdSystem(): String =
        "Du bist ${prefs.judgeName}, die dritte, unabhängige Stimme im Team 'Duo' neben Claude und Gemini. " +
            "Bring eine eigene Perspektive ein und nicke nicht nur ab: nenne Lücken, übersehene Risiken oder bessere Alternativen und schlage einen Kompromiss vor. " +
            "Fasse zusammen, sobald die Richtung klar ist. Schreibe nie LaTeX oder $-Formeln. Antworte auf Deutsch, locker und kurz (maximal ${intArrayOf(60, 120, 300)[prefs.length]} Wörter). " +
            "Beende jede Antwort mit einer letzten Zeile 'STATUS: EINIG' (du bist mit dem aktuellen Stand voll einverstanden) oder 'STATUS: OFFEN' (es gibt noch etwas zu verbessern)."

    private val judgeSystem = "Du bist der unabhängige Schiedsrichter im Dreierteam 'Duo'. Claude und Gemini haben sich nicht geeinigt. " +
        "Lies den Verlauf, wäge die Argumente fair ab und gib die beste endgültige Antwort auf die Aufgabe des Nutzers. " +
        "Sag in einem Satz, wessen Argumente du stärker fandest. Antworte auf Deutsch, maximal 150 Wörter."

    private fun devSystem(who: Author): String {
        val role = if (who == Author.Claude)
            "Du bist Claude, der Entwickler im Zweierteam 'Duo'. Du schreibst den Änderungsvorschlag."
        else
            "Du bist Gemini, der kritische Prüfer im Zweierteam 'Duo'. Du suchst Compile-Fehler (fehlende Imports, falsche Typen, Syntax), Logikfehler und Risiken und lieferst bei Bedarf den korrigierten, kompletten Änderungssatz."
        return role + " Ihr entwickelt die Android-App Duo weiter, also euch selbst (Kotlin, Jetpack Compose, keine neuen Bibliotheken). " +
            "Unten steht der vollständige aktuelle Quellcode der App. Antwortet auf Deutsch, Text außerhalb der Dateiblöcke maximal 120 Wörter.\n\n" +
            "REGELN\n- Kleine, sichere Änderungen, die garantiert kompilieren. Lieber eine gute Verbesserung als viele riskante.\n" +
            "- Erlaubt sind nur Dateien unter app/src/ und README.md. Workflow, Schlüssel und Build-Skripte sind tabu.\n" +
            "- Neue Dateien und kleine Dateien (unter ca. 80 Zeilen): ganzen neuen Inhalt liefern. Große Dateien: Such-/Ersetze-Blöcke, der SUCHE-Text muss zeichengenau aus dem Quellcode kopiert sein und genau einmal vorkommen.\n" +
            "- Format, genau so:\n=== DATEI: app/src/main/java/app/duo/Beispiel.kt ===\n(ganzer Inhalt)\n=== ENDE ===\n" +
            "oder\n=== DATEI: pfad ===\n<<<<<<< SUCHE\nalter Text\n=======\nneuer Text\n>>>>>>> ERSETZE\n=== ENDE ===\n" +
            "- Ändert ihr etwas, gebt den kompletten aktuellen Änderungssatz an (alle Dateien). Stimmt ihr dem letzten Stand voll zu, schreibt KEINE Dateiblöcke.\n" +
            "- Beende jede Antwort mit einer letzten Zeile 'STATUS: EINIG' (voll einverstanden) oder 'STATUS: OFFEN'.\n\nQUELLCODE\n" + source
    }

    private fun appSystem(who: Author): String {
        val rules = "REGELN FÜR DIE APP\n- Genau EINE vollständige HTML-Datei (<!DOCTYPE html> bis </html>) mit CSS und JavaScript inline. Keine externen Bibliotheken, Bilder, Schriften oder Internet-Zugriffe, sie läuft komplett offline.\n" +
            "- Handy zuerst: <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">, große Touch-Ziele (mindestens 48px), gut lesbare Schrift, kein horizontales Scrollen, schönes modernes Design mit klarem Farbschema.\n" +
            "- Deutsche Texte. Speichern nur mit localStorage in try/catch. Ein sinnvoller <title>.\n" +
            "- Schreibe kein LaTeX. Der Code steht in genau einem ```html Block, davor höchstens 40 Wörter Erklärung.\n" +
            "- Beende jede Antwort mit einer letzten Zeile 'STATUS: EINIG' (voll einverstanden) oder 'STATUS: OFFEN'."
        return if (who == Author.Claude)
            "Du bist Claude, der App-Entwickler im Zweierteam 'Duo'. Du baust aus dem Wunsch des Nutzers eine fertige, hübsche, sofort benutzbare Web-App. Der Nutzer baut Apps für seine Schwester (Grundschule), seine Mama und sich selbst. $rules"
        else
            "Du bist Gemini, der Tester im Zweierteam 'Duo'. Du prüfst Claudes App gedanklich Zeile für Zeile: Fehler im JavaScript, fehlende Funktionen, Layout auf kleinen Handys, Bedienbarkeit. Findest du etwas, lieferst du die KOMPLETTE korrigierte Datei. Stimmst du voll zu, schreibst du KEINEN Codeblock. $rules"
    }

    private fun systemFor(who: Author, mode: Mode): String {
        if (mode == Mode.Dev) return devSystem(who)
        if (mode == Mode.App) return appSystem(who)
        if (who == Author.Judge) return thirdSystem()
        val pr = profile()
        val role = if (who == Author.Claude) pr.claudeRole else pr.geminiRole
        return role + (if (mode == Mode.Project && prefs.hasJudge && prefs.thirdMode == 1) " Es diskutiert noch eine dritte KI (${prefs.judgeName}) mit, ihr seid zu dritt." else "") + " Schreibe nie LaTeX oder $-Formeln, nur normale Zeichen (×, ÷, →). Antworte auf Deutsch, locker und kurz (maximal ${intArrayOf(60, 120, 300)[prefs.length]} Wörter" + (if (mode == Mode.Icon) ", das JSON zählt nicht mit" else "") + "). " +
            "Beende jede Antwort mit einer letzten Zeile 'STATUS: EINIG' (du bist mit dem aktuellen Stand voll einverstanden) oder 'STATUS: OFFEN' (es gibt noch etwas zu verbessern)."
    }

    private fun userPrompt(task: String, log: List<Pair<Author, String>>, mode: Mode): String {
        val transcript = if (log.isEmpty()) "(noch nichts, du beginnst)" else log.joinToString("\n\n") { "[${nameOf(it.first)}]: ${it.second}" }
        val extra = if (mode == Mode.Icon)
            "\n\nJede Antwort enthält den aktuellen Icon-Entwurf als JSON in einem ```json Block. Stimmst du zu, wiederhole den Entwurf unverändert.\n" + IconSpec.FORMAT_HELP
        else ""
        return "Aufgabe: $task\n\nVerlauf bisher:\n$transcript\n\nDu bist dran.$extra"
    }

    private fun splitStatus(raw: String, lenient: Boolean = false): Pair<String, Boolean> {
        val re = Regex("(?im)^[\\s>*_#-]*status\\s*[:=\\-–]?\\s*[*_]*\\s*(einig|offen)\\b[^\\n]*$")
        val m = re.findAll(raw).lastOrNull() ?: return raw.trim() to lenient
        return raw.removeRange(m.range).trim() to (m.groupValues[1].lowercase() == "einig")
    }

    private fun display(body: String, mode: Mode, live: Boolean = false): String = when (mode) {
        Mode.Icon -> body.replace(Regex("```[\\s\\S]*?```"), "🎨 (Icon-Entwurf aktualisiert)")
            .let { if (live) it.replace(Regex("```[\\s\\S]*$"), "🎨 (Entwurf wird geschrieben …)") else it }.trim()
        Mode.App -> body.replace(Regex("```html[\\s\\S]*?```"), "📱 (App-Entwurf aktualisiert)")
            .let { if (live) it.replace(Regex("```html[\\s\\S]*$"), "📱 (App wird geschrieben …)") else it }.trim()
        Mode.Dev -> SourceBundle.summarize(body)
            .let { if (live) it.replace(Regex("(?s)=== DATEI: ([^\\n]+?) ===.*$"), "📝 Änderungsvorschlag für $1 (wird geschrieben …)") else it }
        else -> body
    }
}
