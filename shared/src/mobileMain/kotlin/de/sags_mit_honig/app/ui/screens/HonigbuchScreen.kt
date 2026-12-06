package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.HonigbuchEntry
import de.sags_mit_honig.app.utils.HonigbuchListItem
import de.sags_mit_honig.app.utils.HonigbuchRepository
import de.sags_mit_honig.app.utils.StandOption
import de.sags_mit_honig.app.utils.StockOption
import kotlinx.coroutines.launch

// ── Datumshelfer ──────────────────────────────────────────────────────────────

private fun isoToDisplay(iso: String): String = deDate(iso, withTime = false)

@OptIn(ExperimentalMaterial3Api::class)
private fun isoToMillisUtc(iso: String): Long? {
    if (iso.isBlank()) return null
    return try { LocalDate.parse(iso).toPickerMillis() } catch (e: Exception) { null }
}

private fun millisToIsoUtc(millis: Long): String = localDateFromPickerMillis(millis).toString()

private fun generateChargeNr(existing: List<HonigbuchListItem>): String {
    val year = Calendar.getInstance().get(Calendar.YEAR)
    val count = existing.count { it.schleuderungDatum.startsWith(year.toString()) }
    return "%d-%02d".format(year, count + 1)
}

// ── DatePicker-Feld ──────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerField(label: String, value: String, onValueChange: (String) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = isoToMillisUtc(value))

    if (showPicker) {
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onValueChange(millisToIsoUtc(it)) }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Abbrechen") }
            },
        ) {
            DatePicker(state = pickerState, showModeToggle = false)
        }
    }

    OutlinedTextField(
        value         = isoToDisplay(value).ifBlank { "" },
        onValueChange = {},
        readOnly      = true,
        label         = { Text(label) },
        placeholder   = { Text("Datum wählen", style = MaterialTheme.typography.bodySmall) },
        trailingIcon  = {
            IconButton(onClick = { showPicker = true }) {
                Icon(Icons.Default.DateRange, "Datum wählen")
            }
        },
        modifier = Modifier.fillMaxWidth().clickable { showPicker = true },
    )
}

// ── Mehrfachauswahl-Dialog ───────────────────────────────────────────────────

@Composable
private fun <T> MultiSelectDialog(
    title: String,
    items: List<T>,
    selectedIds: Set<Int>,
    idOf: (T) -> Int,
    labelOf: (T) -> String,
    onDismiss: () -> Unit,
    onConfirm: (Set<Int>) -> Unit,
) {
    var local by remember { mutableStateOf(selectedIds) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(title) },
        text             = {
            LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                items(items) { item ->
                    val id = idOf(item)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { local = if (id in local) local - id else local + id }
                            .padding(vertical = 2.dp),
                    ) {
                        Checkbox(
                            checked         = id in local,
                            onCheckedChange = { local = if (it) local + id else local - id },
                        )
                        Text(labelOf(item), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(local) }) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        },
    )
}

// ── Listenseite ───────────────────────────────────────────────────────────────

