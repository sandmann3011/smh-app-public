package de.sags_mit_honig.shared.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberMapsNavigator(): (address: String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { address ->
            val uri = Uri.parse("google.navigation:q=${Uri.encode(address)}&mode=d")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.google.android.apps.maps") }
            if (intent.resolveActivity(context.packageManager) != null) context.startActivity(intent)
            else context.startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://maps.google.com/?q=${Uri.encode(address)}")))
        }
    }
}
