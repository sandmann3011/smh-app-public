package de.sags_mit_honig.shared

/** Name und Version des Betriebssystems, z. B. "Android 15" oder "iOS 27.1". */
expect val platformName: String

fun greeting(): String = "Sags mit Honig läuft auf $platformName"
