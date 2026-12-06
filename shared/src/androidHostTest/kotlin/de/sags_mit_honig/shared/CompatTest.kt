package de.sags_mit_honig.shared

import de.sags_mit_honig.shared.compat.ByteArrayInputStream
import de.sags_mit_honig.shared.compat.ByteArrayOutputStream
import de.sags_mit_honig.shared.compat.DataOutputStream
import de.sags_mit_honig.shared.compat.URLEncoder
import de.sags_mit_honig.shared.compat.format
import de.sags_mit_honig.shared.compat.toByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class CompatTest {
    @Test
    fun formatLikeGermanJvm() {
        assertEquals("12,05 €", "%d,%02d €".format(12, 5))
        assertEquals("3,5", "%.1f".format(3.46))
        assertEquals("1.234,50 €", "%,.2f €".format(1234.5))
        assertEquals("42%", "%.0f%%".format(41.6))
        assertEquals("09:05", "%02d:%02d".format(9, 5))
        assertEquals("2026-01-07", "%04d-%02d-%02d".format(2026, 1, 7))
        assertEquals("-0,50", "%.2f".format(-0.5))
        assertEquals("Hallo Welt", "%s %s".format("Hallo", "Welt"))
    }

    @Test
    fun urlEncoderLikeJava() {
        assertEquals("a+b%26c%3Dd%40e.de", URLEncoder.encode("a b&c=d@e.de", "UTF-8"))
        assertEquals("M%C3%BCller", URLEncoder.encode("Müller", "UTF-8"))
    }

    @Test
    fun streams() {
        val out = ByteArrayOutputStream()
        out.bufferedWriter().apply { write("Grüße "); flush() }
        DataOutputStream(out).writeBytes("--x\r\n")
        out.write("Ende".toByteArray())
        assertEquals("Grüße --x\r\nEnde", out.toString())
        val input = ByteArrayInputStream("Zeile 1\nZeile 2".encodeToByteArray())
        assertEquals("Zeile 1\nZeile 2", input.bufferedReader().readText())
        assertContentEquals(byteArrayOf(1, 2, 3), ByteArrayInputStream(byteArrayOf(1, 2, 3)).readBytes())
    }
}
