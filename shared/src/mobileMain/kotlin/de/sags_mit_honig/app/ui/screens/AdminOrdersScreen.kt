package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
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
import de.sags_mit_honig.app.utils.AdminOrdersRepository
import de.sags_mit_honig.app.utils.AdminOrdersResult
import de.sags_mit_honig.app.utils.CustomerLoader
import kotlinx.coroutines.launch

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

private fun initials(first: String, last: String): String {
    val f = first.firstOrNull()?.uppercaseChar() ?: ""
    val l = last.firstOrNull()?.uppercaseChar() ?: ""
    return "$f$l"
}

private val adminStatusOptions = listOf(
    "new"       to "Neu",
    "open"      to "Offen",
    "payed"     to "Bezahlt",
    "sent"      to "Versendet",
    "delivered" to "Geliefert",
    "canceled"  to "Storniert",
)
private val adminStatusDefault = adminStatusOptions.map { it.first }.toSet() - "canceled"

@Composable
fun AdminOrdersScreen(onBack: () -> Unit, onLogout: () -> Unit = {}, onNavigateToCustomer: () -> Unit = {}) {
    var result    by remember { mutableStateOf<AdminOrdersResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var query     by remember { mutableStateOf("") }
    var selectedStatuses by remember { mutableStateOf(adminStatusDefault) }

    var selectedOrderId by remember { mutableStateOf<Int?>(null) }
    var customerLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    if (selectedOrderId != null) {
        AdminOrderDetailScreen(
            orderId  = selectedOrderId!!,
            onBack   = { selectedOrderId = null },
            onLogout = onLogout,
        )
        return
    }

    LaunchedEffect(Unit) {
        when (val r = AdminOrdersRepository.loadOrders()) {
            is AdminOrdersResult.Success -> result   = r
            is AdminOrdersResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    val filtered = remember(result, query, selectedStatuses) {
        result?.orders?.filter { o ->
            if (o.status.lowercase() !in selectedStatuses) return@filter false
            if (query.isBlank()) return@filter true
            val q = query.trim().lowercase()
            o.id.toString().contains(q) ||
            o.status.lowercase().contains(q) ||
            statusLabel(o.status).lowercase().contains(q) ||
            (o.customer?.firstname?.lowercase()?.contains(q) == true) ||
            (o.customer?.lastname?.lowercase()?.contains(q) == true) ||
            (o.customer?.customerNumber?.lowercase()?.contains(q) == true) ||
            (o.customer?.email?.lowercase()?.contains(q) == true)
        } ?: emptyList()
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Bestellungen",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    OrderStatusFilterMenu(
                        options  = adminStatusOptions,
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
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
                }

                result != null -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
                            text     = "${filtered.size} Bestellungen",
                            style    = MaterialTheme.typography.labelMedium,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    items(filtered, key = { it.id }) { order ->
                        AdminOrderCard(
                            order           = order,
                            onDetails       = { selectedOrderId = order.id },
                            customerLoading = customerLoading,
                            onCustomer      = { customerId ->
                                scope.launch {
                                    customerLoading = true
                                    val ok = CustomerLoader.loadById(customerId)
                                    customerLoading = false
                                    if (ok) onNavigateToCustomer()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminOrderCard(
    order: AdminOrder,
    onDetails: () -> Unit,
    customerLoading: Boolean,
    onCustomer: (Int) -> Unit,
) {
    val (badgeBg, badgeFg) = statusColors(order.status)
    val cust = order.customer

    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier              = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                        text  = formatDate(order.orderDate),
                        style = MaterialTheme.typography.titleSmall,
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

            if (cust != null) {
                HorizontalDivider()
                Row(
                    modifier          = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text  = initials(cust.firstname, cust.lastname),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Column {
                        Text(
                            text  = "${cust.firstname} ${cust.lastname}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text  = "${cust.customerNumber} · ${cust.email.ifBlank { "–" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onDetails, modifier = Modifier.weight(1f)) {
                    Text("Details")
                }
                if (cust != null) {
                    OutlinedButton(
                        onClick  = { onCustomer(cust.id) },
                        enabled  = !customerLoading,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (customerLoading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Person, contentDescription = null,
                                modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Kunde")
                    }
                }
            }
        }
    }
}
