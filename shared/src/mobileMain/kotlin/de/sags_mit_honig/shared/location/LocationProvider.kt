package de.sags_mit_honig.shared.location

import androidx.compose.runtime.Composable

/** Ermittelt einmalig den aktuellen Standort (fragt bei Bedarf nach der Berechtigung). */
interface LocationProvider {
    /** (Breite, Länge) oder null bei verweigerter Berechtigung/Fehler. */
    suspend fun currentLocation(): Pair<Double, Double>?
}

@Composable
expect fun rememberLocationProvider(): LocationProvider
