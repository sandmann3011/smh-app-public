package de.sags_mit_honig.shared.compat

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.Paint as SkPaint

// Ohne Familienname liefert der iOS-Fontmanager keine Schrift → Systemschrift explizit wählen
private fun systemTypeface(style: FontStyle) =
    FontMgr.default.matchFamilyStyle("Helvetica Neue", style)
        ?: FontMgr.default.matchFamilyStyle("Helvetica", style)
        ?: FontMgr.default.legacyMakeTypeface("", style)

private val regularFont by lazy { systemTypeface(FontStyle.NORMAL) }
private val boldFont by lazy { systemTypeface(FontStyle.BOLD) }

actual fun DrawScope.drawNativeText(text: String, x: Float, y: Float, paint: Paint) {
    val bold = paint.typeface.bold || paint.isFakeBoldText
    val font = Font(if (bold) boldFont else regularFont, paint.textSize)
    // TextLine misst die tatsächlich gesetzte Breite (Font.measureTextWidth liefert hier zu kleine Werte)
    val line = TextLine.make(text, font)
    val width = line.width
    val startX = when (paint.textAlign) {
        Paint.Align.LEFT -> x
        Paint.Align.CENTER -> x - width / 2f
        Paint.Align.RIGHT -> x - width
    }
    val sk = SkPaint().apply {
        color = paint.color
        isAntiAlias = paint.isAntiAlias
    }
    drawContext.canvas.nativeCanvas.drawTextLine(line, startX, y, sk)
}
