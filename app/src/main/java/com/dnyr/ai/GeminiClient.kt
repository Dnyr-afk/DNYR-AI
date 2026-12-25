package com.dnyr.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class GeminiClient {
    suspend fun ask(apiKey: String, prompt: String, history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext "أضف مفتاح Gemini API من الإعدادات أولًا."
        var connection: HttpURLConnection? = null
        try {
            val contents = JSONArray()
            history.dropWhile { it.first != "user" }.forEach { (role, text) ->
                if (text.isNotBlank()) contents.put(JSONObject()
                    .put("role", if (role == "model") "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", text))))
            }
            contents.put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt))))
            val body = JSONObject().put("contents", contents)
                .put("generationConfig", JSONObject().put("temperature", 0.65).put("maxOutputTokens", 2048))
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 45000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try { JSONObject(response).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                return@withContext when (code) {
                    400, 403 -> "Gemini رفض الطلب. راجع صحة المفتاح وصلاحياته: ${detail ?: "طلب غير صالح"}"
                    429 -> "وصلت لحد استخدام Gemini مؤقتًا. انتظر قليلًا ثم حاول."
                    else -> "خطأ من Gemini ($code): ${detail ?: "تعذر إكمال الطلب"}"
                }
            }
            val root = JSONObject(response)
            val candidates = root.optJSONArray("candidates") ?: return@withContext "Gemini رجّع استجابة بدون إجابة."
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: return@withContext "الإجابة من Gemini فارغة."
            buildString {
                for (i in 0 until parts.length()) {
                    val text = parts.optJSONObject(i)?.optString("text").orEmpty()
                    if (text.isNotBlank()) append(text)
                }
            }.ifBlank { "وصل رد غير نصي من Gemini." }
        } catch (e: Exception) {
            "تعذر الاتصال بـ Gemini: ${e.localizedMessage ?: "تحقق من الإنترنت وحاول مجددًا"}"
        } finally { connection?.disconnect() }
    }
}
