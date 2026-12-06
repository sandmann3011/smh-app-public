package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.AdminOrder
import de.sags_mit_honig.app.utils.AdminOrderCustomer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray

private const val TAG = "CustOrdersScreen"

private suspend fun loadCustomerOrders(customerId: Int): List<AdminOrder>? = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de")
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/customer/orders/$customerId")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val code = conn.responseCode
        Log.d(TAG, "response=$code")
        if (code != 200) { conn.disconnect(); return@withContext null }

        val body = conn.inputStream.bufferedReader().readText()
        conn.disconnect()

        val arr = JSONArray(body)
        val orders = mutableListOf<AdminOrder>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val c = o.optJSONObject("customer")
            orders += AdminOrder(
                id        = o.optInt("id"),
                orderDate = o.optString("orderDate"),
                status    = o.optString("status"),
                customer  = c?.let {
                    AdminOrderCustomer(
                        id             = it.optInt("id"),
                        firstname      = it.optString("firstname"),
                        lastname       = it.optString("lastname"),
                        customerNumber = it.optString("customerNumber"),
                        email          = it.optString("email"),
                    )
                },
            )
        }
        orders
    } catch (e: Exception) {
        Log.e(TAG, "load failed", e)
        null
    }
}

private fun statusLabel(s: String) = when (s.lowercase()) {
    "canceled"  -> "Storniert"
    "delivered" -> "Geliefert"
    "open"      -> "Offen"
    "payed"     -> "Bezahlt"
    "sent"      -> "Versendet"
    "new"       -> "Neu"
    else        -> s
}

@Composable
private fun statusColors(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "canceled"  -> cs.errorContainer to cs.onErrorContainer
        "delivered" -> cs.tertiaryContainer to cs.onTertiaryContainer
        "payed", "sent" -> cs.primaryContainer to cs.onPrimaryContainer
        else        -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

@Composable
fun CustomerOrdersScreen(customerId: Int, onBack: () -> Unit, onLogout: () -> Unit = {}) {
    var orders    by remember { mutableStateOf<List<AdminOrder>?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var query     by remember { mutableStateOf("") }

    var selectedOrderId by remember { mutableStateOf<Int?>(null) }

    if (selectedOrderId != null) {
        AdminOrderDetailScreen(
            orderId  = selectedOrderId!!,
            onBack   = { selectedOrderId = null },
            onLogout = onLogout,
        )
        return
    }

    LaunchedEffect(customerId) {
        val result = loadCustomerOrders(customerId)
        if (result != null) orders = result else errorMsg = "Verbindungsfehler"
        isLoading = false
    }

    val filtered = remember(orders, query) {
        orders?.filter { o ->
            if (query.isBlank()) return@filter true
            val q = query.trim().lowercase()
            o.id.toString().contains(q) ||
            statusLabel(o.status).lowercase().contains(q) ||
            o.status.lowercase().contains(q)
        } ?: emptyList()
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Bestellungen",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                errorMsg != null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Bestellungen konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                orders != null && orders!!.isEmpty() -> Text(
                    text     = "Keine Bestellungen vorhanden.",
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value         = query,
                            onValueChange = { query = it },
                            placeholder   = { Text("Bestell-Nr. oder Status …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        Text("${filtered.size} Bestellungen",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp))
                    }

                    items(filtered, key = { it.id }) { order ->
                        CustOrderCard(order = order, onClick = { selectedOrderId = order.id })
                    }
                }
            }
        }
    }
}

@Composable
private fun CustOrderCard(order: AdminOrder, onClick: () -> Unit) {
    val (badgeBg, badgeFg) = statusColors(order.status)

    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick  = onClick,
    ) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text  = "Bestellung #${order.id}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text       = formatDate(order.orderDate),
                    style      = MaterialTheme.typography.titleSmall,
                )
            }
            Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
                Text(
                    text     = statusLabel(order.status),
                    color    = badgeFg,
                    style    = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
