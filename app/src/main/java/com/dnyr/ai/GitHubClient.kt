package com.dnyr.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class GithubRepository(val fullName: String, val description: String, val branch: String, val url: String)

class GitHubClient {
    suspend fun repositories(token: String): Result<List<GithubRepository>> = withContext(Dispatchers.IO) {
        try {
            val list = request(token, "https://api.github.com/user/repos?per_page=50&sort=updated") { json ->
                val array = JSONArray(json)
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    GithubRepository(item.optString("full_name"), item.optString("description", ""), item.optString("default_branch", "main"), item.optString("html_url"))
                }
            }
            Result.success(list)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun readFile(token: String, repository: String, path: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val content = request(token, "https://api.github.com/repos/$repository/contents/${path.trimStart('/')}") { json ->
                val item = org.json.JSONObject(json)
                if (item.optString("encoding") != "base64") error("نوع الملف غير مدعوم")
                val bytes = android.util.Base64.decode(item.getString("content").replace("\n", ""), android.util.Base64.DEFAULT)
                String(bytes, Charsets.UTF_8)
            }
            Result.success(content)
        } catch (e: Exception) { Result.failure(e) }
    }

    private fun <T> request(token: String, address: String, parse: (String) -> T): T {
        require(token.isNotBlank()) { "أضف GitHub Token من الإعدادات." }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(address).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("User-Agent", "DNYR-AI-Android")
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = try { org.json.JSONObject(body).optString("message") } catch (_: Exception) { "GitHub API error" }
                error("GitHub ($code): $message")
            }
            return parse(body)
        } finally { connection?.disconnect() }
    }
}
