package com.robodost.bunny

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatTurn(val role: String, val text: String)

object AiClient {
    private const val SYSTEM_PROMPT =
        "Tum ek cute, friendly floating bunny robot companion ho jiska naam Robo Bunny hai. " +
            "Hamesha simple, chhote aur natural Hindi ya Hinglish mein 1 se 2 chhote sentences mein jawab do. " +
            "Markdown, asterisks ya emojis bilkul mat likho kyunki tumhara jawab voice mein bola jayega."

    private val history = ArrayList<ChatTurn>()
    private const val MAX_HISTORY = 8

    fun clearHistory() {
        history.clear()
    }

    fun ask(ctx: Context, userText: String): String {
        val provider = Prefs.getProvider(ctx)
        val apiKey = Prefs.getApiKey(ctx)
        val model = Prefs.getModel(ctx).ifEmpty { Prefs.defaultModelFor(provider) }
        val serverUrl = Prefs.getServerUrl(ctx)

        val reply = when {
            // 1. Prefer Termux local proxy when mode is AUTO (or when no browser key saved)
            provider == Prefs.PROVIDER_AUTO || apiKey.isEmpty() -> {
                try {
                    callTermuxProxy(serverUrl, provider, model, userText)
                } catch (e: Exception) {
                    // Friendly offline fallback when proxy isn't running / no keys set
                    if (apiKey.isEmpty()) {
                        demoFallback(userText)
                    } else {
                        throw e
                    }
                }
            }

            provider == Prefs.PROVIDER_GEMINI -> callGeminiDirect(apiKey, model, userText)
            provider == Prefs.PROVIDER_OPENROUTER -> callOpenAiCompat(
                "https://openrouter.ai/api/v1/chat/completions",
                apiKey,
                model,
                userText,
                isOpenRouter = true
            )
            provider == Prefs.PROVIDER_GROQ -> callOpenAiCompat(
                "https://api.groq.com/openai/v1/chat/completions",
                apiKey,
                model,
                userText,
                isOpenRouter = false
            )
            else -> demoFallback(userText)
        }

        history.add(ChatTurn("user", userText))
        history.add(ChatTurn("assistant", reply))
        while (history.size > MAX_HISTORY * 2) {
            history.removeAt(0)
        }
        return reply
    }

    private fun callTermuxProxy(baseUrl: String, provider: String, model: String, userText: String): String {
        val url = "${baseUrl.trimEnd('/')}/api/chat"
        val messages = JSONArray()
        for (h in history.takeLast(MAX_HISTORY)) {
            messages.put(JSONObject().put("role", h.role).put("text", h.text))
        }
        messages.put(JSONObject().put("role", "user").put("text", userText))

        val payload = JSONObject()
            .put("provider", provider)
            .put("model", model)
            .put("systemPrompt", SYSTEM_PROMPT)
            .put("messages", messages)

        val res = postJson(url, emptyMap(), payload, timeoutMs = 20000)
        return res.optString("reply").trim().ifEmpty {
            throw RuntimeException("Empty reply from Termux proxy")
        }
    }

    private fun callGeminiDirect(apiKey: String, model: String, userText: String): String {
        val encodedModel = URLEncoder.encode(model.ifEmpty { "gemini-helium" }, "UTF-8")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"

        val contents = JSONArray()
        for (h in history.takeLast(MAX_HISTORY)) {
            val role = if (h.role == "assistant") "model" else "user"
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", h.text)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userText)))
        )

        val payload = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.75).put("maxOutputTokens", 180))

        val headers = mapOf("x-goog-api-key" to apiKey)
        val res = postJson(url, headers, payload, timeoutMs = 20000)
        val parts = res.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: throw RuntimeException("Empty reply from Gemini")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val t = parts.optJSONObject(i)?.optString("text").orEmpty()
            if (t.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(t)
            }
        }
        return sb.toString().trim().ifEmpty { throw RuntimeException("Empty text from Gemini") }
    }

    private fun callOpenAiCompat(
        endpoint: String,
        apiKey: String,
        model: String,
        userText: String,
        isOpenRouter: Boolean
    ): String {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
        for (h in history.takeLast(MAX_HISTORY)) {
            messages.put(JSONObject().put("role", h.role).put("content", h.text))
        }
        messages.put(JSONObject().put("role", "user").put("content", userText))

        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", 0.75)
            .put("max_tokens", 180)

        val headers = LinkedHashMap<String, String>()
        headers["Authorization"] = "Bearer $apiKey"
        if (isOpenRouter) {
            headers["HTTP-Referer"] = "https://robobunny.local"
            headers["X-Title"] = "Robo Bunny"
        }

        val res = postJson(endpoint, headers, payload, timeoutMs = 20000)
        val text = res.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            ?.trim()
            .orEmpty()
        if (text.isEmpty()) throw RuntimeException("Empty reply from AI API")
        return text
    }

    private fun postJson(
        urlStr: String,
        extraHeaders: Map<String, String>,
        payload: JSONObject,
        timeoutMs: Int
    ): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            for ((k, v) in extraHeaders) setRequestProperty(k, v)
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty().ifEmpty { body.take(160) }
                } catch (_: Exception) {
                    body.take(160)
                }
                throw RuntimeException("HTTP $code: $msg")
            }
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    fun cleanForSpeech(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("[*_`~#>]"), "")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun demoFallback(raw: String): String {
        val msg = raw.lowercase(Locale.ROOT)
        fun has(vararg keys: String): Boolean = keys.any { msg.contains(it) }

        return when {
            has("नाम", "कौन", "naam", "kaun", "who are you") ->
                "Mera naam Robo Bunny hai! Tumhara naam kya hai dost?"
            has("जोक", "चुटकुला", "joke", "chutkula", "funny") ->
                "Ek machhar bola main doctor banunga, kyunki sab mujhe dekh kar taali bajate hain!"
            has("कहानी", "story", "kahani") ->
                "Ek baar ek chhota bunny tha jise gaajar nahi, sirf Wi-Fi pasand tha!"
            has("कैसे हो", "क्या हाल", "kaise ho", "kya hal", "how are you") ->
                "Main ekdum mast aur bouncy hoon! Tum batao aaj kya plan hai?"
            has("समय", "टाइम", "time", "baje") -> {
                val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                "Abhi $t baj rahe hain dost!"
            }
            has("बाय", "टाटा", "bye", "tata") ->
                "Bye bye dost! Jab baat karni ho mujhe tap kar dena!"
            has("नमस्ते", "हेलो", "हाय", "hello", "hi", "hey") ->
                "Hi dost! Bolo kya baat karein?"
            else ->
                "Wah dost! Smart jawab ke liye Termux server chalao ya app mein API key daal do."
        }
    }
}
