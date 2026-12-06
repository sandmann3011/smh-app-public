package de.sags_mit_honig.shared.compat

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant as KInstant
import kotlinx.datetime.LocalDate as KDate
import kotlinx.datetime.LocalDateTime as KDateTime

// ---------------------------------------------------------------------------
// Übergangsschicht: Teilmenge von java.time (LocalDate, LocalDateTime,
// YearMonth, DateTimeFormatter, DayOfWeek) auf Basis von kotlinx-datetime,
// so wie sie der übernommene Android-Code verwendet. Formatierung deutsch.
// ---------------------------------------------------------------------------

private val WEEKDAYS = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")
private val MONTHS = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli",
    "August", "September", "Oktober", "November", "Dezember")

enum class TextStyle { FULL, SHORT, NARROW, FULL_STANDALONE, SHORT_STANDALONE }
enum class FormatStyle { FULL, LONG, MEDIUM, SHORT }

object Locale {
    val GERMAN: Locale = this
    val GERMANY: Locale = this
    fun getDefault(): Locale = this
}

class DayOfWeek private constructor(val value: Int) {
    fun getDisplayName(style: TextStyle, locale: Locale): String =
        WEEKDAYS[value - 1].let { if (style == TextStyle.SHORT || style == TextStyle.SHORT_STANDALONE) it.take(2) else it }

    override fun equals(other: Any?) = other is DayOfWeek && other.value == value
    override fun hashCode() = value

    companion object {
        fun of(value: Int) = DayOfWeek(value)
        val MONDAY = of(1); val TUESDAY = of(2); val WEDNESDAY = of(3); val THURSDAY = of(4)
        val FRIDAY = of(5); val SATURDAY = of(6); val SUNDAY = of(7)
    }
}

class Month private constructor(val value: Int) {
    fun getDisplayName(style: TextStyle, locale: Locale): String =
        MONTHS[value - 1].let { if (style == TextStyle.SHORT || style == TextStyle.SHORT_STANDALONE) it.take(3) else it }

    override fun equals(other: Any?) = other is Month && other.value == value
    override fun hashCode() = value

    companion object {
        fun of(value: Int) = Month(value)
    }
}

class LocalDate internal constructor(internal val d: KDate) : Comparable<LocalDate> {
    val year: Int get() = d.year
    val month: Month get() = Month.of(d.month.number)
    val monthValue: Int get() = d.month.number
    val dayOfMonth: Int get() = d.day
    val dayOfYear: Int get() = d.dayOfYear
    val dayOfWeek: DayOfWeek get() = DayOfWeek.of(d.dayOfWeek.ordinal + 1)

    fun lengthOfMonth(): Int = YearMonth.of(year, monthValue).lengthOfMonth()
    fun plusDays(n: Long) = LocalDate(d.plus(n, DateTimeUnit.DAY))
    fun minusDays(n: Long) = plusDays(-n)
    fun plusWeeks(n: Long) = plusDays(7 * n)
    fun minusWeeks(n: Long) = plusDays(-7 * n)
    fun plusMonths(n: Long) = LocalDate(d.plus(n, DateTimeUnit.MONTH))
    fun minusMonths(n: Long) = plusMonths(-n)
    fun plusYears(n: Long) = LocalDate(d.plus(n, DateTimeUnit.YEAR))
    fun minusYears(n: Long) = plusYears(-n)
    fun withDayOfMonth(day: Int) = of(year, monthValue, day)
    fun withDayOfYear(day: Int) = of(year, 1, 1).plusDays((day - 1).toLong())
    fun isBefore(other: LocalDate) = d < other.d
    fun isAfter(other: LocalDate) = d > other.d
    fun isEqual(other: LocalDate) = d == other.d
    fun toEpochDay(): Long = d.toEpochDays().toLong()
    fun atStartOfDay(): LocalDateTime = LocalDateTime(KDateTime(d.year, d.month.number, d.day, 0, 0))
    fun format(formatter: DateTimeFormatter): String = formatter.format(this)

    override fun compareTo(other: LocalDate) = d.compareTo(other.d)
    override fun equals(other: Any?) = other is LocalDate && other.d == d
    override fun hashCode() = d.hashCode()
    override fun toString() = d.toString()

    companion object {
        @OptIn(ExperimentalTime::class)
        fun now(): LocalDate = LocalDate(Clock.System.todayIn(TimeZone.currentSystemDefault()))
        fun of(year: Int, month: Int, day: Int) = LocalDate(KDate(year, month, day))
        fun ofEpochDay(day: Long) = LocalDate(KDate.fromEpochDays(day.toInt()))
        fun parse(text: CharSequence): LocalDate = LocalDate(KDate.parse(text.toString().take(10)))
        fun parse(text: CharSequence, formatter: DateTimeFormatter): LocalDate = formatter.parseDate(text.toString())
    }
}

