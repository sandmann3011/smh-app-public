package de.sags_mit_honig.shared.net

import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieStorage
import platform.Foundation.NSURL

internal actual fun createPlatformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(Darwin) {
        engine {
            // Cookies verwaltet ausschließlich SessionCookieJar (siehe SmhHttp.kt),
            // nicht zusätzlich NSURLSession.
            configureSession { HTTPShouldSetCookies = false }
        }
        config()
    }

// Mit App- und Systemversion, z. B. "Mozilla/5.0 (iPhone; iOS 26.1; SagsMitHonig/1.0.19)".
private val iosUserAgent: String by lazy {
    val version = platform.Foundation.NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""
    val geraet = platform.UIKit.UIDevice.currentDevice
    "Mozilla/5.0 (${geraet.model}; ${geraet.systemName} ${geraet.systemVersion}; SagsMitHonig" + (if (version.isNotBlank()) "/$version" else "") + ")"
}
internal actual val platformUserAgent: String get() = iosUserAgent

actual object SessionCookieJar {
    private val hostUrl = NSURL(string = SmhHttp.HOST_URL)
    private val storage: NSHTTPCookieStorage get() = NSHTTPCookieStorage.sharedHTTPCookieStorage

    actual fun cookieHeader(): String? {
        val cookies = storage.cookiesForURL(hostUrl).orEmpty()
        if (cookies.isEmpty()) return null
        return (NSHTTPCookie.requestHeaderFieldsWithCookies(cookies)["Cookie"] as? String)
            ?.takeIf { it.isNotEmpty() }
    }

    actual fun store(setCookieHeader: String) {
        // Darwin fasst mehrere Set-Cookie-Header zu einem zusammen;
        // cookiesWithResponseHeaderFields zerlegt sie wieder korrekt.
        val cookies = NSHTTPCookie.cookiesWithResponseHeaderFields(
            mapOf<Any?, Any?>("Set-Cookie" to setCookieHeader),
            hostUrl,
        )
        storage.setCookies(cookies, forURL = hostUrl, mainDocumentURL = hostUrl)
    }

    actual fun flush() {}

    actual fun clear() {
        storage.cookiesForURL(hostUrl).orEmpty().forEach { cookie ->
            (cookie as? NSHTTPCookie)?.let { storage.deleteCookie(it) }
        }
    }
}

internal actual val requestDispatcher: CoroutineDispatcher = Dispatchers.IO
