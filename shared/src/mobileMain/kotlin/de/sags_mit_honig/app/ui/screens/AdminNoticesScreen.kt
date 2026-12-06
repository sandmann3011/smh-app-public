package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import de.sags_mit_honig.shared.isoDateFromPickerMillis
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.AppNotice
import de.sags_mit_honig.app.utils.NoticesRepository
import kotlinx.coroutines.launch

@Composable
fun AdminNoticesScreen(onBack: () -> Unit) {
    val scope  = rememberCoroutineScope()
    var notices by remember { mutableStateOf<List<AppNotice>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var showDialog by remember { mutableStateOf(false) }

    fun reload() { scope.launch { loading = true; notices = NoticesRepository.getAllNotices(); loading = false } }
    LaunchedEffect(Unit) { reload() }

    if (showDialog) {
        CreateNoticeDialog(
            onDismiss = { showDialog = false },
            onCreate = { text, start, end ->
                scope.launch {
                    NoticesRepository.createNotice(text, start, end)
                    showDialog = false
                    reload()
                }
            }
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Nutzerhinweise", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Hinweis erstellen")
            }
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (notices.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Keine Hinweise vorhanden.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Spacer(Modifier.height(8.dp)) }
                items(notices, key = { it.id }) { notice ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(notice.text, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(4.dp))
                                Text("${deDate(notice.startDate)} – ${deDate(notice.endDate)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = {
                                scope.launch { NoticesRepository.deleteNotice(notice.id); reload() }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Löschen", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateNoticeDialog(onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("") }
    var end   by remember { mutableStateOf("") }

    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker   by remember { mutableStateOf(false) }

    // DatePicker liefert Millisekunden (UTC-Mitternacht) → "yyyy-MM-dd"
    fun Long.toDateString(): String = isoDateFromPickerMillis(this)

    if (showStartPicker) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showStartPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { start = it.toDateString() }
                    showStartPicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showStartPicker = false }) { Text("Abbrechen") } }
        ) { DatePicker(state = state) }
    }

    if (showEndPicker) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showEndPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { end = it.toDateString() }
                    showEndPicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showEndPicker = false }) { Text("Abbrechen") } }
        ) { DatePicker(state = state) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neuer Nutzerhinweis") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Text") }, modifier = Modifier.fillMaxWidth(), minLines = 3,
                )
                OutlinedTextField(
                    value = deDate(start), onValueChange = {},
                    label = { Text("Von") },
                    modifier = Modifier.fillMaxWidth().clickable { showStartPicker = true },
                    readOnly = true,
                    trailingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.clickable { showStartPicker = true }) },
                )
                OutlinedTextField(
                    value = deDate(end), onValueChange = {},
                    label = { Text("Bis") },
                    modifier = Modifier.fillMaxWidth().clickable { showEndPicker = true },
                    readOnly = true,
                    trailingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.clickable { showEndPicker = true }) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank() && start.isNotBlank() && end.isNotBlank()) onCreate(text.trim(), start, end) }) {
                Text("Erstellen")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
