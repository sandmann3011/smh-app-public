package de.sags_mit_honig.shared.net

import android.webkit.CookieManager
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.android.Android

internal actual fun createPlatformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(Android, config)

// Mit App- und Systemversion, z. B. "Mozilla/5.0 (Android 15; Pixel 6; SagsMitHonig/1.0.19)".
// Der Server erkennt die App am Bestandteil "SagsMitHonig" und speichert Version und System je Nutzer.
private val androidUserAgent: String by lazy {
    val version = try {
        val app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as android.content.Context
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
    } catch (_: Throwable) { "" }
    val modell = android.os.Build.MODEL.orEmpty().replace(Regex("[;()]"), " ").trim()
    "Mozilla/5.0 (Android ${android.os.Build.VERSION.RELEASE}; $modell; SagsMitHonig" + (if (version.isNotBlank()) "/$version" else "") + ")"
}
internal actual val platformUserAgent: String get() = androidUserAgent

actual object SessionCookieJar {
    private val cookies: CookieManager get() = CookieManager.getInstance()

    actual fun cookieHeader(): String? =
        cookies.getCookie(SmhHttp.HOST_URL)?.takeIf { it.isNotEmpty() }

    actual fun store(setCookieHeader: String) {
        cookies.setCookie(SmhHttp.HOST_URL, setCookieHeader)
    }

    actual fun flush() {
        cookies.flush()
    }

    actual fun clear() {
        cookies.removeAllCookies(null)
        cookies.flush()
    }
}

internal actual val requestDispatcher: CoroutineDispatcher = Dispatchers.IO
