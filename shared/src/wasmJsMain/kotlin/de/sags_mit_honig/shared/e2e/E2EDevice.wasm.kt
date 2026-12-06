package de.sags_mit_honig.shared.e2e

internal actual val e2ePlatform: String = "web"

/** „Browser (Safari, macOS)“ – aus dem User-Agent, für „Meine Geräte“. */
internal actual fun e2eDeviceName(): String {
    val ua = jsUserAgent()
    val browser = when {
        "Edg/" in ua -> "Edge"
        "Firefox/" in ua -> "Firefox"
        "Chrome/" in ua -> "Chrome"
        "Safari/" in ua -> "Safari"
        else -> "Browser"
    }
    val os = when {
        "iPhone" in ua || "iPad" in ua -> "iOS"
        "Android" in ua -> "Android"
        "Mac OS X" in ua -> "macOS"
        "Windows" in ua -> "Windows"
        "Linux" in ua -> "Linux"
        else -> null
    }
    return "Web ($browser${os?.let { ", $it" } ?: ""})"
}
