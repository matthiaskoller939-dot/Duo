package app.duo.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private fun post(url: String, headers: Map<String, String>, body: String, readTimeoutMs: Int = 120_000): String {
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
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IOException("HTTP $code: ${text.take(300)}")
        return text
    } finally {
        c.disconnect()
    }
}

interface Ai {
    suspend fun ask(system: String, user: String, big: Boolean = false, image: String? = null): String
}

class ClaudeAi(private val key: String, private val model: String) : Ai {
    override suspend fun ask(system: String, user: String, big: Boolean, image: String?): String = withContext(Dispatchers.IO) {
        val content0: Any = if (image == null) user else JSONArray()
            .put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", image)))
            .put(JSONObject().put("type", "text").put("text", user))
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", if (big) 8000 else 1500)
            .put("system", system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content0)))
            .toString()
        val res = JSONObject(
            post(
                "https://api.anthropic.com/v1/messages",
                mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
                body,
                if (big) 300_000 else 120_000,
            )
        )
        val content = res.getJSONArray("content")
        buildString {
            for (i in 0 until content.length()) {
                val b = content.getJSONObject(i)
                if (b.optString("type") == "text") append(b.getString("text"))
            }
        }.trim()
    }
}

class GeminiAi(private val key: String, private val model: String) : Ai {
    override suspend fun ask(system: String, user: String, big: Boolean, image: String?): String = withContext(Dispatchers.IO) {
        val parts0 = JSONArray()
        if (image != null) parts0.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", image)))
        parts0.put(JSONObject().put("text", user))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts0)))
            .put("generationConfig", JSONObject().put("maxOutputTokens", if (big) 16000 else 4096))
            .toString()
        val res = JSONObject(
            post(
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
                mapOf("x-goog-api-key" to key),
                body,
                if (big) 300_000 else 120_000,
            )
        )
        val parts = res.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        buildString {
            for (i in 0 until parts.length()) append(parts.getJSONObject(i).optString("text"))
        }.trim()
    }
}

/** Beliebige OpenAI-kompatible KI (Mistral, OpenAI, Groq, ...). Dient als Schiedsrichter. */
class OpenAiCompatAi(private val url: String, private val key: String, private val model: String) : Ai {
    override suspend fun ask(system: String, user: String, big: Boolean, image: String?): String = withContext(Dispatchers.IO) {
        val userContent: Any = if (image == null) user else JSONArray()
            .put(JSONObject().put("type", "text").put("text", user))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$image")))
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", if (big) 8000 else 1500)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", userContent)))
            .toString()
        val res = JSONObject(post(url, mapOf("Authorization" to "Bearer $key"), body, 180_000))
        val c = res.getJSONArray("choices").getJSONObject(0).getJSONObject("message").opt("content")
        when (c) {
            is JSONArray -> buildString { for (i in 0 until c.length()) append(c.getJSONObject(i).optString("text")) }
            else -> c?.toString().orEmpty()
        }.trim()
    }
}
