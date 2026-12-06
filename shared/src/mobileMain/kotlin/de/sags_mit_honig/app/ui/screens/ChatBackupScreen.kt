package de.sags_mit_honig.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.utils.UserRoleLoader
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.e2e.ChatBackup
import de.sags_mit_honig.shared.ui.SicherungsKennwortDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Konto-Einstellung „Chat-Sicherung“ (Android und iOS); Logik in ChatBackup.

@Composable
fun ChatBackupScreen(onBack: () -> Unit) {
    val scope   = rememberCoroutineScope()
    // chatUserId ist nur gesetzt, wenn diese Session bereits eingeloggt ist oder schon einen
    // Chat geöffnet hat - wird hier zur Sicherheit selbst nachgeladen, sonst schlägt jede
    // Aktion auf diesem Screen mit userId=0 fehl.
    var userId by remember { mutableStateOf(UserSessionState.chatUserId) }
    var resolvingUserId by remember { mutableStateOf(userId <= 0) }

    LaunchedEffect(Unit) {
        if (UserSessionState.chatUserId <= 0) {
            UserRoleLoader.getRole()
            userId = UserSessionState.chatUserId
        }
        resolvingUserId = false
    }

    var enabled  by remember(userId) { mutableStateOf(ChatBackup.isEnabled(userId)) }
    var busy     by remember { mutableStateOf(false) }
    var showOffConfirm by remember { mutableStateOf(false) }
    var msg      by remember { mutableStateOf<String?>(null) }

    var manualRunning by remember { mutableStateOf(false) }
    val fillProgress   = remember { Animatable(0f) }

    fun applyEnabled(newValue: Boolean) {
        scope.launch {
            busy = true
            ChatBackup.setEnabled(userId, newValue)
            busy = false
            enabled = newValue
            msg = if (newValue) "Chat-Sicherung aktiviert" else "Chat-Sicherung deaktiviert und gelöscht"
        }
    }

    fun runManualBackup() {
        scope.launch {
            manualRunning = true
            fillProgress.snapTo(0f)
            // Kein echter Fortschritt messbar (ein einzelner Request) - langsam Richtung 90%
            // "kriechen" lassen, solange der Request läuft, dann beim tatsächlichen Ergebnis
            // zügig auf 100% springen. Läuft der Request länger als die Animation, bleibt die
            // Füllung einfach bei 90% stehen, bis das Ergebnis da ist.
            val creep = launch { fillProgress.animateTo(0.9f, tween(4000, easing = LinearEasing)) }
            val ok = ChatBackup.backupNowAwait(userId)
            creep.cancel()
            fillProgress.animateTo(1f, tween(250))
            msg = if (ok) "Chat-Sicherung aktualisiert" else "Fehler bei der Sicherung"
            delay(600)
            manualRunning = false
            fillProgress.snapTo(0f)
        }
    }

    if (showOffConfirm) {
        AlertDialog(
            onDismissRequest = { showOffConfirm = false },
            title = { Text("Chat-Sicherung deaktivieren?") },
            text  = { Text("Die vorhandene verschlüsselte Sicherung deines Chatverlaufs wird vom Server gelöscht und nicht mehr automatisch aktualisiert. Bei einem künftigen Gerätewechsel steht dann kein bisheriger Verlauf mehr zur Wiederherstellung zur Verfügung.") },
            confirmButton = {
                Button(
                    colors  = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { showOffConfirm = false; applyEnabled(false) },
                ) { Text("Deaktivieren") }
            },
            dismissButton = { TextButton(onClick = { showOffConfirm = false }) { Text("Abbrechen") } },
        )
    }

    AccountFormScreen("Chat-Sicherung", onBack, false, busy, msg) {
        if (ChatBackup.kennwortVeraltet) {
            KennwortVeraltetKarte(userId) { msg = it }
            Spacer(Modifier.height(20.dp))
        }
        Text(
            "Damit du deinen Vereinschat bei einem Gerätewechsel nicht verlierst, wird der bereits entschlüsselte Nachrichtenverlauf automatisch verschlüsselt auf unserem Server hinterlegt. Der Schlüssel dafür wird aus deinem " +
                (if (ChatBackup.nutztSicherungsKennwort()) "Sicherungs-Kennwort" else "Account-Passwort") +
                " abgeleitet – wir selbst können den Verlauf damit nicht einsehen.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (ChatBackup.nutztSicherungsKennwort() && ChatBackup.kennwort(userId).isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            SicherungsKennwortVerwalten(userId) { msg = it }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            modifier              = Modifier.fillMaxWidth(),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Automatische Chat-Sicherung", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (enabled) "Aktiv" else "Deaktiviert",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked  = enabled,
                enabled  = !busy && !resolvingUserId,
                onCheckedChange = { newValue ->
                    if (newValue) applyEnabled(true) else showOffConfirm = true
                },
            )
        }
        Spacer(Modifier.height(16.dp))
        val buttonShape = RoundedCornerShape(50)
        val canRunManual = enabled && !busy && !manualRunning && !resolvingUserId
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(buttonShape)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 1f else 0.4f),
                    shape = buttonShape,
                )
                .clickable(enabled = canRunManual) { runManualBackup() },
        ) {
            // Füllstand von links nach rechts, wächst während des Uploads bis 100%.
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fillProgress.value.coerceIn(0f, 1f))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), buttonShape),
            )
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (manualRunning) "Sichern läuft…" else "Jetzt sichern",
                    color = if (enabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
    }
}


