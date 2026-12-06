package de.sags_mit_honig.app.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SmhWebView(
    url: String,
    modifier: Modifier = Modifier,
    onLogout: () -> Unit = {},
    onLoginDetected: (() -> Unit)? = null,
    onPageChanged: ((String) -> Unit)? = null,
    onBackDetected: (() -> Unit)? = null,
    enableZoom: Boolean = false,
) {
    var isLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    BackHandler(enabled = webViewRef?.canGoBack() == true) {
        webViewRef?.goBack()
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.apply {
                        javaScriptEnabled     = true
                        domStorageEnabled     = true
                        allowFileAccess       = false
                        setSupportZoom(enableZoom)
                        builtInZoomControls   = enableZoom
                        displayZoomControls   = false  // Buttons ausblenden, Pinch reicht
                        useWideViewPort       = true
                        loadWithOverviewMode  = true
                    }

                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                    webViewClient = object : WebViewClient() {

                        override fun onPageStarted(
                            view: WebView, url: String?, favicon: Bitmap?
                        ) {
                            isLoading = true
                            // Logout-Redirect hier abfangen, da onPageFinished nur die
                            // finale Ziel-URL (z.B. /login) sieht, nicht /logout
                            if (url?.contains("/logout") == true) {
                                onLogout()
                            }
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            isLoading = false
                            CookieManager.getInstance().flush()
                            url?.let { finishedUrl ->
                                onPageChanged?.invoke(finishedUrl)
                                when {
                                    finishedUrl.contains("/logout") ->
                                        onLogout()
                                    finishedUrl.contains("/user/details") ->
                                        onBackDetected?.invoke()
                                    !finishedUrl.contains("/login") &&
                                    onLoginDetected != null ->
                                        onLoginDetected()
                                }
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            val requestUrl = request.url.toString()
                            if (requestUrl.contains("sags-mit-honig.de")) return false
                            return true
                        }
                    }

                    webViewRef = this
                    loadUrl(url)
                }
            },
            update = { },
            modifier = Modifier.fillMaxSize(),
        )

        AnimatedVisibility(
            visible  = isLoading,
            enter    = fadeIn(),
            exit     = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color    = MaterialTheme.colorScheme.primary,
            )
        }
    }
}