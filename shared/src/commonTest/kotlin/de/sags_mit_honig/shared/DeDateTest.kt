package de.sags_mit_honig.shared

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.format.isoFromDeDate
import kotlin.test.Test
import kotlin.test.assertEquals

class DeDateTest {
    @Test
    fun isoDatesBecomeGerman() {
        assertEquals("18.10.2026", deDate("2026-10-18"))
        assertEquals("18.10.2026 14:05", deDate("2026-10-18 14:05:00"))
        assertEquals("18.10.2026 14:05", deDate("2026-10-18T14:05:00+02:00"))
        assertEquals("18.10.2026 14:05", deDate("2026-10-18T14:05:00.123Z"))
        assertEquals("18.10.2026", deDate("2026-10-18 14:05:00", withTime = false))
    }

    @Test
    fun otherTextStaysUnchanged() {
        assertEquals("18.10.2026", deDate("18.10.2026"))
        assertEquals("gestern", deDate("gestern"))
        assertEquals("", deDate(null))
        assertEquals("", deDate("  "))
    }

    @Test
    fun germanInputBecomesIso() {
        assertEquals("2026-10-08", isoFromDeDate("8.10.2026"))
        assertEquals("2026-10-18", isoFromDeDate("18.10.2026"))
        assertEquals("2026-10-18", isoFromDeDate("2026-10-18"))
        assertEquals("", isoFromDeDate(""))
    }
}
