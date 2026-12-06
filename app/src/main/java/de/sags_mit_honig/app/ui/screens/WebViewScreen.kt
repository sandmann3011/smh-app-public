package de.sags_mit_honig.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.ui.components.SmhWebView

@Composable
fun WebViewScreen(
    title: String,
    url: String,
    onBack: () -> Unit,
    onLogout: () -> Unit = {},
    onBackDetected: (() -> Unit)? = null,
    enableZoom: Boolean = false,
    shareUrl: String? = null,
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            SmhTopBar(
                title           = title,
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    if (shareUrl != null) {
                        IconButton(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, title)
                                putExtra(Intent.EXTRA_TEXT, shareUrl)
                            }
                            context.startActivity(Intent.createChooser(intent, "Teilen"))
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Teilen",
                                tint = androidx.compose.material3.MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        SmhWebView(
            url             = url,
            modifier        = Modifier
                .fillMaxSize()
                .padding(padding),
            onLogout        = onLogout,
            onBackDetected  = onBackDetected ?: onBack,
            enableZoom      = enableZoom,
        )
    }
}