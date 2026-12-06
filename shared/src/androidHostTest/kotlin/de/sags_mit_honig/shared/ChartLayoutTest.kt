package de.sags_mit_honig.shared

import de.sags_mit_honig.app.ui.screens.chartLabelStep
import de.sags_mit_honig.app.ui.screens.chartLeftPadding
import de.sags_mit_honig.app.ui.screens.chartRowStep
import de.sags_mit_honig.app.ui.screens.fitChartLabel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChartLayoutTest {
    @Test
    fun leftPaddingGrowsWithAxisNumbers() {
        assertEquals(56f, chartLeftPadding(9f, 28f))            // einstellig: Mindestwert
        assertTrue(chartLeftPadding(12500f, 28f) > 56f)         // fünfstellig: mehr Platz
    }

    @Test
    fun labelStepAvoidsOverlap() {
        assertEquals(1, chartLabelStep(100f, 28f))              // breite Balken: alle
        assertEquals(4, chartLabelStep(22f, 28f))               // 38 schmale Balken: jede 4.
    }

    @Test
    fun rowStepAndFit() {
        assertEquals(1, chartRowStep(40f, 28f))
        assertEquals(3, chartRowStep(10f, 28f))
        assertEquals("Ale…", fitChartLabel("Alexander", 4 * 28f * 0.55f + 1f, 28f))
        assertEquals("Anna", fitChartLabel("Anna", 200f, 28f))
    }
}
