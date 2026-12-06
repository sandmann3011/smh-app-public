package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

data class SupportTicket(
    val id: Int,
    val userId: Int,
    val subject: String,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val lastMessage: String,
    val unreadCount: Int,
    // admin-only
    val firstname: String = "",
    val lastname: String = "",
    val email: String = "",
)

data class SupportMessage(
    val id: Int,
    val ticketId: Int,
    val senderId: Int,
    val isAdmin: Boolean,
    val message: String,
    val createdAt: String,
    val firstname: String,
    val lastname: String,
    val attachmentPath: String = "",
    val attachmentName: String = "",
)

private const val SUPPORT_BASE = "https://www.sags-mit-honig.de/index.php"

object SupportRepository {
    private fun cookies() = CookieManager.getInstance().getCookie(SUPPORT_BASE) ?: ""

    private fun parseTicket(o: JSONObject) = SupportTicket(
        id          = o.getInt("id"),
        userId      = o.getInt("user_id"),
        subject     = o.getString("subject"),
        status      = o.getString("status"),
        createdAt   = o.optString("created_at"),
        updatedAt   = o.optString("updated_at"),
        lastMessage = o.optString("last_message"),
        unreadCount = o.optInt("unread_count", 0),
        firstname   = o.optString("firstname"),
        lastname    = o.optString("lastname"),
        email       = o.optString("email"),
    )

    private fun parseMessage(o: JSONObject) = SupportMessage(
        id             = o.getInt("id"),
        ticketId       = o.getInt("ticket_id"),
        senderId       = o.getInt("sender_id"),
        isAdmin        = o.getInt("is_admin") == 1,
        message        = o.optString("message"),
        createdAt      = o.optString("created_at"),
        firstname      = o.optString("firstname"),
        lastname       = o.optString("lastname"),
        attachmentPath = o.optString("attachment_path", "").let { if (it == "null") "" else it },
        attachmentName = o.optString("attachment_name", "").let { if (it == "null") "" else it },
    )

    // ── Dealer (user) ─────────────────────────────────────────────────────

    suspend fun getMyTickets(): List<SupportTicket> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/tickets").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext emptyList()
            val arr = root.getJSONArray("tickets")
            (0 until arr.length()).map { parseTicket(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun createTicket(subject: String, message: String): Int? = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/tickets").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("subject", subject).put("message", message).toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (root.optBoolean("success")) root.getInt("ticketId") else null
        } catch (_: Exception) { null }
    }

    suspend fun getMessages(ticketId: Int): Pair<SupportTicket?, List<SupportMessage>> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/messages?ticketId=$ticketId").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext Pair(null, emptyList())
            val ticket = parseTicket(root.getJSONObject("ticket"))
            val arr = root.getJSONArray("messages")
            val msgs = (0 until arr.length()).map { parseMessage(arr.getJSONObject(it)) }
            Pair(ticket, msgs)
        } catch (_: Exception) { Pair(null, emptyList()) }
    }

    suspend fun sendMessage(ticketId: Int, message: String,
                            attachmentPath: String? = null, attachmentName: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/messages?ticketId=$ticketId").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("message", message)
                .apply { if (attachmentPath != null) put("attachmentPath", attachmentPath); if (attachmentName != null) put("attachmentName", attachmentName) }
                .toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }

    // ── Admin ─────────────────────────────────────────────────────────────

    suspend fun getAllTickets(): List<SupportTicket> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/admin/support").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext emptyList()
            val arr = root.getJSONArray("tickets")
            (0 until arr.length()).map { parseTicket(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun getAdminMessages(ticketId: Int): Pair<SupportTicket?, List<SupportMessage>> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/admin/support?ticketId=$ticketId").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext Pair(null, emptyList())
            val ticket = parseTicket(root.getJSONObject("ticket"))
            val arr = root.getJSONArray("messages")
            val msgs = (0 until arr.length()).map { parseMessage(arr.getJSONObject(it)) }
            Pair(ticket, msgs)
        } catch (_: Exception) { Pair(null, emptyList()) }
    }

    suspend fun sendAdminMessage(ticketId: Int, message: String,
                                 attachmentPath: String? = null, attachmentName: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/admin/support?ticketId=$ticketId").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("message", message)
                .apply { if (attachmentPath != null) put("attachmentPath", attachmentPath); if (attachmentName != null) put("attachmentName", attachmentName) }
                .toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }

    // Returns Pair(serverPath, originalName) or null on failure
    suspend fun uploadFile(ticketId: Int, fileName: String, mimeType: String, inputStream: InputStream): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val boundary = "smh_boundary_${System.currentTimeMillis()}"
            val conn = URL("$SUPPORT_BASE/smh-app/support/file/upload").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")

            val out = DataOutputStream(conn.outputStream)
            // ticketId field
            out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"ticketId\"\r\n\r\n$ticketId\r\n")
            // file field
            out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"${fileName}\"\r\nContent-Type: $mimeType\r\n\r\n")
            inputStream.copyTo(out)
            out.writeBytes("\r\n--$boundary--\r\n")
            out.flush()

            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (root.optBoolean("success")) Pair(root.getString("path"), root.getString("name")) else null
        } catch (_: Exception) { null }
    }

    fun downloadUrl(relativePath: String): String =
        "$SUPPORT_BASE/smh-app/support/file/download?path=${URLEncoder.encode(relativePath, "UTF-8")}"

    suspend fun closeTicket(ticketId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/admin/support?ticketId=$ticketId").openConnection() as HttpURLConnection
            conn.requestMethod = "PATCH"
            conn.setRequestProperty("Cookie", cookies())
            conn.connect()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }

    suspend fun hideTicket(ticketId: Int, mode: String = "dealer"): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/hide").openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Cookie", cookies())
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            }
            val payload = JSONObject().put("ticketId", ticketId).put("mode", mode).toString().toByteArray()
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val body = (if (code < 400) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            JSONObject(body).optBoolean("success", false)
        } catch (e: Exception) {
            Log.e("SupportRepository", "hideTicket($ticketId) failed", e)
            false
        }
    }

    suspend fun getUnreadCount(): Int = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/unread").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optInt("unread", 0)
        } catch (_: Exception) { 0 }
    }

    suspend fun getDealerUnreadCount(): Int = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/dealerunread").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optInt("unread", 0)
        } catch (_: Exception) { 0 }
    }

    suspend fun getVereinUnreadCount(): Int = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$SUPPORT_BASE/smh-app/support/vereinunread").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optInt("unread", 0)
        } catch (_: Exception) { 0 }
    }
}
