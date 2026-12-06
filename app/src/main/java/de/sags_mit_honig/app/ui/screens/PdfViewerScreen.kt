package de.sags_mit_honig.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.webkit.CookieManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private sealed class PdfState {
    object Loading : PdfState()
    data class Ready(val pages: List<Bitmap>, val file: File) : PdfState()
    data class Error(val message: String) : PdfState()
}

@Composable
fun PdfViewerScreen(title: String, url: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    var state   by remember { mutableStateOf<PdfState>(PdfState.Loading) }

    LaunchedEffect(url) {
        state = withContext(Dispatchers.IO) {
            try {
                val cookies = CookieManager.getInstance()
                    .getCookie("https://www.sags-mit-honig.de")

                val conn = URL(url).openConnection() as HttpURLConnection
                conn.apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                }

                val code = conn.responseCode
                if (code != 200) {
                    val body = (if (code in 300..399) conn.getHeaderField("Location") else
                        conn.errorStream?.bufferedReader()?.readText()?.take(200)) ?: ""
                    conn.disconnect()
                    return@withContext PdfState.Error("HTTP $code: $body")
                }

                val tmpFile = File(context.cacheDir, "pdf_${url.hashCode()}.pdf")
                tmpFile.outputStream().use { out ->
                    conn.inputStream.use { it.copyTo(out) }
                }
                conn.disconnect()

                val pfd = ParcelFileDescriptor.open(
                    tmpFile, ParcelFileDescriptor.MODE_READ_ONLY
                )
                val renderer = PdfRenderer(pfd)
                val pages = (0 until renderer.pageCount).map { i ->
                    val page = renderer.openPage(i)
                    val scale = 2
                    val bmp = Bitmap.createBitmap(
                        page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888
                    )
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bmp
                }
                renderer.close()
                pfd.close()

                PdfState.Ready(pages, tmpFile)
            } catch (e: Exception) {
                PdfState.Error("${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = title,
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = {
                    val currentState = state
                    if (currentState is PdfState.Ready) {
                        IconButton(onClick = {
                            scope.launch {
                                try {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        currentState.file,
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(intent, "$title teilen")
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {}
                            }
                        }) {
                            Icon(
                                imageVector        = Icons.Default.Share,
                                contentDescription = "Teilen",
                                tint               = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFF808080)),
            contentAlignment = Alignment.Center,
        ) {
            when (val s = state) {
                is PdfState.Loading -> CircularProgressIndicator(color = Color.White)

                is PdfState.Error -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text("Rechnung konnte nicht geladen werden.", color = Color.White)
                    Text(s.message, color = Color.White, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { state = PdfState.Loading }) { Text("Erneut versuchen") }
                }

                is PdfState.Ready -> {
                    var scale      by remember { mutableStateOf(1f) }
                    var offsetX    by remember { mutableStateOf(0f) }
                    var offsetY    by remember { mutableStateOf(0f) }

                    LazyColumn(
                        modifier            = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale   = (scale * zoom).coerceIn(1f, 5f)
                                    offsetX = if (scale > 1f) offsetX + pan.x else 0f
                                    offsetY = if (scale > 1f) offsetY + pan.y else 0f
                                }
                            },
                        contentPadding      = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        itemsIndexed(s.pages) { _, bmp ->
                            Image(
                                bitmap             = bmp.asImageBitmap(),
                                contentDescription = null,
                                modifier           = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .graphicsLayer(
                                        scaleX        = scale,
                                        scaleY        = scale,
                                        translationX  = offsetX,
                                        translationY  = offsetY,
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}
