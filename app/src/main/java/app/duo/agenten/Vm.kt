package app.duo.agenten

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.provider.AlarmClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlin.math.abs

class Vm(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    val speaker = Speaker(app, store)
    private val listener = Listener(app)

    var agents by mutableStateOf(store.loadAgents())
    var chat by mutableStateOf(store.loadChat())
    var notes by mutableStateOf(store.loadNotes())
    var activeId by mutableStateOf(store.activeId.ifBlank { agents.first().id })
    var workingId by mutableStateOf<String?>(null)   // denkt nach
    var speakingId by mutableStateOf<String?>(null)  // spricht
    var listening by mutableStateOf(false)
    var heard by mutableStateOf("")
    var live by mutableStateOf(store.live)
    var voiceOn by mutableStateOf(store.voiceOn)
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null)

    private var job: Job? = null

    val active: Agent get() = agents.firstOrNull { it.id == activeId } ?: agents.first()

    fun select(id: String) {
        activeId = id
        store.activeId = id
    }

    fun changeLive(v: Boolean) {
        live = v
        store.live = v
        if (v) listen() else stopListening()
    }

    fun setVoice(v: Boolean) {
        voiceOn = v
        store.voiceOn = v
        if (!v) stopAll()
    }

    // ---------- Gespräch ----------

    private fun addMsg(m: Msg) {
        chat = (chat + m).takeLast(200)
        store.saveChat(chat)
    }

    fun clearChat() {
        stopAll()
        chat = emptyList()
        store.saveChat(chat)
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        error = null
        stopAll()
        addMsg(Msg("user", t))
        val target = mentioned(t) ?: active
        if (target.id != activeId) select(target.id)
        job = viewModelScope.launch {
            try {
                turn(target, 0, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Unbekannter Fehler"
            } finally {
                workingId = null
                speakingId = null
            }
            if (live) {
                delay(300)
                listen()
            }
        }
    }

    /** "@Nova ..." oder "Nova, ..." am Anfang schickt die Nachricht gezielt an diesen Agenten. */
    private fun mentioned(t: String): Agent? {
        val low = t.lowercase().trimStart('@', ' ')
        return agents.firstOrNull { low.startsWith(it.name.lowercase()) && (low.length == it.name.length || !low[it.name.length].isLetterOrDigit()) }
    }

    private fun system(a: Agent): String {
        val team = agents.filter { it.id != a.id }.joinToString("\n") { "- ${it.name}: ${it.role}" }
        return buildString {
            append("Du bist ${a.name}, ein KI-Agent in einem Team, das mit ${store.userName} per Sprache und Text spricht.\n")
            append("Deine Aufgabe: ${a.role}\n")
            append("Antworte auf Deutsch, locker gesprochen, in höchstens drei kurzen Sätzen, ohne Aufzählungen, ohne Sternchen, ohne Emojis, weil deine Antwort vorgelesen wird.\n")
            if (team.isNotBlank()) append("Deine Kollegen:\n$team\n")
            append("Aktionen, jeweils in einer eigenen Zeile am Ende deiner Antwort (nur wenn nötig):\n")
            append("@Name: Auftrag  -> übergibt einem Kollegen eine Aufgabe, er antwortet dann selbst.\n")
            append("#NOTIZ: Text  -> speichert eine Notiz.\n")
            append("#TIMER: Minuten | Bezeichnung  -> stellt einen Timer.\n")
            append("Erfinde keine Ergebnisse von Aktionen. Sage ehrlich, wenn du etwas nicht kannst.")
        }
    }

    private fun transcript(a: Agent, cue: String?): String {
        val lines = chat.takeLast(24).joinToString("\n") { m ->
            val who = if (m.who == "user") store.userName else agents.firstOrNull { it.id == m.who }?.name ?: m.who
            "$who: ${m.text}"
        }
        return buildString {
            append("Bisheriges Gespräch:\n$lines\n\n")
            if (cue != null) append("$cue\n")
            append("Antworte jetzt als ${a.name}.")
        }
    }

    private class Parsed(val text: String, val handoffs: List<Pair<String, String>>)

    private fun parse(reply: String, self: Agent): Parsed {
        val keep = mutableListOf<String>()
        val hand = mutableListOf<Pair<String, String>>()
        for (raw in reply.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#NOTIZ:", true) -> addNote(line.substring(7).trim(), self)
                line.startsWith("#TIMER:", true) -> startTimer(line.substring(7).trim())
                line.startsWith("@") && line.contains(":") -> {
                    val name = line.substring(1, line.indexOf(':')).trim()
                    val task = line.substring(line.indexOf(':') + 1).trim()
                    if (agents.any { it.name.equals(name, true) && it.id != self.id } && task.isNotEmpty()) hand += Pair(name, task)
                    else keep += raw
                }
                else -> keep += raw
            }
        }
        return Parsed(keep.joinToString("\n").trim(), hand)
    }

    private suspend fun turn(a: Agent, depth: Int, cue: String?) {
        if (!store.hasKey(a.provider)) {
            error = "Für ${a.name} fehlt der Key (Duo-Einstellungen)."
            return
        }
        workingId = a.id
        val reply = try {
            Ai.ask(store, a, system(a), transcript(a, cue))
        } finally {
            workingId = null
        }
        val p = parse(reply, a)
        val shown = p.text.ifBlank { if (p.handoffs.isNotEmpty()) "Ich gebe das weiter." else "Erledigt." }
        addMsg(Msg(a.id, shown))
        if (voiceOn) {
            speakingId = a.id
            try {
                speaker.speak(shown, a.voice)
            } finally {
                speakingId = null
            }
        }
        if (depth < 3) {
            for ((name, task) in p.handoffs) {
                val next = agents.firstOrNull { it.name.equals(name, true) } ?: continue
                select(next.id)
                turn(next, depth + 1, "${a.name} bittet dich: $task")
            }
        }
    }

    // ---------- Aktionen ----------

    private fun addNote(text: String, by: Agent) {
        if (text.isBlank()) return
        notes = notes + Note(System.currentTimeMillis(), text, by.name)
        store.saveNotes(notes)
    }

    fun deleteNote(id: Long) {
        notes = notes.filter { it.id != id }
        store.saveNotes(notes)
    }

    private fun startTimer(spec: String) {
        val parts = spec.split("|", limit = 2)
        val minutes = parts[0].trim().replace(',', '.').toDoubleOrNull() ?: return
        val label = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Timer" }
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, (minutes * 60).toInt().coerceIn(1, 86400))
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(i) }
            .onFailure { error = "Timer konnte nicht gestellt werden." }
    }

    // ---------- Sprache ----------

    fun listen() {
        if (listening) return
        stopListening()
        listening = true
        heard = ""
        listener.start(
            onPartial = { heard = it },
            onResult = { t ->
                listening = false
                heard = ""
                if (t.isNotBlank()) send(t) else if (live) viewModelScope.launch { delay(400); listen() }
            },
            onFail = { code ->
                listening = false
                heard = ""
                when {
                    code == -1 -> { error = "Spracherkennung ist auf diesem Handy nicht verfügbar."; live = false; store.live = false }
                    (code == 6 || code == 7) && live -> viewModelScope.launch { delay(500); if (live && !listening && workingId == null && speakingId == null) listen() }
                    code == 9 -> { error = "Mikrofon-Erlaubnis fehlt."; live = false; store.live = false }
                    code == 6 || code == 7 -> {}
                    else -> error = "Spracherkennung: Fehler $code"
                }
            },
        )
    }

    fun stopListening() {
        listener.stop()
        listening = false
        heard = ""
    }

    fun stopAll() {
        job?.cancel()
        job = null
        stopListening()
        workingId = null
        speakingId = null
    }

    fun hush() {
        // Unterbricht den sprechenden Agenten.
        job?.cancel()
        job = null
        workingId = null
        speakingId = null
    }

    // ---------- Agenten bearbeiten ----------

    fun saveAgent(a: Agent) {
        agents = if (agents.any { it.id == a.id }) agents.map { if (it.id == a.id) a else it } else agents + a
        store.saveAgents(agents)
    }

    fun newAgent(): Agent {
        val n = agents.size + 1
        val a = Agent(
            "a${System.currentTimeMillis()}", "Agent $n", "Ein hilfsbereiter Assistent.", "gemini",
            GEMINI_VOICES[n % GEMINI_VOICES.size], "freundlicher Mensch, Porträt",
            color = AGENT_COLORS[n % AGENT_COLORS.size],
        )
        saveAgent(a)
        return a
    }

    fun deleteAgent(id: String) {
        if (agents.size <= 1) return
        agents = agents.filter { it.id != id }
        store.saveAgents(agents)
        if (activeId == id) select(agents.first().id)
    }

    fun makeFace(a: Agent, look: String) {
        busy = "Gesicht für ${a.name} wird erzeugt …"
        viewModelScope.launch {
            try {
                val bytes = Ai.makeFace(store, look)
                val f = store.newFaceFile(a)
                withContext(Dispatchers.IO) { f.writeBytes(bytes) }
                val old = store.faceFile(a)
                var updated = a.copy(look = look, face = f.name)
                saveAgent(updated)
                withContext(Dispatchers.IO) { old?.delete() }
                detectMouth(f) { mx, my, mw ->
                    updated = updated.copy(mouthX = mx, mouthY = my, mouthW = mw)
                    saveAgent(updated)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Gesicht konnte nicht erzeugt werden"
            } finally {
                busy = null
            }
        }
    }

    /** Findet per ML Kit die Mundposition im Gesichtsbild, damit die Lippenbewegung richtig sitzt. */
    private fun detectMouth(file: java.io.File, done: (Float, Float, Float) -> Unit) {
        val bmp = BitmapFactory.decodeFile(file.path) ?: return
        val opts = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .build()
        val det = FaceDetection.getClient(opts)
        det.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { faces ->
                val f = faces.firstOrNull()
                val l = f?.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
                val r = f?.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
                val b = f?.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position
                if (l != null && r != null && b != null) {
                    val cx = (l.x + r.x) / 2f / bmp.width
                    val cy = (((l.y + r.y) / 2f) + b.y) / 2f / bmp.height
                    val w = abs(r.x - l.x) / bmp.width
                    done(cx.coerceIn(0.2f, 0.8f), cy.coerceIn(0.4f, 0.9f), w.coerceIn(0.08f, 0.4f))
                }
                det.close()
            }
            .addOnFailureListener { det.close() }
    }

    override fun onCleared() {
        listener.stop()
        super.onCleared()
    }
}
