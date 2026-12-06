package de.sags_mit_honig.shared.compat

import androidx.compose.ui.graphics.ImageBitmap
import de.sags_mit_honig.shared.decodeImageBitmap

/** Nachbildung von android.graphics.Bitmap (nur als Träger eines dekodierten Bildes). */
class Bitmap internal constructor(internal val image: ImageBitmap) {
    val width: Int get() = image.width
    val height: Int get() = image.height
}

/** Wie androidx.compose.ui.graphics.asImageBitmap() für Android-Bitmaps. */
fun Bitmap.asImageBitmap(): ImageBitmap = image

/** Nachbildung von android.graphics.BitmapFactory (Dekodieren aus Bytes/Streams). */
object BitmapFactory {
    fun decodeByteArray(data: ByteArray, offset: Int, length: Int): Bitmap? =
        data.copyOfRange(offset, offset + length).decodeImageBitmap()?.let(::Bitmap)

    fun decodeStream(input: InputStream?): Bitmap? =
        input?.readBytes()?.decodeImageBitmap()?.let(::Bitmap)
}
