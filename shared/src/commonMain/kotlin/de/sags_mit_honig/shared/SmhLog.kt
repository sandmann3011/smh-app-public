package de.sags_mit_honig.shared

/** Fehler-Logging; auf Android über android.util.Log, auf iOS über die Konsole. */
expect fun logError(tag: String, message: String, throwable: Throwable? = null)

/** Debug-Logging; auf Android über android.util.Log, auf iOS über die Konsole. */
expect fun logDebug(tag: String, message: String)
