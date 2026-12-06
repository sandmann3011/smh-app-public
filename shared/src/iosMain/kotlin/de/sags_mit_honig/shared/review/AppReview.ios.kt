package de.sags_mit_honig.shared.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.StoreKit.SKStoreReviewController
import platform.UIKit.UIApplication
import platform.UIKit.UIWindowScene

@Composable
actual fun rememberAppReviewLauncher(): suspend () -> Unit = remember {
    suspend {
        // iOS entscheidet selbst, ob/wann der Dialog erscheint (max. 3x pro Jahr).
        val scene = UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene } as? UIWindowScene
        if (scene != null) SKStoreReviewController.requestReviewInScene(scene)
    }
}
