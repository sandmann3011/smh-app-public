package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable

/** Eine vom Nutzer gewählte Datei (beliebiger Typ). */
class PickedFile(val bytes: ByteArray, val fileName: String, val mimeType: String)

interface FilePickerLauncher {
    /** Öffnet die Dateiauswahl; [mimeTypes] z. B. "image/*", "application/pdf" oder "*/*". */
    fun pick(mimeTypes: List<String> = listOf("*/*"))
}

/** Dateiauswahl (Android: System-Auswahl, iOS: Dateien-App). Abbruch liefert kein Ergebnis. */
@Composable
expect fun rememberFilePicker(onPicked: (PickedFile) -> Unit): FilePickerLauncher

/** Zeigt eine Datei mit der passenden App an (Android: Auswahl-Dialog, iOS: Schnellansicht). */
@Composable
expect fun rememberFileOpener(): (fileName: String, mimeType: String, bytes: ByteArray) -> Unit

/**
 * Lädt eine Datei von unserem Server (mit Sitzungs-Cookie) und legt sie ab
 * (Android: Downloads-Ordner mit Benachrichtigung, iOS: „In Dateien sichern“).
 */
@Composable
expect fun rememberFileDownloader(): (url: String, fileName: String, mimeType: String, title: String) -> Unit

/** MIME-Typ anhand der Dateiendung (für Öffnen/Teilen), sonst application/octet-stream. */
fun guessMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
    "pdf"          -> "application/pdf"
    "jpg", "jpeg"  -> "image/jpeg"
    "png"          -> "image/png"
    "gif"          -> "image/gif"
    "webp"         -> "image/webp"
    "heic"         -> "image/heic"
    "mp4"          -> "video/mp4"
    "mov"          -> "video/quicktime"
    "3gp"          -> "video/3gpp"
    "m4a", "aac"   -> "audio/mp4"
    "mp3"          -> "audio/mpeg"
    "wav"          -> "audio/wav"
    "ogg"          -> "audio/ogg"
    "txt"          -> "text/plain"
    "csv"          -> "text/csv"
    "html", "htm"  -> "text/html"
    "doc"          -> "application/msword"
    "docx"         -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xls"          -> "application/vnd.ms-excel"
    "xlsx"         -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "ppt"          -> "application/vnd.ms-powerpoint"
    "pptx"         -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "zip"          -> "application/zip"
    else           -> "application/octet-stream"
}
