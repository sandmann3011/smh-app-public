package de.sags_mit_honig.shared.media

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun RemoteVideo(url: String, fileName: String, modifier: Modifier) {
    val context = LocalContext.current
    var videoFile    by remember(url) { mutableStateOf<File?>(null) }
    var thumbnail    by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var videoLoading by remember(url) { mutableStateOf(true) }
    var videoError   by remember(url) { mutableStateOf(false) }
    var isPlaying    by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url) {
        val (file, thumb) = try {
            val response = SmhHttp.detached { SmhHttp.client.get(url) { timeout { requestTimeoutMillis = 60_000; socketTimeoutMillis = 60_000 } } }
            if (response.status.value != 200) Pair(null, null)
            else {
                val bytes = response.readRawBytes()
                withContext(Dispatchers.IO) {
                    val dir  = File(context.cacheDir, "video").also { it.mkdirs() }
                    val file = File(dir, fileName).also { it.writeBytes(bytes) }
                    val retriever = MediaMetadataRetriever()
                    retriever.setDataSource(file.absolutePath)
                    val bmp = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    retriever.release()
                    Pair(file, bmp?.asImageBitmap())
                }
            }
        } catch (_: Exception) { Pair(null, null) }
        videoFile = file
        thumbnail = thumb
        if (file == null) videoError = true
        videoLoading = false
    }

    when {
        videoLoading -> Box(
            modifier = modifier.fillMaxWidth().height(220.dp),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator() }

        videoError || videoFile == null -> Text(
            "Video konnte nicht geladen werden.",
            color = MaterialTheme.colorScheme.error,
        )

        !isPlaying -> Box(
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .clickable { isPlaying = true },
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap             = thumbnail!!,
                    contentDescription = null,
                    contentScale       = ContentScale.Crop,
                    modifier           = Modifier.fillMaxSize(),
                )
            } else {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceVariant) {}
            }
            PlayOverlay()
        }

        else -> AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(Uri.fromFile(videoFile))
                    val mc = MediaController(ctx)
                    mc.setAnchorView(this)
                    setMediaController(mc)
                    requestFocus()
                    setOnPreparedListener { mp ->
                        mp.isLooping = false
                        start()
                    }
                    setOnErrorListener { _, _, _ -> videoError = true; true }
                }
            },
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp)),
        )
    }
}

@Composable
internal fun BoxScope.PlayOverlay() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
    ) {}
    Surface(
        shape    = CircleShape,
        color    = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        modifier = Modifier.size(64.dp).align(Alignment.Center),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector        = Icons.Filled.PlayArrow,
                contentDescription = "Video abspielen",
                modifier           = Modifier.size(40.dp),
                tint               = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
