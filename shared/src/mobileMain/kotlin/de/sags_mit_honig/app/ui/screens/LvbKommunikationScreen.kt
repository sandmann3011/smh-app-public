package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private val zielgruppen = listOf(
    "bvb" to "Bezirksverbände",
    "kvb" to "Kreisverbände",
    "ovb" to "Ortsgruppen",
    "all" to "Alle App-nutzenden Mitglieder",
)

private suspend fun sendKommunikation(
    zielgruppe: String, text: String, startDate: String, endDate: String,
): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val escapedText = JSONObject.quote(text)
        val bodyStr = """{"zielgruppe":"$zielgruppe","text":$escapedText,"startDate":"$startDate","endDate":"$endDate"}"""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/lvb/kommunikation")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 12000; readTimeout = 12000
            setRequestProperty("Cookie", cookies)
            setRequestProperty("Content-Type", "application/json")
            outputStream.write(bodyStr.toByteArray())
        }
        val raw = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val json = JSONObject(raw)
        val ok = json.optBoolean("success", false)
        val sent = json.optInt("sent", 0)
        val info = json.optString("info", "")
        if (ok) Pair(true, if (info.isNotBlank()) info else "Erfolgreich an $sent Empfänger gesendet")
        else Pair(false, json.optString("error", "Unbekannter Fehler"))
    } catch (e: Exception) {
        Pair(false, e.message ?: "Netzwerkfehler")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LvbKommunikationScreen(initialZielgruppe: String = "bvb", onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    val isoFmt  = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val dispFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    val today   = LocalDate.now()

    var zielgruppe   by remember { mutableStateOf(initialZielgruppe) }
    var zielExpanded by remember { mutableStateOf(false) }
    var messageText  by remember { mutableStateOf("") }
    var startDate    by remember { mutableStateOf(today) }
    var endDate      by remember { mutableStateOf(today.plusDays(30)) }
    var sending      by remember { mutableStateOf(false) }
    var resultMsg    by remember { mutableStateOf<String?>(null) }

    val snack = remember { SnackbarHostState() }
    LaunchedEffect(resultMsg) {
        resultMsg?.let { snack.showSnackbar(it); resultMsg = null }
    }

    fun showDatePicker(initial: LocalDate, onPick: (LocalDate) -> Unit) {
        val cal = Calendar.getInstance().apply {
            set(initial.year, initial.monthValue - 1, initial.dayOfMonth)
        }
        DatePickerDialog(context, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    val zielLabel = zielgruppen.firstOrNull { it.first == zielgruppe }?.second ?: zielgruppe

    Scaffold(
        topBar        = { SmhTopBar(title = "Kommunikation", canNavigateBack = true, onNavigateBack = onBack) },
        snackbarHost  = { SnackbarHost(snack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Empfänger", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            ExposedDropdownMenuBox(zielExpanded, { zielExpanded = it }) {
                OutlinedTextField(
                    value         = zielLabel,
                    onValueChange = {},
                    readOnly      = true,
                    label         = { Text("Zielgruppe") },
                    trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(zielExpanded) },
                    modifier      = Modifier.menuAnchor().fillMaxWidth(),
                )
                ExposedDropdownMenu(zielExpanded, { zielExpanded = false }) {
                    zielgruppen.forEach { (key, label) ->
                        DropdownMenuItem(
                            text    = { Text(label) },
                            onClick = { zielgruppe = key; zielExpanded = false },
                        )
                    }
                }
            }

            HorizontalDivider()
            Text("Nachricht", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            OutlinedTextField(
                value         = messageText,
                onValueChange = { messageText = it },
                label         = { Text("Nachrichtentext") },
                placeholder   = { Text("Ihre Mitteilung an $zielLabel …") },
                modifier      = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                maxLines      = 10,
            )

            HorizontalDivider()
            Text("Anzeigedauer", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value         = dispFmt.format(startDate),
                        onValueChange = {},
                        readOnly      = true,
                        label         = { Text("Von") },
                        modifier      = Modifier.fillMaxWidth(),
                        enabled       = false,
                        colors        = OutlinedTextFieldDefaults.colors(
                            disabledTextColor   = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor = MaterialTheme.colorScheme.outline,
                            disabledLabelColor  = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                    Box(Modifier.matchParentSize().clickable { showDatePicker(startDate) { startDate = it } })
                }
                Box(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value         = dispFmt.format(endDate),
                        onValueChange = {},
                        readOnly      = true,
                        label         = { Text("Bis") },
                        modifier      = Modifier.fillMaxWidth(),
                        enabled       = false,
                        colors        = OutlinedTextFieldDefaults.colors(
                            disabledTextColor   = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor = MaterialTheme.colorScheme.outline,
                            disabledLabelColor  = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                    Box(Modifier.matchParentSize().clickable { showDatePicker(endDate) { endDate = it } })
                }
            }

            Text(
                "Die Nachricht wird allen Mitgliedern der Zielgruppe in der App angezeigt.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = {
                    if (messageText.isBlank()) { resultMsg = "Bitte Nachrichtentext eingeben"; return@Button }
                    scope.launch {
                        sending = true
                        val (ok, msg) = sendKommunikation(zielgruppe, messageText, isoFmt.format(startDate), isoFmt.format(endDate))
                        resultMsg = msg
                        if (ok) messageText = ""
                        sending = false
                    }
                },
                enabled  = !sending,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (sending) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Wird gesendet …")
                } else {
                    Icon(Icons.Default.Send, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Mitteilung senden")
                }
            }
        }
    }
}
