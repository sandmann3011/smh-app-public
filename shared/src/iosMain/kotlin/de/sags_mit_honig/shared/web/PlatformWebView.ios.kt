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
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieStorage
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

@Composable
actual fun PlatformWebView(
    url: String,
    modifier: Modifier,
    onNavigate: (url: String) -> Boolean,
    onLoadingChange: (loading: Boolean) -> Unit,
) {
    val navigate by rememberUpdatedState(onNavigate)
    val loading by rememberUpdatedState(onLoadingChange)

    // WKWebView hält den Delegate nur schwach – über remember festhalten.
    val delegate = remember {
        object : NSObject(), WKNavigationDelegateProtocol {
            override fun webView(
                webView: WKWebView,
                decidePolicyForNavigationAction: WKNavigationAction,
                decisionHandler: (WKNavigationActionPolicy) -> Unit,
            ) {
                val target = decidePolicyForNavigationAction.request.URL?.absoluteString ?: ""
                decisionHandler(
                    if (target.isNotEmpty() && navigate(target)) WKNavigationActionPolicy.WKNavigationActionPolicyCancel
                    else WKNavigationActionPolicy.WKNavigationActionPolicyAllow
                )
            }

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
                loadWithSessionCookies(url)
            }
        },
        modifier = modifier,
    )
}

/**
 * Lädt [url] mit den Sitzungs-Cookies von sags-mit-honig.de. WKWebView hat einen
 * eigenen Cookie-Speicher: Cookies erst übertragen, dann laden.
 */
internal fun WKWebView.loadWithSessionCookies(url: String) {
    val request = NSURL.URLWithString(url)?.let { NSURLRequest.requestWithURL(it) }
    val cookies = NSHTTPCookieStorage.sharedHTTPCookieStorage
        .cookiesForURL(NSURL(string = "https://www.sags-mit-honig.de")).orEmpty()
        .filterIsInstance<NSHTTPCookie>()
    val store = configuration.websiteDataStore.httpCookieStore
    fun setNext(index: Int) {
        if (index >= cookies.size) { request?.let { loadRequest(it) }; return }
        store.setCookie(cookies[index]) { setNext(index + 1) }
    }
    setNext(0)
}
