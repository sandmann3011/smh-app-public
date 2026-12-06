package de.sags_mit_honig.shared

import android.os.Build

actual val platformName: String = "Android ${Build.VERSION.RELEASE}"
