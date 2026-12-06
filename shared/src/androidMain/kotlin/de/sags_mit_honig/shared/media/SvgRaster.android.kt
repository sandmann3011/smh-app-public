package de.sags_mit_honig.shared.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.caverock.androidsvg.SVG
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual suspend fun renderSvgToJpeg(svg: ByteArray, sizePx: Int, quality: Int): ByteArray? = withContext(Dispatchers.Default) { try {
    val doc = SVG.getFromString(svg.toString(Charsets.UTF_8))
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    // weißer Hintergrund, damit JPEG keine transparenten Pixel hat
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)
    doc.documentWidth  = sizePx.toFloat()
    doc.documentHeight = sizePx.toFloat()
    doc.renderToCanvas(canvas)
    ByteArrayOutputStream().use { out ->
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        out.toByteArray()
    }
} catch (_: Exception) {
    null
} }
