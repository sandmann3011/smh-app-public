package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ─── Model ───────────────────────────────────────────────────────────────────

data class Aufgabe(
    val id: Int,
    val standId: Int,
    val stockId: Int,
    val todo: String,
    val prio: String,
    val datum: String,
    val status: String,
) {
    val erledigt get() = status == "erledigt"
}

// ─── Netzwerk ─────────────────────────────────────────────────────────────────

private fun aufgabeConn(path: String): HttpURLConnection =
    (URL("https://www.sags-mit-honig.de/index.php$path").openConnection() as HttpURLConnection).apply {
        connectTimeout = 12000; readTimeout = 12000
        setRequestProperty("Cookie", CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: "")
    }

private suspend fun aufgabeGet(path: String): JSONObject = withContext(Dispatchers.IO) {
    val conn = aufgabeConn(path)
    val body = conn.inputStream.bufferedReader().readText()
    conn.disconnect()
    JSONObject(body)
}

private suspend fun aufgabePost(path: String, params: Map<String, String>): JSONObject = withContext(Dispatchers.IO) {
    val body = params.entries.joinToString("&") {
        "${URLEncoder.encode(it.key,"UTF-8")}=${URLEncoder.encode(it.value,"UTF-8")}"
    }
    val conn = aufgabeConn(path)
    conn.requestMethod = "POST"; conn.doOutput = true
    conn.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
    conn.outputStream.write(body.toByteArray())
    val resp = conn.inputStream.bufferedReader().readText()
    conn.disconnect()
    JSONObject(resp)
}

object AufgabenState {
    var offeneCount by mutableStateOf(0)
    var ueberfaelligCount by mutableStateOf(0)
}

suspend fun fetchOffeneAufgabenCount(): Int = withContext(Dispatchers.IO) {
    try {
        val conn = aufgabeConn("/smh-app/aufgaben/count")
        val j = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        j.optInt("count", 0)
    } catch (_: Exception) { 0 }
}

suspend fun refreshAufgabenCount() {
    val count = fetchOffeneAufgabenCount()
    AufgabenState.offeneCount = count
}

suspend fun fetchUeberfaelligeAufgabenCount(): Int = withContext(Dispatchers.IO) {
    try {
        val conn = aufgabeConn("/smh-app/aufgaben/overdue-count")
        val j = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        j.optInt("count", 0)
    } catch (_: Exception) { 0 }
}

private const val PREFS_UEBERFAELLIG_CHECK = "aufgaben_overdue_check"
private const val KEY_LAST_CHECK_MILLIS     = "last_check_millis"
private const val UEBERFAELLIG_INTERVALL_MS = 24 * 60 * 60 * 1000L // 1x täglich reicht -
    // Fälligkeitsstatus ändert sich nicht minütlich, anders als z.B. ungelesene Chats.

// Persistiert (übersteht App-Neustarts), damit der Check wirklich nur 1x/Tag läuft, auch wenn
// der aufrufende Poll-Loop selbst alle 5 Minuten tickt.
suspend fun refreshUeberfaelligeAufgaben() {
    val prefs = sharedPreferences(PREFS_UEBERFAELLIG_CHECK)
    val last  = prefs.getLong(KEY_LAST_CHECK_MILLIS, 0L)
    val now   = System.currentTimeMillis()
    if (now - last < UEBERFAELLIG_INTERVALL_MS) return
    AufgabenState.ueberfaelligCount = fetchUeberfaelligeAufgabenCount()
    prefs.edit().putLong(KEY_LAST_CHECK_MILLIS, now).apply()
}

private suspend fun fetchAufgaben(standId: Int = 0, stockId: Int = 0): List<Aufgabe> {
    val params = buildString {
        if (standId > 0) append("standId=$standId&")
        if (stockId > 0) append("stockId=$stockId&")
        append("status=alle")
    }
    val j = aufgabeGet("/smh-app/aufgaben/list?$params")
    val arr = j.getJSONArray("aufgaben")
    return (0 until arr.length()).map { i ->
        val a = arr.getJSONObject(i)
        Aufgabe(a.getInt("id"), a.optInt("standId"), a.optInt("stockId"),
            a.optString("todo"), a.optString("prio"), a.optString("datum"), a.optString("status"))
    }
}

// ─── Farbe nach Priorität ─────────────────────────────────────────────────────

private fun prioColor(prio: String): Color = when (prio.lowercase()) {
    "hoch"   -> Color(0xFFD32F2F)
    "normal" -> Color(0xFFF57F17)
    else     -> Color(0xFF388E3C)
}

// ─── Aufgaben-Liste ───────────────────────────────────────────────────────────

