package de.sags_mit_honig.shared

import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Millisekunden aus dem Material3-DatePicker (UTC-Mitternacht) → "yyyy-MM-dd". */
fun isoDateFromPickerMillis(millis: Long): String =
    Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date.toString()

/** "yyyy-MM-dd" → Millisekunden (UTC-Mitternacht) für den Material3-DatePicker; null bei ungültigem Datum. */
fun pickerMillisFromIsoDate(iso: String): Long? =
    try {
        kotlinx.datetime.LocalDate.parse(iso).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
    } catch (_: Exception) { null }
