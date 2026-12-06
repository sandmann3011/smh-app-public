package de.sags_mit_honig.shared

import androidx.compose.ui.graphics.ImageBitmap

/** Dekodiert JPEG/PNG/WebP-Bytes in ein Compose-Bild; null bei ungültigen Daten. */
expect fun ByteArray.decodeImageBitmap(): ImageBitmap?
