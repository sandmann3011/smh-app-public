package de.sags_mit_honig.shared.review

import androidx.compose.runtime.Composable

/**
 * Startet die Bewertungsabfrage des Stores (Android: Play In-App-Review mit
 * Play-Store-Link als Ersatz; iOS: App-Store-Bewertungsdialog).
 */
@Composable
expect fun rememberAppReviewLauncher(): suspend () -> Unit
