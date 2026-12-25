package com.dnyr.ai

import com.posthog.PostHog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class GeminiClient {
    suspend fun ask(apiKey: String, prompt: String, history: List<Pair<String, String>>, purpose: String = "chat"): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext "أضف مفتاح Gemini API من الإعدادات أولًا."
        var connection: HttpURLConnection? = null
        var statusCode = -1
        var errorType: String? = null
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
            statusCode = code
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
            errorType = e.javaClass.simpleName
            "تعذر الاتصال بـ Gemini: ${e.localizedMessage ?: "تحقق من الإنترنت وحاول مجددًا"}"
        } finally {
            connection?.disconnect()
            if (errorType != null || statusCode !in 200..299) {
                PostHog.logger.warn(
                    "gemini request failed",
                    mapOf("purpose" to purpose, "status_code" to statusCode, "error_type" to (errorType ?: "none"))
                )
            }
            PostHog.capture(
                "gemini_request_completed",
                properties = mapOf(
                    "purpose" to purpose,
                    "success" to (errorType == null && statusCode in 200..299),
                    "status_code" to statusCode,
                    "error_type" to (errorType ?: "none")
                )
            )
        }
    }

    /**
     * Converts a user's explicit phone task into a short, constrained list of
     * local accessibility commands. The returned text is parsed and executed
     * by the app; model prose is never executed as shell code.
     */
    suspend fun planDeviceActions(apiKey: String, userTask: String): List<String> {
        val instruction = """
You are the action planner for an Android accessibility assistant.
Convert the user's explicit device-control request into at most 8 simple actions.
Return ONLY valid JSON with this exact shape: {"actions":["command 1","command 2"]}.
Use ONLY these command forms:
- افتح [اسم التطبيق]
- اضغط على [النص الظاهر على الشاشة]
- اكتب [النص]  (only after the correct input field is focused)
- اقرأ الشاشة
- ارجع
- الرئيسية
- مرر لتحت
- مرر لفوق
- افتح الإشعارات
- افتح الإعدادات
- اضغط عند X Y
- اسحب X1 Y1 X2 Y2
Do not invent screen text, coordinates, contacts, recipients, or app names.
If the task needs information not supplied by the user, return {"actions":[]}.
Do not add explanations or markdown.
User task: $userTask
""".trimIndent()
        val response = ask(apiKey, instruction, emptyList(), purpose = "device_plan")
        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()
        return try {
            val actions = JSONObject(response.substring(start, end + 1)).optJSONArray("actions") ?: return emptyList()
            (0 until minOf(actions.length(), 8)).mapNotNull { i ->
                actions.optString(i).trim().takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
