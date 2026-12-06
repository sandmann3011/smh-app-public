package de.sags_mit_honig.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.ktor.http.encodeURLParameter
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

@Composable
actual fun rememberMapsNavigator(): (address: String) -> Unit = remember {
    { address ->
        NSURL.URLWithString("https://maps.apple.com/?daddr=${address.encodeURLParameter()}&dirflg=d")?.let {
            UIApplication.sharedApplication.openURL(it, options = emptyMap<Any?, Any>(), completionHandler = null)
        }
    }
}
