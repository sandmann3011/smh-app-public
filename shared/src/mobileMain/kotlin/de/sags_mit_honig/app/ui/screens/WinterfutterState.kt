package de.sags_mit_honig.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object WinterfutterState {
    var showWinterfutter by mutableStateOf(false)
    var zielKg           by mutableStateOf(0f)
    var literFaktor      by mutableStateOf(1.3f)
    var summaryByStockId by mutableStateOf(emptyMap<Int, Float>())
}
