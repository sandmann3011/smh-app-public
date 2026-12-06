package de.sags_mit_honig.shared

import kotlin.test.Test
import kotlin.test.assertTrue

class SmhConfigTest {
    @Test
    fun baseUrlUsesHttps() {
        assertTrue(SmhConfig.BASE_URL.startsWith("https://"))
    }
}
