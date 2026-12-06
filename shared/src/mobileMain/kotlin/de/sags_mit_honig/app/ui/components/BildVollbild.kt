package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Bild aus dem Netz im Vollbild, ganz und unbeschnitten (ContentScale.Fit).
 * Zwei Finger zoomen (1x–5x) und verschieben, Doppeltipp zoomt rein/raus, Tipp auf X schließt.
 * Genutzt für Produktbilder in Shop und Businessshop.
 */
@Composable
fun NetzbildVollbild(url: String, beschreibung: String?, cacheKey: Any = url, onDismiss: () -> Unit) {
    var skala by remember { mutableStateOf(1f) }
    var versatz by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        skala = (skala * zoom).coerceIn(1f, 5f)
                        versatz = if (skala <= 1f) Offset.Zero else versatz + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (skala > 1f) { skala = 1f; versatz = Offset.Zero } else skala = 2.5f
                    })
                },
            contentAlignment = Alignment.Center,
        ) {
            NetworkImage(
                url = url, contentDescription = beschreibung, cacheKey = cacheKey,
                contentScale = ContentScale.Fit, hintergrund = Color.Black,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = skala, scaleY = skala, translationX = versatz.x, translationY = versatz.y),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                Icon(Icons.Default.Close, "Schließen", tint = Color.White)
            }
        }
    }
}
