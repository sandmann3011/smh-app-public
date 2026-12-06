package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ─── Model ───────────────────────────────────────────────────────────────────

private data class VoucherItem(
    val id: Int,
    val voucherCode: String,
    val orderId: Int,
    val status: String,
    val ammount: Int,
    val customerName: String,
    val customerEmail: String,
)

private data class VoucherDetail(
    val id: Int,
    val voucherCode: String,
    val orderId: Int,
    val status: String,
    val ammount: Int,
    val orderDate: String,
    val customerName: String,
    val customerNumber: String,
    val customerEmail: String,
    val addressRecipient: String,
    val addressStreet: String,
    val addressCity: String,
    val usedList: List<Pair<Int, Int>>,   // orderId → ammount
    val usedAmount: Int,
    val remainingAmount: Int,
)

// ─── Repository ──────────────────────────────────────────────────────────────

private fun cookies() =
    CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun fetchVouchers(): List<VoucherItem> = withContext(Dispatchers.IO) {
    val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/allVouchers")
        .openConnection() as HttpURLConnection
    conn.apply {
        connectTimeout = 10000; readTimeout = 10000
        setRequestProperty("Cookie", cookies())
    }
    val json = JSONObject(conn.inputStream.bufferedReader().readText())
    conn.disconnect()
    val arr = json.getJSONArray("vouchers")
    (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        VoucherItem(
            id            = o.getInt("id"),
            voucherCode   = o.getString("voucherCode"),
            orderId       = o.getInt("orderId"),
            status        = o.getString("status"),
            ammount       = o.getInt("ammount"),
            customerName  = o.optString("customerName"),
            customerEmail = o.optString("customerEmail"),
        )
    }
}

private suspend fun fetchVoucherDetail(id: Int): VoucherDetail = withContext(Dispatchers.IO) {
    val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/voucher/details/$id")
        .openConnection() as HttpURLConnection
    conn.apply {
        connectTimeout = 10000; readTimeout = 10000
        setRequestProperty("Cookie", cookies())
    }
    val json = JSONObject(conn.inputStream.bufferedReader().readText())
    conn.disconnect()
    val addr     = json.getJSONObject("address")
    val usedArr  = json.getJSONArray("usedList")
    val used     = (0 until usedArr.length()).map { i ->
        val u = usedArr.getJSONObject(i)
        Pair(u.getInt("orderId"), u.getInt("ammount"))
    }
    VoucherDetail(
        id               = json.getInt("id"),
        voucherCode      = json.getString("voucherCode"),
        orderId          = json.getInt("orderId"),
        status           = json.getString("status"),
        ammount          = json.getInt("ammount"),
        orderDate        = json.optString("orderDate"),
        customerName     = json.optString("customerName"),
        customerNumber   = json.optString("customerNumber"),
        customerEmail    = json.optString("customerEmail"),
        addressRecipient = addr.optString("recipient"),
        addressStreet    = addr.optString("street"),
        addressCity      = addr.optString("city"),
        usedList         = used,
        usedAmount       = json.getInt("usedAmount"),
        remainingAmount  = json.getInt("remainingAmount"),
    )
}

private suspend fun changeVoucherStatus(id: Int, status: String): Boolean = withContext(Dispatchers.IO) {
    val body = "voucherId=$id&status=${URLEncoder.encode(status, "UTF-8")}"
    val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/voucher/changeStatus")
        .openConnection() as HttpURLConnection
    conn.apply {
        requestMethod = "POST"; doOutput = true
        connectTimeout = 10000; readTimeout = 10000
        setRequestProperty("Cookie", cookies())
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        outputStream.write(body.toByteArray())
    }
    val json = JSONObject(conn.inputStream.bufferedReader().readText())
    conn.disconnect()
    json.optBoolean("success", false)
}

private suspend fun sendVoucher(id: Int): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/voucher/send/$id")
        .openConnection() as HttpURLConnection
    conn.apply {
        connectTimeout = 15000; readTimeout = 15000
        setRequestProperty("Cookie", cookies())
    }
    val json = JSONObject(conn.inputStream.bufferedReader().readText())
    conn.disconnect()
    Pair(json.optBoolean("success", false), json.optString("email"))
}

