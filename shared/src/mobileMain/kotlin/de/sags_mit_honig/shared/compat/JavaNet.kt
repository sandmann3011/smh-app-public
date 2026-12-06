package de.sags_mit_honig.shared.compat

import de.sags_mit_honig.shared.net.SessionCookieJar
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import io.ktor.content.ByteArrayContent
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.runBlocking

// ---------------------------------------------------------------------------
// Übergangsschicht: Nachbildung von java.net.URL/HttpURLConnection,
// java.net.URLEncoder und android.webkit.CookieManager für den aus der
// Android-App übernommenen Code. Intern läuft alles über SmhHttp (Ktor):
// Sitzungs-Cookie und User-Agent setzt der Client selbst.
//
// Wie bei HttpURLConnection blockiert die Anfrage den aufrufenden Thread –
// der übernommene Code ruft sie ausschließlich in withContext(Dispatchers.IO) auf.
// Neuer Code sollte SmhApi (suspend) verwenden.
// ---------------------------------------------------------------------------

class URL(private val spec: String) {
    fun openConnection(): HttpURLConnection = HttpURLConnection(spec)
    override fun toString(): String = spec
}

class HttpURLConnection(private val url: String) {
    var requestMethod: String = "GET"
    var doOutput: Boolean = false
    var doInput: Boolean = true
    var useCaches: Boolean = true
    var instanceFollowRedirects: Boolean = true
    var connectTimeout: Int = 0
    var readTimeout: Int = 0

    private val requestHeaders = LinkedHashMap<String, String>()
    private val body = ByteArrayOutputStream()
    private var response: Response? = null

    private class Response(val code: Int, val message: String, val bytes: ByteArray, val headers: List<Pair<String, String>>)

    fun setRequestProperty(key: String, value: String) { requestHeaders[key] = value }
    fun addRequestProperty(key: String, value: String) = setRequestProperty(key, value)
    fun setChunkedStreamingMode(chunk: Int) {}
    fun setFixedLengthStreamingMode(length: Int) {}

    val outputStream: OutputStream get() = body

    fun connect() { execute() }
    fun disconnect() {}

    val responseCode: Int get() = execute().code
    val responseMessage: String get() = execute().message
    val contentType: String? get() = getHeaderField("Content-Type")
    val contentLength: Int get() = getHeaderField("Content-Length")?.toIntOrNull() ?: -1

    /** Wie Java: wirft bei Status ≥ 400. */
    val inputStream: InputStream
        get() {
            val r = execute()
            if (r.code >= 400) throw IOException("Server returned HTTP response code: ${r.code} for URL: $url")
            return ByteArrayInputStream(r.bytes)
        }

    /** Wie Java: nur bei Status ≥ 400 vorhanden. */
    val errorStream: InputStream?
        get() = execute().let { if (it.code >= 400) ByteArrayInputStream(it.bytes) else null }

    fun getHeaderField(name: String): String? =
        execute().headers.lastOrNull { it.first.equals(name, ignoreCase = true) }?.second

    fun getHeaderField(index: Int): String? = execute().headers.getOrNull(index - 1)?.second
    fun getHeaderFieldKey(index: Int): String? = execute().headers.getOrNull(index - 1)?.first

    private fun execute(): Response = response ?: runBlocking { perform() }.also { response = it }

    private suspend fun perform(): Response {
        val client = if (instanceFollowRedirects) SmhHttp.redirectingClient else SmhHttp.client
        val timeoutMs = (connectTimeout.toLong() + readTimeout.toLong()).takeIf { it > 0 }
        val contentType = requestHeaders.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
        val bytes = body.toByteArray()
        try {
            val r = client.request(url) {
                method = HttpMethod.parse(requestMethod.uppercase())
                requestHeaders.forEach { (k, v) ->
                    // Cookie/User-Agent setzt SmhHttp; Content-* gehören zum Body
                    if (!k.equals("Cookie", true) && !k.equals("User-Agent", true) &&
                        !k.equals("Content-Type", true) && !k.equals("Content-Length", true)
                    ) header(k, v)
                }
                if (doOutput || bytes.isNotEmpty()) {
                    setBody(ByteArrayContent(bytes, contentType?.let(ContentType::parse) ?: ContentType.Application.OctetStream))
                }
                if (timeoutMs != null) timeout {
                    requestTimeoutMillis = timeoutMs
                    if (readTimeout > 0) socketTimeoutMillis = readTimeout.toLong()
                    if (connectTimeout > 0) connectTimeoutMillis = connectTimeout.toLong()
                }
            }
            val headers = r.headers.entries().flatMap { (k, vs) -> vs.map { k to it } }
            return Response(r.status.value, r.status.description, r.readRawBytes(), headers)
        } catch (e: Exception) {
            throw IOException(e.message, e)
        }
    }
}

object URLEncoder {
    /** Wie java.net.URLEncoder (application/x-www-form-urlencoded, Leerzeichen → '+'). */
    fun encode(text: String, charset: String = "UTF-8"): String = text.encodeURLParameter(spaceToPlus = true)
}

/** Nachbildung von android.webkit.CookieManager auf Basis von SessionCookieJar. */
object CookieManager {
    fun getInstance(): CookieManager = this
    fun getCookie(url: String): String? = SessionCookieJar.cookieHeader()
    fun setCookie(url: String, value: String) = SessionCookieJar.store(value)
    fun flush() = SessionCookieJar.flush()
    fun removeAllCookies(callback: ((Boolean) -> Unit)?) { SessionCookieJar.clear(); callback?.invoke(true) }
}
