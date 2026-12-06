package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.launch

private const val WEBDAV_API = "https://www.sags-mit-honig.de/index.php/smh-app/verein/webdav"

private class WebdavZugang(
    val eingerichtet: Boolean,
    val adresse: String,
    val benutzer: String,
    val benutzerKurz: String,
    val passwort: String?,
)

private fun parseZugang(text: String): WebdavZugang {
    val j = JSONObject(text)
    val fehler = j.optString("error", "")
    if (fehler.isNotBlank() && fehler != "null") throw Exception(fehler)
    return WebdavZugang(
        j.optBoolean("eingerichtet", false), j.optString("adresse"), j.optString("benutzer"),
        j.optString("benutzerKurz"), j.optString("passwort", "").takeIf { it.isNotBlank() && it != "null" },
    )
}

/** WebDAV-Zugangsdaten des Vereins anzeigen und (neu) erzeugen – nur für das Vereinskonto. */
@Composable
fun VereinWebdavScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var zugang by remember { mutableStateOf<WebdavZugang?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var laedt by remember { mutableStateOf(true) }
    var erzeugt by remember { mutableStateOf(false) }
    var frageNeu by remember { mutableStateOf(false) }
    var kopiert by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try { zugang = parseZugang(SmhApi.get(WEBDAV_API).body) } catch (e: Exception) { fehler = e.message ?: "Keine Verbindung zum Server." }
        laedt = false
    }

    fun neuErzeugen() {
        scope.launch {
            erzeugt = true; fehler = null
            try { zugang = parseZugang(SmhApi.postJson(WEBDAV_API, """{"action":"neu"}""").body) }
            catch (e: Exception) { fehler = e.message ?: "Keine Verbindung zum Server." }
            erzeugt = false
        }
    }

    if (frageNeu) {
        AlertDialog(
            onDismissRequest = { frageNeu = false },
            title = { Text("Neues Passwort erzeugen?") },
            text = { Text("Das bisherige WebDAV-Passwort funktioniert danach nicht mehr. Alle verbundenen Laufwerke müssen mit dem neuen Passwort neu angemeldet werden.") },
            confirmButton = { Button(onClick = { frageNeu = false; neuErzeugen() }) { Text("Neu erzeugen") } },
            dismissButton = { TextButton(onClick = { frageNeu = false }) { Text("Abbrechen") } },
        )
    }

    @Composable
    fun Zeile(label: String, wert: String, mono: Boolean = false) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(wert, style = MaterialTheme.typography.bodyMedium,
                    fontFamily = if (mono) FontFamily.Monospace else null, fontWeight = if (mono) FontWeight.Bold else null)
            }
            IconButton(onClick = { clipboard.setText(AnnotatedString(wert)); kopiert = "$label kopiert" }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "$label kopieren")
            }
        }
    }

    Scaffold(topBar = { SmhTopBar(title = "WebDAV-Zugangsdaten", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (laedt) { CircularProgressIndicator(); return@Column }
            fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val z = zugang ?: return@Column
            Text("Mit WebDAV bindest du die Vereinsdateien als Netzlaufwerk ein (Windows-Explorer, Mac-Finder, Office). " +
                "Die Dateien liegen verschlüsselt auf dem Server.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Zeile("Adresse", z.adresse)
                    Zeile("Benutzername", z.benutzer)
                    Zeile("Benutzername (Windows-Explorer)", z.benutzerKurz)
                    if (z.passwort != null) {
                        Zeile("Passwort", z.passwort, mono = true)
                        Text("Bitte jetzt notieren: Das Passwort wird aus Sicherheitsgründen nur einmal angezeigt.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else if (z.eingerichtet) {
                        Text("Passwort", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Steht in der Freischaltungs-Mail des Vereins. Es wird nur verschlüsselt gespeichert und kann nicht angezeigt werden – bei Bedarf ein neues erzeugen.",
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Für diesen Verein ist noch kein WebDAV-Zugang eingerichtet.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            kopiert?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }

            Button(
                onClick = { if (z.eingerichtet) frageNeu = true else neuErzeugen() },
                enabled = !erzeugt, modifier = Modifier.fillMaxWidth(),
            ) {
                if (erzeugt) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (z.eingerichtet) "Neues Passwort erzeugen" else "WebDAV-Zugang einrichten")
            }

            Text("So verbindest du das Laufwerk", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                "Windows: Explorer → „Dieser PC“ → „Netzlaufwerk verbinden“ → Adresse eintragen, mit dem Windows-Benutzernamen anmelden.\n" +
                "Mac: Finder → „Gehe zu“ → „Mit Server verbinden“ → Adresse eintragen.\n" +
                "Smartphone: z. B. „FE File Explorer“ oder „Solid Explorer“ → WebDAV hinzufügen.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
