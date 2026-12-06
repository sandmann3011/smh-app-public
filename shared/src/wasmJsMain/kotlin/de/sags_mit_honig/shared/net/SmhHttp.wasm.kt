package de.sags_mit_honig.shared.net

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.js.Js
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.http.URLProtocol
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

// Browser: Das Web-Modul läuft unter www.sags-mit-honig.de/web, Cookies verwaltet der Browser.
// Aufrufe an unseren Server gehen an den eigenen Ursprung (lokal: Entwicklungs-Proxy).
internal actual fun createPlatformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(Js) { config() }.also { client ->
        client.plugin(HttpSend).intercept { request ->
            if (request.url.host == "sags-mit-honig.de" || request.url.host.endsWith(".sags-mit-honig.de")) {
                val loc = window.location
                request.url.protocol = if (loc.protocol == "https:") URLProtocol.HTTPS else URLProtocol.HTTP
                request.url.host = loc.hostname
                request.url.port = loc.port.toIntOrNull() ?: request.url.protocol.defaultPort
            }
            // Der Browser-Client meldet Netzwerkfehler als kotlin.Error („Fail to fetch“), nicht als
            // Exception – umwandeln, damit die üblichen catch-Blöcke greifen und die Seite nicht abbricht
            try {
                execute(request)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                throw e
            } catch (e: Throwable) {
                throw IllegalStateException("Netzwerkfehler: ${e.message}", e)
            }
        }
    }

internal actual val requestDispatcher: CoroutineDispatcher = Dispatchers.Default

// Der Browser setzt seinen User-Agent selbst
internal actual val platformUserAgent: String = ""

/** Cookies verwaltet der Browser (gleicher Ursprung); hier nichts zu tun. */
actual object SessionCookieJar {
    actual fun cookieHeader(): String? = null
    actual fun store(setCookieHeader: String) {}
    actual fun flush() {}
    actual fun clear() {}
}
