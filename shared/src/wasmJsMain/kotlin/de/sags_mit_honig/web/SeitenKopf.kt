package de.sags_mit_honig.web

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.browser.window

// ---------------------------------------------------------------------------
// Kopfzeile der Hauptseite sags-mit-honig.de, im Portal nachgebaut:
// grüner Streifen mit Telefon/E-Mail, darunter die Navigationsleiste.
// (Als HTML über dem Portal zeichnete Safari das Portal nicht.)
// ---------------------------------------------------------------------------

private val Gruen = Color(0xFF82AE46)
private val LeisteGrau = Color(0xFFF7F6F2)
private val LinkGrau = Color(0x80000000)
private val Marke = Color(0xE6000000)

private class NavLink(val text: String, val ziel: String, val aktiv: Boolean = false)

private val LINKS = listOf(
    NavLink("Shop", "/shop"),
    NavLink("Bienenpatenschaft", "/patenschaft"),
    NavLink("Vereinsportal", "/web/", aktiv = true),
)

private fun oeffne(ziel: String) { window.location.href = ziel }

/** Inhalt mittig mit der Breite des Bootstrap-„container“ der Hauptseite. */
@Composable
private fun Behaelter(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 1140.dp).fillMaxWidth().padding(horizontal = 15.dp)) { content() }
    }
}

@Composable
private fun StreifenEintrag(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(12.dp), tint = Color.White)
        Text(text.uppercase(), color = Color.White, fontSize = 11.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun LinkText(link: NavLink, modifier: Modifier = Modifier) {
    Text(
        link.text,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).clickable { oeffne(link.ziel) }.padding(horizontal = 10.dp, vertical = 8.dp),
        color = if (link.aktiv) Gruen else LinkGrau,
        fontSize = 13.sp,
        fontWeight = if (link.aktiv) FontWeight.Medium else FontWeight.Normal,
    )
}

@Composable
internal fun SeitenKopf() {
    var menueOffen by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val breit = maxWidth >= 992.dp      // wie navbar-expand-lg
        val mittel = maxWidth >= 768.dp
        Column(Modifier.fillMaxWidth()) {
            // Grüner Streifen
            Box(Modifier.fillMaxWidth().background(Gruen).padding(vertical = 6.dp)) {
                Behaelter {
                    if (mittel) Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                        StreifenEintrag(Icons.Default.Phone, "+49 8222 965425")
                        StreifenEintrag(Icons.AutoMirrored.Filled.Send, "info@sags-mit-honig.de")
                    } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StreifenEintrag(Icons.Default.Phone, "+49 8222 965425")
                        StreifenEintrag(Icons.AutoMirrored.Filled.Send, "info@sags-mit-honig.de")
                    }
                }
            }
            // Navigationsleiste
            Box(Modifier.fillMaxWidth().background(LeisteGrau).padding(vertical = 8.dp)) {
                Behaelter {
                    Column {
                        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("SAGS-MIT-HONIG.DE", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Marke,
                                modifier = Modifier.clickable { oeffne("/") }.padding(end = 16.dp))
                            if (breit) {
                                LINKS.forEach { LinkText(it) }
                                Spacer(Modifier.weight(1f))
                            } else {
                                Row(
                                    Modifier.clip(RoundedCornerShape(4.dp))
                                        .border(1.dp, Color(0x1A000000), RoundedCornerShape(4.dp))
                                        .clickable { menueOffen = !menueOffen }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Default.Menu, null, Modifier.size(18.dp), tint = LinkGrau)
                                    Text("Menü", color = LinkGrau, fontSize = 16.sp)
                                }
                                Spacer(Modifier.weight(1f))
                            }
                            IconButton(onClick = { oeffne("/cart") }) {
                                Icon(Icons.Default.ShoppingCart, "Warenkorb", Modifier.size(18.dp), tint = Gruen)
                            }
                        }
                        AnimatedVisibility(!breit && menueOffen) {
                            Column(Modifier.fillMaxWidth().padding(top = 4.dp)) { LINKS.forEach { LinkText(it) } }
                        }
                    }
                }
            }
        }
    }
}
