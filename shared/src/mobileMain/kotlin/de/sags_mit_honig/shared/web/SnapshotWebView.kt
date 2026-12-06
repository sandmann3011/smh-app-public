package de.sags_mit_honig.shared.web

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Liefert ein Bild (PNG) des aktuell sichtbaren Inhalts einer [SnapshotWebView]. */
class WebSnapshotController {
    internal var capture: (suspend () -> ByteArray?)? = null

    /** PNG-Bytes des sichtbaren Bereichs oder null, solange die Seite nicht bereit ist. */
    suspend fun capturePng(): ByteArray? = capture?.invoke()
}

/**
 * WebView mit JavaScript und Zoom für interaktive Seiten unserer Website
 * (z. B. Karte der Bienenstände), mit Sitzungs-Cookie und Bild-Schnappschuss.
 */
@Composable
expect fun SnapshotWebView(
    url: String,
    controller: WebSnapshotController,
    modifier: Modifier = Modifier,
    onLoadingChange: (loading: Boolean) -> Unit = {},
)