@Composable
fun AufgabenScreen(
    standId: Int = 0,
    stockId: Int = 0,
    onBack: () -> Unit,
    onNavigateToStand: ((standId: Int, stockId: Int) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var aufgaben    by remember { mutableStateOf<List<Aufgabe>>(emptyList()) }
    var loading     by remember { mutableStateOf(true) }
    var activeId    by remember { mutableStateOf<Int?>(null) }

    fun load() { scope.launch { loading = true
        try { aufgaben = fetchAufgaben(standId, stockId) } catch (_: Exception) {}
        loading = false } }

    LaunchedEffect(Unit) { load() }

    val active = activeId?.let { id -> aufgaben.find { it.id == id } }
    if (active != null) {
        AufgabeDetailScreen(
            aufgabe            = active,
            onBack             = { activeId = null; load() },
            onNavigateToStand  = onNavigateToStand,
        )
        return
    }

    var showCreate by remember { mutableStateOf(false) }

    if (showCreate) {
        AufgabeCreateDialog(
            standId   = standId,
            stockId   = stockId,
            onDismiss = { showCreate = false },
            onSaved   = { showCreate = false; load() },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Aufgaben", canNavigateBack = onBack != {}, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.Add, "Neue Aufgabe")
            }
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
        } else if (aufgaben.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Text("Keine Aufgaben vorhanden", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val offen    = aufgaben.filter { !it.erledigt }
            val erledigt = aufgaben.filter {  it.erledigt }
            var offenExpanded    by remember { mutableStateOf(true) }
            var erledigtExpanded by remember { mutableStateOf(false) }
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                if (offen.isNotEmpty()) {
                    item {
                        CollapsibleSectionHeader(
                            text     = "Offen (${offen.size})",
                            expanded = offenExpanded,
                            onClick  = { offenExpanded = !offenExpanded },
                        )
                    }
                    if (offenExpanded) {
                        items(offen, key = { it.id }) { a ->
                            AufgabeListItem(a, onClick = { activeId = a.id })
                            HorizontalDivider()
                        }
                    }
                }
                if (erledigt.isNotEmpty()) {
                    item {
                        CollapsibleSectionHeader(
                            text     = "Erledigt (${erledigt.size})",
                            expanded = erledigtExpanded,
                            onClick  = { erledigtExpanded = !erledigtExpanded },
                        )
                    }
                    if (erledigtExpanded) {
                        items(erledigt, key = { it.id }) { a ->
                            AufgabeListItem(a, onClick = { activeId = a.id })
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsibleSectionHeader(text: String, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Icon(
            if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = if (expanded) "Einklappen" else "Ausklappen",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
    HorizontalDivider()
}

@Composable
private fun AufgabeListItem(a: Aufgabe, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(
            if (a.erledigt) Color(0xFF9E9E9E) else prioColor(a.prio)
        ))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(a.todo,
                style = MaterialTheme.typography.bodyMedium,
                textDecoration = if (a.erledigt) TextDecoration.LineThrough else null,
                color = if (a.erledigt) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (a.prio.isNotBlank()) Text(a.prio, fontSize = 11.sp,
                    color = if (a.erledigt) MaterialTheme.colorScheme.onSurfaceVariant else prioColor(a.prio))
                if (a.datum.isNotBlank()) Text("Fällig: ${deDate(a.datum)}", fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ─── Aufgabe-Detail ───────────────────────────────────────────────────────────

@Composable
private fun AufgabeDetailScreen(
    aufgabe: Aufgabe,
    onBack: () -> Unit,
    onNavigateToStand: ((standId: Int, stockId: Int) -> Unit)? = null,
) {
    val scope    = rememberCoroutineScope()
    var showEdit by remember { mutableStateOf(false) }
    var busy     by remember { mutableStateOf(false) }
    val snack    = remember { SnackbarHostState() }
    var snackMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(snackMsg) { snackMsg?.let { snack.showSnackbar(it); snackMsg = null } }

    if (showEdit) {
        AufgabeEditDialog(
            aufgabe   = aufgabe,
            onDismiss = { showEdit = false },
            onSave    = { params ->
                scope.launch {
                    try {
                        aufgabePost("/smh-app/aufgabe/update/${aufgabe.id}", params)
                        snackMsg = "Gespeichert"
                    } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                    showEdit = false; onBack()
                }
            }
        )
    }

    Scaffold(
        topBar = { SmhTopBar(
            title = "Aufgabe",
            canNavigateBack = true, onNavigateBack = onBack,
            actions = {
                IconButton(onClick = { showEdit = true }) {
                    Icon(Icons.Default.Edit, "Bearbeiten", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        )},
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Status-Badge
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(4.dp))
                    .background(if (aufgabe.erledigt) Color(0xFF388E3C) else prioColor(aufgabe.prio))
                    .padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(if (aufgabe.erledigt) "Erledigt" else aufgabe.prio.replaceFirstChar { it.uppercase() },
                        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                if (aufgabe.datum.isNotBlank())
                    Text("Fällig: ${deDate(aufgabe.datum)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Card(Modifier.fillMaxWidth()) {
                Text(aufgabe.todo, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            }

            if (aufgabe.standId > 0 && onNavigateToStand != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (aufgabe.stockId > 0) {
                        OutlinedCard(
                            onClick = { onNavigateToStand(aufgabe.standId, aufgabe.stockId) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Default.Hive, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Text("Zum Stock (Nr. ${aufgabe.stockId})", style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    OutlinedCard(
                        onClick = { onNavigateToStand(aufgabe.standId, 0) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.Place, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text("Zum Stand (Nr. ${aufgabe.standId})", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            } else if (aufgabe.standId > 0) {
                Text("Stand: ${aufgabe.standId}  |  Stock: ${aufgabe.stockId}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.weight(1f))

            // Erledigungs-Button
            if (!aufgabe.erledigt) {
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                aufgabePost("/smh-app/aufgabe/update/${aufgabe.id}",
                                    mapOf("status" to "erledigt"))
                                refreshAufgabenCount()
                                snackMsg = "Als erledigt markiert"
                            } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                            busy = false; onBack()
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF388E3C)),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    else {
                        Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Als erledigt markieren")
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                aufgabePost("/smh-app/aufgabe/update/${aufgabe.id}",
                                    mapOf("status" to "offen"))
                                refreshAufgabenCount()
                            } catch (_: Exception) {}
                            busy = false; onBack()
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Undo, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Wieder öffnen")
                }
            }
        }
    }
}

// ─── Aufgabe-Edit-Dialog ──────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AufgabeEditDialog(
    aufgabe: Aufgabe,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    val context = LocalContext.current
    var todo  by remember { mutableStateOf(aufgabe.todo) }
    var prio  by remember { mutableStateOf(aufgabe.prio) }
    var datum by remember { mutableStateOf(aufgabe.datum) }
    var prioExpanded by remember { mutableStateOf(false) }

    fun showDatePicker() {
        val cal = Calendar.getInstance()
        runCatching {
            val parts = datum.split("-")
            cal.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
        }
        DatePickerDialog(context, { _, y, m, d ->
            datum = "%04d-%02d-%02d".format(y, m + 1, d)
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aufgabe bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(todo, { todo = it }, label = { Text("Beschreibung") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 4)
                ExposedDropdownMenuBox(prioExpanded, { prioExpanded = it }) {
                    OutlinedTextField(
                        value = prio, onValueChange = {}, readOnly = true,
                        label = { Text("Priorität") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(prioExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(), singleLine = true,
                    )
                    ExposedDropdownMenu(prioExpanded, { prioExpanded = false }) {
                        listOf("gering","normal","hoch").forEach { opt ->
                            DropdownMenuItem(text = { Text(opt) }, onClick = { prio = opt; prioExpanded = false })
                        }
                    }
                }
                Box {
                    OutlinedTextField(
                        value = datum,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Fälligkeitsdatum") },
                        trailingIcon = { Icon(Icons.Default.CalendarToday, null, Modifier.size(18.dp)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor         = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor       = MaterialTheme.colorScheme.outline,
                            disabledLabelColor        = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        enabled = false,
                    )
                    Box(Modifier.matchParentSize().clickable { showDatePicker() })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(mapOf("todo" to todo, "prio" to prio, "datum" to datum)) }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ─── Hilfstypen für Stand-/Stock-Auswahl ─────────────────────────────────────

private data class StandOption(val standId: Int, val bezeichnung: String)
private data class StockOption(val stockId: Int, val rank: Int)

private suspend fun fetchStandOptions(): List<StandOption> = withContext(Dispatchers.IO) {
    try {
        val j = aufgabeGet("/smh-app/bienenstaende")
        val arr = j.getJSONArray("staende")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            StandOption(o.getInt("standId"), o.optString("bezeichnung").ifBlank { "Stand ${o.getInt("standId")}" })
        }
    } catch (_: Exception) { emptyList() }
}

private suspend fun fetchStockOptions(standId: Int): List<StockOption> = withContext(Dispatchers.IO) {
    try {
        val j = aufgabeGet("/smh-app/standuebersicht/$standId")
        val arr = j.getJSONArray("stoecke")
        (0 until arr.length()).map { i ->
            val s = arr.getJSONObject(i)
            StockOption(s.getInt("stockId"), s.optInt("rank"))
        }
    } catch (_: Exception) { emptyList() }
}

// ─── Aufgabe-Erstellen-Dialog ─────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AufgabeCreateDialog(
    standId: Int = 0,
    stockId: Int = 0,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var todo  by remember { mutableStateOf("") }
    var prio  by remember { mutableStateOf("normal") }
    var datum by remember { mutableStateOf("") }
    var prioExpanded  by remember { mutableStateOf(false) }
    var standExpanded by remember { mutableStateOf(false) }
    var stockExpanded by remember { mutableStateOf(false) }
    var busy  by remember { mutableStateOf(false) }

    var staende       by remember { mutableStateOf<List<StandOption>>(emptyList()) }
    var stoecke       by remember { mutableStateOf<List<StockOption>>(emptyList()) }
    var selStandId    by remember { mutableStateOf(standId) }
    var selStockId    by remember { mutableStateOf(stockId) }

    // Stände laden
    LaunchedEffect(Unit) { staende = fetchStandOptions() }

    // Stocks neu laden wenn Stand wechselt
    LaunchedEffect(selStandId) {
        stoecke = if (selStandId > 0) fetchStockOptions(selStandId) else emptyList()
        if (stoecke.none { it.stockId == selStockId }) selStockId = 0
    }

    val selStandLabel = staende.find { it.standId == selStandId }?.bezeichnung ?: ""
    val selStockLabel = stoecke.find { it.stockId == selStockId }?.let { "Stock ${it.rank} (Nr. ${it.stockId})" } ?: ""

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neue Aufgabe") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(todo, { todo = it }, label = { Text("Beschreibung") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 4)

                // Stand-Auswahl
                ExposedDropdownMenuBox(standExpanded, { standExpanded = it }) {
                    OutlinedTextField(
                        value = selStandLabel, onValueChange = {}, readOnly = true,
                        label = { Text("Stand") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(standExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(), singleLine = true,
                    )
                    ExposedDropdownMenu(standExpanded, { standExpanded = false }) {
                        DropdownMenuItem(text = { Text("– kein Stand –") }, onClick = { selStandId = 0; selStockId = 0; standExpanded = false })
                        staende.forEach { s ->
                            DropdownMenuItem(text = { Text(s.bezeichnung) }, onClick = { selStandId = s.standId; selStockId = 0; standExpanded = false })
                        }
                    }
                }

                // Stock-Auswahl (nur wenn Stand gewählt)
                if (selStandId > 0) {
                    ExposedDropdownMenuBox(stockExpanded, { stockExpanded = it }) {
                        OutlinedTextField(
                            value = selStockLabel, onValueChange = {}, readOnly = true,
                            label = { Text("Stock") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(stockExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(), singleLine = true,
                        )
                        ExposedDropdownMenu(stockExpanded, { stockExpanded = false }) {
                            DropdownMenuItem(text = { Text("– kein Stock –") }, onClick = { selStockId = 0; stockExpanded = false })
                            stoecke.forEach { s ->
                                DropdownMenuItem(text = { Text("Stock ${s.rank} (Nr. ${s.stockId})") }, onClick = { selStockId = s.stockId; stockExpanded = false })
                            }
                        }
                    }
                }

                // Priorität
                ExposedDropdownMenuBox(prioExpanded, { prioExpanded = it }) {
                    OutlinedTextField(
                        value = prio, onValueChange = {}, readOnly = true,
                        label = { Text("Priorität") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(prioExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(), singleLine = true,
                    )
                    ExposedDropdownMenu(prioExpanded, { prioExpanded = false }) {
                        listOf("gering","normal","hoch").forEach { opt ->
                            DropdownMenuItem(text = { Text(opt) }, onClick = { prio = opt; prioExpanded = false })
                        }
                    }
                }
                Box {
                    OutlinedTextField(
                        value = datum,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Fälligkeitsdatum") },
                        trailingIcon = { Icon(Icons.Default.CalendarToday, null, Modifier.size(18.dp)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor         = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor       = MaterialTheme.colorScheme.outline,
                            disabledLabelColor        = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        enabled = false,
                    )
                    Box(Modifier.matchParentSize().clickable {
                        val cal = Calendar.getInstance()
                        runCatching {
                            val parts = datum.split("-")
                            cal.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
                        }
                        DatePickerDialog(context, { _, y, m, d ->
                            datum = "%04d-%02d-%02d".format(y, m + 1, d)
                        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
                    })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = todo.isNotBlank() && !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val path = "/smh-app/aufgabe/neu/$selStandId/$selStockId"
                            aufgabePost(path, mapOf("todo" to todo, "prio" to prio, "datum" to datum))
                            refreshAufgabenCount()
                            onSaved()
                        } catch (_: Exception) { busy = false }
                    }
                }
            ) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
