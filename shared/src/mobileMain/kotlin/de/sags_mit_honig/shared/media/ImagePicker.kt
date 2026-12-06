package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable

/** Ein vom Nutzer gewähltes oder aufgenommenes Bild. */
class PickedImage(val bytes: ByteArray, val fileName: String, val mimeType: String)

/** Startet die Bildauswahl; das Ergebnis kommt im Callback von [rememberImagePicker]. */
interface ImagePickerLauncher {
    fun pickFromGallery()
    fun takePhoto()
}

/**
 * Bildauswahl aus der Galerie oder per Kamera (Android: System-Auswahl + Kamera-App
 * mit Berechtigungsabfrage; iOS: Fotos-Auswahl + Kamera). Abbruch liefert kein Ergebnis.
 */
@Composable
expect fun rememberImagePicker(onPicked: (PickedImage) -> Unit): ImagePickerLauncher

/**
 * Ausschnitt eines Bildes in Anteilen (0..1) der Breite/Höhe – bezogen auf das bereits gedrehte Bild.
 */
data class BildAusschnitt(val links: Float, val oben: Float, val rechts: Float, val unten: Float) {
    val istGanz: Boolean get() = links <= 0.001f && oben <= 0.001f && rechts >= 0.999f && unten >= 0.999f

    /** x, y, Breite, Höhe in Pixeln, sicher innerhalb eines Bildes von [breite]×[hoehe]. */
    fun inPixeln(breite: Int, hoehe: Int): List<Int> {
        val x = (links * breite).toInt().coerceIn(0, breite - 1)
        val y = (oben * hoehe).toInt().coerceIn(0, hoehe - 1)
        val w = ((rechts - links) * breite).toInt().coerceIn(1, breite - x)
        val h = ((unten - oben) * hoehe).toInt().coerceIn(1, hoehe - y)
        return listOf(x, y, w, h)
    }
}

/** Dreht ein Bild um 90/180/270 Grad, schneidet es optional zu und liefert JPEG-Bytes (nichts zu tun: unverändert). */
expect fun editImageBytes(bytes: ByteArray, degrees: Int, crop: BildAusschnitt?): ByteArray

/** Dreht ein Bild um 90/180/270 Grad und liefert JPEG-Bytes (0 Grad: unverändert). */
fun rotateImageBytes(bytes: ByteArray, degrees: Int): ByteArray = editImageBytes(bytes, degrees, null)

/** Bild für den Upload vorbereiten: bei Drehung/Zuschnitt als JPEG neu kodieren (Name/Typ passend). */
fun PickedImage.prepareForUpload(rotation: Int, crop: BildAusschnitt? = null): PickedImage =
    if (rotation % 360 == 0 && (crop == null || crop.istGanz)) this
    else PickedImage(editImageBytes(bytes, rotation, crop), fileName.substringBeforeLast('.') + ".jpg", "image/jpeg")
