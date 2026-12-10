package app.duo.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Schickt eine Anfrage und liest die Antwort als Server-Sent-Events Zeile für Zeile.
 * [onData] bekommt den Inhalt jeder "data:"-Zeile (ohne Präfix).
 */
private fun postStream(url: String, headers: Map<String, String>, body: String, readTimeoutMs: Int, onData: (String) -> Unit) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.requestMethod = "POST"
        c.connectTimeout = 20_000
        c.readTimeout = readTimeoutMs
        c.doOutput = true
        c.setRequestProperty("content-type", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        if (code !in 200..299) {
            val text = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IOException("HTTP $code: ${text.take(300)}")
        }
        c.inputStream.bufferedReader().use { r ->
            while (true) {
                val line = r.readLine() ?: break
                if (line.startsWith("data:")) {
                    val d = line.removePrefix("data:").trim()
                    if (d.isNotEmpty() && d != "[DONE]") onData(d)
                }
            }
        }
    } finally {
        c.disconnect()
    }
}

interface Ai {
    /** Fragt die KI. [onDelta] bekommt laufend den bisherigen Gesamttext, während die Antwort eintrifft. */
    suspend fun ask(system: String, user: String, big: Boolean = false, image: String? = null, onDelta: ((String) -> Unit)? = null): String
}

class ClaudeAi(private val key: String, private val model: String, private val search: Boolean = false) : Ai {
    /** Ist das Wunschmodell überlastet oder gibt es nicht, probiert die App automatisch ein Ausweichmodell. */
    override suspend fun ask(system: String, user: String, big: Boolean, image: String?, onDelta: ((String) -> Unit)?): String {
        val models = listOf(model, "claude-sonnet-5-5", "claude-haiku-5-5").distinct()
        var last: Exception? = null
        for ((i, m) in models.withIndex()) {
            var got = false
            try {
                return askModel(m, system, user, big, image) { got = true; onDelta?.invoke(it) }
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                val msg = e.message.orEmpty()
                val retryable = listOf("HTTP 529", "HTTP 503", "HTTP 500", "HTTP 502", "HTTP 504", "HTTP 404", "HTTP 429").any { msg.startsWith(it) }
                if (got || !retryable || i == models.lastIndex) throw e
            }
        }
        throw last ?: IOException("Claude antwortet nicht")
    }

    private suspend fun askModel(model: String, system: String, user: String, big: Boolean, image: String?, onDelta: ((String) -> Unit)?): String = withContext(Dispatchers.IO) {
        val content0: Any = if (image == null) user else JSONArray()
            .put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", image)))
            .put(JSONObject().put("type", "text").put("text", user))
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", if (big) 8000 else 3000)
            .put("stream", true)
            .put("system", system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content0)))
            .also { if (search) it.put("tools", JSONArray().put(JSONObject().put("type", "web_search_20250305").put("name", "web_search").put("max_uses", 3))) }
            .toString()
        val sb = StringBuilder()
        postStream(
            "https://api.anthropic.com/v1/messages",
            mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
            body, if (big) 300_000 else 120_000,
        ) { d ->
            val o = JSONObject(d)
            when (o.optString("type")) {
                "content_block_delta" -> o.optJSONObject("delta")?.optString("text")?.takeIf { it.isNotEmpty() }?.let { sb.append(it); onDelta?.invoke(sb.toString()) }
                "error" -> throw IOException("HTTP 500: ${o.optJSONObject("error")?.optString("message").orEmpty()}")
            }
        }
        sb.toString().trim()
    }
}

class GeminiAi(private val key: String, private val model: String, private val search: Boolean = false) : Ai {
    /** Ist das Wunschmodell überlastet oder gibt es nicht, probiert die App automatisch ein Ausweichmodell. */
    override suspend fun ask(system: String, user: String, big: Boolean, image: String?, onDelta: ((String) -> Unit)?): String {
        val models = listOf(model, "gemini-2.5-flash-lite", "gemini-flash-latest").distinct()
        var last: Exception? = null
        for ((i, m) in models.withIndex()) {
            var got = false
            try {
                return askModel(m, system, user, big, image) { got = true; onDelta?.invoke(it) }
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                val msg = e.message.orEmpty()
                val retryable = msg.startsWith("HTTP 503") || msg.startsWith("HTTP 429") || msg.startsWith("HTTP 500") || msg.startsWith("HTTP 404") || msg.startsWith("HTTP 502") || msg.startsWith("HTTP 504")
                if (got || !retryable || i == models.lastIndex) throw e
            }
        }
        throw last ?: IOException("Gemini antwortet nicht")
    }

    private suspend fun askModel(model: String, system: String, user: String, big: Boolean, image: String?, onDelta: ((String) -> Unit)?): String = withContext(Dispatchers.IO) {
        val parts0 = JSONArray()
        if (image != null) parts0.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", image)))
        parts0.put(JSONObject().put("text", user))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts0)))
            .put("generationConfig", JSONObject().put("maxOutputTokens", if (big) 16000 else 4096))
            .also { if (search) it.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject()))) }
            .toString()
        val sb = StringBuilder()
        postStream(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse",
            mapOf("x-goog-api-key" to key),
            body, if (big) 300_000 else 120_000,
        ) { d ->
            val parts = JSONObject(d).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return@postStream
            var added = false
            for (i in 0 until parts.length()) parts.getJSONObject(i).optString("text").takeIf { it.isNotEmpty() }?.let { sb.append(it); added = true }
            if (added) onDelta?.invoke(sb.toString())
        }
        sb.toString().trim()
    }
}

/** Beliebige OpenAI-kompatible KI (Mistral, OpenAI, Groq, ...). Dient als Schiedsrichter. */
class OpenAiCompatAi(private val url: String, private val key: String, private val model: String) : Ai {
    override suspend fun ask(system: String, user: String, big: Boolean, image: String?, onDelta: ((String) -> Unit)?): String = withContext(Dispatchers.IO) {
        val userContent: Any = if (image == null) user else JSONArray()
            .put(JSONObject().put("type", "text").put("text", user))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$image")))
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", if (big) 8000 else 3000)
            .put("stream", true)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", userContent)))
            .toString()
        val sb = StringBuilder()
        postStream(url, mapOf("Authorization" to "Bearer $key"), body, 180_000) { d ->
            val t = JSONObject(d).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")?.opt("content")
            val piece = when (t) {
                is String -> t
                is JSONArray -> buildString { for (i in 0 until t.length()) append(t.optJSONObject(i)?.optString("text").orEmpty()) }
                else -> ""
            }
            if (piece.isNotEmpty()) { sb.append(piece); onDelta?.invoke(sb.toString()) }
        }
        sb.toString().trim()
    }
}
