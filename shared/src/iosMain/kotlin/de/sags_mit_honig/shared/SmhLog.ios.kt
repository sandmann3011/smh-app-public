package de.sags_mit_honig.shared

actual fun logError(tag: String, message: String, throwable: Throwable?) {
    println("E/$tag: $message" + (throwable?.let { "\n${it.stackTraceToString()}" } ?: ""))
}

actual fun logDebug(tag: String, message: String) {
    println("D/$tag: $message")
}
