package de.sags_mit_honig.shared.ui

import androidx.compose.runtime.Composable

/** Startet die Navigation zu einer Adresse (Android: Google Maps, iOS: Apple Karten). */
@Composable
expect fun rememberMapsNavigator(): (address: String) -> Unit
