@file:OptIn(ExperimentalForeignApi::class)

package de.sags_mit_honig.shared.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration

@Composable
actual fun PlatformHtmlView(html: String, baseUrl: String, modifier: Modifier) {
    // Neu laden nur, wenn sich der Inhalt ändert (nicht bei jeder Neuzeichnung)
    key(html, baseUrl) {
        UIKitView(
            factory = {
                WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = WKWebViewConfiguration()).apply {
                    loadHTMLString(html, baseURL = NSURL.URLWithString(baseUrl))
                }
            },
            modifier = modifier,
        )
    }
}
