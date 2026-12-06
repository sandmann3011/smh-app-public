package de.sags_mit_honig.shared.ui

import androidx.compose.runtime.Composable

/** Zurück-Navigation: Android-Zurück-Taste/-Geste bzw. iOS-Wischen vom linken Rand. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** Versionsnummer der App (z. B. "1.0.9a"), leer wenn unbekannt. */
@Composable
expect fun rememberAppVersionName(): String
