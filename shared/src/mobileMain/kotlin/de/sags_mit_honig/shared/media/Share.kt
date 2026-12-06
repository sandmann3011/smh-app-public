package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable

/** Datei, die beim Teilen mitgeschickt wird. */
class ShareAttachment(val fileName: String, val mimeType: String, val bytes: ByteArray)

/**
 * Teilen-Dialog des Systems (Android: Teilen-Menü, iOS: Teilen-Blatt)
 * für Text und optional eine Datei.
 */
@Composable
expect fun rememberSharer(): (subject: String, text: String, attachment: ShareAttachment?) -> Unit
