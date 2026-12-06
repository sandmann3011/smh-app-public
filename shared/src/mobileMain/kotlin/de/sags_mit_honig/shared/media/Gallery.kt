package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable

/** Album/Ordner, in dem die App Medien ablegt (Android: Bilder/Filme-Unterordner). */
const val GALLERY_ALBUM = "Sags mit Honig"

/** Legt ein Bild oder Video in der Fotogalerie des Geräts ab; false, wenn es nicht ging. */
expect suspend fun saveToGallery(bytes: ByteArray, fileName: String, mimeType: String): Boolean

/** Holt einmalig die nötige Berechtigung zum Speichern in der Galerie (nur ältere Android-Versionen). */
@Composable
expect fun RequestGallerySavePermission()

/** true für Dateien, die in die Galerie gehören (Bilder und Videos). */
fun isGalleryMedia(fileName: String): Boolean =
    fileName.substringAfterLast('.', "").lowercase() in
        setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "mp4", "mov", "3gp", "m4v")
