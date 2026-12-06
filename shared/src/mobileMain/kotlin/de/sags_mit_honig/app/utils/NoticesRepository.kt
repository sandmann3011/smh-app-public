package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

data class AppNotice(
    val id: Int,
    val text: String,
    val startDate: String,
    val endDate: String,
)

private const val NOTICES_BASE = "https://www.sags-mit-honig.de/index.php"

object NoticesRepository {
    private fun cookies() = CookieManager.getInstance().getCookie(NOTICES_BASE) ?: ""

    suspend fun getActiveNotices(): List<AppNotice> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$NOTICES_BASE/smh-app/notices").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            conn.connectTimeout = 5000; conn.readTimeout = 5000
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext emptyList()
            val arr = root.getJSONArray("notices")
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AppNotice(o.getInt("id"), o.getString("text"), o.getString("start_date"), o.getString("end_date"))
            }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun dismissNotice(noticeId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$NOTICES_BASE/smh-app/notices/dismiss").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("noticeId", noticeId).toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }

    // Admin functions
    suspend fun getAllNotices(): List<AppNotice> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$NOTICES_BASE/smh-app/admin/notices").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext emptyList()
            val arr = root.getJSONArray("notices")
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AppNotice(o.getInt("id"), o.getString("text"), o.getString("start_date"), o.getString("end_date"))
            }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun createNotice(text: String, startDate: String, endDate: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$NOTICES_BASE/smh-app/admin/notices").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("text", text).put("startDate", startDate).put("endDate", endDate).toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }

    suspend fun deleteNotice(id: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$NOTICES_BASE/smh-app/admin/notices?id=$id").openConnection() as HttpURLConnection
            conn.requestMethod = "DELETE"
            conn.setRequestProperty("Cookie", cookies())
            conn.connect()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }
}
