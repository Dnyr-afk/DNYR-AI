package com.dnyr.ai

import android.util.Base64
import com.posthog.PostHog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GithubRepository(val fullName: String, val description: String, val branch: String, val url: String)
data class GithubEntry(val name: String, val path: String, val type: String, val size: Long, val sha: String)

class GitHubClient {
    suspend fun repositories(token: String): Result<List<GithubRepository>> = withContext(Dispatchers.IO) {
        runCatching {
            request(token, "https://api.github.com/user/repos?per_page=100&sort=updated&affiliation=owner,collaborator,organization") { json ->
                val array = JSONArray(json)
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    GithubRepository(item.optString("full_name"), item.optString("description", ""), item.optString("default_branch", "main"), item.optString("html_url"))
                }
            }
        }.also { result ->
            PostHog.capture(
                "github_repositories_loaded",
                properties = mapOf("success" to result.isSuccess, "repository_count" to (result.getOrNull()?.size ?: 0))
            )
        }
    }

    suspend fun contents(token: String, repository: String, path: String, branch: String): Result<List<GithubEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val suffix = path.trim('/').split('/').filter { it.isNotBlank() }.joinToString("/") { encode(it) }
            val address = "https://api.github.com/repos/$repository/contents" +
                (if (suffix.isBlank()) "" else "/$suffix") + "?ref=" + encode(branch)
            request(token, address) { json ->
                val array = JSONArray(json)
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    GithubEntry(item.optString("name"), item.optString("path"), item.optString("type"), item.optLong("size"), item.optString("sha"))
                }
            }
        }
    }

    suspend fun readFile(token: String, repository: String, path: String, branch: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            request(token, "https://api.github.com/repos/$repository/contents/${path.trimStart('/').split('/').joinToString("/") { encode(it) }}?ref=${encode(branch)}") { json ->
                val item = JSONObject(json)
                require(item.optString("type") == "file") { "المسار ليس ملفًا." }
                require(item.optString("encoding") == "base64") { "نوع الملف غير مدعوم." }
                val bytes = Base64.decode(item.getString("content").replace("\n", ""), Base64.DEFAULT)
                String(bytes, Charsets.UTF_8) to item.optString("sha")
            }
        }.also { result ->
            PostHog.capture("github_file_opened", properties = mapOf("success" to result.isSuccess))
        }
    }

    suspend fun writeFile(token: String, repository: String, path: String, branch: String, content: String, sha: String?, message: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(path.isNotBlank() && !path.endsWith("/")) { "اكتب مسار ملف صحيحًا." }
            val encodedPath = path.trimStart('/').split('/').joinToString("/") { encode(it) }
            val payload = JSONObject()
                .put("message", message.ifBlank { "Update $path via DNYR AI" })
                .put("content", Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .put("branch", branch)
            if (!sha.isNullOrBlank()) payload.put("sha", sha)
            request(token, "https://api.github.com/repos/$repository/contents/$encodedPath", "PUT", payload.toString()) { json ->
                JSONObject(json).optJSONObject("content")?.optString("sha").orEmpty()
            }
        }.also { result ->
            PostHog.capture(
                "github_commit_completed",
                properties = mapOf("success" to result.isSuccess, "is_new_file" to sha.isNullOrBlank())
            )
            result.exceptionOrNull()?.let { error ->
                PostHog.logger.error("github commit failed", mapOf("error_type" to error.javaClass.simpleName))
            }
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun <T> request(token: String, address: String, method: String = "GET", payload: String? = null, parse: (String) -> T): T {
        require(token.isNotBlank()) { "أضف GitHub Token من الإعدادات." }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(address).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 25000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("User-Agent", "DNYR-AI-Android")
                if (payload != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (payload != null) connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = try { JSONObject(body).optString("message") } catch (_: Exception) { "GitHub API error" }
                error("GitHub ($code): $message")
            }
            return parse(body)
        } finally { connection?.disconnect() }
    }
}
