package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// Verwaltung der BVB-Veranstaltungen: Liste + Anlegen/Bearbeiten. Kostenpflichtige,
// öffentliche Termine erhalten serverseitig automatisch ein verstecktes Produkt
// (bvb.veranstaltung.php / syncVeranstaltungProdukt) - hier wird nur Titel, Ort, Preis
// und Sichtbarkeit gepflegt.

private data class VeranstaltungEvent(
    val id: Int,
    val titel: String,
    val beschreibung: String,
    val vonDatum: LocalDate,
    val vonUhrzeit: String?,
    val bisUhrzeit: String?,
    val ortName: String,
    val ortAdresse: String,
    val oeffentlich: Boolean,
    val preisCent: Int,
    val status: String,
    val maxTeilnehmer: Int?,
    val angemeldet: Int,
    val ausgebucht: Boolean,
)

private val vAppDateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")

private fun vCookies() = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private fun JSONObject.toVeranstaltung(): VeranstaltungEvent = VeranstaltungEvent(
    id           = optInt("id"),
    titel        = optString("titel"),
    beschreibung = optString("beschreibung"),
    vonDatum     = LocalDate.parse(optString("vonDatum"), vAppDateFmt),
    vonUhrzeit   = if (isNull("vonUhrzeit")) null else optString("vonUhrzeit").ifBlank { null },
    bisUhrzeit   = if (isNull("bisUhrzeit")) null else optString("bisUhrzeit").ifBlank { null },
    ortName      = optString("ortName"),
    ortAdresse   = optString("ortAdresse"),
    oeffentlich  = optBoolean("oeffentlich"),
    preisCent    = optInt("preisCent"),
    status       = optString("status", "draft"),
    maxTeilnehmer = if (isNull("maxTeilnehmer")) null else optInt("maxTeilnehmer"),
    angemeldet    = optInt("angemeldet"),
    ausgebucht    = optBoolean("ausgebucht"),
)

private suspend fun loadVeranstaltungen(level: String): Pair<List<VeranstaltungEvent>, String?> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/$level/veranstaltung").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000; setRequestProperty("Cookie", vCookies()) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val j   = JSONObject(raw)
        val err = if (!j.isNull("error")) j.optString("error") else null
        if (err != null) return@withContext Pair(emptyList(), err)
        val arr  = j.optJSONArray("events") ?: return@withContext Pair(emptyList(), null)
        val list = (0 until arr.length()).map { arr.getJSONObject(it).toVeranstaltung() }
        Pair(list, null)
    } catch (e: Exception) { Pair(emptyList(), e.message ?: "Fehler") }
}

private suspend fun saveVeranstaltung(
    level: String,
    eventId: Int?,
    titel: String, beschreibung: String,
    vonDatum: LocalDate, vonUhrzeit: String?, bisUhrzeit: String?,
    ortName: String, ortAdresse: String,
    oeffentlich: Boolean, preisCent: Int, status: String, maxTeilnehmer: Int?,
): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    try {
        val j = JSONObject()
            .put("titel", titel).put("beschreibung", beschreibung)
            .put("vonDatum", vonDatum.format(vAppDateFmt)).put("status", status)
            .put("oeffentlich", oeffentlich).put("preisCent", preisCent)
        if (eventId != null) j.put("eventId", eventId)
        if (!vonUhrzeit.isNullOrBlank()) j.put("vonUhrzeit", vonUhrzeit)
        if (!bisUhrzeit.isNullOrBlank()) j.put("bisUhrzeit", bisUhrzeit)
        if (ortName.isNotBlank()) j.put("ortName", ortName)
        if (ortAdresse.isNotBlank()) j.put("ortAdresse", ortAdresse)
        if (maxTeilnehmer != null) j.put("maxTeilnehmer", maxTeilnehmer)
        val body = j.toString().toByteArray()
        val url  = if (eventId != null) "$BASE_URL/smh-app/$level/veranstaltung/update" else "$BASE_URL/smh-app/$level/veranstaltung"
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", vCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val jr = JSONObject(raw)
        Pair(jr.optBoolean("success", false), if (!jr.isNull("error")) jr.optString("error") else null)
    } catch (e: Exception) { Pair(false, e.message) }
}

