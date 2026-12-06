@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.media

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.UIKit.UIApplication
import platform.UIKit.UIImageJPEGRepresentation
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKSnapshotConfiguration
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

// Skia-SVG hat auf iOS keinen Font-Manager und lässt <text> weg. Deshalb rendert
// eine unsichtbare WKWebView das SVG (mit Systemschriften) und liefert einen Schnappschuss.
@OptIn(ExperimentalEncodingApi::class)
actual suspend fun renderSvgToJpeg(svg: ByteArray, sizePx: Int, quality: Int): ByteArray? =
    withContext(Dispatchers.Main) {
        val window = UIApplication.sharedApplication.keyWindow ?: return@withContext null
        // Größe in Punkten; der Schnappschuss wird mit snapshotWidth auf die Pixelbreite skaliert
        val points = 360.0
        val webView = WKWebView(frame = CGRectMake(-10_000.0, 0.0, points, points), configuration = WKWebViewConfiguration())
        webView.setOpaque(false)
        webView.scrollView.scrollEnabled = false
        // Kein Safe-Area-Abstand (sonst schwarzer Balken oben im Schnappschuss)
        webView.scrollView.contentInsetAdjustmentBehavior =
            platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        window.addSubview(webView)
        try {
            val dataUri = "data:image/svg+xml;base64," + Base64.encode(svg)
            val html = """<html><head><meta name="viewport" content="width=$points,initial-scale=1">
                <style>html,body{margin:0;padding:0;background:#fff}img{display:block;width:100vw;height:100vh;object-fit:contain}</style>
                </head><body><img src="$dataUri"></body></html>"""
            val loaded = withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val delegate = object : NSObject(), WKNavigationDelegateProtocol {
                        @ObjCSignatureOverride
                        override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
                            if (cont.isActive) cont.resume(true)
                        }
                    }
                    webView.navigationDelegate = delegate
                    // Delegate bis zum Ende festhalten (WKWebView hält ihn nur schwach)
                    cont.invokeOnCancellation { webView.navigationDelegate = null; delegate.hashCode() }
                    webView.loadHTMLString(html, baseURL = null)
                }
            } ?: return@withContext null
            if (!loaded) return@withContext null
            val config = WKSnapshotConfiguration().apply { snapshotWidth = platform.Foundation.NSNumber(double = sizePx / window.screen.scale) }
            suspendCancellableCoroutine<ByteArray?> { cont ->
                webView.takeSnapshotWithConfiguration(config) { image, _ ->
                    cont.resume(image?.let { UIImageJPEGRepresentation(it, quality / 100.0) }?.toByteArray())
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            webView.removeFromSuperview()
        }
    }

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}
