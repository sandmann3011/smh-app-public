package de.sags_mit_honig.shared.web

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun SnapshotWebView(
    url: String,
    controller: WebSnapshotController,
    modifier: Modifier,
    onLoadingChange: (loading: Boolean) -> Unit,
) {
    val loading by rememberUpdatedState(onLoadingChange)
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled    = true
                    domStorageEnabled    = true
                    allowFileAccess      = false
                    setSupportZoom(true)
                    builtInZoomControls  = true
                    displayZoomControls  = false
                    useWideViewPort      = true
                    loadWithOverviewMode = true
                }
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView, url: String?, fav: Bitmap?) = loading(true)
                    override fun onPageFinished(view: WebView, url: String?) {
                        loading(false)
                        CookieManager.getInstance().flush()
                    }
                }
                val webView = this
                controller.capture = {
                    // Zeichnen auf dem UI-Thread, Komprimieren im Hintergrund
                    val bmp = withContext(Dispatchers.Main) {
                        Bitmap.createBitmap(webView.width.coerceAtLeast(1), webView.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            .also { webView.draw(Canvas(it)) }
                    }
                    withContext(Dispatchers.IO) {
                        ByteArrayOutputStream().use { out ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
                            out.toByteArray()
                        }
                    }
                }
                loadUrl(url)
            }
        },
        modifier = modifier,
    )
}
