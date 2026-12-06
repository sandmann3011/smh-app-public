package de.sags_mit_honig.shared.media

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
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.shared.web.PlatformWebView

@Composable
actual fun RemoteVideo(url: String, fileName: String, modifier: Modifier) {
    var isPlaying by remember(url) { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    if (isPlaying) {
        // WKWebView spielt das Video mit dem System-Player ab (Sitzungs-Cookie wird übertragen).
        PlatformWebView(url = url, modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape))
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .clickable { isPlaying = true },
            contentAlignment = Alignment.Center,
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceVariant) {}
            Surface(
                shape    = CircleShape,
                color    = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, "Video abspielen", Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
