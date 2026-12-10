package app.duo.agenten

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class TtsResult(val pcm: ByteArray, val rate: Int)

object Ai {
    private fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int = 90_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 20_000
            c.readTimeout = timeoutMs
            c.doOutput = true
            c.setRequestProperty("content-type", "application/json")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                val text = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException("HTTP $code: ${text.take(300)}")
            }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun retryable(e: Exception): Boolean {
        val m = e.message.orEmpty()
        return listOf("HTTP 429", "HTTP 500", "HTTP 502", "HTTP 503", "HTTP 504", "HTTP 529", "HTTP 404").any { m.startsWith(it) }
    }

    /** Fragt die KI des Agenten. [transcript] ist der bisherige Gruppenchat als Text. */
    suspend fun ask(store: Store, agent: Agent, system: String, transcript: String): String = withContext(Dispatchers.IO) {
        when (agent.provider) {
            "claude" -> askClaude(store, agent, system, transcript)
            "openai" -> askOpenAi(store, system, transcript)
            else -> askGemini(store, agent, system, transcript)
        }
    }

    private fun askGemini(store: Store, agent: Agent, system: String, transcript: String): String {
        if (store.geminiKey.isBlank()) throw IOException("Gemini-Key fehlt (Duo-Einstellungen).")
        val models = listOf(store.geminiModel, "gemini-2.5-flash-lite", "gemini-flash-latest").distinct()
        var last: Exception? = null
        for ((i, m) in models.withIndex()) {
            try {
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", transcript)))))
                    .put("generationConfig", JSONObject().put("maxOutputTokens", 1200))
                    .also { if (agent.search) it.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject()))) }
                val res = post(
                    "https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent",
                    mapOf("x-goog-api-key" to store.geminiKey), body.toString(),
                )
                val parts = JSONObject(res).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                val sb = StringBuilder()
                if (parts != null) for (k in 0 until parts.length()) sb.append(parts.getJSONObject(k).optString("text"))
                val out = sb.toString().trim()
                if (out.isNotEmpty()) return out
                throw IOException("HTTP 500: leere Antwort")
            } catch (e: Exception) {
                last = e
                if (!retryable(e) || i == models.lastIndex) throw e
            }
        }
        throw last ?: IOException("Gemini antwortet nicht")
    }

    private fun askClaude(store: Store, agent: Agent, system: String, transcript: String): String {
        if (store.claudeKey.isBlank()) throw IOException("Claude-Key fehlt (Duo-Einstellungen).")
        val models = listOf(store.claudeModel, "claude-sonnet-5-5", "claude-haiku-5-5").distinct()
        var last: Exception? = null
        for ((i, m) in models.withIndex()) {
            try {
                val body = JSONObject()
                    .put("model", m).put("max_tokens", 1200).put("system", system)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", transcript)))
                    .also {
                        if (agent.search) it.put(
                            "tools",
                            JSONArray().put(JSONObject().put("type", "web_search_20250305").put("name", "web_search").put("max_uses", 3)),
                        )
                    }
                val res = post(
                    "https://api.anthropic.com/v1/messages",
                    mapOf("x-api-key" to store.claudeKey, "anthropic-version" to "2023-06-01"), body.toString(), 120_000,
                )
                val arr = JSONObject(res).optJSONArray("content")
                val sb = StringBuilder()
                if (arr != null) for (k in 0 until arr.length()) {
                    val o = arr.getJSONObject(k)
                    if (o.optString("type") == "text") sb.append(o.optString("text"))
                }
                val out = sb.toString().trim()
                if (out.isNotEmpty()) return out
                throw IOException("HTTP 500: leere Antwort")
            } catch (e: Exception) {
                last = e
                if (!retryable(e) || i == models.lastIndex) throw e
            }
        }
        throw last ?: IOException("Claude antwortet nicht")
    }

    private fun askOpenAi(store: Store, system: String, transcript: String): String {
        if (store.openKey.isBlank()) throw IOException("Key der dritten KI (Groq/OpenAI) fehlt (Duo-Einstellungen).")
        val body = JSONObject()
            .put("model", store.openModel).put("max_tokens", 1200)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", transcript)),
            )
        val res = post(store.openUrl, mapOf("Authorization" to "Bearer ${store.openKey}"), body.toString())
        val out = JSONObject(res).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty().trim()
        if (out.isEmpty()) throw IOException("Leere Antwort der dritten KI")
        return out
    }

    private fun firstInline(res: String, wantPrefix: String): Pair<String, String>? {
        val parts = JSONObject(res).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
        for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            val inl = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data") ?: continue
            val mime = inl.optString("mimeType").ifBlank { inl.optString("mime_type") }
            if (mime.startsWith(wantPrefix)) return Pair(inl.optString("data"), mime)
        }
        return null
    }

    /** Erzeugt ein Gesichtsfoto per Gemini-Bildmodell. */
    suspend fun makeFace(store: Store, look: String): ByteArray = withContext(Dispatchers.IO) {
        if (store.geminiKey.isBlank()) throw IOException("Gemini-Key fehlt (Duo-Einstellungen).")
        val prompt = "Fotorealistisches Porträtfoto einer fiktiven Person: $look. " +
            "Frontal in die Kamera blickend, Kopf mittig, Kopf und Schultern sichtbar, " +
            "Mund geschlossen mit neutralem freundlichem Ausdruck, schlichter dunkler Hintergrund, weiches Studiolicht, quadratisches Format."
        var last: Exception? = null
        for (m in listOf("gemini-2.5-flash-image", "gemini-2.5-flash-image-preview")) {
            try {
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                    .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("IMAGE")))
                val res = post(
                    "https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent",
                    mapOf("x-goog-api-key" to store.geminiKey), body.toString(), 120_000,
                )
                val img = firstInline(res, "image/") ?: throw IOException("Das Bildmodell hat kein Bild geliefert.")
                return@withContext Base64.decode(img.first, Base64.DEFAULT)
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("Gesicht konnte nicht erzeugt werden")
    }

    /** Natürliche Stimme per Gemini-Sprachmodell. Liefert rohe 16-Bit-Töne. */
    suspend fun tts(store: Store, text: String, voice: String): TtsResult? = withContext(Dispatchers.IO) {
        if (store.geminiKey.isBlank()) return@withContext null
        for (m in listOf("gemini-2.5-flash-preview-tts", "gemini-2.5-flash-tts")) {
            try {
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("responseModalities", JSONArray().put("AUDIO"))
                            .put(
                                "speechConfig",
                                JSONObject().put(
                                    "voiceConfig",
                                    JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)),
                                ),
                            ),
                    )
                val res = post(
                    "https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent",
                    mapOf("x-goog-api-key" to store.geminiKey), body.toString(), 90_000,
                )
                val a = firstInline(res, "audio/") ?: continue
                val rate = Regex("rate=(\\d+)").find(a.second)?.groupValues?.get(1)?.toIntOrNull() ?: 24000
                return@withContext TtsResult(Base64.decode(a.first, Base64.DEFAULT), rate)
            } catch (e: Exception) {
                // nächstes Modell probieren
            }
        }
        null
    }
}
