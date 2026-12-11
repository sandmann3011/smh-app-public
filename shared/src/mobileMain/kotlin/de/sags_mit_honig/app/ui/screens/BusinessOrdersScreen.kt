package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.ui.rememberMapsNavigator
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.BusinessOrder
import de.sags_mit_honig.app.utils.BusinessOrderProduct
import de.sags_mit_honig.app.utils.BusinessOrdersRepository
import de.sags_mit_honig.app.utils.BusinessOrdersResult
import kotlinx.coroutines.launch
import kotlin.math.abs

// ── Helpers ─────────────────────────────────────────────────────────────────

private fun fmtCents(cents: Int): String {
    val e = cents / 100; val c = abs(cents % 100)
    return "%d,%02d €".format(e, c)
}

private fun sizeLabel(s: String) = when (s) { "1" -> "30 g"; "2" -> "250 g"; "3" -> "500 g"; else -> "" }

private fun statusLabel(s: String) = when (s.lowercase()) {
    "new"       -> "Neu"
    "payed"     -> "Bezahlt"
    "delivered" -> "Geliefert"
    "sent"      -> "Versendet"
    "canceled"  -> "Storniert"
    "open"      -> "Offen"
    else        -> s
}

private fun aktivePositionen(order: BusinessOrder) =
    // wie der Server (bestellstatusAbgleichen): stornierte Positionen zählen nicht mit
    order.products.filter { it.productstatus.lowercase() != "canceled" }

private fun orderBezahlt(order: BusinessOrder)   = aktivePositionen(order).let { it.isNotEmpty() && it.all { p -> p.bezahlt } }
private fun orderGeliefert(order: BusinessOrder) = aktivePositionen(order).let { it.isNotEmpty() && it.all { p -> p.geliefert } }
private fun orderStorniert(order: BusinessOrder) = aktivePositionen(order).isEmpty()

private fun orderStatusSummary(order: BusinessOrder): String {
    val aktiv = aktivePositionen(order)
    // nur teilweise bezahlt bzw. geliefert
    if (aktiv.isNotEmpty() && (aktiv.any { it.bezahlt } && !aktiv.all { it.bezahlt } ||
                               aktiv.any { it.geliefert } && !aktiv.all { it.geliefert })) return "Teilweise"
    return zahlungLieferungText(orderBezahlt(order), orderGeliefert(order), orderStorniert(order))
}

private fun orderShowsProposal(order: BusinessOrder): Boolean =
    !orderStorniert(order) && !orderGeliefert(order) && orderStatusSummary(order) != "Teilweise"

// ── List Screen ──────────────────────────────────────────────────────────────

