package de.sags_mit_honig.shared

// Im Browser landet println in der Entwicklerkonsole.
actual fun logError(tag: String, message: String, throwable: Throwable?) {
    println("E/$tag: $message" + (throwable?.let { " – ${it.message}" } ?: ""))
}

actual fun logDebug(tag: String, message: String) {
    println("D/$tag: $message")
}
