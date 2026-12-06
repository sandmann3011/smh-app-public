package de.sags_mit_honig.app.ui.screens

import kotlin.math.ceil
import kotlin.math.roundToLong

// ---------------------------------------------------------------------------
// Layout-Regeln für die Statistik-Diagramme (Admin, Business, Landesverband;
// Android und iOS). Textbreiten werden geschätzt (≈ 0,55 × Schriftgröße je Zeichen).
// ---------------------------------------------------------------------------

fun chartCharWidth(textSize: Float): Float = textSize * 0.55f

/** Linker Rand, damit die längste Y-Achsen-Zahl (0 … maxVal in 4 Schritten) ganz hineinpasst; mind. 56 px. */
fun chartLeftPadding(maxVal: Float, textSize: Float): Float {
    val longest = (0..4).maxOf { (maxVal * it / 4).roundToLong().toString().length }
    return maxOf(56f, longest * chartCharWidth(textSize) + 14f)
}

/**
 * Jede wievielte X-Beschriftung gezeigt wird, damit jede mindestens [minChars]
 * Zeichen plus eine Zeichenbreite Abstand Platz hat (1 = alle).
 */
fun chartLabelStep(slotWidth: Float, textSize: Float, minChars: Int = 4): Int =
    if (slotWidth <= 0f) 1 else ceil((minChars + 1) * chartCharWidth(textSize) / slotWidth).toInt().coerceAtLeast(1)

/** Verfügbare Breite für eine X-Beschriftung (abzüglich einer Zeichenbreite Abstand zum Nachbarn). */
fun chartLabelWidth(slotWidth: Float, step: Int, textSize: Float): Float =
    slotWidth * step - chartCharWidth(textSize)

/** Bei waagerechten Balken: jede wievielte Zeile beschriftet wird, damit Texte nicht übereinander liegen. */
fun chartRowStep(slotHeight: Float, textSize: Float): Int =
    if (slotHeight <= 0f) 1 else ceil(textSize * 1.05f / slotHeight).toInt().coerceAtLeast(1)

/** Kürzt eine Beschriftung auf die verfügbare Breite (mit "…"). */
fun fitChartLabel(label: String, width: Float, textSize: Float): String {
    val max = (width / chartCharWidth(textSize)).toInt().coerceAtLeast(2)
    return if (label.length <= max) label else label.take(max - 1) + "…"
}