class LocalDateTime internal constructor(internal val t: KDateTime) : Comparable<LocalDateTime> {
    val year get() = t.year
    val monthValue get() = t.month.number
    val dayOfMonth get() = t.day
    val hour get() = t.hour
    val minute get() = t.minute
    val second get() = t.second
    fun toLocalDate() = LocalDate(t.date)
    fun format(formatter: DateTimeFormatter) = formatter.format(this)
    fun isBefore(other: LocalDateTime) = t < other.t
    fun isAfter(other: LocalDateTime) = t > other.t
    override fun compareTo(other: LocalDateTime) = t.compareTo(other.t)
    override fun toString() = t.toString()

    companion object {
        @OptIn(ExperimentalTime::class)
        fun now() = LocalDateTime(Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()))
        fun parse(text: CharSequence) = LocalDateTime(KDateTime.parse(text.toString()))
    }
}

class YearMonth private constructor(val year: Int, val monthValue: Int) : Comparable<YearMonth> {
    val month: Month get() = Month.of(monthValue)
    fun plusMonths(n: Long): YearMonth {
        val total = year * 12L + (monthValue - 1) + n
        return of(Math.floorDiv(total, 12L).toInt(), Math.floorMod(total, 12L).toInt() + 1)
    }
    fun minusMonths(n: Long) = plusMonths(-n)
    fun lengthOfMonth(): Int = plusMonths(1).atDay(1).minusDays(1).dayOfMonth
    fun atDay(day: Int) = LocalDate.of(year, monthValue, day)
    fun atEndOfMonth() = atDay(lengthOfMonth())
    fun format(formatter: DateTimeFormatter) = formatter.format(atDay(1))
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.monthValue })
    override fun equals(other: Any?) = other is YearMonth && other.year == year && other.monthValue == monthValue
    override fun hashCode() = year * 12 + monthValue
    override fun toString() = "$year-${monthValue.toString().padStart(2, '0')}"

    companion object {
        fun of(year: Int, month: Int) = YearMonth(year, month)
        fun now(): YearMonth = LocalDate.now().let { of(it.year, it.monthValue) }
        fun from(date: LocalDate) = of(date.year, date.monthValue)
    }
}

/** Kleiner Ersatz für Math.floorDiv/floorMod (nur hier benötigt). */
private object Math {
    fun floorDiv(a: Long, b: Long): Long = kotlin.math.floor(a.toDouble() / b).toLong()
    fun floorMod(a: Long, b: Long): Long = a - floorDiv(a, b) * b
}

/** Teilmenge von java.time.format.DateTimeFormatter (Muster wie "dd.MM.yyyy", "EEEE", "MMMM"). */
class DateTimeFormatter private constructor(private val pattern: String) {
    fun withLocale(locale: Locale) = this

    fun format(date: LocalDate): String = render(date.year, date.monthValue, date.dayOfMonth, 0, 0, 0, date.dayOfWeek.value)
    fun format(dt: LocalDateTime): String =
        render(dt.year, dt.monthValue, dt.dayOfMonth, dt.hour, dt.minute, dt.second, dt.toLocalDate().dayOfWeek.value)

    private fun render(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int, dow: Int): String {
        val tokens = Regex("y+|M+|d+|H+|m+|s+|E+|'[^']*'")
        return tokens.replace(pattern) { m ->
            val t = m.value
            when (t[0]) {
                'y' -> if (t.length == 2) (y % 100).toString().padStart(2, '0') else y.toString()
                'M' -> when (t.length) { 1 -> mo.toString(); 2 -> mo.toString().padStart(2, '0'); 3 -> MONTHS[mo - 1].take(3); else -> MONTHS[mo - 1] }
                'd' -> d.toString().padStart(t.length, '0')
                'H' -> h.toString().padStart(t.length, '0')
                'm' -> mi.toString().padStart(t.length, '0')
                's' -> s.toString().padStart(t.length, '0')
                'E' -> if (t.length >= 4) WEEKDAYS[dow - 1] else WEEKDAYS[dow - 1].take(2)
                else -> t.trim('\'')
            }
        }
    }

