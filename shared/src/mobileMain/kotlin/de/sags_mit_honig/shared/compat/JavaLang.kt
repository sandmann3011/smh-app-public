package de.sags_mit_honig.shared.compat

import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

// ---------------------------------------------------------------------------
// Übergangsschicht für kleinere JVM/Android-Hilfen im übernommenen Code.
// ---------------------------------------------------------------------------

/** Nachbildung von android.util.Log. */
object Log {
    fun d(tag: String, msg: String): Int { logDebug(tag, msg); return 0 }
    fun i(tag: String, msg: String): Int { logDebug(tag, msg); return 0 }
    fun v(tag: String, msg: String): Int { logDebug(tag, msg); return 0 }
    fun w(tag: String, msg: String, tr: Throwable? = null): Int { logError(tag, msg, tr); return 0 }
    fun e(tag: String, msg: String, tr: Throwable? = null): Int { logError(tag, msg, tr); return 0 }
}

/** e.javaClass.simpleName → Klassenname (plattformübergreifend über KClass). */
val <T : Any> T.javaClass: KClass<out T> get() = this::class

object System {
    @OptIn(ExperimentalTime::class)
    fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()
}

/**
 * Teilmenge von String.format: %d, %s, %f, %% mit Flags '-', '0', ',', '+',
 * Breite und Genauigkeit. Formatiert deutsch (Dezimalkomma, Tausenderpunkt) –
 * wie die Android-App auf deutschen Geräten.
 */
fun String.format(vararg args: Any?): String {
    val spec = Regex("%([-0,+]*)(\\d+)?(?:\\.(\\d+))?([dsfx%])")
    var argIndex = 0
    return spec.replace(this) { m ->
        val flags = m.groupValues[1]
        val width = m.groupValues[2].toIntOrNull() ?: 0
        val precision = m.groupValues[3].toIntOrNull()
        val conv = m.groupValues[4]
        if (conv == "%") return@replace "%"
        val arg = args.getOrNull(argIndex++)
        val core = when (conv) {
            "d" -> formatInteger((arg as? Number)?.toLong() ?: 0L, ',' in flags, '+' in flags)
            "x" -> ((arg as? Number)?.toLong() ?: 0L).toString(16)
            "f" -> formatDecimal((arg as? Number)?.toDouble() ?: 0.0, precision ?: 6, ',' in flags, '+' in flags)
            else -> arg.toString().let { if (precision != null) it.take(precision) else it }
        }
        pad(core, width, leftAlign = '-' in flags, zeroPad = '0' in flags && conv != "s")
    }
}

private fun groupThousands(digits: String): String =
    digits.reversed().chunked(3).joinToString(".").reversed()

private fun formatInteger(value: Long, group: Boolean, plus: Boolean): String {
    val digits = abs(value).toString().let { if (group) groupThousands(it) else it }
    return (if (value < 0) "-" else if (plus) "+" else "") + digits
}

private fun formatDecimal(value: Double, precision: Int, group: Boolean, plus: Boolean): String {
    val factor = 10.0.pow(precision)
    val rounded = (abs(value) * factor).roundToLong()
    val intPart = (rounded / factor.toLong()).toString().let { if (group) groupThousands(it) else it }
    val frac = if (precision > 0) "," + (rounded % factor.toLong()).toString().padStart(precision, '0') else ""
    val sign = if (value < 0 && rounded != 0L) "-" else if (plus) "+" else ""
    return sign + intPart + frac
}

private fun pad(text: String, width: Int, leftAlign: Boolean, zeroPad: Boolean): String = when {
    text.length >= width -> text
    leftAlign -> text.padEnd(width)
    zeroPad -> {
        val sign = text.takeWhile { it == '-' || it == '+' }
        sign + text.drop(sign.length).padStart(width - sign.length, '0')
    }
    else -> text.padStart(width)
}
