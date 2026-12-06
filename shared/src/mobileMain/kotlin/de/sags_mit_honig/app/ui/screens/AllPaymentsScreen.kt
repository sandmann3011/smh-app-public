package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.app.utils.zahlungsartText
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.AllPaymentsRepository
import de.sags_mit_honig.app.utils.AllPaymentsResult
import de.sags_mit_honig.app.utils.OrderBalance
import de.sags_mit_honig.app.utils.Payment
import kotlin.math.abs

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

@Composable
fun AllPaymentsScreen(onBack: () -> Unit, onLogout: () -> Unit = {}) {
    var result    by remember { mutableStateOf<AllPaymentsResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var query     by remember { mutableStateOf("") }
    var onlyOpen  by remember { mutableStateOf(false) }

    var selectedOrderId by remember { mutableStateOf<Int?>(null) }

    if (selectedOrderId != null) {
        AdminOrderDetailScreen(
            orderId  = selectedOrderId!!,
            onBack   = { selectedOrderId = null },
            onLogout = onLogout,
        )
        return
    }

    LaunchedEffect(Unit) {
        when (val r = AllPaymentsRepository.load()) {
            is AllPaymentsResult.Success -> result   = r
            is AllPaymentsResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    val grouped = remember(result, query, onlyOpen) {
        val payments = result?.payments ?: return@remember emptyMap()
        val balances = result?.orderBalances ?: emptyMap()

        payments
            .filter { p ->
                if (query.isBlank()) true
                else {
                    val q = query.trim().lowercase()
                    p.orderId.toString().contains(q) ||
                    p.id.toString().contains(q) ||
                    p.paymentType.lowercase().contains(q) ||
                    p.paymentDetails.lowercase().contains(q)
                }
            }
            .groupBy { it.orderId }
            .filter { (oid, _) ->
                if (!onlyOpen) true
                else {
                    val b = balances[oid]
                    b == null || !b.isSettled
                }
            }
            .toList().sortedByDescending { it.first }.toMap()  // neueste Bestellung zuerst
    }

    val openCount = remember(result) {
        val balances = result?.orderBalances ?: emptyMap()
        balances.values.count { !it.isSettled }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Zahlungen",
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
                    Text("Zahlungen konnten nicht geladen werden.")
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
                            placeholder   = { Text("Bestell-Nr., Zahlungsart …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        Row(
                            modifier              = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment     = Alignment.CenterVertically,
                        ) {
                            Text(
                                text  = "${grouped.size} Bestellungen · ${grouped.values.sumOf { it.size }} Zahlungen",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (openCount > 0) {
                        item {
                            FilterChip(
                                selected = onlyOpen,
                                onClick  = { onlyOpen = !onlyOpen },
                                label    = {
                                    Text(if (onlyOpen) "Nur offene ($openCount)" else "Offene anzeigen ($openCount)")
                                },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Warning, null, modifier = Modifier.size(16.dp))
                                },
                            )
                        }
                    }

                    grouped.forEach { (orderId, orderPayments) ->
                        val balance = result?.orderBalances?.get(orderId)
                        item(key = "header-$orderId") {
                            OrderPaymentHeader(
                                orderId  = orderId,
                                balance  = balance,
                                onClick  = { selectedOrderId = orderId },
                            )
                        }
                        items(orderPayments, key = { it.id }) { payment ->
                            PaymentCard(payment)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderPaymentHeader(orderId: Int, balance: OrderBalance?, onClick: () -> Unit) {
    val isOpen = balance != null && !balance.isSettled
    val bg = if (isOpen) MaterialTheme.colorScheme.errorContainer
             else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (isOpen) MaterialTheme.colorScheme.onErrorContainer
             else MaterialTheme.colorScheme.onSecondaryContainer

    Card(
        onClick  = onClick,
        colors   = CardDefaults.cardColors(containerColor = bg),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isOpen) {
                        Icon(Icons.Outlined.Warning, null,
                            modifier = Modifier.size(16.dp), tint = fg)
                    }
                    Text(
                        text       = "Bestellung #$orderId",
                        style      = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color      = fg,
                    )
                }
                Text("Details →", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
            }

            if (balance != null && isOpen) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text       = "Saldo: ${formatCents(balance.balance)}",
                    style      = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color      = fg,
                )
            }
        }
    }
}

@Composable
private fun PaymentCard(payment: Payment) {
    val isLastschrift = payment.paymentType.equals("Lastschrift", ignoreCase = true)
    val stateLabel = when (payment.paymentState.lowercase()) {
        "open"         -> "offen"
        "sepa_created" -> "SEPA erstellt"
        "finished"     -> "abgeschlossen"
        ""             -> "offen"
        else           -> payment.paymentState
    }
    val stateColor = when (payment.paymentState.lowercase()) {
        "sepa_created" -> MaterialTheme.colorScheme.primary
        "finished"     -> MaterialTheme.colorScheme.onSurfaceVariant
        else           -> MaterialTheme.colorScheme.error
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text       = zahlungsartText(payment.paymentType),
                        style      = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (isLastschrift) {
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = stateColor.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text     = stateLabel,
                                style    = MaterialTheme.typography.labelSmall,
                                color    = stateColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text  = formatDate(payment.paymentDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (payment.paymentDetails.isNotBlank()) {
                    Text(
                        text     = payment.paymentDetails,
                        style    = MaterialTheme.typography.bodySmall,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
            Text(
                text       = formatCents(payment.amount),
                style      = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
