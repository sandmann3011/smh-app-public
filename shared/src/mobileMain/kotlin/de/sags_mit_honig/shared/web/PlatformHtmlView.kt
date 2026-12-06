package de.sags_mit_honig.shared.web

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Zeigt fertiges HTML an (ohne JavaScript), relative Links/Bilder gegen [baseUrl]. */
@Composable
expect fun PlatformHtmlView(html: String, baseUrl: String, modifier: Modifier = Modifier)
