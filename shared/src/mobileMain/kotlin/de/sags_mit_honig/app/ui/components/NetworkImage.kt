package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NetworkImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    cacheKey: Any = url,
    hintergrund: androidx.compose.ui.graphics.Color? = null,   // null = surfaceVariant
) {
    var bitmap by remember(cacheKey) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        bitmap = try {
            val response = SmhHttp.detached { SmhHttp.redirectingClient.get(url) }
            if (response.status.isSuccess()) {
                val bytes = response.readRawBytes()
                // Dekodieren nicht auf dem UI-Thread
                withContext(Dispatchers.Default) { bytes.decodeImageBitmap() }
            } else null
        } catch (e: Exception) {
            null
        }
        if (bitmap == null) failed = true
    }

    Box(
        modifier = modifier.background(hintergrund ?: MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> Image(
                bitmap             = bitmap!!,
                contentDescription = contentDescription,
                contentScale       = contentScale,
                modifier           = Modifier.fillMaxSize(),
            )
            !failed -> CircularProgressIndicator(
                modifier    = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        }
    }
}