private suspend fun deleteVeranstaltung(level: String, eventId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = """{"eventId":$eventId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/$level/veranstaltung/delete").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", vCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

private fun vFormatDatum(d: LocalDate): String {
    val day = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN)
    return "$day, ${d.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
}

private fun vParseHM(s: String): Pair<Int, Int> {
    val p = s.trim().split(":")
    return Pair(p.getOrNull(0)?.toIntOrNull() ?: 9, p.getOrNull(1)?.toIntOrNull() ?: 0)
}

private sealed interface VeranstaltungNav {
    object List : VeranstaltungNav
    object Neu  : VeranstaltungNav
    data class Edit(val event: VeranstaltungEvent) : VeranstaltungNav
}

@Composable
fun BvbVeranstaltungenScreen(onBack: () -> Unit) = VeranstaltungenScreen(level = "bvb", onBack = onBack)

@Composable
fun OvbVeranstaltungenScreen(onBack: () -> Unit) = VeranstaltungenScreen(level = "ovb", onBack = onBack)

@Composable
fun LvbVeranstaltungenScreen(onBack: () -> Unit) = VeranstaltungenScreen(level = "lvb", onBack = onBack)

@Composable
private fun VeranstaltungenScreen(level: String, onBack: () -> Unit) {
    var nav       by remember { mutableStateOf<VeranstaltungNav>(VeranstaltungNav.List) }
    var reloadKey by remember { mutableStateOf(0) }

    when (val n = nav) {
        is VeranstaltungNav.List -> VeranstaltungListScreen(
            level = level, onBack = onBack, onNeu = { nav = VeranstaltungNav.Neu },
            onOpen = { nav = VeranstaltungNav.Edit(it) }, reloadKey = reloadKey,
        )
        is VeranstaltungNav.Neu -> VeranstaltungFormScreen(
            level = level, event = null, onBack = { nav = VeranstaltungNav.List },
            onSaved = { reloadKey++; nav = VeranstaltungNav.List },
            onDeleted = { reloadKey++; nav = VeranstaltungNav.List },
        )
        is VeranstaltungNav.Edit -> VeranstaltungFormScreen(
            level = level, event = n.event, onBack = { nav = VeranstaltungNav.List },
            onSaved = { reloadKey++; nav = VeranstaltungNav.List },
            onDeleted = { reloadKey++; nav = VeranstaltungNav.List },
        )
    }
}

@Composable
private fun VeranstaltungListScreen(
    level: String, onBack: () -> Unit, onNeu: () -> Unit,
    onOpen: (VeranstaltungEvent) -> Unit, reloadKey: Int,
) {
    val scope    = rememberCoroutineScope()
    var events   by remember { mutableStateOf<List<VeranstaltungEvent>>(emptyList()) }
    var loading  by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reloadKey) {
        loading = true
        val (list, err) = loadVeranstaltungen(level)
        events = list; errorMsg = err; loading = false
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Veranstaltungen", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = onNeu) { Icon(Icons.Default.Add, "Neue Veranstaltung") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            errorMsg?.let {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!loading && events.isEmpty() && errorMsg == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Event, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Noch keine Veranstaltungen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(events, key = { it.id }) { ev ->
                        VeranstaltungListItem(ev, onClick = { onOpen(ev) })
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun VeranstaltungListItem(ev: VeranstaltungEvent, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (ev.status == "draft") MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(width = 48.dp, height = 52.dp),
        ) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(ev.vonDatum.dayOfMonth.toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = if (ev.status == "draft") MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer)
                Text(ev.vonDatum.month.getDisplayName(TextStyle.SHORT, Locale.GERMAN), fontSize = 11.sp,
                    color = if (ev.status == "draft") MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(ev.titel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (ev.status == "draft") {
                    Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text("Entwurf", fontSize = 10.sp, color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                }
            }
            if (ev.ortName.isNotBlank()) {
                Text(ev.ortName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (!ev.oeffentlich) "Intern"
                    else if (ev.preisCent > 0) "Öffentlich · %.2f €".format(ev.preisCent / 100.0)
                    else "Öffentlich · kostenlos",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                )
                if (ev.maxTeilnehmer != null) {
                    Text(
                        "· ${ev.angemeldet}/${ev.maxTeilnehmer}" + if (ev.ausgebucht) " (ausgebucht)" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ev.ausgebucht) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VeranstaltungFormScreen(
    level: String,
    event: VeranstaltungEvent?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
) {
    val isEdit       = event != null
    val scope        = rememberCoroutineScope()
    var titel        by remember { mutableStateOf(event?.titel ?: "") }
    var beschreibung by remember { mutableStateOf(event?.beschreibung ?: "") }
    var vonDatum     by remember { mutableStateOf(event?.vonDatum ?: LocalDate.now()) }
    var vonUhrzeit   by remember { mutableStateOf(event?.vonUhrzeit ?: "") }
    var bisUhrzeit   by remember { mutableStateOf(event?.bisUhrzeit ?: "") }
    var ortName      by remember { mutableStateOf(event?.ortName ?: "") }
    var ortAdresse   by remember { mutableStateOf(event?.ortAdresse ?: "") }
    var oeffentlich  by remember { mutableStateOf(event?.oeffentlich ?: false) }
    var preisText    by remember { mutableStateOf(event?.preisCent?.let { if (it > 0) "%.2f".format(it / 100.0) else "" } ?: "") }
    var maxTeilnehmerText by remember { mutableStateOf(event?.maxTeilnehmer?.toString() ?: "") }
    var statusLive   by remember { mutableStateOf(event?.status == "live") }
    var saving       by remember { mutableStateOf(false) }
    var deleting     by remember { mutableStateOf(false) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }
    var showDelete   by remember { mutableStateOf(false) }

    var showDatePicker    by remember { mutableStateOf(false) }
    var showVonTimePicker by remember { mutableStateOf(false) }
    var showBisTimePicker by remember { mutableStateOf(false) }

    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = vonDatum.toEpochDay() * 86_400_000L)

    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { vonDatum = LocalDate.ofEpochDay(it / 86_400_000L) }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Abbrechen") } },
        ) { DatePicker(state = datePickerState) }
    }

    if (showVonTimePicker) {
        val (h, m) = vParseHM(vonUhrzeit)
        val state  = rememberTimePickerState(initialHour = h, initialMinute = m, is24Hour = true)
        Dialog(onDismissRequest = { showVonTimePicker = false }) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Beginn", style = MaterialTheme.typography.titleMedium)
                    TimePicker(state = state)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showVonTimePicker = false }) { Text("Abbrechen") }
                        TextButton(onClick = { vonUhrzeit = "%02d:%02d".format(state.hour, state.minute); showVonTimePicker = false }) { Text("OK") }
                    }
                }
            }
        }
    }

    if (showBisTimePicker) {
        val (h, m) = vParseHM(bisUhrzeit)
        val state  = rememberTimePickerState(initialHour = h, initialMinute = m, is24Hour = true)
        Dialog(onDismissRequest = { showBisTimePicker = false }) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Ende", style = MaterialTheme.typography.titleMedium)
                    TimePicker(state = state)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showBisTimePicker = false }) { Text("Abbrechen") }
                        TextButton(onClick = { bisUhrzeit = "%02d:%02d".format(state.hour, state.minute); showBisTimePicker = false }) { Text("OK") }
                    }
                }
            }
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Veranstaltung löschen?") },
            text  = { Text("\"${event?.titel}\" wird unwiderruflich gelöscht. Bereits gebuchte Tickets bleiben davon unberührt.") },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false; deleting = true
                    scope.launch { if (deleteVeranstaltung(level, event!!.id)) onDeleted() else deleting = false }
                }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title = if (isEdit) "Veranstaltung bearbeiten" else "Neue Veranstaltung",
                canNavigateBack = true, onNavigateBack = onBack,
                actions = {
                    if (isEdit) IconButton(onClick = { showDelete = true }) {
                        Icon(Icons.Default.Delete, "Löschen", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(value = titel, onValueChange = { titel = it },
                label = { Text("Titel *") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            OutlinedTextField(value = beschreibung, onValueChange = { beschreibung = it },
                label = { Text("Beschreibung") }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())

            OutlinedTextField(
                value = vFormatDatum(vonDatum), onValueChange = {}, readOnly = true,
                label = { Text("Datum *") },
                trailingIcon = { IconButton(onClick = { showDatePicker = true }) { Icon(Icons.Default.CalendarToday, "Datum wählen") } },
                modifier = Modifier.fillMaxWidth().clickable { showDatePicker = true },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = vonUhrzeit, onValueChange = {}, readOnly = true,
                    label = { Text("Beginn") }, placeholder = { Text("09:00") },
                    trailingIcon = { IconButton(onClick = { showVonTimePicker = true }) { Icon(Icons.Default.Schedule, "Uhrzeit wählen") } },
                    singleLine = true, modifier = Modifier.weight(1f).clickable { showVonTimePicker = true },
                )
                OutlinedTextField(
                    value = bisUhrzeit, onValueChange = {}, readOnly = true,
                    label = { Text("Ende") }, placeholder = { Text("12:00") },
                    trailingIcon = { IconButton(onClick = { showBisTimePicker = true }) { Icon(Icons.Default.Schedule, "Uhrzeit wählen") } },
                    singleLine = true, modifier = Modifier.weight(1f).clickable { showBisTimePicker = true },
                )
            }

            HorizontalDivider()
            Text("Ort", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(value = ortName, onValueChange = { ortName = it },
                label = { Text("Ortsbezeichnung") }, placeholder = { Text("z.B. Vereinsheim Musterstadt") },
                singleLine = true, modifier = Modifier.fillMaxWidth())

            OutlinedTextField(value = ortAdresse, onValueChange = { ortAdresse = it },
                label = { Text("Adresse") }, placeholder = { Text("Straße, PLZ Ort") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Für die Navigation in \"Meine Bestellungen\" wird diese Adresse verwendet.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            HorizontalDivider()

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Öffentlich", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Im Veranstaltungskalender für alle App-Nutzer sichtbar, mit Online-Anmeldung",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = oeffentlich, onCheckedChange = { oeffentlich = it })
                    }
                    if (oeffentlich) {
                        OutlinedTextField(
                            value = preisText, onValueChange = { preisText = it },
                            label = { Text("Preis pro Anmeldung (€)") }, placeholder = { Text("0,00 = kostenlos") },
                            singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("Kostenpflichtige Veranstaltungen werden über den normalen Warenkorb bezahlt (PayPal / Überweisung).",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(
                        value = maxTeilnehmerText, onValueChange = { maxTeilnehmerText = it.filter { c -> c.isDigit() } },
                        label = { Text("max. Teilnehmerzahl") }, placeholder = { Text("leer = unbegrenzt") },
                        singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (event?.maxTeilnehmer != null) {
                        Text("Aktuell ${event.angemeldet} von ${event.maxTeilnehmer} Plätzen belegt.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Sofort veröffentlichen", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Als Entwurf speichern = nur du siehst die Veranstaltung",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = statusLive, onCheckedChange = { statusLive = it })
                }
            }

            Button(
                onClick = {
                    if (titel.isBlank()) { errorMsg = "Titel ist erforderlich."; return@Button }
                    val preisCent = if (oeffentlich) {
                        val normalized = preisText.trim().replace(",", ".")
                        ((normalized.toDoubleOrNull() ?: 0.0) * 100).toInt().coerceAtLeast(0)
                    } else 0
                    saving = true; errorMsg = null
                    scope.launch {
                        val (ok, err) = saveVeranstaltung(
                            level        = level,
                            eventId      = event?.id,
                            titel        = titel.trim(),
                            beschreibung = beschreibung.trim(),
                            vonDatum     = vonDatum,
                            vonUhrzeit   = vonUhrzeit.ifBlank { null },
                            bisUhrzeit   = bisUhrzeit.ifBlank { null },
                            ortName      = ortName.trim(),
                            ortAdresse   = ortAdresse.trim(),
                            oeffentlich  = oeffentlich,
                            preisCent    = preisCent,
                            status       = if (statusLive) "live" else "draft",
                            maxTeilnehmer = maxTeilnehmerText.trim().toIntOrNull()?.takeIf { it > 0 },
                        )
                        if (ok) onSaved()
                        else { errorMsg = err ?: "Veranstaltung konnte nicht gespeichert werden."; saving = false }
                    }
                },
                enabled  = titel.isNotBlank() && !saving && !deleting,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (isEdit) "Änderungen speichern" else "Veranstaltung speichern", fontWeight = FontWeight.SemiBold)
            }

            if (deleting) LinearProgressIndicator(Modifier.fillMaxWidth())
            errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
