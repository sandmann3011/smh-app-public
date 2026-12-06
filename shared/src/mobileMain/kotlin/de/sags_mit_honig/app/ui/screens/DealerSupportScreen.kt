package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.media.PickedFile
import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.SupportRepository
import de.sags_mit_honig.app.utils.SupportTicket
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealerSupportScreen(onBack: () -> Unit) {
    val scope         = rememberCoroutineScope()
    val context       = LocalContext.current
    var tickets       by remember { mutableStateOf<List<SupportTicket>>(emptyList()) }
    var loading       by remember { mutableStateOf(true) }
    var openTicketId  by remember { mutableStateOf<Int?>(null) }
    var showNewDialog by remember { mutableStateOf(false) }

    fun reload() { scope.launch { loading = true; tickets = SupportRepository.getMyTickets(); loading = false } }
    LaunchedEffect(Unit) { reload() }

    openTicketId?.let { tid ->
        SupportChatScreen(ticketId = tid, isAdmin = false, onBack = { openTicketId = null; reload() })
        return
    }

    if (showNewDialog) {
        NewTicketDialog(
            onDismiss = { showNewDialog = false },
            onCreate  = { subject, message, file ->
                scope.launch {
                    val id = SupportRepository.createTicket(subject, message.ifBlank { "Dateianhang" })
                    showNewDialog = false
                    if (id != null) {
                        // Upload file and send it as second message (if file was selected)
                        if (file != null) {
                            run {
                                val fileName = file.fileName
                                val uploaded = SupportRepository.uploadFile(id, file.fileName, file.mimeType, de.sags_mit_honig.shared.compat.ByteArrayInputStream(file.bytes))
                                if (uploaded != null) {
                                    // If the initial message was just a placeholder, send file only
                                    val attachMsg = if (message.isBlank()) "" else ""
                                    SupportRepository.sendMessage(id, attachMsg, uploaded.first, uploaded.second ?: fileName)
                                }
                            }
                        }
                        openTicketId = id
                    } else reload()
                }
            },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Support", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showNewDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Neue Anfrage")
            }
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (tickets.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Noch keine Support-Anfragen.", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { showNewDialog = true }) { Text("Neue Anfrage erstellen") }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(tickets, key = { it.id }) { ticket ->
                    SwipeToHideItem(
                        onHide = {
                            val hidden = ticket
                            tickets = tickets.filter { it.id != hidden.id }
                            scope.launch {
                                val ok = SupportRepository.hideTicket(hidden.id)
                                if (!ok) tickets = tickets + hidden
                            }
                        }
                    ) {
                        TicketListItem(ticket = ticket, showUser = false, onClick = { openTicketId = ticket.id })
                    }
                    HorizontalDivider()
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}

@Composable
private fun NewTicketDialog(
    onDismiss: () -> Unit,
    onCreate:  (subject: String, message: String, file: PickedFile?) -> Unit,
) {
    var subject  by remember { mutableStateOf("") }
    var message  by remember { mutableStateOf("") }
    var file     by remember { mutableStateOf<PickedFile?>(null) }
    val fileName = file?.fileName ?: ""

    val filePicker = rememberFilePicker { file = it }

    val canSend = subject.isNotBlank() && (message.isNotBlank() || file != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neue Support-Anfrage") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = subject,
                    onValueChange = { subject = it },
                    label         = { Text("Betreff") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = message,
                    onValueChange = { message = it },
                    label         = { Text("Nachricht (optional bei Dateianhang)") },
                    modifier      = Modifier.fillMaxWidth(),
                    minLines      = 3,
                )
                if (file != null) {
                    Surface(
                        color    = MaterialTheme.colorScheme.secondaryContainer,
                        shape    = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.InsertDriveFile, null,
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            Spacer(Modifier.width(8.dp))
                            Text(fileName, Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(
                                onClick  = { file = null },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Default.Close, "Anhang entfernen",
                                    Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick  = { filePicker.pick() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.AttachFile, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Datei anhängen (optional)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (canSend) onCreate(subject.trim(), message.trim(), file)
            }) { Text("Senden") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
