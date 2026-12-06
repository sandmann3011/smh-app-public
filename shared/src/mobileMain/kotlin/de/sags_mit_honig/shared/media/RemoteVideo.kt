package de.sags_mit_honig.shared.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Video von unserem Server (mit Sitzungs-Cookie): Vorschau mit Abspiel-Knopf,
 * bei Tippen Wiedergabe. Android: Download + VideoView mit Vorschaubild;
 * iOS: Wiedergabe im System-Player über WKWebView.
 */
@Composable
expect fun RemoteVideo(url: String, fileName: String, modifier: Modifier = Modifier)
