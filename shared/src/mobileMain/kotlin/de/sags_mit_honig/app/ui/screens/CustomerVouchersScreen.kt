package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ─── Model ───────────────────────────────────────────────────────────────────

private data class CustomerVoucherItem(
    val id: Int,
    val voucherCode: String,
    val orderId: Int,
    val status: String,
    val ammount: Int,
    val orderDate: String,
)

// ─── Network ─────────────────────────────────────────────────────────────────

private fun cvCookies() =
    CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun fetchCustomerVouchers(customerId: Int): List<CustomerVoucherItem> =
    withContext(Dispatchers.IO) {
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/voucher/forUser/$customerId")
            .openConnection() as HttpURLConnection
        conn.apply {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Cookie", cvCookies())
        }
        val json = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        val arr = json.optJSONArray("vouchers") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            CustomerVoucherItem(
                id          = o.getInt("id"),
                voucherCode = o.optString("voucherCode"),
                orderId     = o.optInt("orderId"),
                status      = o.optString("status"),
                ammount     = o.optInt("ammount"),
                orderDate   = o.optString("orderDate"),
            )
        }
    }

// ─── Status helpers ───────────────────────────────────────────────────────────

private fun cvStatusColor(status: String) = when (status) {
    "new"       -> Color(0xFF1565C0)
    "payed"     -> Color(0xFF2E7D32)
    "sent"      -> Color(0xFF00796B)
    "partially" -> Color(0xFFE65100)
    "used"      -> Color(0xFF616161)
    else        -> Color(0xFF9E9E9E)
}

private fun cvFormatCent(cents: Int) = "%.2f €".format(cents / 100.0)

@Composable
private fun CvStatusChip(status: String) {
    val color = cvStatusColor(status)
    Surface(color = color.copy(alpha = 0.15f), shape = MaterialTheme.shapes.extraSmall) {
        Text(
            text     = status,
            color    = color,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// ─── Screen ──────────────────────────────────────────────────────────────────

@Composable
fun CustomerVouchersScreen(
    customerId: Int,
    customerName: String,
    onBack: () -> Unit,
    onBuyVoucher: () -> Unit,
) {
    var vouchers by remember { mutableStateOf<List<CustomerVoucherItem>?>(null) }
    var loading  by remember { mutableStateOf(true) }
    var error    by remember { mutableStateOf<String?>(null) }
    var detailId by remember { mutableStateOf<Int?>(null) }
    val scope    = rememberCoroutineScope()

    fun load() {
        scope.launch {
            loading = true; error = null
            try { vouchers = fetchCustomerVouchers(customerId) }
            catch (e: Exception) { error = e.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    if (detailId != null) {
        VoucherDetailScreen(
            voucherId = detailId!!,
            onBack    = { detailId = null; load() },
        )
        return
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Gutscheine · $customerName",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onBuyVoucher) {
                Icon(Icons.Default.Add, contentDescription = "Gutschein kaufen")
            }
        },
    ) { padding ->
        when {
            loading -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }

            error != null -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) { Text("Fehler: $error", color = MaterialTheme.colorScheme.error) }

            vouchers.isNullOrEmpty() -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        "Keine Gutscheine vorhanden",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onBuyVoucher) { Text("Gutschein kaufen") }
                }
            }

            else -> LazyColumn(
                modifier       = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                items(vouchers!!, key = { it.id }) { v ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { detailId = v.id }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(v.voucherCode, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(
                                "Bestellung #${v.orderId}",
                                fontSize = 11.sp,
                                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (v.orderDate.isNotBlank()) {
                                Text(
                                    deDate(v.orderDate),
                                    fontSize = 11.sp,
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                cvFormatCent(v.ammount),
                                fontWeight = FontWeight.Bold,
                                fontSize   = 14.sp,
                            )
                            CvStatusChip(v.status)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
