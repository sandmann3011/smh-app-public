package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private const val FAQ_BASE = "https://www.sags-mit-honig.de/index.php"

data class FaqEntry(
    val id: Int,
    val titel: String,
    val inhalt: String,
    val status: String = "draft",
    val dateipfad: String = "",
    val erstelltAm: String = "",
)

object FaqRepository {
    private fun cookies() = CookieManager.getInstance().getCookie(FAQ_BASE) ?: ""

    private fun parseFaq(o: JSONObject) = FaqEntry(
        id         = o.getInt("id"),
        titel      = o.optString("titel"),
        inhalt     = o.optString("inhalt"),
        status     = o.optString("status", "draft"),
        dateipfad  = o.optString("dateipfad").let { if (it == "null") "" else it },
        erstelltAm = o.optString("erstelltAm"),
    )

    // ── Admin ─────────────────────────────────────────────────────────────────

    suspend fun adminList(): List<FaqEntry> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$FAQ_BASE/smh-app/admin/faq").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext emptyList()
            val arr = root.getJSONArray("faqs")
            (0 until arr.length()).map { parseFaq(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun create(titel: String, inhalt: String, status: String, dateipfad: String): Int? = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$FAQ_BASE/smh-app/admin/faq").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject()
                .put("titel", titel).put("inhalt", inhalt)
                .put("status", status).put("dateipfad", dateipfad)
                .toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (root.optBoolean("success")) root.optInt("id").takeIf { it > 0 } else null
        } catch (_: Exception) { null }
    }

    suspend fun update(id: Int, titel: String, inhalt: String, status: String, dateipfad: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$FAQ_BASE/smh-app/admin/faq").openConnection() as HttpURLConnection
            conn.requestMethod = "PATCH"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject()
                .put("id", id).put("titel", titel).put("inhalt", inhalt)
                .put("status", status).put("dateipfad", dateipfad)
                .toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }

    suspend fun hide(id: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$FAQ_BASE/smh-app/admin/faq").openConnection() as HttpURLConnection
            conn.requestMethod = "DELETE"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("id", id).toString().toByteArray()
            conn.outputStream.write(payload); conn.outputStream.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            JSONObject(body).optBoolean("success")
        } catch (_: Exception) { false }
    }

    suspend fun uploadFile(fileName: String, mimeType: String, inputStream: InputStream): String? = withContext(Dispatchers.IO) {
        try {
            val boundary = "smh_faq_${System.currentTimeMillis()}"
            val conn = URL("$FAQ_BASE/smh-app/faq/upload").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Cookie", cookies())
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            val out = DataOutputStream(conn.outputStream)
            out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\nContent-Type: $mimeType\r\n\r\n")
            inputStream.copyTo(out)
            out.writeBytes("\r\n--$boundary--\r\n")
            out.flush()
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (root.optBoolean("success")) root.optString("dateipfad").ifEmpty { null } else null
        } catch (_: Exception) { null }
    }

    fun mediaUrl(dateipfad: String): String {
        // dateipfad = "FAQ/filename.ext" → strip "FAQ/" and use media endpoint
        val filename = dateipfad.substringAfterLast('/')
        return "$FAQ_BASE/smh-app/faq/media/$filename"
    }

    // ── Business / User ───────────────────────────────────────────────────────

    suspend fun liveList(): List<FaqEntry> = withContext(Dispatchers.IO) {
        try {
            val conn = URL("$FAQ_BASE/smh-app/faq").openConnection() as HttpURLConnection
            conn.setRequestProperty("Cookie", cookies())
            val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val root = JSONObject(body)
            if (!root.optBoolean("success")) return@withContext emptyList()
            val arr = root.getJSONArray("faqs")
            (0 until arr.length()).map { parseFaq(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }
}
