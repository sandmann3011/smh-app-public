package de.sags_mit_honig.shared.e2e

import android.os.Build

internal actual val e2ePlatform: String = "android"

internal actual fun e2eDeviceName(): String {
    val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val model = Build.MODEL
    return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
}
