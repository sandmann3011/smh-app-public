package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private const val BASE = "https://www.sags-mit-honig.de/index.php"

data class BlogPost(
    val id: Int,
    val subject: String,
    val sentAt: String,
    val reactions: Map<String, Int>,
    val myReactions: List<String>,
    /** Inhalt als reiner Text (Karte und Suche). */
    val text: String = "",
)

data class BlogPostDetail(
    val id: Int,
    val subject: String,
    val content: String,
    val sentAt: String,
    val reactions: Map<String, Int>,
    val myReactions: List<String>,
)

data class ReactResult(val active: Boolean, val count: Int)

sealed class BlogResult {
    data class Success(val posts: List<BlogPost>) : BlogResult()
    data class Failure(val reason: String) : BlogResult()
}

sealed class BlogDetailResult {
    data class Success(val post: BlogPostDetail) : BlogDetailResult()
    data class Failure(val reason: String) : BlogDetailResult()
}

object BlogRepository {

    private fun cookies() =
        CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

    private fun get(path: String): String? = try {
        val conn = URL("$BASE$path").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            val c = cookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
        }
        val raw = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
    } catch (_: Exception) { null }

    private fun post(path: String, body: String): String? = try {
        val conn = URL("$BASE$path").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            val c = cookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
            outputStream.write(body.toByteArray())
        }
        val raw = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
    } catch (_: Exception) { null }

    suspend fun loadPosts(): BlogResult = withContext(Dispatchers.IO) {
        val raw = get("/smh-app/blog/list")
            ?: return@withContext BlogResult.Failure("Verbindungsfehler")
        try {
            val json = JSONObject(raw)
            if (!json.optBoolean("success", false))
                return@withContext BlogResult.Failure(json.optString("error", "Fehler"))
            val arr = json.getJSONArray("posts")
            val posts = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                BlogPost(
                    id          = o.getInt("id"),
                    subject     = o.optString("subject"),
                    sentAt      = o.optString("sent_at"),
                    reactions   = parseReactions(o.optJSONObject("reactions")),
                    myReactions = parseStringArray(o.optJSONArray("myReactions")),
                    text        = o.optString("text"),
                )
            }
            BlogResult.Success(posts)
        } catch (e: Exception) { BlogResult.Failure(e.message ?: "Parsefehler") }
    }

    suspend fun loadDetail(id: Int): BlogDetailResult = withContext(Dispatchers.IO) {
        val raw = get("/smh-app/blog/detail/$id")
            ?: return@withContext BlogDetailResult.Failure("Verbindungsfehler")
        try {
            val json = JSONObject(raw)
            if (!json.optBoolean("success", false))
                return@withContext BlogDetailResult.Failure(json.optString("error", "Fehler"))
            BlogDetailResult.Success(
                BlogPostDetail(
                    id          = json.getInt("id"),
                    subject     = json.optString("subject"),
                    content     = json.optString("content"),
                    sentAt      = json.optString("sent_at"),
                    reactions   = parseReactions(json.optJSONObject("reactions")),
                    myReactions = parseStringArray(json.optJSONArray("myReactions")),
                )
            )
        } catch (e: Exception) { BlogDetailResult.Failure(e.message ?: "Parsefehler") }
    }

    suspend fun react(postId: Int, reaction: String): ReactResult? = withContext(Dispatchers.IO) {
        val body = """{"postId":$postId,"reaction":"$reaction"}"""
        val raw  = post("/smh-app/blog/react", body) ?: return@withContext null
        try {
            val json = JSONObject(raw)
            if (!json.optBoolean("success", false)) return@withContext null
            ReactResult(json.getBoolean("active"), json.getInt("count"))
        } catch (_: Exception) { null }
    }

    private fun parseReactions(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        return obj.keys().asSequence().associateWith { obj.optInt(it, 0) }
    }

    private fun parseStringArray(arr: de.sags_mit_honig.shared.json.JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.getString(it) }
    }
}
