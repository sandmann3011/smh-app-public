package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.FaqEntry
import de.sags_mit_honig.app.utils.FaqRepository
import kotlinx.coroutines.launch

@Composable
fun AdminFaqScreen(onBack: () -> Unit) {
    val scope   = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<FaqEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var showCreate    by remember { mutableStateOf(false) }
    var editEntry     by remember { mutableStateOf<FaqEntry?>(null) }
    var previewEntry  by remember { mutableStateOf<FaqEntry?>(null) }

    fun reload() { scope.launch { loading = true; entries = FaqRepository.adminList(); loading = false } }
    LaunchedEffect(Unit) { reload() }

    previewEntry?.let { entry ->
        val url = FaqRepository.mediaUrl(entry.dateipfad)
        PlatformWebViewScreen(title = entry.dateipfad.substringAfterLast('/'), url = url, onBack = { previewEntry = null })
        return
    }

    if (showCreate) {
        FaqEditDialog(
            entry     = null,
            onDismiss = { showCreate = false },
            onSave    = { titel, inhalt, status, dateipfad ->
                scope.launch {
                    FaqRepository.create(titel, inhalt, status, dateipfad)
                    showCreate = false
                    reload()
                }
            }
        )
    }

    editEntry?.let { entry ->
        FaqEditDialog(
            entry     = entry,
            onDismiss = { editEntry = null },
            onSave    = { titel, inhalt, status, dateipfad ->
                scope.launch {
                    FaqRepository.update(entry.id, titel, inhalt, status, dateipfad)
                    editEntry = null
                    reload()
                }
            }
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "FAQ für Imker", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.Add, contentDescription = "FAQ erstellen")
            }
        },
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            entries.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Noch keine FAQ-Einträge.", style = MaterialTheme.typography.bodyMedium)
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(entries, key = { it.id }) { entry ->
                    SwipeToHideItem(onHide = {
                        val hidden = entry
                        entries = entries.filter { it.id != hidden.id }
                        scope.launch { val ok = FaqRepository.hide(hidden.id); if (!ok) entries = entries + hidden }
                    }) {
                        FaqAdminCard(
                        entry             = entry,
                        onClick           = { editEntry = entry },
                        onOpenAttachment  = { previewEntry = entry },
                    )
                    }
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}

@Composable
private fun FaqAdminCard(entry: FaqEntry, onClick: () -> Unit, onOpenAttachment: () -> Unit = {}) {
    Card(
        onClick   = onClick,
        modifier  = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text     = entry.titel,
                    style    = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                StatusBadge(entry.status)
            }
            if (entry.inhalt.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text     = entry.inhalt,
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            if (entry.dateipfad.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier              = Modifier.clickable(onClick = onOpenAttachment),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text  = entry.dateipfad.substringAfterLast('/'),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: String) {
    val (bg, fg) = if (status == "live")
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    else
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    Surface(shape = MaterialTheme.shapes.small, color = bg) {
        Text(
            text     = if (status == "live") "Live" else "Entwurf",
            color    = fg,
            style    = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun FaqEditDialog(
    entry: FaqEntry?,
    onDismiss: () -> Unit,
    onSave: (titel: String, inhalt: String, status: String, dateipfad: String) -> Unit,
) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()

    var titel     by remember { mutableStateOf(entry?.titel ?: "") }
    var inhalt    by remember { mutableStateOf(entry?.inhalt ?: "") }
    var isLive    by remember { mutableStateOf(entry?.status == "live") }
    var dateipfad by remember { mutableStateOf(entry?.dateipfad ?: "") }
    var uploading by remember { mutableStateOf(false) }
    var uploadErr by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberFilePicker { file ->
        scope.launch {
            uploading = true
            uploadErr = null
            val path = FaqRepository.uploadFile(file.fileName, file.mimeType, ByteArrayInputStream(file.bytes))
            if (path != null) dateipfad = path else uploadErr = "Upload fehlgeschlagen"
            uploading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (entry == null) "FAQ erstellen" else "FAQ bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = titel, onValueChange = { titel = it },
                    label = { Text("Titel") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = inhalt, onValueChange = { inhalt = it },
                    label = { Text("Inhalt") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5, maxLines = 10,
                )
                Row(
                    modifier          = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Status: ${if (isLive) "Live" else "Entwurf"}", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isLive, onCheckedChange = { isLive = it })
                }
                HorizontalDivider()
                if (uploading) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Wird hochgeladen …", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick  = { filePicker.pick(listOf("*/*")) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (dateipfad.isNotBlank()) "Ersetzen" else "Datei anhängen")
                        }
                        if (dateipfad.isNotBlank()) {
                            IconButton(onClick = { dateipfad = "" }) {
                                Icon(Icons.Default.Delete, contentDescription = "Entfernen",
                                    tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    if (dateipfad.isNotBlank()) {
                        Text(
                            text  = dateipfad.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (uploadErr != null) {
                        Text(uploadErr!!, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick  = { if (titel.isNotBlank() && inhalt.isNotBlank()) onSave(titel.trim(), inhalt.trim(), if (isLive) "live" else "draft", dateipfad) },
                enabled  = !uploading,
            ) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