@Composable
fun BusinessOrdersScreen(onBack: () -> Unit, initialOrderId: Int = 0) {
    val scope = rememberCoroutineScope()

    var result           by remember { mutableStateOf<BusinessOrdersResult.Success?>(null) }
    var errorMsg         by remember { mutableStateOf<String?>(null) }
    var isLoading        by remember { mutableStateOf(true) }
    var selectedOrder    by remember { mutableStateOf<BusinessOrder?>(null) }
    var query            by remember { mutableStateOf("") }
    var selectedStatuses by remember { mutableStateOf(zahlungLieferungStandard) }
    var barverkaufOffen  by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            isLoading = true; errorMsg = null
            when (val r = BusinessOrdersRepository.load()) {
                is BusinessOrdersResult.Success -> result  = r
                is BusinessOrdersResult.Failure -> errorMsg = r.reason
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    // Deep-Link (z.B. aus Push-Erinnerung zu einer offenen Bestellung): sobald die
    // Liste geladen ist, die betroffene Bestellung direkt öffnen.
    LaunchedEffect(result, initialOrderId) {
        if (initialOrderId > 0) {
            result?.orders?.find { it.id == initialOrderId }?.let { selectedOrder = it }
        }
    }

    val filtered = remember(result, query, selectedStatuses) {
        result?.orders?.filter { o ->
            if (!zahlungLieferungPasst(orderBezahlt(o), orderGeliefert(o), orderStorniert(o), selectedStatuses)) return@filter false
            if (query.isBlank()) return@filter true
            val q = query.trim().lowercase()
            o.id.toString().contains(q) ||
            o.recipient.lowercase().contains(q) ||
            orderStatusSummary(o).lowercase().contains(q)
        } ?: emptyList()
    }

    // Barverkauf manuell erfassen (Plus unten rechts), danach Liste neu laden.
    if (barverkaufOffen) {
        BarverkaufScreen(onBack = { barverkaufOffen = false; reload() })
        return
    }

    // Detail screen
    selectedOrder?.let { currentOrder ->
        BusinessOrderDetailScreen(
            order     = currentOrder,
            onBack    = { selectedOrder = null },
            onReload  = {
                when (val r = BusinessOrdersRepository.load()) {
                    is BusinessOrdersResult.Success -> {
                        result = r
                        selectedOrder = r.orders.find { it.id == currentOrder.id }
                    }
                    is BusinessOrdersResult.Failure -> Unit
                }
            },
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { barverkaufOffen = true }) {
                Icon(Icons.Default.Add, "Barverkauf erfassen")
            }
        },
        topBar = {
            SmhTopBar(
                title           = "Bestellungen bei mir",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    OrderStatusFilterMenu(
                        options  = zahlungLieferungOptionen,
                        selected = selectedStatuses,
                        onToggle = { v ->
                            selectedStatuses = if (v in selectedStatuses)
                                selectedStatuses - v else selectedStatuses + v
                        },
                    )
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                errorMsg != null -> Column(
                    modifier            = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Bestellungen konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    Button(onClick = { reload() }) { Text("Erneut versuchen") }
                }

                result != null -> {
                    if (result!!.orders.isEmpty()) {
                        Text(
                            "Keine Bestellungen vorhanden.",
                            modifier = Modifier.align(Alignment.Center),
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                OutlinedTextField(
                                    value         = query,
                                    onValueChange = { query = it },
                                    placeholder   = { Text("Kunde oder Bestell-Nr. suchen …") },
                                    leadingIcon   = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    singleLine    = true,
                                    modifier      = Modifier.fillMaxWidth(),
                                )
                            }
                            item {
                                Text(
                                    "${filtered.size} Bestellung${if (filtered.size != 1) "en" else ""}",
                                    style    = MaterialTheme.typography.labelMedium,
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            items(filtered, key = { it.id }) { order ->
                                BusinessOrderListItem(
                                    order   = order,
                                    onClick = { selectedOrder = order },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BusinessOrderListItem(order: BusinessOrder, onClick: () -> Unit) {
    val summary = orderStatusSummary(order)
    val (bgColor, fgColor) = when (summary) {
        "Bezahlt · Geliefert" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        "Bezahlt"   -> MaterialTheme.colorScheme.primaryContainer  to MaterialTheme.colorScheme.onPrimaryContainer
        "Geliefert · nicht bezahlt" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        "Neu"       -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else        -> MaterialTheme.colorScheme.surfaceVariant     to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val hasProposalResponse = orderShowsProposal(order) &&
        order.liefervorschlagStatus in listOf("confirmed", "rejected")

    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            modifier              = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Bestellung #${order.id}",
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                if (order.recipient.isNotBlank()) {
                    Text(
                        order.recipient,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    deDate(order.orderDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (hasProposalResponse) {
                    val responseLabel = if (order.liefervorschlagStatus == "confirmed")
                        "✓ Kunde hat Termin bestätigt" else "✗ Kunde hat Termin abgelehnt"
                    val responseColor = if (order.liefervorschlagStatus == "confirmed")
                        MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                    Text(
                        text  = responseLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = responseColor,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (hasProposalResponse) {
                    BadgedBox(badge = { Badge() }) {
                        Surface(shape = MaterialTheme.shapes.small, color = bgColor) {
                            Text(
                                text     = summary,
                                color    = fgColor,
                                style    = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                } else {
                    Surface(shape = MaterialTheme.shapes.small, color = bgColor) {
                        Text(
                            text     = summary,
                            color    = fgColor,
                            style    = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Icon(Icons.Outlined.ChevronRight, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── Detail Screen ────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BusinessOrderDetailScreen(
    order: BusinessOrder,
    onBack: () -> Unit,
    onReload: suspend () -> Unit,
) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    var busy    by remember { mutableStateOf(false) }
    // Laufende Anfrage: welche Markierung gerade gespeichert wird ("p:ID" bezahlt, "g:ID" geliefert),
    // danach die schon bestätigten bis zum Neuladen der Liste (sofort sichtbar) und ob die Liste nachlädt
    var speichert   by remember { mutableStateOf<String?>(null) }
    var bestaetigt  by remember(order) { mutableStateOf(setOf<String>()) }
    var aktualisiert by remember { mutableStateOf(false) }

    // Vorschlag-State
    var proposalDate    by remember { mutableStateOf("") }   // "yyyy-MM-dd"
    var proposalHour    by remember { mutableStateOf(12) }
    var proposalMinute  by remember { mutableStateOf(0) }
    var showDatePicker  by remember { mutableStateOf(false) }
    var showTimePicker  by remember { mutableStateOf(false) }
    var proposalBusy    by remember { mutableStateOf(false) }
    var proposalSnack   by remember { mutableStateOf<String?>(null) }
    val snackState      = remember { SnackbarHostState() }

    LaunchedEffect(proposalSnack) {
        proposalSnack?.let { snackState.showSnackbar(it); proposalSnack = null }
    }

    // DatePickerState für Vorschlag
    val datePickerState = rememberDatePickerState()
    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton    = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { ms ->
                        val cal = Calendar.getUtcInstance()
                        cal.timeInMillis = ms
                        proposalDate = "%04d-%02d-%02d".format(
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH) + 1,
                            cal.get(Calendar.DAY_OF_MONTH),
                        )
                    }
                    showDatePicker = false
                    showTimePicker = true
                }) { Text("Weiter") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Abbrechen") } },
        ) { DatePicker(state = datePickerState) }
    }

    // TimePicker
    val timePickerState = rememberTimePickerState(initialHour = proposalHour, initialMinute = proposalMinute)
    if (showTimePicker) {
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title            = { Text("Uhrzeit wählen") },
            text             = { TimePicker(state = timePickerState) },
            confirmButton    = {
                TextButton(onClick = {
                    proposalHour   = timePickerState.hour
                    proposalMinute = timePickerState.minute
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Abbrechen") } },
        )
    }

    val hasAddress = order.addrStreet.isNotBlank() || order.addrCity.isNotBlank()
    val deliveryOptions = order.products.map { it.deliveryOption }.toSet()
        .filter { it.isNotBlank() }.joinToString(", ")

    val navigateTo = rememberMapsNavigator()
    val mapsAddress = listOf(order.addrStreet, order.addrZip, order.addrCity)
        .filter { it.isNotBlank() }.joinToString(", ")

    Scaffold(
        topBar       = {
            SmhTopBar(
                title           = "Bestellung #${order.id}",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snackState) },
    ) { padding ->
        // Hinweis, dass gerade mit dem Server gesprochen wird
        if (speichert != null || aktualisiert || proposalBusy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(padding))
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── Kopfdaten ────────────────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    InfoRow("Datum",      deDate(order.orderDate))
                    InfoRow("Kunde",      order.recipient.ifBlank { "–" })
                    if (deliveryOptions.isNotBlank())
                        InfoRow("Versandart", deliveryOptions)
                }
            }

            // ── Lieferadresse ────────────────────────────────────────────
            if (hasAddress) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text  = "Lieferadresse",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        HorizontalDivider()
                        if (order.addrRecipient.isNotBlank())
                            Text(text = order.addrRecipient, style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium)
                        if (order.addrStreet.isNotBlank())
                            Text(text = order.addrStreet, style = MaterialTheme.typography.bodyMedium)
                        val cityLine = listOf(order.addrZip, order.addrCity)
                            .filter { it.isNotBlank() }.joinToString(" ")
                        if (cityLine.isNotBlank())
                            Text(text = cityLine, style = MaterialTheme.typography.bodyMedium)

                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick  = { navigateTo(mapsAddress) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Navigation, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Navigation starten")
                        }
                    }
                }
            }

            // ── Produkte + Aktionen ──────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text  = "Produkte",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    HorizontalDivider()

                    order.products.forEachIndexed { i, prod ->
                        if (i > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        fun markieren(art: String, aktion: suspend () -> Boolean) {
                            val schluessel = "$art:${prod.orderProductId}"
                            scope.launch {
                                busy = true; speichert = schluessel
                                val ok = aktion()
                                speichert = null; busy = false
                                if (ok) {
                                    bestaetigt = bestaetigt + schluessel   // sofort anzeigen, Liste lädt im Hintergrund nach
                                    proposalSnack = if (art == "p") "Als bezahlt markiert" else "Als geliefert markiert"
                                    aktualisiert = true
                                    try { onReload() } finally { aktualisiert = false }
                                } else proposalSnack = "Speichern fehlgeschlagen – bitte erneut versuchen"
                            }
                        }
                        ProductDetailRow(
                            prod    = prod.copy(
                                bezahlt   = prod.bezahlt || "p:${prod.orderProductId}" in bestaetigt,
                                geliefert = prod.geliefert || "g:${prod.orderProductId}" in bestaetigt,
                            ),
                            orderId = order.id,
                            busy    = busy,
                            speichertBezahlt  = speichert == "p:${prod.orderProductId}",
                            speichertGeliefert = speichert == "g:${prod.orderProductId}",
                            onMarkPaid      = { markieren("p") { BusinessOrdersRepository.markAsPaid(order.id, prod.orderProductId) } },
                            onMarkDelivered = { markieren("g") { BusinessOrdersRepository.deliver(order.id, prod.orderProductId) } },
                        )
                    }
                }
            }

            // ── Liefervorschlag ──────────────────────────────────────
            if (orderShowsProposal(order)) Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text  = "Liefer-/Abholdatum vorschlagen",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    HorizontalDivider()

                    // Aktueller Status
                    if (order.liefervorschlagFormatted.isNotBlank()) {
                        val cs = MaterialTheme.colorScheme
                        val (statusBg, statusFg, statusText) = when (order.liefervorschlagStatus) {
                            "confirmed" -> Triple(cs.tertiaryContainer, cs.onTertiaryContainer, "✓ Vom Kunden bestätigt")
                            "rejected"  -> Triple(cs.errorContainer,    cs.onErrorContainer,    "✗ Vom Kunden abgelehnt")
                            else        -> Triple(cs.secondaryContainer, cs.onSecondaryContainer, "⏳ Wartet auf Kundenrückmeldung")
                        }
                        Surface(color = statusBg, shape = MaterialTheme.shapes.small) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(statusText, color = statusFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Vorschlag: ${order.liefervorschlagFormatted}", fontSize = 12.sp, color = statusFg)
                            }
                        }
                    }

                    // Neuen Vorschlag erstellen
                    val dateLabel = if (proposalDate.isNotBlank()) {
                        val parts = proposalDate.split("-")
                        "${parts[2]}.${parts[1]}.${parts[0]} · %02d:%02d Uhr".format(proposalHour, proposalMinute)
                    } else "Datum & Uhrzeit wählen"

                    OutlinedButton(
                        onClick  = { showDatePicker = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(dateLabel)
                    }

                    Button(
                        onClick  = {
                            if (proposalDate.isBlank()) {
                                proposalSnack = "Bitte zuerst Datum & Uhrzeit wählen"
                                return@Button
                            }
                            val dt = "$proposalDate %02d:%02d".format(proposalHour, proposalMinute)
                            scope.launch {
                                proposalBusy = true
                                val ok = BusinessOrdersRepository.proposeDelivery(order.id, dt)
                                proposalSnack = if (ok) "Vorschlag gesendet" else "Fehler beim Senden"
                                proposalBusy = false
                                if (ok) { aktualisiert = true; try { onReload() } finally { aktualisiert = false } }
                            }
                        },
                        enabled  = !proposalBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (proposalBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary)
                        else Text(if (order.liefervorschlagStatus == "rejected") "Neuen Vorschlag senden" else "Vorschlag senden")
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ProductDetailRow(
    prod: BusinessOrderProduct,
    orderId: Int,
    busy: Boolean,
    speichertBezahlt: Boolean = false,
    speichertGeliefert: Boolean = false,
    onMarkPaid: () -> Unit,
    onMarkDelivered: () -> Unit,
) {
    val storniert = prod.productstatus.lowercase() == "canceled"

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = "${prod.quantity}× ${prod.title}" +
                        sizeLabel(prod.size).let { if (it.isNotEmpty()) " ($it)" else "" },
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text  = fmtCents(prod.price),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (prod.deliveryOption.isNotBlank()) {
                    Text(
                        text  = prod.deliveryOption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                prod.druckdatei?.let { url -> DruckdateiKnopf(url) }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (storniert) StatusChip("Storniert", false)
                else {
                    StatusChip(if (prod.bezahlt) "Bezahlt ✓" else "Nicht bezahlt", prod.bezahlt)
                    StatusChip(if (prod.geliefert) "Geliefert ✓" else "Nicht geliefert", prod.geliefert)
                }
            }
        }

        // Zahlung und Lieferung unabhängig voneinander (z. B. Abholung mit Barzahlung)
        if (!storniert && (!prod.bezahlt || !prod.geliefert)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (!prod.bezahlt) FilledTonalButton(onClick = onMarkPaid, enabled = !busy, modifier = Modifier.weight(1f)) {
                    if (speichertBezahlt) { CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp))
                        Text("Wird gespeichert …", style = MaterialTheme.typography.labelMedium) }
                    else Text("Als bezahlt markieren", style = MaterialTheme.typography.labelMedium)
                }
                if (!prod.geliefert) FilledTonalButton(onClick = onMarkDelivered, enabled = !busy, modifier = Modifier.weight(1f)) {
                    if (speichertGeliefert) { CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp))
                        Text("Wird gespeichert …", style = MaterialTheme.typography.labelMedium) }
                    else Text("Als geliefert markieren", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, erledigt: Boolean) {
    Surface(shape = MaterialTheme.shapes.small,
        color = if (erledigt) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
        Text(text, style = MaterialTheme.typography.labelSmall,
            color = if (erledigt) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium)
    }
}

/** Nassklebeetiketten / Wunschmotiv: A4-Druckdatei laden und teilen (öffnen, drucken, an Druckerei senden). */
@Composable
internal fun DruckdateiKnopf(url: String) {
    val scope = rememberCoroutineScope()
    val share = de.sags_mit_honig.shared.media.rememberSharer()
    var laedt by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf(false) }
    TextButton(onClick = {
        laedt = true; fehler = false
        scope.launch {
            val pdf = ladeBytes(url)
            laedt = false
            if (pdf != null && pdf.size > 4 && pdf.decodeToString(0, 4) == "%PDF") {
                val name = url.substringBefore('?').substringAfterLast('/').filter { it.isLetterOrDigit() }
                val art = when {
                    "/wunschmotiv/" in url -> "Wunschmotiv"
                    "/gutschein/" in url   -> "Gutschein"
                    else                   -> "Nassklebeetiketten"
                }
                share(if (art == "Gutschein") "Gutschein drucken" else "Druckdatei Etiketten", "Druckdatei $art",
                    de.sags_mit_honig.shared.media.ShareAttachment("druckdatei-${art.lowercase()}-$name.pdf", "application/pdf", pdf))
            } else fehler = true
        }
    }, enabled = !laedt, contentPadding = PaddingValues(0.dp)) {
        Text(if (laedt) "Druckdatei wird geladen …" else if (fehler) "Druckdatei nicht verfügbar – erneut versuchen" else "Druckdatei (PDF)")
    }
}