@Composable
fun HonigbuchScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var items      by remember { mutableStateOf<List<HonigbuchListItem>?>(null) }
    var loading    by remember { mutableStateOf(true) }
    var error      by remember { mutableStateOf<String?>(null) }
    var selectedId by remember { mutableStateOf<Int?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var suche      by remember { mutableStateOf("") }

    fun reload() {
        scope.launch {
            loading = true; error = null
            HonigbuchRepository.list().onSuccess { items = it }.onFailure { error = it.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    if (showCreate) {
        val chargeNr = remember(items) { generateChargeNr(items ?: emptyList()) }
        HonigbuchFormScreen(
            entry   = HonigbuchEntry.empty().copy(chargeNr = chargeNr),
            onBack  = { showCreate = false },
            onSaved = { showCreate = false; reload() },
        )
        return
    }

    selectedId?.let { id ->
        HonigbuchDetailScreen(
            id        = id,
            onBack    = { selectedId = null },
            onDeleted = { selectedId = null; reload() },
            onEdited  = { selectedId = null; reload() },
        )
        return
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Honigbuch", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.Add, "Neuer Eintrag")
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                error != null -> ErrorView(error!!) { reload() }
                items != null -> {
                    val list = items!!
                    if (list.isEmpty()) {
                        Column(
                            Modifier.align(Alignment.Center).padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.MenuBook, null,
                                Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outlineVariant)
                            Text("Noch keine Einträge.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Tippe auf + um einen neuen Eintrag anzulegen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        // Absteigend nach MHD, dann Abfüllung, dann Eintragszeitpunkt (leere Daten ans Ende),
                        // danach nach Suchbegriff filtern
                        val sortiert = remember(list) {
                            list.sortedWith(
                                compareByDescending<HonigbuchListItem> { it.mhd }
                                    .thenByDescending { it.abfuellungDatum }
                                    .thenByDescending { it.erstelltAm }
                                    .thenByDescending { it.id }
                            )
                        }
                        val gefiltert = remember(sortiert, suche) { sortiert.filter { passtZurSuche(it, suche) } }
                        Column(Modifier.fillMaxSize()) {
                            OutlinedTextField(
                                value         = suche,
                                onValueChange = { suche = it },
                                modifier      = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                                singleLine    = true,
                                placeholder   = { Text("Suchen: Charge, Sorte, Stand, Datum …") },
                                leadingIcon   = { Icon(Icons.Default.Search, null) },
                                trailingIcon  = {
                                    if (suche.isNotEmpty()) IconButton(onClick = { suche = "" }) {
                                        Icon(Icons.Default.Clear, "Suche leeren")
                                    }
                                },
                            )
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item {
                                    Text(
                                        if (suche.isBlank()) "${list.size} Einträge · nach MHD, Abfüllung, Eintragung"
                                        else "${gefiltert.size} von ${list.size} Einträgen",
                                        style    = MaterialTheme.typography.labelMedium,
                                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp))
                                }
                                if (gefiltert.isEmpty()) item {
                                    Text("Keine Einträge zu „${suche.trim()}“.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 24.dp))
                                }
                                items(gefiltert, key = { it.id }) { item ->
                                    HonigbuchListCard(item) { selectedId = item.id }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HonigbuchListCard(item: HonigbuchListItem, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.chargeNr.ifBlank { "Charge #${item.id}" },
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                DatumZeile("Geschleudert", item.schleuderungDatum)
                DatumZeile("Abgefüllt", item.abfuellungDatum)
                DatumZeile("MHD", item.mhd)
                if (item.sorte.isNotBlank())
                    Text(item.sorte, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                if (item.bienenstandort.isNotBlank())
                    Text(item.bienenstandort, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            EintragArtSchild(abgefuellt = item.abfuellungDatum.isNotBlank())
            Icon(Icons.Default.ChevronRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Kleines Schild rechts in der Karte: Abfüllung schon erfasst („Abfülleintrag“) oder nur Ernte („Ernteeintrag“). */
@Composable
private fun EintragArtSchild(abgefuellt: Boolean) {
    val (text, farbe) = if (abgefuellt) "Abfülleintrag" to androidx.compose.ui.graphics.Color(0xFFC8920A)
                        else "Ernteeintrag" to androidx.compose.ui.graphics.Color(0xFF82AE46)
    Surface(
        shape  = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color  = farbe.copy(alpha = 0.15f),
        border = androidx.compose.foundation.BorderStroke(1.dp, farbe),
        modifier = Modifier.padding(start = 8.dp),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(if (abgefuellt) Icons.Default.LocalDrink else Icons.Default.Agriculture, null,
                Modifier.size(14.dp), tint = farbe)
            Text(text, style = MaterialTheme.typography.labelSmall, color = farbe, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** „Geschleudert: 12.08.2026“ – ohne Datum „–“. */
@Composable
private fun DatumZeile(label: String, iso: String) {
    Text("$label: ${if (iso.isBlank()) "–" else isoToDisplay(iso)}", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Suche über Charge, Los, Sorte, Stand und alle Datumsangaben (TT.MM.JJJJ oder JJJJ-MM-TT). */
private fun passtZurSuche(item: HonigbuchListItem, suche: String): Boolean {
    val begriffe = suche.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (begriffe.isEmpty()) return true
    val daten = listOf(item.schleuderungDatum, item.abfuellungDatum, item.mhd).filter { it.isNotBlank() }
    val text = (listOf(item.chargeNr, item.losnummer, item.sorte, item.bienenstandort, "#${item.id}") +
        daten + daten.map { isoToDisplay(it) }).joinToString(" ").lowercase()
    return begriffe.all { it in text }
}

// ── Detailansicht ─────────────────────────────────────────────────────────────

@Composable
private fun HonigbuchDetailScreen(
    id: Int,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    onEdited: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var entry   by remember { mutableStateOf<HonigbuchEntry?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error   by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        loading = true
        HonigbuchRepository.get(id).onSuccess { entry = it }.onFailure { error = it.message }
        loading = false
    }

    if (editing && entry != null) {
        HonigbuchFormScreen(
            entry   = entry!!,
            onBack  = { editing = false },
            onSaved = { editing = false; onEdited() },
        )
        return
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title   = { Text("Eintrag löschen?") },
            text    = { Text("Der Eintrag wird unwiderruflich gelöscht.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        HonigbuchRepository.delete(id)
                        showDeleteDialog = false
                        onDeleted()
                    }
                }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Abbrechen") }
            },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = entry?.chargeNr?.ifBlank { "Honigbuch-Eintrag" } ?: "Details",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    if (entry != null) {
                        IconButton(onClick = { editing = true }) {
                            Icon(Icons.Default.Edit, "Bearbeiten",
                                tint = MaterialTheme.colorScheme.onPrimary)
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(Icons.Default.Delete, "Löschen",
                                tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                error != null -> Text(error ?: "",
                    Modifier.align(Alignment.Center).padding(32.dp),
                    color = MaterialTheme.colorScheme.error)
                entry != null -> {
                    val e = entry!!
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DetailSection("1. Stammdaten zur Ernte") {
                            DetailRow("Chargennummer",       e.chargeNr)
                            DetailRow("Schleuderung am",     isoToDisplay(e.schleuderungDatum))
                            DetailRow("Bienenstandort(e)",   e.bienenstandort)
                            DetailRow("Völker",              e.voelker)
                            DetailRow("Voraussichtl. Sorte", e.sorte)
                        }
                        DetailSection("2. Hygiene & Qualitätskontrolle") {
                            DetailCheckRow("Schleuderraum & Geräte vorher gereinigt",  e.hygieneGereinigtVorher)
                            DetailCheckRow("Schleuderraum & Geräte nachher gereinigt", e.hygieneGereinigtNachher)
                            if ((e.hygieneGereinigtVorher || e.hygieneGereinigtNachher) && e.hygieneGereinigtDatum.isNotBlank())
                                DetailRow("  → Reinigungsdatum", isoToDisplay(e.hygieneGereinigtDatum))
                            DetailCheckRow("Trinkwasserqualität für Reinigung", e.hygieneTrinkwasser)
                            DetailCheckRow("Saubere Arbeitskleidung/Haarnetz",  e.hygieneArbeitskleidung)
                            DetailCheckRow("Siebe und Filter intakt",            e.hygieneSiebe)
                            if (e.wassergehalt.isNotBlank())
                                DetailRow("Wassergehalt", "${e.wassergehalt} %")
                        }
                        DetailSection("3. Erntemenge & Lagerung") {
                            if (e.gewichtBrutto.isNotBlank())
                                DetailRow("Gesamtgewicht (brutto)", "${e.gewichtBrutto} kg")
                            DetailRow("Gelagert in",  e.lagerBeschreibung)
                            DetailRow("Lagerort",     e.lagerort)
                        }
                        DetailSection("4. Abfüllung & Inverkehrbringen") {
                            DetailRow("Datum der Abfüllung", isoToDisplay(e.abfuellungDatum))
                            DetailRow("Losnummer / Charge",  e.losnummer)
                            DetailRow("MHD",                 isoToDisplay(e.mhd))
                            DetailRow("Abgefüllte Mengen",   e.abfuellungMengen)
                            DetailRow("Verbleib / Verkauf",  e.verbleib)
                        }
                        Spacer(Modifier.height(80.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.58f))
    }
}

@Composable
private fun DetailCheckRow(label: String, checked: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (checked) "☑" else "☐", style = MaterialTheme.typography.bodySmall)
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = if (checked) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ── Formular ──────────────────────────────────────────────────────────────────

@Composable
private fun HonigbuchFormScreen(
    entry: HonigbuchEntry,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope    = rememberCoroutineScope()
    var busy     by remember { mutableStateOf(false) }
    var saveErr  by remember { mutableStateOf<String?>(null) }
    val isNew    = entry.id == 0

    // Stammdaten
    var chargeNr          by remember { mutableStateOf(entry.chargeNr) }
    var schleuderungDatum by remember { mutableStateOf(entry.schleuderungDatum) }
    var sorte             by remember { mutableStateOf(entry.sorte) }

    // Stands + Völker
    var standsLoading   by remember { mutableStateOf(true) }
    var allStands       by remember { mutableStateOf<List<StandOption>>(emptyList()) }
    var selectedStandIds by remember {
        mutableStateOf(entry.bienenstandortIds.split(",").filter { it.isNotBlank() }
            .mapNotNull { it.trim().toIntOrNull() }.toSet())
    }
    var selectedStockIds by remember {
        mutableStateOf(entry.voelkerIds.split(",").filter { it.isNotBlank() }
            .mapNotNull { it.trim().toIntOrNull() }.toSet())
    }
    var showStandDialog  by remember { mutableStateOf(false) }
    var showStockDialog  by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        HonigbuchRepository.fetchStands()
            .onSuccess { allStands = it }
        standsLoading = false
    }

    // Stocks der ausgewählten Stände
    val availableStocks: List<StockOption> = remember(allStands, selectedStandIds) {
        allStands.filter { it.standId in selectedStandIds }.flatMap { it.stocks }
    }
    // Wenn Stände abgewählt werden, Stocks bereinigen
    LaunchedEffect(availableStocks) {
        val availIds = availableStocks.map { it.stockId }.toSet()
        selectedStockIds = selectedStockIds.intersect(availIds)
    }

    // Anzeigetexte berechnen
    val standDisplayText = remember(allStands, selectedStandIds) {
        if (selectedStandIds.isEmpty()) ""
        else allStands.filter { it.standId in selectedStandIds }
            .joinToString(", ") { it.bezeichnung }
    }
    val stockDisplayText = remember(availableStocks, selectedStockIds) {
        if (selectedStockIds.isEmpty()) ""
        else availableStocks.filter { it.stockId in selectedStockIds }
            .joinToString(", ") { "${it.standBezeichnung}: ${it.label}" }
    }

    // Hygiene
    var hygieneVorher      by remember { mutableStateOf(entry.hygieneGereinigtVorher) }
    var hygieneNachher     by remember { mutableStateOf(entry.hygieneGereinigtNachher) }
    var hygieneDatum       by remember { mutableStateOf(entry.hygieneGereinigtDatum) }
    var hygieneTrinkwasser by remember { mutableStateOf(entry.hygieneTrinkwasser) }
    var hygieneKleidung    by remember { mutableStateOf(entry.hygieneArbeitskleidung) }
    var hygieneSiebe       by remember { mutableStateOf(entry.hygieneSiebe) }
    var wassergehalt       by remember { mutableStateOf(entry.wassergehalt) }

    // Lagerung
    var gewichtBrutto     by remember { mutableStateOf(entry.gewichtBrutto) }
    var lagerBeschreibung by remember { mutableStateOf(entry.lagerBeschreibung) }
    var lagerort          by remember { mutableStateOf(entry.lagerort) }

    // Abfüllung
    var abfuellungDatum  by remember { mutableStateOf(entry.abfuellungDatum) }
    var losnummer        by remember { mutableStateOf(entry.losnummer) }
    var mhd              by remember { mutableStateOf(entry.mhd) }
    var abfuellungMengen by remember { mutableStateOf(entry.abfuellungMengen) }
    var verbleib         by remember { mutableStateOf(entry.verbleib) }

    // Dialoge
    if (showStandDialog) {
        MultiSelectDialog(
            title       = "Bienenstandorte wählen",
            items       = allStands,
            selectedIds = selectedStandIds,
            idOf        = { it.standId },
            labelOf     = { it.bezeichnung },
            onDismiss   = { showStandDialog = false },
            onConfirm   = { selectedStandIds = it; showStandDialog = false },
        )
    }
    if (showStockDialog && availableStocks.isNotEmpty()) {
        MultiSelectDialog(
            title       = "Völker wählen",
            items       = availableStocks,
            selectedIds = selectedStockIds,
            idOf        = { it.stockId },
            labelOf     = { "${it.standBezeichnung}: ${it.label}" },
            onDismiss   = { showStockDialog = false },
            onConfirm   = { selectedStockIds = it; showStockDialog = false },
        )
    }

    fun save() {
        scope.launch {
            busy = true; saveErr = null
            val updated = entry.copy(
                chargeNr                = chargeNr,
                schleuderungDatum       = schleuderungDatum,
                bienenstandort          = standDisplayText,
                bienenstandortIds       = selectedStandIds.joinToString(","),
                voelker                 = stockDisplayText,
                voelkerIds              = selectedStockIds.joinToString(","),
                sorte                   = sorte,
                hygieneGereinigtVorher  = hygieneVorher,
                hygieneGereinigtNachher = hygieneNachher,
                hygieneGereinigtDatum   = hygieneDatum,
                hygieneTrinkwasser      = hygieneTrinkwasser,
                hygieneArbeitskleidung  = hygieneKleidung,
                hygieneSiebe            = hygieneSiebe,
                wassergehalt            = wassergehalt,
                gewichtBrutto           = gewichtBrutto,
                lagerBeschreibung       = lagerBeschreibung,
                lagerort                = lagerort,
                abfuellungDatum         = abfuellungDatum,
                losnummer               = losnummer,
                mhd                     = mhd,
                abfuellungMengen        = abfuellungMengen,
                verbleib                = verbleib,
            )
            HonigbuchRepository.save(updated)
                .onSuccess { onSaved() }
                .onFailure { saveErr = it.message }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = if (isNew) "Neuer Eintrag" else "Eintrag bearbeiten",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    .navigationBarsPadding()) {
                    saveErr?.let {
                        Text(it, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(bottom = 4.dp))
                    }
                    Button(onClick = { save() }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth()) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(if (isNew) "Eintrag anlegen" else "Änderungen speichern")
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {

            // ── 1. Stammdaten ─────────────────────────────────────────────
            FormSection("1. Stammdaten zur Ernte") {

                // Chargennummer (auto, editierbar)
                OutlinedTextField(
                    value         = chargeNr,
                    onValueChange = { chargeNr = it },
                    label         = { Text("Chargennummer") },
                    placeholder   = { Text("wird automatisch vergeben", style = MaterialTheme.typography.bodySmall) },
                    singleLine    = true,
                    trailingIcon  = {
                        if (chargeNr.isNotBlank())
                            IconButton(onClick = { chargeNr = "" }) {
                                Icon(Icons.Default.Clear, "Löschen")
                            }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                DatePickerField(
                    label         = "Datum der Schleuderung",
                    value         = schleuderungDatum,
                    onValueChange = { schleuderungDatum = it },
                )

                // Standort-Auswahl
                val standSource = remember { MutableInteractionSource() }
                if (standSource.collectIsPressedAsState().value && !standsLoading) {
                    showStandDialog = true
                }
                OutlinedTextField(
                    value             = standDisplayText.ifBlank {
                        if (standsLoading) "Lade Standorte…" else "Standort(e) wählen"
                    },
                    onValueChange     = {},
                    readOnly          = true,
                    label             = { Text("Bienenstandort(e)") },
                    trailingIcon      = { Icon(Icons.Default.ExpandMore, null) },
                    interactionSource = standSource,
                    modifier          = Modifier.fillMaxWidth(),
                )

                // Völker-Auswahl (nur wenn Standorte ausgewählt)
                if (selectedStandIds.isNotEmpty()) {
                    val stockSource = remember { MutableInteractionSource() }
                    if (stockSource.collectIsPressedAsState().value && availableStocks.isNotEmpty()) {
                        showStockDialog = true
                    }
                    OutlinedTextField(
                        value             = stockDisplayText.ifBlank {
                            if (availableStocks.isEmpty()) "Keine Völker an diesen Ständen"
                            else "Völker wählen"
                        },
                        onValueChange     = {},
                        readOnly          = true,
                        label             = { Text("Völker") },
                        trailingIcon      = { Icon(Icons.Default.ExpandMore, null) },
                        interactionSource = stockSource,
                        enabled           = availableStocks.isNotEmpty(),
                        modifier          = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value         = sorte,
                    onValueChange = { sorte = it },
                    label         = { Text("Voraussichtliche Sorte") },
                    placeholder   = { Text("z. B. Frühtracht (Blütenhonig)",
                        style = MaterialTheme.typography.bodySmall) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
            }

            // ── 2. Hygiene & Qualität ─────────────────────────────────────
            FormSection("2. Hygiene & Qualitätskontrolle") {
                FormCheckRow("Schleuderraum & Geräte vorher gereinigt",  hygieneVorher)  { hygieneVorher  = it }
                FormCheckRow("Schleuderraum & Geräte nachher gereinigt", hygieneNachher) { hygieneNachher = it }
                if (hygieneVorher || hygieneNachher) {
                    DatePickerField(
                        label         = "Reinigungsdatum",
                        value         = hygieneDatum,
                        onValueChange = { hygieneDatum = it },
                    )
                }
                FormCheckRow("Trinkwasserqualität für Reinigung",  hygieneTrinkwasser) { hygieneTrinkwasser = it }
                FormCheckRow("Saubere Arbeitskleidung / Haarnetz", hygieneKleidung)    { hygieneKleidung    = it }
                FormCheckRow("Siebe und Filter intakt",             hygieneSiebe)       { hygieneSiebe       = it }
                OutlinedTextField(
                    value           = wassergehalt,
                    onValueChange   = { wassergehalt = it },
                    label           = { Text("Wassergehalt (%)") },
                    placeholder     = { Text("z. B. 16.8", style = MaterialTheme.typography.bodySmall) },
                    singleLine      = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    supportingText  = if (wassergehalt.isNotBlank()) ({
                        val v = wassergehalt.replace(",", ".").toDoubleOrNull()
                        if (v != null)
                            Text(
                                if (v < 18) "✓ Gut – unter 18 %" else if (v < 20) "⚠ Grenzwertig" else "✗ Zu hoch (> 20 %)",
                                color = if (v < 18) MaterialTheme.colorScheme.primary
                                        else if (v < 20) MaterialTheme.colorScheme.tertiary
                                        else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall,
                            )
                    }) else null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // ── 3. Erntemenge & Lagerung ──────────────────────────────────
            FormSection("3. Erntemenge & Lagerung") {
                OutlinedTextField(
                    value           = gewichtBrutto,
                    onValueChange   = { gewichtBrutto = it },
                    label           = { Text("Gesamtgewicht brutto (kg)") },
                    placeholder     = { Text("z. B. 42.5", style = MaterialTheme.typography.bodySmall) },
                    singleLine      = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier        = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = lagerBeschreibung,
                    onValueChange = { lagerBeschreibung = it },
                    label         = { Text("Gelagert in") },
                    placeholder   = { Text("z. B. 1× 25-kg-Hobbock (Eimer A1), …",
                        style = MaterialTheme.typography.bodySmall) },
                    minLines      = 2,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = lagerort,
                    onValueChange = { lagerort = it },
                    label         = { Text("Lagerort") },
                    placeholder   = { Text("z. B. Kellerraum, dunkel, ca. 14 °C",
                        style = MaterialTheme.typography.bodySmall) },
                    minLines      = 2,
                    modifier      = Modifier.fillMaxWidth(),
                )
            }

            // ── 4. Abfüllung & Inverkehrbringen ──────────────────────────
            FormSection("4. Abfüllung & Inverkehrbringen") {
                DatePickerField("Datum der Abfüllung", abfuellungDatum) { abfuellungDatum = it }
                OutlinedTextField(
                    value         = losnummer,
                    onValueChange = { losnummer = it },
                    label         = { Text("Losnummer / Chargennummer Abfüllung") },
                    placeholder   = { Text("z. B. L-26-FT-01", style = MaterialTheme.typography.bodySmall) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
                DatePickerField("MHD (Mindesthaltbarkeitsdatum)", mhd) { mhd = it }
                OutlinedTextField(
                    value         = abfuellungMengen,
                    onValueChange = { abfuellungMengen = it },
                    label         = { Text("Abgefüllte Mengen") },
                    placeholder   = { Text("z. B. 60 Gläser à 500 g, 40 Gläser à 250 g",
                        style = MaterialTheme.typography.bodySmall) },
                    minLines      = 2,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = verbleib,
                    onValueChange = { verbleib = it },
                    label         = { Text("Verbleib / Verkauf") },
                    placeholder   = { Text("z. B. 20 Gläser an Hofladen Müller am …",
                        style = MaterialTheme.typography.bodySmall) },
                    minLines      = 2,
                    modifier      = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

// ── Formular-Hilfskomponenten ─────────────────────────────────────────────────

@Composable
private fun FormSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun FormCheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) },
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

// ── Fehlerkomponente ──────────────────────────────────────────────────────────

@Composable
private fun BoxScope.ErrorView(msg: String, onRetry: () -> Unit) {
    Column(
        Modifier.align(Alignment.Center).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Honigbuch konnte nicht geladen werden.")
        Text(msg, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
        Button(onClick = onRetry) { Text("Erneut versuchen") }
    }
}
