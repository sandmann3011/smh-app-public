package de.sags_mit_honig.shared.compat

import androidx.compose.ui.graphics.drawscope.DrawScope

/** Nachbildung von android.graphics.Paint für Text in Diagrammen (drawNativeText). */
class Paint {
    enum class Align { LEFT, CENTER, RIGHT }

    var textSize: Float = 12f
    var textAlign: Align = Align.LEFT
    var color: Int = GraphicsColor.BLACK
    var isAntiAlias: Boolean = true
    var isFakeBoldText: Boolean = false
    var typeface: Typeface = Typeface.DEFAULT
    var alpha: Int
        get() = (color ushr 24) and 0xFF
        set(value) { color = (color and 0x00FFFFFF) or ((value and 0xFF) shl 24) }
}

class Typeface private constructor(val bold: Boolean) {
    companion object {
        const val NORMAL = 0
        const val BOLD = 1
        val DEFAULT = Typeface(false)
        val DEFAULT_BOLD = Typeface(true)
        fun create(family: Typeface?, style: Int) = if (style == BOLD) DEFAULT_BOLD else DEFAULT
    }
}

/** Ersatz für android.graphics.Color-Konstanten (ARGB als Int). */
object GraphicsColor {
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val GRAY = 0xFF888888.toInt()
    const val DKGRAY = 0xFF444444.toInt()
    const val LTGRAY = 0xFFCCCCCC.toInt()
    const val RED = 0xFFFF0000.toInt()
    const val TRANSPARENT = 0
}

/** Ersatz für drawContext.canvas.nativeCanvas.drawText(text, x, y, paint) (y = Grundlinie). */
expect fun DrawScope.drawNativeText(text: String, x: Float, y: Float, paint: Paint)
