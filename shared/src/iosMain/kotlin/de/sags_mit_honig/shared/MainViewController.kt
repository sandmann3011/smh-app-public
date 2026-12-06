package de.sags_mit_honig.shared

import androidx.compose.ui.window.ComposeUIViewController
import de.sags_mit_honig.shared.auth.IosDeviceAuth
import de.sags_mit_honig.shared.ui.SmhApp
import platform.UIKit.UIViewController

/** Wird von der iOS-App (ContentView.swift) aufgerufen. */
fun MainViewController(): UIViewController {
    val auth = IosDeviceAuth()
    return ComposeUIViewController { SmhApp(auth) }
}
