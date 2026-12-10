package app.duo.agenten

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.sqrt
import kotlin.random.Random

/** Spricht Text. Die Lautstärke wird laufend in [level] gemeldet, damit das Gesicht den Mund bewegen kann. */
class Speaker(private val ctx: Context, private val store: Store) {
    val level = MutableStateFlow(0f)

    suspend fun speak(text: String, voice: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val res = Ai.tts(store, clean, voice)
        try {
            if (res != null && res.pcm.size > 100) playPcm(res) else androidSpeak(clean)
        } finally {
            level.value = 0f
        }
    }

    private suspend fun playPcm(r: TtsResult) = withContext(Dispatchers.IO) {
        val rate = r.rate
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuf, rate / 10 * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            track.play()
            val chunk = rate / 25 * 2 // 40 Millisekunden
            var off = 0
            val pcm = r.pcm
            while (off < pcm.size && isActive) {
                val n = minOf(chunk, pcm.size - off)
                level.value = rms(pcm, off, n)
                track.write(pcm, off, n)
                off += n
            }
            if (isActive) delay(250) // Rest im Puffer ausspielen lassen
        } finally {
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    private fun rms(b: ByteArray, off: Int, n: Int): Float {
        var sum = 0.0
        var count = 0
        var i = off
        while (i + 1 < off + n) {
            val s = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xFF)).toShort().toInt()
            sum += s.toDouble() * s
            count++
            i += 2
        }
        if (count == 0) return 0f
        val v = sqrt(sum / count).toFloat() / 5500f
        return v.coerceIn(0f, 1f)
    }

    /** Notlösung ohne Gemini-Stimme: Handystimme mit nachgebauter Mundbewegung. */
    private suspend fun androidSpeak(text: String) = coroutineScope {
        val mouth = launch {
            while (isActive) {
                level.value = 0.25f + Random.nextFloat() * 0.6f
                delay(90)
            }
        }
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                var tts: TextToSpeech? = null
                tts = TextToSpeech(ctx) { status ->
                    val t = tts
                    if (status != TextToSpeech.SUCCESS || t == null) {
                        if (cont.isActive) cont.resume(Unit)
                    } else {
                        t.language = Locale.GERMAN
                        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) { if (cont.isActive) cont.resume(Unit) }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) { if (cont.isActive) cont.resume(Unit) }
                        })
                        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "agenten")
                    }
                }
                cont.invokeOnCancellation { runCatching { tts?.stop(); tts?.shutdown() } }
            }
        } finally {
            mouth.cancel()
        }
    }
}

/** Spracheingabe mit der Android-Erkennung. Alle Aufrufe auf dem Hauptthread. */
class Listener(private val ctx: Context) {
    private var sr: SpeechRecognizer? = null

    fun start(onPartial: (String) -> Unit, onResult: (String) -> Unit, onFail: (Int) -> Unit) {
        stop()
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            onFail(-1)
            return
        }
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { onFail(error) }
            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                onResult(t)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) onPartial(t)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        r.startListening(i)
    }

    fun stop() {
        sr?.let { runCatching { it.cancel(); it.destroy() } }
        sr = null
    }
}
