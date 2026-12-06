package de.sags_mit_honig.shared.e2e

/** Plattform-Kennung für „Meine Geräte“ (android | ios). */
internal expect val e2ePlatform: String

/** Lesbarer Gerätename für „Meine Geräte“, z. B. „Google Pixel 6“ oder „iPhone“. */
internal expect fun e2eDeviceName(): String