    /** Nur numerische Muster (dd, MM, yyyy/yy) werden geparst. */
    internal fun parseDate(text: String): LocalDate {
        val order = Regex("y+|M+|d+").findAll(pattern).map { it.value[0] }.toList()
        val nums = Regex("\\d+").findAll(text).map { it.value.toInt() }.toList()
        var y = 1970; var mo = 1; var d = 1
        order.forEachIndexed { i, c ->
            val v = nums.getOrNull(i) ?: return@forEachIndexed
            when (c) { 'y' -> y = if (v < 100) 2000 + v else v; 'M' -> mo = v; 'd' -> d = v }
        }
        return LocalDate.of(y, mo, d)
    }

    companion object {
        fun ofPattern(pattern: String) = DateTimeFormatter(pattern)
        fun ofPattern(pattern: String, locale: Locale) = DateTimeFormatter(pattern)
        fun ofLocalizedDate(style: FormatStyle) = when (style) {
            FormatStyle.FULL -> DateTimeFormatter("EEEE, d. MMMM yyyy")
            FormatStyle.LONG -> DateTimeFormatter("d. MMMM yyyy")
            FormatStyle.MEDIUM -> DateTimeFormatter("dd.MM.yyyy")
            FormatStyle.SHORT -> DateTimeFormatter("dd.MM.yy")
        }
        val ISO_LOCAL_DATE = DateTimeFormatter("yyyy-MM-dd")
    }
}

/** Millisekunden seit 1970 → LocalDate in lokaler Zeitzone (Ersatz für Instant.ofEpochMilli(..).atZone(..).toLocalDate()). */
@OptIn(ExperimentalTime::class)
fun localDateFromEpochMillis(ms: Long): LocalDate =
    LocalDate(KInstant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault()).date)

/** LocalDate → Millisekunden (UTC-Mitternacht), z. B. für den Material3-DatePicker. */
fun LocalDate.toPickerMillis(): Long = d.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

/** Material3-DatePicker-Millis (UTC-Mitternacht) → LocalDate. */
@OptIn(ExperimentalTime::class)
fun localDateFromPickerMillis(ms: Long): LocalDate =
    LocalDate(KInstant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date)

/** Minimale Nachbildung von java.util.Calendar (Jahr/Monat/Tag, Monat 0-basiert wie Java). */
class Calendar private constructor(private var date: LocalDate, private val utc: Boolean = false) {
    /** Monatsname (Calendar.MONTH) wie java.util.Calendar.getDisplayName, sonst null. */
    fun getDisplayName(field: Int, style: Int, locale: Locale): String? =
        if (field == MONTH) Month.of(date.monthValue).getDisplayName(if (style == SHORT) TextStyle.SHORT else TextStyle.FULL, locale)
        else null

    fun get(field: Int): Int = when (field) {
        YEAR -> date.year
        MONTH -> date.monthValue - 1
        DAY_OF_MONTH -> date.dayOfMonth
        DAY_OF_WEEK -> date.dayOfWeek.value % 7 + 1   // Java: Sonntag = 1
        DAY_OF_YEAR -> date.dayOfYear
        else -> 0
    }

    fun set(year: Int, month: Int, day: Int) { date = LocalDate.of(year, month + 1, day) }

    fun set(field: Int, value: Int) {
        date = when (field) {
            YEAR -> LocalDate.of(value, date.monthValue, minOf(date.dayOfMonth, YearMonth.of(value, date.monthValue).lengthOfMonth()))
            MONTH -> date.withDayOfMonth(1).plusMonths((value - (date.monthValue - 1)).toLong())
                .let { it.withDayOfMonth(minOf(date.dayOfMonth, it.lengthOfMonth())) }
            DAY_OF_MONTH -> date.withDayOfMonth(value)
            else -> date
        }
    }

    fun add(field: Int, amount: Int) {
        date = when (field) {
            YEAR -> date.plusYears(amount.toLong())
            MONTH -> date.plusMonths(amount.toLong())
            DAY_OF_MONTH, DAY_OF_YEAR -> date.plusDays(amount.toLong())
            else -> date
        }
    }

    var timeInMillis: Long
        get() = date.toPickerMillis()
        set(value) { date = if (utc) localDateFromPickerMillis(value) else localDateFromEpochMillis(value) }

    companion object {
        const val YEAR = 1
        const val MONTH = 2
        const val DAY_OF_MONTH = 5
        const val DAY_OF_YEAR = 6
        const val DAY_OF_WEEK = 7
        const val SHORT = 1
        const val LONG = 2
        fun getInstance(): Calendar = Calendar(LocalDate.now())
        /** Ersatz für Calendar.getInstance(TimeZone.getTimeZone("UTC")). */
        fun getUtcInstance(): Calendar = Calendar(LocalDate.now(), utc = true)
    }
}
