package de.sags_mit_honig.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.sags_mit_honig.shared.web.PlatformWebView
import io.ktor.http.Url
import de.sags_mit_honig.app.ui.components.SmhTopBar

@Composable
fun PayPalApprovalScreen(
    approveUrl: String,
    onApproved: (token: String) -> Unit,
    onCancelled: () -> Unit,
) {
    var isLoading by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "PayPal-Freigabe",
                canNavigateBack = true,
                onNavigateBack  = onCancelled,
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            PlatformWebView(
                url             = approveUrl,
                modifier        = Modifier.fillMaxSize(),
                onLoadingChange = { isLoading = it },
                onNavigate      = { url ->
                    when {
                        url.contains("paymentComplete") || url.contains("return_url") -> {
                            val token = try { Url(url).parameters["token"] } catch (_: Exception) { null } ?: ""
                            if (token.isNotBlank()) onApproved(token) else onCancelled()
                            true
                        }
                        url.contains("/cart") && !url.contains("paypal") -> {
                            onCancelled()
                            true
                        }
                        else -> false
                    }
                },
            )

            AnimatedVisibility(
                visible  = isLoading,
                enter    = fadeIn(),
                exit     = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color    = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