/**
 * Die Sicherung lässt sich mit dem aktuellen Kennwort nicht öffnen: altes Kennwort eingeben und
 * umschlüsseln – oder die Sicherung durch den Verlauf dieses Geräts ersetzen.
 */
@Composable
private fun KennwortVeraltetKarte(userId: Int, onMeldung: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var altes by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var ersetzenFragen by remember { mutableStateOf(false) }

    fun wechseln(ueberschreiben: Boolean) {
        busy = true; fehler = null
        scope.launch {
            // Sicherungs-Kennwort auf anderem Gerät geändert: das neue übernehmen. Kontopasswort
            // geändert: mit dem alten öffnen und aufs aktuelle umschlüsseln.
            val ok = if (ChatBackup.nutztSicherungsKennwort() && !ueberschreiben) ChatBackup.kennwortEinrichten(userId, altes)
                     else ChatBackup.kennwortWechseln(userId, altes, ChatBackup.kennwort(userId), ueberschreiben)
            busy = false
            if (ok) onMeldung("Chat-Sicherung wieder aktiv") else fehler = "Das hat nicht geklappt. Prüfe das Kennwort und die Verbindung."
        }
    }

    if (ersetzenFragen) AlertDialog(
        onDismissRequest = { ersetzenFragen = false },
        title = { Text("Sicherung ersetzen?") },
        text = { Text("Die Sicherung auf dem Server wird durch den Verlauf dieses Geräts ersetzt. Nachrichten, die nur in der alten Sicherung stehen, sind danach nicht mehr wiederherstellbar.") },
        confirmButton = {
            Button(colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = { ersetzenFragen = false; wechseln(true) }) { Text("Ersetzen") }
        },
        dismissButton = { TextButton(onClick = { ersetzenFragen = false }) { Text("Abbrechen") } },
    )

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sicherung pausiert", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer)
            Text(if (ChatBackup.nutztSicherungsKennwort())
                    "Das Sicherungs-Kennwort wurde auf einem anderen Gerät geändert. Damit nichts verloren geht, wird gerade nichts hochgeladen. Gib das neue Kennwort ein."
                else "Die Sicherung wurde mit einem anderen Kennwort verschlüsselt, z. B. weil dein Passwort geändert wurde. Damit nichts verloren geht, wird gerade nichts hochgeladen. Gib das bisherige Passwort ein.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
            OutlinedTextField(altes, { altes = it }, label = { Text(if (ChatBackup.nutztSicherungsKennwort()) "Neues Sicherungs-Kennwort" else "Bisheriges Passwort") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            fehler?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { wechseln(false) }, enabled = altes.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Sicherung fortsetzen")
            }
            TextButton(onClick = { ersetzenFragen = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Kennwort vergessen – Sicherung ersetzen")
            }
        }
    }
}

/** Sicherungs-Kennwort anzeigen und ändern, jeweils nach Face ID, Gerätecode oder Fingerabdruck. */
@Composable
private fun SicherungsKennwortVerwalten(userId: Int, onMeldung: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var anzeigen by remember { mutableStateOf(false) }
    var aendern by remember { mutableStateOf(false) }

    fun nachEntsperren(aktion: () -> Unit) {
        scope.launch { if (ChatBackup.geraetEntsperren()) aktion() }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { nachEntsperren { anzeigen = true } }, modifier = Modifier.weight(1f)) { Text("Kennwort anzeigen") }
        OutlinedButton(onClick = { nachEntsperren { aendern = true } }, modifier = Modifier.weight(1f)) { Text("Kennwort ändern") }
    }

    if (anzeigen) AlertDialog(
        onDismissRequest = { anzeigen = false },
        title = { Text("Sicherungs-Kennwort") },
        text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(ChatBackup.kennwort(userId)) } },
        confirmButton = { TextButton(onClick = { anzeigen = false }) { Text("Schließen") } },
    )
    if (aendern) SicherungsKennwortDialog(
        titel = "Kennwort ändern",
        hinweis = "Deine Sicherung wird mit dem neuen Kennwort neu verschlüsselt. Auf anderen Geräten musst du es danach einmal eingeben.",
        vorschlagen = true,
        bestaetigen = "Ändern",
        onAbbruch = { aendern = false },
        onSpeichern = { neu ->
            if (ChatBackup.sicherungsKennwortAendern(userId, neu)) null
            else "Das hat nicht geklappt. Prüfe die Verbindung und versuche es noch einmal."
        },
        onFertig = { aendern = false; onMeldung("Kennwort geändert") },
    )
}
