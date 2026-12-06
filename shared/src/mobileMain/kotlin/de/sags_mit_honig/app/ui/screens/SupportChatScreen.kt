package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.media.rememberFileOpener
import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.media.PickedFile
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.SupportMessage
import de.sags_mit_honig.app.utils.SupportRepository
import de.sags_mit_honig.app.utils.SupportTicket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SupportChatScreen(
    ticketId: Int,
    isAdmin: Boolean,
    onBack: () -> Unit,
) {
    val scope     = rememberCoroutineScope()
    val context   = LocalContext.current
    var ticket    by remember { mutableStateOf<SupportTicket?>(null) }
    var messages  by remember { mutableStateOf<List<SupportMessage>>(emptyList()) }
    var loading   by remember { mutableStateOf(true) }
    var input     by remember { mutableStateOf("") }
    var sending   by remember { mutableStateOf(false) }
    var pendingUri      by remember { mutableStateOf<PickedFile?>(null) }  // gewählter Anhang
    var pendingName     by remember { mutableStateOf("") }
    var pendingMime     by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Keyboard height — scroll chat up when keyboard appears
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(imeBottom, messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun reload() {
        scope.launch {
            loading = true
            val (t, msgs) = if (isAdmin) SupportRepository.getAdminMessages(ticketId)
                            else        SupportRepository.getMessages(ticketId)
            ticket   = t
            messages = msgs
            loading  = false
            if (msgs.isNotEmpty()) listState.animateScrollToItem(msgs.lastIndex)
        }
    }
    LaunchedEffect(Unit) { reload() }

    val filePicker = rememberFilePicker { file ->
        pendingUri  = file
        pendingName = file.fileName
        pendingMime = file.mimeType
    }
    val openFile = rememberFileOpener()

    fun doSend() {
        if ((input.isBlank() && pendingUri == null) || sending) return
        val msgText = input.trim(); input = ""
        val uri  = pendingUri;   pendingUri  = null
        val name = pendingName;  pendingName = ""
        val mime = pendingMime;  pendingMime = ""
        scope.launch {
            sending = true
            var attachPath: String? = null
            var attachName: String? = null
            if (uri != null) {
                val result = SupportRepository.uploadFile(ticketId, name, mime, ByteArrayInputStream(uri.bytes))
                attachPath = result?.first
                attachName = result?.second ?: name
            }
            val ok = if (isAdmin) SupportRepository.sendAdminMessage(ticketId, msgText, attachPath, attachName)
                     else        SupportRepository.sendMessage(ticketId, msgText, attachPath, attachName)
            sending = false
            if (ok) reload()
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = ticket?.subject ?: "Support",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),   // pushes content above keyboard
        ) {
            if (loading) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item { Spacer(Modifier.height(8.dp)) }
                    items(messages, key = { it.id }) { msg ->
                        val isOwn = if (isAdmin) msg.isAdmin else !msg.isAdmin
                        ChatBubble(
                            message    = msg.message,
                            isOwn      = isOwn,
                            senderName = if (isAdmin && !msg.isAdmin) "${msg.firstname} ${msg.lastname}" else null,
                            time       = msg.createdAt.takeLast(5),
                            attachmentPath = msg.attachmentPath,
                            attachmentName = msg.attachmentName,
                            onDownload = { path -> scope.launch { downloadAndOpen(path)?.let { (name, mime, bytes) -> openFile(name, mime, bytes) } } },
                        )
                    }
                    item { Spacer(Modifier.height(8.dp)) }
                }
            }

            // Ticket geschlossen
            if (ticket?.status == "closed") {
                Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text("Ticket geschlossen", modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                // Anhang-Vorschau
                if (pendingUri != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.InsertDriveFile, contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            Spacer(Modifier.width(8.dp))
                            Text(pendingName, modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { pendingUri = null; pendingName = ""; pendingMime = "" },
                                modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Anhang entfernen",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }
                }

                // Eingabezeile
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { filePicker.pick(listOf("*/*")) }) {
                        Icon(Icons.Default.AttachFile, contentDescription = "Datei anhängen")
                    }
                    OutlinedTextField(
                        value         = input,
                        onValueChange = { input = it },
                        modifier      = Modifier.weight(1f),
                        placeholder   = { Text("Nachricht…") },
                        maxLines      = 4,
                    )
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick  = { doSend() },
                        enabled  = (input.isNotBlank() || pendingUri != null) && !sending,
                    ) {
                        if (sending) CircularProgressIndicator(Modifier.size(24.dp))
                        else Icon(Icons.Default.Send, contentDescription = "Senden")
                    }
                }

                if (isAdmin) {
                    TextButton(
                        onClick  = { scope.launch { SupportRepository.closeTicket(ticketId); reload() } },
                        modifier = Modifier.align(Alignment.End).padding(end = 8.dp, bottom = 4.dp),
                    ) { Text("Ticket schließen") }
                }
            }
        }
    }
}

// ── Download helper ───────────────────────────────────────────────────────────

/** Lädt einen Anhang; liefert (Dateiname, MIME-Typ, Inhalt) zum Öffnen. */
private suspend fun downloadAndOpen(relativePath: String): Triple<String, String, ByteArray>? = withContext(Dispatchers.IO) {
    try {
        val url  = SupportRepository.downloadUrl(relativePath)
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000; conn.readTimeout = 30_000
        conn.connect()
        if (conn.responseCode != 200) { conn.disconnect(); return@withContext null }

        // Derive original filename from Content-Disposition or path
        val cd   = conn.getHeaderField("Content-Disposition") ?: ""
        val name = Regex("""filename="([^"]+)"""").find(cd)?.groupValues?.get(1)
            ?: relativePath.substringAfterLast('/').let { Regex("""^\d+_(.+)""").find(it)?.groupValues?.get(1) ?: it }
        val mime = conn.contentType?.substringBefore(';') ?: "application/octet-stream"
        val bytes = conn.inputStream.readBytes()
        conn.disconnect()
        Triple(name, mime, bytes)
    } catch (_: Exception) { null }
}

// ── Chat bubble ───────────────────────────────────────────────────────────────

@Composable
private fun ChatBubble(
    message: String,
    isOwn: Boolean,
    senderName: String?,
    time: String,
    attachmentPath: String,
    attachmentName: String,
    onDownload: (String) -> Unit,
) {
    val bubbleColor  = if (isOwn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val contentColor = if (isOwn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(
                    color = bubbleColor,
                    shape = RoundedCornerShape(
                        topStart    = 12.dp, topEnd      = 12.dp,
                        bottomStart = if (isOwn) 12.dp else 2.dp,
                        bottomEnd   = if (isOwn) 2.dp  else 12.dp,
                    ),
                )
                .padding(10.dp),
        ) {
            if (senderName != null) {
                Text(senderName, style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.8f))
                Spacer(Modifier.height(2.dp))
            }
            if (message.isNotEmpty()) {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = contentColor)
            }
            if (attachmentPath.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .background(
                            color = contentColor.copy(alpha = 0.12f),
                            shape = MaterialTheme.shapes.small,
                        )
                        .clickable { onDownload(attachmentPath) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.InsertDriveFile, contentDescription = null,
                        modifier = Modifier.size(16.dp), tint = contentColor)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text  = attachmentName.ifEmpty { "Datei" },
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.Download, contentDescription = "Herunterladen",
                        modifier = Modifier.size(16.dp), tint = contentColor)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                time,
                style    = MaterialTheme.typography.labelSmall,
                color    = contentColor.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}