// ─── Status helpers ───────────────────────────────────────────────────────────

private val voucherStatuses = listOf("new", "payed", "sent", "partially", "used")

private fun statusColor(status: String) = when (status) {
    "new"       -> Color(0xFF1565C0)
    "payed"     -> Color(0xFF2E7D32)
    "sent"      -> Color(0xFF00796B)
    "partially" -> Color(0xFFE65100)
    "used"      -> Color(0xFF616161)
    else        -> Color(0xFF9E9E9E)
}

private fun formatCent(cents: Int) = "%.2f €".format(cents / 100.0)

// ─── List Screen ─────────────────────────────────────────────────────────────

@Composable
fun AllVouchersScreen(onBack: () -> Unit) {
    var vouchers   by remember { mutableStateOf<List<VoucherItem>?>(null) }
    var loading    by remember { mutableStateOf(true) }
    var error      by remember { mutableStateOf<String?>(null) }
    var query      by remember { mutableStateOf("") }
    var detailId   by remember { mutableStateOf<Int?>(null) }
    val scope      = rememberCoroutineScope()

    fun load() {
        scope.launch {
            loading = true; error = null
            try { vouchers = fetchVouchers() } catch (e: Exception) { error = e.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    if (detailId != null) {
        VoucherDetailScreen(
            voucherId = detailId!!,
            onBack    = {
                detailId = null
                load()   // refresh list after possible status change
            },
        )
        return
    }

    val filtered = vouchers?.filter { v ->
        query.isBlank() ||
        v.voucherCode.contains(query, ignoreCase = true) ||
        v.customerName.contains(query, ignoreCase = true) ||
        v.id.toString().contains(query)
    } ?: emptyList()

    Scaffold(
        topBar = { SmhTopBar(title = "Alle Gutscheine", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            OutlinedTextField(
                value         = query,
                onValueChange = { query = it },
                placeholder   = { Text("Suchen…") },
                leadingIcon   = { Icon(Icons.Default.Search, null) },
                singleLine    = true,
                modifier      = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(filtered, key = { it.id }) { v ->
                        VoucherListItem(v, onClick = { detailId = v.id })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun VoucherListItem(v: VoucherItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text       = v.voucherCode,
                fontWeight = FontWeight.SemiBold,
                fontSize   = 15.sp,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
            )
            if (v.customerName.isNotBlank()) {
                Text(
                    text     = v.customerName,
                    fontSize = 12.sp,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text     = "Bestellung #${v.orderId}",
                fontSize = 11.sp,
                color    = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text       = formatCent(v.ammount),
                fontWeight = FontWeight.Bold,
                fontSize   = 14.sp,
            )
            StatusChip(v.status)
        }
    }
}

@Composable
private fun StatusChip(status: String) {
    Surface(
        color  = statusColor(status).copy(alpha = 0.15f),
        shape  = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text     = status,
            color    = statusColor(status),
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// ─── Detail Screen ────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoucherDetailScreen(voucherId: Int, onBack: () -> Unit) {
    var detail       by remember { mutableStateOf<VoucherDetail?>(null) }
    var loading      by remember { mutableStateOf(true) }
    var error        by remember { mutableStateOf<String?>(null) }
    var statusExpanded by remember { mutableStateOf(false) }
    var saving       by remember { mutableStateOf(false) }
    var snackMsg     by remember { mutableStateOf<String?>(null) }
    var sending      by remember { mutableStateOf(false) }
    val scope        = rememberCoroutineScope()
    val snackState   = remember { SnackbarHostState() }

    fun load() {
        scope.launch {
            loading = true; error = null
            try { detail = fetchVoucherDetail(voucherId) } catch (e: Exception) { error = e.message }
            loading = false
        }
    }
    LaunchedEffect(voucherId) { load() }
    LaunchedEffect(snackMsg) {
        snackMsg?.let { snackState.showSnackbar(it); snackMsg = null }
    }

    Scaffold(
        topBar       = { SmhTopBar(title = "Gutschein #$voucherId", canNavigateBack = true, onNavigateBack = onBack) },
        snackbarHost = { SnackbarHost(snackState) },
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
            }
            detail != null -> {
                val d = detail!!
                LazyColumn(
                    modifier            = Modifier.padding(padding).fillMaxSize(),
                    contentPadding      = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // ── Gutschein-Info ────────────────────────────────────
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Gutschein", style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary)
                                InfoRow("Code",      d.voucherCode)
                                InfoRow("Bestellung","#${d.orderId}")
                                InfoRow("Datum",     deDate(d.orderDate))
                                InfoRow("Wert",      formatCent(d.ammount))
                                InfoRow("Verbraucht",formatCent(d.usedAmount))
                                InfoRow("Verfügbar", formatCent(d.remainingAmount))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Status:", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(100.dp))
                                    StatusChip(d.status)
                                }
                            }
                        }
                    }

                    // ── Kunde ─────────────────────────────────────────────
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Kunde", style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary)
                                InfoRow("Name",      d.customerName)
                                InfoRow("Kunden-Nr", d.customerNumber)
                                InfoRow("E-Mail",    d.customerEmail)
                                if (d.addressRecipient.isNotBlank()) {
                                    Text("Lieferadresse", fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp))
                                    InfoRow("Empfänger", d.addressRecipient)
                                    InfoRow("Straße",    d.addressStreet)
                                    InfoRow("Ort",       d.addressCity)
                                }
                            }
                        }
                    }

                    // ── Verwendungen ──────────────────────────────────────
                    if (d.usedList.isNotEmpty()) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Verwendungen", style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary)
                                    d.usedList.forEach { (orderId, amt) ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Bestellung #$orderId", fontSize = 13.sp)
                                            Text(formatCent(amt), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── Aktionen ──────────────────────────────────────────
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Aktionen", style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary)

                                // Status ändern
                                var selectedStatus by remember(d.status) { mutableStateOf(d.status) }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExposedDropdownMenuBox(
                                        expanded          = statusExpanded,
                                        onExpandedChange  = { statusExpanded = it },
                                        modifier          = Modifier.weight(1f),
                                    ) {
                                        OutlinedTextField(
                                            value         = selectedStatus,
                                            onValueChange = {},
                                            readOnly      = true,
                                            label         = { Text("Status") },
                                            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(statusExpanded) },
                                            modifier      = Modifier.menuAnchor().fillMaxWidth(),
                                            singleLine    = true,
                                        )
                                        ExposedDropdownMenu(
                                            expanded          = statusExpanded,
                                            onDismissRequest  = { statusExpanded = false },
                                        ) {
                                            voucherStatuses.forEach { s ->
                                                DropdownMenuItem(
                                                    text    = { Text(s) },
                                                    onClick = { selectedStatus = s; statusExpanded = false },
                                                )
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                saving = true
                                                val ok = changeVoucherStatus(d.id, selectedStatus)
                                                if (ok) {
                                                    detail = d.copy(status = selectedStatus)
                                                    snackMsg = "Status gespeichert"
                                                } else {
                                                    snackMsg = "Fehler beim Speichern"
                                                }
                                                saving = false
                                            }
                                        },
                                        enabled = !saving && selectedStatus != d.status,
                                    ) {
                                        if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        else Text("Speichern")
                                    }
                                }

                                // Gutschein senden
                                Button(
                                    onClick = {
                                        scope.launch {
                                            sending = true
                                            val (ok, email) = sendVoucher(d.id)
                                            snackMsg = if (ok) "Gutschein gesendet an $email" else "Fehler beim Senden"
                                            if (ok) load()
                                            sending = false
                                        }
                                    },
                                    enabled = !sending,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (sending) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                        Spacer(Modifier.width(8.dp))
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text("Gutschein per E-Mail senden")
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
private fun InfoRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text     = "$label:",
            fontSize = 13.sp,
            color    = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(100.dp),
        )
        Text(text = value, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}
