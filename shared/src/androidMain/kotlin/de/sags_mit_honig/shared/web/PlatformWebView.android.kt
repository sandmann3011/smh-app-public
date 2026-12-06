package de.sags_mit_honig.shared.web

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun PlatformWebView(
    url: String,
    modifier: Modifier,
    onNavigate: (url: String) -> Boolean,
    onLoadingChange: (loading: Boolean) -> Unit,
) {
    val navigate by rememberUpdatedState(onNavigate)
    val loading by rememberUpdatedState(onLoadingChange)
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled   = true
                    domStorageEnabled   = true
                    setSupportZoom(false)
                    builtInZoomControls = false
                }
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) = loading(true)
                    override fun onPageFinished(view: WebView, url: String?) = loading(false)
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        navigate(request.url.toString())
                }
                loadUrl(url)
            }
        },
        modifier = modifier,
    )
}
