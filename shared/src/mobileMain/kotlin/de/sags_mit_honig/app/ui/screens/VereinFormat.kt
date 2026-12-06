package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate

// Formatierhilfen des Verein-Bereichs (gemeinsam für Android und iOS)

fun formatBetragV(cent: Int): String {
    val euros = cent / 100
    val cents = cent % 100
    return "$euros,${cents.toString().padStart(2, '0')} €"
}

fun formatDateV(raw: String): String = deDate(raw, withTime = false)
