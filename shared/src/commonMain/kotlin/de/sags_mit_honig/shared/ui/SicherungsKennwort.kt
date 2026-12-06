package de.sags_mit_honig.shared.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.shared.auth.SocialAuth
import de.sags_mit_honig.shared.e2e.ChatBackup
import kotlinx.coroutines.launch

// Sicherungs-Kennwort für Konten ohne Passwort (Anmeldung mit Google/Apple): Der Schlüssel der
// Chat-Sicherung lässt sich dort nicht aus dem Kontopasswort ableiten.

/**
 * Prüft beim ersten Aufruf der Chats, ob ein Sicherungs-Kennwort fehlt, und fragt dann danach:
 * neu einrichten oder – wenn es schon eine Sicherung gibt – das vorhandene eingeben.
 */
@Composable
fun SicherungsKennwortAbfrage(userId: Int) {
    // Konto mit Passwort (z. B. über den Shop oder Google angemeldet): Sein Passwort ist der Schlüssel,
    // ein abweichendes Kennwort würde seine anderen Geräte von der Sicherung aussperren.
    var modus by remember(userId) { mutableStateOf<SicherungsModus?>(null) }
    LaunchedEffect(userId) {
        if (userId > 0 && ChatBackup.kennwortFehlt(userId)) modus = when {
            SocialAuth.kontoHatPasswort() -> SicherungsModus.KONTOPASSWORT
            ChatBackup.sicherungVorhanden() -> SicherungsModus.VORHANDEN
            else -> SicherungsModus.NEU
        }
    }
    val m = modus ?: return
    SicherungsKennwortDialog(
        titel = if (m == SicherungsModus.NEU) "Chat-Sicherung einrichten" else "Chat-Sicherung öffnen",
        hinweis = when (m) {
            SicherungsModus.NEU -> "Deine Chats sind verschlüsselt. Mit einem Sicherungs-Kennwort kannst du sie auch auf einem neuen Gerät lesen. Wir kennen es nicht und können es nicht wiederherstellen."
            SicherungsModus.VORHANDEN -> "Für dein Konto gibt es schon eine Chat-Sicherung. Gib dein Sicherungs-Kennwort ein, um deinen Verlauf auf diesem Gerät zu lesen."
            SicherungsModus.KONTOPASSWORT -> "Deine Chat-Sicherung ist mit deinem Konto-Passwort geschützt. Gib es einmal ein, damit sie auf diesem Gerät läuft."
        },
        feldName = if (m == SicherungsModus.KONTOPASSWORT) "Konto-Passwort" else "Sicherungs-Kennwort",
        vorschlagen = m == SicherungsModus.NEU,
        bestaetigen = if (m == SicherungsModus.NEU) "Sicherung einrichten" else "Öffnen",
        onAbbruch = { ChatBackup.spaeterGewaehlt = true; modus = null },
        onSpeichern = { kennwort ->
            when {
                m == SicherungsModus.KONTOPASSWORT && !SocialAuth.passwortPruefen(kennwort) -> "Das Passwort stimmt nicht."
                ChatBackup.kennwortEinrichten(userId, kennwort) -> null
                else -> "Das Kennwort passt nicht oder der Server ist nicht erreichbar."
            }
        },
        onFertig = { modus = null },
    )
}

private enum class SicherungsModus { NEU, VORHANDEN, KONTOPASSWORT }

/** Eingabe mit „Starkes Kennwort vorschlagen“. [onSpeichern] liefert null oder den Fehlertext. */
@Composable
fun SicherungsKennwortDialog(
    titel: String,
    hinweis: String,
    feldName: String = "Sicherungs-Kennwort",
    vorschlagen: Boolean,
    bestaetigen: String,
    onAbbruch: () -> Unit,
    onSpeichern: suspend (String) -> String?,
    onFertig: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var kennwort by remember { mutableStateOf("") }
    var sichtbar by remember { mutableStateOf(false) }
    var kopiert by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    val zuKurz = vorschlagen && kennwort.isNotEmpty() && kennwort.length < 10

    AlertDialog(
        onDismissRequest = { if (!busy) onAbbruch() },
        title = { Text(titel) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(hinweis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (vorschlagen) OutlinedButton(onClick = {
                    kennwort = ChatBackup.kennwortVorschlag(); sichtbar = true; kopiert = false; fehler = null
                }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AutoFixHigh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text("Starkes Kennwort vorschlagen")
                }
                OutlinedTextField(
                    kennwort, { kennwort = it; fehler = null; kopiert = false },
                    label = { Text(feldName) }, singleLine = true,
                    visualTransformation = if (sichtbar) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { sichtbar = !sichtbar }) {
                                Icon(if (sichtbar) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Anzeigen")
                            }
                            if (vorschlagen && kennwort.isNotEmpty()) IconButton(onClick = {
                                clipboard.setText(AnnotatedString(kennwort)); kopiert = true
                            }) { Icon(Icons.Default.ContentCopy, "Kopieren") }
                        }
                    },
                    isError = zuKurz,
                    supportingText = when {
                        zuKurz -> ({ Text("Mindestens 10 Zeichen") })
                        kopiert -> ({ Text("Kopiert") })
                        else -> null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (vorschlagen) Text("Speichere es im Passwort-Manager deines Geräts oder notiere es dir.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = kennwort.isNotBlank() && !zuKurz && !busy, onClick = {
                busy = true; fehler = null
                scope.launch {
                    fehler = onSpeichern(kennwort)
                    busy = false
                    if (fehler == null) onFertig()
                }
            }) { Text(bestaetigen) }
        },
        dismissButton = { TextButton(onClick = onAbbruch, enabled = !busy) { Text("Später") } },
    )
}
