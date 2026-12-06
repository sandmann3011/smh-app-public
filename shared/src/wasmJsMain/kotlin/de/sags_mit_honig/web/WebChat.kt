package de.sags_mit_honig.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.ui.withLinks
import de.sags_mit_honig.shared.e2e.ChatBackup
import de.sags_mit_honig.shared.e2e.ChatSendStatus
import de.sags_mit_honig.shared.e2e.ChatTransport
import de.sags_mit_honig.shared.e2e.LoadedChat
import de.sags_mit_honig.shared.e2e.LoadedChatMessage
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.verein.PortalChat
import de.sags_mit_honig.shared.verein.VereinPortalRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.io.encoding.Base64

/**
 * Chatfenster im Dashboard: Ende-zu-Ende verschlüsselt über die gemeinsame Chat-Logik
 * (ChatTransport) und die Signal-Engine des Browsers. Lädt alle 5 Sekunden neu.
 */
@Composable
fun WebChatPane(chat: PortalChat, onChanged: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val direct = chat.type == "direct"
    var loaded by remember(chat.id) { mutableStateOf<LoadedChat?>(null) }
    var failed by remember(chat.id) { mutableStateOf(false) }
    var input by remember(chat.id) { mutableStateOf("") }
    var busy by remember(chat.id) { mutableStateOf(false) }
    var confirmPlain by remember(chat.id) { mutableStateOf<String?>(null) }
    var reload by remember(chat.id) { mutableStateOf(0) }
    var restoring by remember { mutableStateOf(false) }
    var showMembers by remember(chat.id) { mutableStateOf(false) }
    val scroll = rememberScrollState()

    LaunchedEffect(chat.id, reload) {
        while (true) {
            val result = ChatTransport.load(chat.id, direct)
            if (result != null) { loaded = result; failed = false } else if (loaded == null) failed = true
            delay(5_000)
        }
    }
    // Neue Nachrichten: nach unten scrollen
    LaunchedEffect(loaded?.messages?.lastOrNull()?.id) { scroll.animateScrollTo(scroll.maxValue) }

    fun send(text: String, allowPlaintext: Boolean) {
        val chatState = loaded ?: return
        busy = true
        scope.launch {
            val result = ChatTransport.send(
                chatId = chat.id, direct = direct, recipientUserId = chat.otherUserId,
                myUserId = UserSessionState.chatUserId, text = text,
                groupE2E = chatState.groupE2E, memberDevices = chatState.memberDevices,
                allowPlaintext = allowPlaintext,
            )
            when (result.status) {
                ChatSendStatus.SUCCESS -> { input = ""; reload++; onChanged() }
                ChatSendStatus.NEEDS_PLAINTEXT_CONFIRM -> confirmPlain = text
                ChatSendStatus.FAILED -> {}
            }
            busy = false
        }
    }

    fun attach() {
        pickBinaryFile { name, base64 ->
            busy = true
            scope.launch {
                val bytes = Base64.decode(base64)
                if (bytes.size <= 20 * 1024 * 1024 && VereinPortalRepository.uploadChatDatei(chat.id, name, bytes)) reload++
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Text(chat.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            // Unlesbare ältere Nachrichten: Verlauf aus der Chat-Sicherung holen
            val unreadable = loaded?.messages?.any {
                it.text == ChatTransport.TEXT_OTHER_DEVICE || it.text == ChatTransport.TEXT_NOT_DECRYPTABLE
            } == true
            if (unreadable) TextButton(onClick = { restoring = true }) { Text("Verlauf wiederherstellen") }
            if (!direct) IconButton(onClick = { showMembers = true }) { Icon(Icons.Default.Groups, "Mitglieder") }
            Icon(Icons.Default.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().height(380.dp).background(MaterialTheme.colorScheme.background, RoundedCornerShape(12.dp))) {
            val messages = loaded?.messages
            when {
                messages == null && failed -> Text("Chat konnte nicht geladen werden.", Modifier.align(Alignment.Center))
                messages == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                messages.isEmpty() -> Text("Noch keine Nachrichten.", Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    messages.forEach { Bubble(it) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = ::attach, enabled = !busy && loaded != null) { Icon(Icons.Default.AttachFile, "Anhang") }
            OutlinedTextField(value = input, onValueChange = { input = it }, placeholder = { Text("Nachricht …") },
                modifier = Modifier.weight(1f), maxLines = 4, enabled = loaded != null)
            if (busy) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            else Button(onClick = { send(input.trim(), allowPlaintext = false) },
                enabled = input.isNotBlank() && loaded != null && UserSessionState.chatUserId > 0) {
                Icon(Icons.Default.Send, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Senden")
            }
        }
    }

    if (showMembers) MembersDialog(chat, onDismiss = { showMembers = false })
    if (restoring) RestoreDialog(onDone = { restoring = false; reload++ }, onDismiss = { restoring = false })

    confirmPlain?.let { text ->
        AlertDialog(
            onDismissRequest = { confirmPlain = null },
            title = { Text("Keine Verschlüsselung möglich") },
            text = { Text("Der Empfänger hat noch keine Schlüssel (App noch nicht geöffnet). Die Nachricht würde unverschlüsselt übertragen. Trotzdem senden?") },
            confirmButton = { Button(onClick = { confirmPlain = null; send(text, allowPlaintext = true) }) { Text("Trotzdem senden") } },
            dismissButton = { TextButton(onClick = { confirmPlain = null }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun Bubble(m: LoadedChatMessage) {
    // Schloss-Emoji der Platzhaltertexte gibt es in der Web-Schrift nicht
    val text = m.text.removePrefix("🔒 ")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.isOwn) Alignment.End else Alignment.Start) {
        if (!m.isOwn) Text(m.senderName, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (m.isOwn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (text.isNotBlank()) {
                    val linkColor = MaterialTheme.colorScheme.primary
                    Text(remember(text, linkColor) { text.withLinks(linkColor) }, style = MaterialTheme.typography.bodyMedium)
                }
                m.attachmentName?.let { name ->
                    TextButton(onClick = { openServerUrl(VereinPortalRepository.chatDateiUrl(m.id)) },
                        contentPadding = PaddingValues(0.dp)) {
                        Icon(Icons.Default.AttachFile, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(name)
                    }
                }
                Text(deDate(m.createdAt), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.End))
            }
        }
    }
}

/** Passwort abfragen und die Chat-Sicherung wiederherstellen (das Web kennt es nach einem Neuladen nicht). */
@Composable
private fun RestoreDialog(onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ChatBackup.RestoreResult?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Verlauf wiederherstellen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ältere Nachrichten stammen aus der Zeit vor diesem Browser. Mit deinem Konto-Passwort holen wir sie aus deiner verschlüsselten Chat-Sicherung.",
                    style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Passwort") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), enabled = !busy,
                    modifier = Modifier.fillMaxWidth())
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                result?.let { Text(it.message, color = if (it.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (result?.ok == true) Button(onClick = onDone) { Text("Fertig") }
            else Button(onClick = {
                busy = true
                scope.launch {
                    result = ChatBackup.restore(UserSessionState.chatUserId, password)
                    // Passwort für spätere Sicherungen dieser Sitzung merken
                    if (result?.ok == true) ChatBackup.rememberSessionPassword(password)
                    busy = false
                }
            }, enabled = password.isNotBlank() && !busy) { Text("Wiederherstellen") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Schließen") } },
    )
}

/** Aktuelle Mitglieder eines Gruppenchats. */
@Composable
private fun MembersDialog(chat: PortalChat, onDismiss: () -> Unit) {
    var members by remember { mutableStateOf<List<Pair<String, Boolean>>?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(chat.id) { members = VereinPortalRepository.loadChatMitglieder(chat.id); loaded = true }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(members?.let { "Mitglieder (${it.size})" } ?: "Mitglieder") },
        text = {
            val list = members
            when {
                !loaded -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list == null -> Text("Mitgliederliste nicht verfügbar.")
                else -> Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    list.forEach { (name, creator) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(name, Modifier.weight(1f))
                            if (creator) Text("Gruppenersteller", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}
