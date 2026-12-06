package de.sags_mit_honig.shared.compat

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import android.graphics.Paint as APaint
import android.graphics.Typeface as ATypeface

actual fun DrawScope.drawNativeText(text: String, x: Float, y: Float, paint: Paint) {
    val p = APaint().apply {
        isAntiAlias = paint.isAntiAlias
        textSize = paint.textSize
        color = paint.color
        isFakeBoldText = paint.isFakeBoldText
        typeface = if (paint.typeface.bold) ATypeface.DEFAULT_BOLD else ATypeface.DEFAULT
        textAlign = when (paint.textAlign) {
            Paint.Align.LEFT -> APaint.Align.LEFT
            Paint.Align.CENTER -> APaint.Align.CENTER
            Paint.Align.RIGHT -> APaint.Align.RIGHT
        }
    }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, p)
}
