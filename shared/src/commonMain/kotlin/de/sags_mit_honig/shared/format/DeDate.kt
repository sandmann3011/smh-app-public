package de.sags_mit_honig.shared.format

// Deutsche Datumsdarstellung für alle Anzeigen (TT.MM.JJJJ bzw. TT.MM.JJJJ HH:MM).
// Der Server liefert Daten meist als ISO-Text („2026-10-18“, „2026-10-18 14:05:00“,
// „2026-10-18T14:05:00+02:00“) – das wird hier einheitlich umgewandelt.

private val ISO_DATE = Regex("""^\s*(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::\d{2}(?:\.\d+)?)?)?\s*(?:Z|[+-]\d{2}:?\d{2})?\s*$""")
private val DE_DATE  = Regex("""^\s*(\d{1,2})\.(\d{1,2})\.(\d{4})\s*$""")

/**
 * ISO-Datum (optional mit Uhrzeit) → „TT.MM.JJJJ“ bzw. „TT.MM.JJJJ HH:MM“.
 * [withTime] = false lässt eine Uhrzeit weg. Andere Texte bleiben unverändert.
 */
fun deDate(raw: String?, withTime: Boolean = true): String {
    if (raw.isNullOrBlank()) return ""
    val m = ISO_DATE.matchEntire(raw) ?: return raw
    val (y, mo, d, h, mi) = m.destructured
    val date = "$d.$mo.$y"
    return if (withTime && h.isNotEmpty()) "$date $h:$mi" else date
}

/** Eingabe „TT.MM.JJJJ“ (oder bereits ISO) → „JJJJ-MM-TT“ für den Server; sonst unverändert. */
fun isoFromDeDate(input: String): String {
    DE_DATE.matchEntire(input)?.let { m ->
        val (d, mo, y) = m.destructured
        return "$y-${mo.padStart(2, '0')}-${d.padStart(2, '0')}"
    }
    return ISO_DATE.matchEntire(input)?.let { "${it.groupValues[1]}-${it.groupValues[2]}-${it.groupValues[3]}" } ?: input
}
