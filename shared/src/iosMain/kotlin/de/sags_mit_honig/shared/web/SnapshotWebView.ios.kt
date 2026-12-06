@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.sags_mit_honig.shared.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.UIKit.UIImagePNGRepresentation
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume

@Composable
actual fun SnapshotWebView(
    url: String,
    controller: WebSnapshotController,
    modifier: Modifier,
    onLoadingChange: (loading: Boolean) -> Unit,
) {
    val loading by rememberUpdatedState(onLoadingChange)

    // WKWebView hält den Delegate nur schwach – über remember festhalten.
    val delegate = remember {
        object : NSObject(), WKNavigationDelegateProtocol {
            @ObjCSignatureOverride
            override fun webView(webView: WKWebView, didStartProvisionalNavigation: WKNavigation?) = loading(true)

            @ObjCSignatureOverride
            override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) = loading(false)
        }
    }

    UIKitView(
        factory = {
            WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = WKWebViewConfiguration()).apply {
                navigationDelegate = delegate
                val webView = this
                controller.capture = {
                    suspendCancellableCoroutine { cont ->
                        webView.takeSnapshotWithConfiguration(null) { image, _ ->
                            cont.resume(image?.let { UIImagePNGRepresentation(it) }?.toByteArray())
                        }
                    }
                }
                loadWithSessionCookies(url)
            }
        },
        modifier = modifier,
    )
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}
