package de.sags_mit_honig.app.utils

object SepaValidator {

    // IBAN-Länge je SEPA-Land
    private val SEPA_IBAN_LENGTHS = mapOf(
        "AT" to 20, "BE" to 16, "BG" to 22, "CH" to 21, "CY" to 28, "CZ" to 24,
        "DE" to 22, "DK" to 18, "EE" to 20, "ES" to 24, "FI" to 18, "FR" to 27,
        "GB" to 22, "GI" to 23, "GR" to 27, "HR" to 21, "HU" to 28, "IE" to 22,
        "IS" to 26, "IT" to 27, "LI" to 21, "LT" to 20, "LU" to 20, "LV" to 21,
        "MC" to 27, "MT" to 31, "NL" to 18, "NO" to 15, "PL" to 28, "PT" to 25,
        "RO" to 24, "SE" to 24, "SI" to 19, "SK" to 24, "SM" to 27, "VA" to 22,
    )

    private val SEPA_COUNTRIES = SEPA_IBAN_LENGTHS.keys

    /** Normalisiert: Leerzeichen entfernen, Großbuchstaben */
    fun normalizeIban(raw: String): String = raw.replace(" ", "").uppercase()

    fun validateIban(raw: String): IbanResult {
        val iban = normalizeIban(raw)
        if (iban.length < 5) return IbanResult.Invalid("IBAN zu kurz")
        val country = iban.take(2)
        val expectedLen = SEPA_IBAN_LENGTHS[country]
            ?: return IbanResult.Invalid("Land \"$country\" ist nicht im SEPA-Zahlungsraum")
        if (iban.length != expectedLen)
            return IbanResult.Invalid("IBAN für $country muss $expectedLen Zeichen lang sein (aktuell: ${iban.length})")
        if (!iban.all { it.isLetterOrDigit() })
            return IbanResult.Invalid("IBAN enthält ungültige Zeichen")
        // Mod-97-Prüfung
        val rearranged = iban.drop(4) + iban.take(4)
        val numeric = StringBuilder()
        for (c in rearranged) {
            if (c.isLetter()) numeric.append(c.code - 'A'.code + 10) else numeric.append(c)
        }
        // Mod 97 Ziffer für Ziffer (plattformunabhängig, ohne BigInteger)
        var remainder = 0
        for (d in numeric) {
            val digit = d.digitToIntOrNull() ?: return IbanResult.Invalid("IBAN konnte nicht geprüft werden")
            remainder = (remainder * 10 + digit) % 97
        }
        return if (remainder == 1) IbanResult.Valid else IbanResult.Invalid("IBAN-Prüfziffer ungültig")
    }

    fun normalizeBic(raw: String): String = raw.replace(" ", "").uppercase()

    fun validateBic(raw: String): BicResult {
        val bic = normalizeBic(raw)
        if (!Regex("^[A-Z]{4}[A-Z]{2}[A-Z0-9]{2}([A-Z0-9]{3})?\$").matches(bic))
            return BicResult.Invalid("BIC hat ungültiges Format (z. B. SSKMDEMMXXX)")
        val country = bic.substring(4, 6)
        if (country !in SEPA_COUNTRIES)
            return BicResult.Invalid("Land \"$country\" ist nicht im SEPA-Zahlungsraum")
        return BicResult.Valid
    }

    sealed class IbanResult {
        data object Valid : IbanResult()
        data class Invalid(val reason: String) : IbanResult()
    }

    sealed class BicResult {
        data object Valid : BicResult()
        data class Invalid(val reason: String) : BicResult()
    }
}
