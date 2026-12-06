package de.sags_mit_honig.shared.web

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Eingebettete Webansicht (Android: WebView, iOS: WKWebView) mit JavaScript.
 *
 * [onNavigate] wird vor jedem Seitenwechsel mit der Ziel-URL aufgerufen;
 * gibt es true zurück, übernimmt die App (Seite wird nicht geladen).
 */
@Composable
expect fun PlatformWebView(
    url: String,
    modifier: Modifier = Modifier,
    onNavigate: (url: String) -> Boolean = { false },
    onLoadingChange: (loading: Boolean) -> Unit = {},
)
