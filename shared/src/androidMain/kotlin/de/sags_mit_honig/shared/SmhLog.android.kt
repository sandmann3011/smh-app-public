package de.sags_mit_honig.shared

import android.util.Log

actual fun logError(tag: String, message: String, throwable: Throwable?) {
    Log.e(tag, message, throwable)
}

actual fun logDebug(tag: String, message: String) {
    Log.d(tag, message)
}
