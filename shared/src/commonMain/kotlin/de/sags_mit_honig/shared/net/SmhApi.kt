package de.sags_mit_honig.shared.net

import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.http.Headers
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.parameters

// ---------------------------------------------------------------------------
// Kurzformen für die immer gleichen Server-Aufrufe der App (ersetzen die
// HttpURLConnection-Blöcke mit Cookie-Header aus der Android-Version).
// Alle Aufrufe nutzen SmhHttp.client: Sitzungs-Cookie, User-Agent und
// "keine Redirects folgen" sind damit automatisch gesetzt.
// ---------------------------------------------------------------------------

/** Antwort eines Aufrufs: Statuscode, Text und ggf. Redirect-Ziel. */
data class ApiResponse(val code: Int, val body: String, val location: String?) {
    val isOk: Boolean get() = code in 200..299
}

object SmhApi {

    // timeoutMs: null = Standard aus SmhHttp; sonst Zeitlimit für diese eine Anfrage
    // (z. B. Bestellung abschließen, die serverseitig länger dauern kann).

    /** GET; liefert den Text nur bei Status 200, sonst null. Netzwerkfehler werden geworfen. */
    suspend fun getText(
        url: String,
        accept: ContentType = ContentType.Application.Json,
        timeoutMs: Long? = null,
    ): String? {
        val response = SmhHttp.detached { SmhHttp.client.get(url) {
            header(HttpHeaders.Accept, accept.toString())
            applyTimeout(timeoutMs)
        } }
        return if (response.status.value == 200) response.bodyAsText() else null
    }

    /** GET mit vollständiger Antwort (Status, Text, Redirect-Ziel). */
    suspend fun get(url: String, timeoutMs: Long? = null): ApiResponse =
        SmhHttp.detached { SmhHttp.client.get(url) { applyTimeout(timeoutMs) } }.toApiResponse()

    /** POST als Formular (application/x-www-form-urlencoded). */
    suspend fun postForm(url: String, fields: Map<String, String>, timeoutMs: Long? = null): ApiResponse =
        SmhHttp.detached { SmhHttp.client.submitForm(
            url = url,
            formParameters = parameters { fields.forEach { (k, v) -> append(k, v) } },
        ) { applyTimeout(timeoutMs) } }.toApiResponse()

    /** POST mit JSON-Text als Body. */
    suspend fun postJson(url: String, json: String, timeoutMs: Long? = null): ApiResponse =
        SmhHttp.detached { SmhHttp.client.post(url) {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            setBody(json)
            applyTimeout(timeoutMs)
        } }.toApiResponse()

    /** Datei-Upload als multipart/form-data (Textfelder + eine Datei im Feld [fileField]). */
    suspend fun postMultipart(
        url: String,
        fields: Map<String, String>,
        fileField: String,
        fileName: String,
        mimeType: String,
        fileBytes: ByteArray,
        timeoutMs: Long? = 30_000,
    ): ApiResponse =
        SmhHttp.detached { SmhHttp.client.submitFormWithBinaryData(
            url = url,
            formData = formData {
                fields.forEach { (k, v) -> append(k, v) }
                append(fileField, fileBytes, Headers.build {
                    append(HttpHeaders.ContentType, mimeType)
                    append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                })
            },
        ) { applyTimeout(timeoutMs) } }.toApiResponse()

    /** Datei für [postMultipartDateien]. */
    class MultipartDatei(val feld: String, val name: String, val mimeType: String, val bytes: ByteArray)

    /** Upload mehrerer Dateien als multipart/form-data. */
    suspend fun postMultipartDateien(
        url: String,
        fields: Map<String, String>,
        dateien: List<MultipartDatei>,
        timeoutMs: Long? = 60_000,
    ): ApiResponse =
        SmhHttp.detached { SmhHttp.client.submitFormWithBinaryData(
            url = url,
            formData = formData {
                fields.forEach { (k, v) -> append(k, v) }
                dateien.forEach { d ->
                    append(d.feld, d.bytes, Headers.build {
                        append(HttpHeaders.ContentType, d.mimeType)
                        append(HttpHeaders.ContentDisposition, "filename=\"${d.name}\"")
                    })
                }
            },
        ) { applyTimeout(timeoutMs) } }.toApiResponse()

    private fun HttpRequestBuilder.applyTimeout(timeoutMs: Long?) {
        if (timeoutMs != null) timeout {
            requestTimeoutMillis = timeoutMs
            socketTimeoutMillis  = timeoutMs
        }
    }

    private suspend fun HttpResponse.toApiResponse() =
        ApiResponse(status.value, bodyAsText(), headers[HttpHeaders.Location])
}
