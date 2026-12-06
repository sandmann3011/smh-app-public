package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.AccountTransaction
import de.sags_mit_honig.app.utils.BusinessPaymentsRepository
import de.sags_mit_honig.app.utils.BusinessPaymentsResult
import kotlin.math.abs

private fun formatCentsBP(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private fun formatDateBP(raw: String): String = deDate(raw, withTime = false)

@Composable
fun BusinessPaymentsScreen(onBack: () -> Unit) {
    var result    by remember { mutableStateOf<BusinessPaymentsResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        when (val r = BusinessPaymentsRepository.load()) {
            is BusinessPaymentsResult.Success -> result   = r
            is BusinessPaymentsResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Kontoauszug",
                canNavigateBack = true,
                onNavigateBack  = onBack,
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
                    Text("Kontoauszug konnte nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null -> {
                    val data = result!!.data
                    LazyColumn(
                        contentPadding      = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    val cal = remember { Calendar.getInstance() }
                                    val monthName = remember {
                                        cal.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.GERMAN)
                                            ?: ""
                                    }
                                    val year = remember { cal.get(Calendar.YEAR) }
                                    Text(
                                        "Aktueller Monatsumsatz $monthName $year",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                    )
                                    Text(
                                        formatCentsBP(data.balance),
                                        style      = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color      = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }

                        if (data.transactions.isEmpty()) {
                            item {
                                Text(
                                    "Keine Transaktionen vorhanden.",
                                    modifier = Modifier.padding(top = 24.dp),
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            item {
                                Text(
                                    "${data.transactions.size} Buchungen",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            items(data.transactions, key = { it.id }) { tx ->
                                TransactionCard(tx)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionCard(tx: AccountTransaction) {
    val isPositive = tx.amount >= 0
    val amountColor = if (isPositive)
        Color(0xFF2E7D32)
    else
        MaterialTheme.colorScheme.error

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment     = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    formatDateBP(tx.bookingDate),
                    style      = MaterialTheme.typography.bodySmall,
                    color      = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                )
                if (tx.vwz.isNotBlank()) {
                    Text(
                        tx.vwz,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (tx.recipient.isNotBlank()) {
                    Text(
                        tx.recipient,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (tx.orderId.isNotBlank() && tx.orderId != "0" && tx.orderId != "null") {
                    Text(
                        "Bestell-Nr. ${tx.orderId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    (if (isPositive) "+" else "") + formatCentsBP(tx.amount),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color      = amountColor,
                )
                Text(
                    "Gesamtumsatz: " + formatCentsBP(tx.balance),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
