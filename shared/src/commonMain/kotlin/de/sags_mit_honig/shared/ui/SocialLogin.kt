package de.sags_mit_honig.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.shared.auth.*
import kotlinx.coroutines.launch

// Knöpfe „Mit Apple/Google anmelden“ und der einmalige Profil-Schritt danach.
// Erscheinen erst, wenn der Server die Anbieter eingerichtet hat.

private fun logo(breite: Float, hoehe: Float, name: String, vararg teile: Pair<Color, String>): ImageVector {
    val b = ImageVector.Builder(name, 18.dp, 18.dp, breite, hoehe)
    teile.forEach { (farbe, daten) ->
        b.addPath(pathData = addPathNodes(daten), fill = SolidColor(farbe))
    }
    return b.build()
}

private val AppleLogo by lazy {
    logo(814f, 1000f, "apple", Color.White to
        "M788 340c-6 4-108 62-108 190 0 148 130 200 134 202-1 3-21 72-69 142-43 62-88 124-156 124s-86-40-165-40c-77 0-104 41-166 41s-106-57-156-127C45 790 0 667 0 550c0-188 122-288 243-288 64 0 117 42 157 42 38 0 98-45 171-45 28 0 128 3 217 81zM554 165c31-37 53-88 53-139 0-7-1-14-2-20-50 2-110 34-146 76-28 32-54 83-54 135 0 8 1 16 2 18 3 1 8 1 13 1 45 0 102-30 134-71z")
}

private val GoogleLogo by lazy {
    logo(48f, 48f, "google",
        Color(0xFFEA4335) to "M24 9.5c3.5 0 6.7 1.2 9.2 3.6l6.9-6.9C35.900 2.400 30.500 0 24 0 14.600 0 6.500 5.400 2.600 13.200l8 6.200C12.500 13.700 17.800 9.500 24 9.500z",
        Color(0xFF4285F4) to "M46.500 24.500c0-1.600-.1-3.100-.4-4.500H24v9h12.700c-.5 3-2.200 5.500-4.700 7.200l7.700 6c4.500-4.200 6.800-10.300 6.800-17.700z",
        Color(0xFFFBBC05) to "M10.600 28.600A14.500 14.500 0 0 1 9.800 24c0-1.600.3-3.100.8-4.600l-8-6.200A24 24 0 0 0 0 24c0 3.900.9 7.500 2.600 10.800l8-6.200z",
        Color(0xFF34A853) to "M24 48c6.500 0 11.900-2.100 15.900-5.800l-7.700-6c-2.100 1.400-4.900 2.300-8.200 2.300-6.200 0-11.500-4.200-13.400-9.900l-8 6.200C6.500 42.600 14.600 48 24 48z",
    )
}

/**
 * Knöpfe samt Ablauf bis zum fertigen Konto: [onAngemeldet] bekommt das Ergebnis, sobald auch der
 * Profil-Schritt erledigt ist. Sind keine Anbieter eingerichtet, erscheint nichts.
 */
@Composable
fun SocialLoginKnoepfe(onAngemeldet: (SocialErgebnis) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val plattform = SocialAuth.plattform ?: return
    var verfuegbar by remember { mutableStateOf<SocialVerfuegbar?>(null) }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var profilOffen by remember { mutableStateOf<SocialErgebnis?>(null) }

    LaunchedEffect(Unit) { verfuegbar = SocialAuth.verfuegbar() }

    fun weiter(e: SocialErgebnis) {
        when {
            e.fehler != null -> fehler = e.fehler
            !e.profilVollstaendig -> profilOffen = e
            else -> onAngemeldet(e)
        }
    }

    // Rückkehr aus dem Browser (Apple auf Android, Google auf iOS)
    val browser = SocialAuth.browserErgebnis
    LaunchedEffect(browser) {
        if (browser != null) { SocialAuth.browserErgebnis = null; weiter(browser) }
    }

    fun start(anbieter: SocialAnbieter, nativ: Boolean) {
        fehler = null
        if (!nativ) { plattform.browserAnmeldung(anbieter); return }
        busy = true
        scope.launch {
            val e = SocialAuth.nativAnmelden(anbieter, verfuegbar?.googleWebClientId.orEmpty())
            busy = false
            if (e != null) weiter(e)
        }
    }

    profilOffen?.let { e ->
        ProfilSchrittDialog(e) { profilOffen = null; onAngemeldet(e.copy(profilVollstaendig = true)) }
    }

    val v = verfuegbar ?: return
    if (!v.apple && !v.google) return
    val gesperrt = busy || SocialAuth.browserLaeuft

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (v.apple) Button(
            onClick = { start(SocialAnbieter.APPLE, plattform.appleNativ) }, enabled = !gesperrt,
            colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Image(AppleLogo, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Mit Apple anmelden")
        }
        if (v.google) OutlinedButton(
            onClick = { start(SocialAnbieter.GOOGLE, plattform.googleNativ) }, enabled = !gesperrt,
            colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = Color(0xFF1F1F1F)),
            border = BorderStroke(1.dp, Color(0xFF747775)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Image(GoogleLogo, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Mit Google anmelden")
        }
        if (gesperrt) LinearProgressIndicator(Modifier.fillMaxWidth())
        fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)) {
            HorizontalDivider(Modifier.weight(1f))
            Text("oder mit E-Mail", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 10.dp))
            HorizontalDivider(Modifier.weight(1f))
        }
    }
}

/** Nur bei der Erstanmeldung: Name prüfen, PLZ optional, AGB und Datenschutz. */
@Composable
private fun ProfilSchrittDialog(e: SocialErgebnis, onFertig: () -> Unit) {
    val scope = rememberCoroutineScope()
    var vorname by remember { mutableStateOf(e.vorname) }
    var nachname by remember { mutableStateOf(e.nachname) }
    var plz by remember { mutableStateOf("") }
    var zugestimmt by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Fast geschafft") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Willkommen! Wir brauchen nur noch das Nötigste. Die Lieferadresse fragen wir erst bei der ersten Bestellung ab.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(vorname, { vorname = it }, label = { Text("Vorname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(nachname, { nachname = it }, label = { Text("Nachname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(plz, { neu -> plz = neu.filter { it.isDigit() }.take(5) }, label = { Text("PLZ (optional)") },
                    supportingText = { Text("Für Imker in deiner Nähe") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().clickable { zugestimmt = !zugestimmt }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(zugestimmt, { zugestimmt = it })
                    Text("Ich akzeptiere die AGB und die Datenschutzhinweise.", style = MaterialTheme.typography.bodySmall)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = vorname.isNotBlank() && nachname.isNotBlank() && zugestimmt && !busy, onClick = {
                busy = true; fehler = null
                scope.launch {
                    fehler = SocialAuth.profilSpeichern(vorname.trim(), nachname.trim(), plz)
                    busy = false
                    if (fehler == null) onFertig()
                }
            }) { Text("Loslegen") }
        },
    )
}
