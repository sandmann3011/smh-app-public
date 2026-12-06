package de.sags_mit_honig.shared.ui

import androidx.compose.runtime.Composable

// Browser: Zurück übernimmt die Oberfläche selbst (Pfeil oben links)
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {}

@Composable
actual fun rememberAppVersionName(): String = ""   // keine App-Version im Browser
