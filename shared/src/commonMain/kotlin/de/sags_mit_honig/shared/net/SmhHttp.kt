package de.sags_mit_honig.shared.net

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

// ---------------------------------------------------------------------------
// Gemeinsamer HTTP-Client für Android und iOS.
//
// Die Sitzung (PHP-Session-Cookie) liegt im Cookie-Speicher der Plattform
// (SessionCookieJar): auf Android im WebView-CookieManager – damit sehen
// bestehender Android-Code und alle WebViews weiterhin dieselbe Sitzung –,
// auf iOS im NSHTTPCookieStorage.
//
// Wie bisher werden Redirects NICHT automatisch verfolgt: Login & Co.
// werten den 302 + Location-Header selbst aus.
// ---------------------------------------------------------------------------

object SmhHttp {
    const val HOST_URL = "https://www.sags-mit-honig.de"

    /** device_id dieses Geräts im E2E-Chat des angemeldeten Kontos (0 = noch unbekannt). */
    var e2eDeviceId: Int = 0

    val client: HttpClient by lazy {
        createPlatformHttpClient {
            followRedirects = false
            expectSuccess   = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis  = 10_000
                requestTimeoutMillis = 20_000
            }
            defaultRequest {
                // Im Browser darf der User-Agent nicht gesetzt werden (leer = weglassen)
                if (platformUserAgent.isNotEmpty()) headers.append(HttpHeaders.UserAgent, platformUserAgent)
            }
            install(SessionCookies)
        }
    }

    private val requestScope = CoroutineScope(SupervisorJob() + requestDispatcher)

    /**
     * Führt eine Anfrage losgelöst vom aufrufenden Coroutine-Job aus.
     *
     * Wird der Aufrufer abgebrochen (z. B. Bildschirm verlassen, während ein Bild
     * lädt), bricht nur das Warten ab; die Anfrage läuft im Hintergrund zu Ende.
     * Sonst schließt Ktor die Verbindung synchron im abbrechenden Thread – auf
     * Android oft der Main-Thread → NetworkOnMainThreadException (Absturz).
     */
    suspend fun <T> detached(block: suspend () -> T): T = requestScope.async { block() }.await()

    /** Wie [client], folgt aber Redirects – für Bilder/Downloads (wie früher HttpURLConnection-Standard). */
    val redirectingClient: HttpClient by lazy {
        client.config { followRedirects = true }
    }
}

/** Nur unser eigener Server bekommt/setzt Sitzungs-Cookies – nie Fremddienste (z. B. OpenStreetMap). */
private fun isOwnHost(host: String): Boolean =
    host == "sags-mit-honig.de" || host.endsWith(".sags-mit-honig.de")

/** Überträgt die Sitzungs-Cookies zwischen Ktor und dem Cookie-Speicher der Plattform. */
private val SessionCookies = createClientPlugin("SessionCookies") {
    onRequest { request, _ ->
        if (!isOwnHost(request.url.host)) return@onRequest
        SessionCookieJar.cookieHeader()?.let { request.headers[HttpHeaders.Cookie] = it }
        // Ende-zu-Ende-Chat: Server ordnet Schlüssel und Chiffretexte diesem Gerät zu
        SmhHttp.e2eDeviceId.takeIf { it > 0 }?.let { request.headers["X-SMH-Device-Id"] = it.toString() }
    }
    onResponse { response ->
        if (!isOwnHost(response.call.request.url.host)) return@onResponse
        val setCookies = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        if (setCookies.isNotEmpty()) {
            setCookies.forEach(SessionCookieJar::store)
            SessionCookieJar.flush()
        }
    }
}

/** Erzeugt den HttpClient mit der Engine der jeweiligen Plattform (Android/HttpURLConnection bzw. Darwin). */
internal expect fun createPlatformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient

/** Dispatcher für losgelöste Anfragen (Android/iOS: IO, Browser: Default – dort gibt es kein IO). */
internal expect val requestDispatcher: CoroutineDispatcher

/** User-Agent der App; der Server erkennt App-Zugriffe am Bestandteil "SagsMitHonig". */
internal expect val platformUserAgent: String

/** Cookie-Speicher der Plattform für die Domain sags-mit-honig.de. */
expect object SessionCookieJar {
    /** Inhalt für den Cookie-Header oder null, wenn keine Cookies gesetzt sind. */
    fun cookieHeader(): String?

    /** Speichert einen (oder bei iOS ggf. mehrere zusammengefasste) Set-Cookie-Header. */
    fun store(setCookieHeader: String)

    /** Schreibt Cookies dauerhaft weg (Android), sonst no-op. */
    fun flush()

    /** Löscht alle Cookies (Logout). */
    fun clear()
}
