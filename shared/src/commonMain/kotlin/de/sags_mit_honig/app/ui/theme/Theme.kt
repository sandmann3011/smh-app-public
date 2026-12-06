package de.sags_mit_honig.app.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme

// ---------------------------------------------------------------------------
// Brand palette – amber honey tones
// ---------------------------------------------------------------------------
val AmberPrimary      = Color(0xFFC8920A)
val AmberDark         = Color(0xFFA57208)
val AmberLight        = Color(0xFFF5E6C0)
val AmberOnPrimary    = Color(0xFFFFFFFF)
val BackgroundLight   = Color(0xFFFFFDF7)
val BackgroundDark    = Color(0xFF111008)
val SurfaceDark       = Color(0xFF1C1B1F)

private val LightColors = lightColorScheme(
    primary            = AmberPrimary,
    onPrimary          = AmberOnPrimary,
    primaryContainer   = AmberLight,
    onPrimaryContainer = Color(0xFF3D2000),
    secondary          = Color(0xFF8C6D2F),
    onSecondary        = Color(0xFFFFFFFF),
    background         = BackgroundLight,
    onBackground       = Color(0xFF1C1B1F),
    surface            = Color(0xFFFFFFFF),
    onSurface          = Color(0xFF1C1B1F),
    error              = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary            = Color(0xFFE8AA2A),
    onPrimary          = Color(0xFF3D2000),
    primaryContainer   = AmberDark,
    onPrimaryContainer = AmberLight,
    secondary          = Color(0xFFD0B074),
    onSecondary        = Color(0xFF3E2C00),
    background         = BackgroundDark,
    onBackground       = Color(0xFFE6E1E5),
    surface            = SurfaceDark,
    onSurface          = Color(0xFFE6E1E5),
    error              = Color(0xFFF2B8B5),
)

@Composable
fun SagsMitHonigTheme(
    darkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography  = Typography,
    ) {
        // Über jeder Tastatur: Leiste zum Ausblenden (gilt für alle Eingabefelder der App)
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            content()
            TastaturAusblendenLeiste(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
        }
    }
}

/** Schmale Leiste direkt über der Bildschirmtastatur mit „Tastatur ausblenden“; nur sichtbar, solange die Tastatur offen ist. */
@Composable
private fun TastaturAusblendenLeiste(modifier: androidx.compose.ui.Modifier) {
    val dichte = androidx.compose.ui.platform.LocalDensity.current
    val imeUnten = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(dichte)
    if (imeUnten <= 0) return
    val fokus = androidx.compose.ui.platform.LocalFocusManager.current
    val tastatur = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxWidth().padding(bottom = with(dichte) { imeUnten.toDp() }),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 2.dp,
    ) {
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
            androidx.compose.material3.TextButton(onClick = { fokus.clearFocus(); tastatur?.hide() }) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.KeyboardHide, contentDescription = null,
                    modifier = androidx.compose.ui.Modifier.size(18.dp))
                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.width(6.dp))
                androidx.compose.material3.Text("Tastatur ausblenden")
            }
        }
    }
}
