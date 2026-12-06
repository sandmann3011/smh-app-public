package de.sags_mit_honig.shared.web

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
actual fun PlatformHtmlView(html: String, baseUrl: String, modifier: Modifier) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled    = false
                    loadWithOverviewMode = true
                    useWideViewPort      = true
                    setSupportZoom(false)
                    builtInZoomControls  = false
                }
                webViewClient = WebViewClient()
                loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
            }
        },
        update = { wv -> wv.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null) },
        modifier = modifier,
    )
}
