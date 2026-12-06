package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.web.PlatformPdfScreen
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.DealerBill
import de.sags_mit_honig.app.utils.DealerBillsRepository
import de.sags_mit_honig.app.utils.DealerBillsResult
import de.sags_mit_honig.app.utils.DealerWithBills
import kotlin.math.abs

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

private fun initials(first: String, last: String): String {
    val f = first.firstOrNull()?.uppercaseChar() ?: ""
    val l = last.firstOrNull()?.uppercaseChar() ?: ""
    return "$f$l"
}

@Composable
fun DealerBillsScreen(onBack: () -> Unit) {
    var result    by remember { mutableStateOf<DealerBillsResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var query     by remember { mutableStateOf("") }

    var pdfUrl by remember { mutableStateOf<String?>(null) }

    if (pdfUrl != null) {
        PlatformPdfScreen(
            title  = "Händlerrechnung",
            url    = pdfUrl!!,
            onBack = { pdfUrl = null },
        )
        return
    }

    LaunchedEffect(Unit) {
        when (val r = DealerBillsRepository.load()) {
            is DealerBillsResult.Success -> result   = r
            is DealerBillsResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    val filtered = remember(result, query) {
        result?.dealers?.filter { d ->
            if (query.isBlank()) return@filter true
            val q = query.trim().lowercase()
            d.firstname.lowercase().contains(q) ||
            d.lastname.lowercase().contains(q) ||
            d.customerNumber.lowercase().contains(q) ||
            d.email.lowercase().contains(q) ||
            d.dealerId.toString().contains(q)
        } ?: emptyList()
    }

    val totalBills = remember(filtered) { filtered.sumOf { it.bills.size } }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Händlerrechnungen",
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
                    Text("Händlerrechnungen konnten nicht geladen werden.")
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
                            placeholder   = { Text("Händler suchen …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        Text(
                            text     = "${filtered.size} Händler · $totalBills Rechnungen",
                            style    = MaterialTheme.typography.labelMedium,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    filtered.forEach { dealer ->
                        item(key = "header-${dealer.dealerId}") {
                            var expanded by remember { mutableStateOf(false) }
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                DealerHeader(
                                    dealer   = dealer,
                                    expanded = expanded,
                                    onClick  = { expanded = !expanded },
                                )
                                if (expanded) {
                                    dealer.bills.forEach { bill ->
                                        BillCard(
                                            bill      = bill,
                                            onOpenPdf = { link ->
                                                pdfUrl = "https://www.sags-mit-honig.de/storage$link"
                                            },
                                        )
                                    }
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
private fun DealerHeader(dealer: DealerWithBills, expanded: Boolean, onClick: () -> Unit) {
    val totalAmount = dealer.bills.sumOf { it.provision }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape    = MaterialTheme.shapes.extraLarge,
                color    = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text       = initials(dealer.firstname, dealer.lastname),
                        style      = MaterialTheme.typography.labelMedium,
                        color      = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = "${dealer.firstname} ${dealer.lastname}",
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color      = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text  = "${dealer.customerNumber} · ${dealer.bills.size} Rechnungen",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text       = formatCents(totalAmount),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color      = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text  = "Gesamt",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp
                              else Icons.Outlined.KeyboardArrowDown,
                contentDescription = if (expanded) "Zuklappen" else "Aufklappen",
                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun BillCard(
    bill: DealerBill,
    onOpenPdf: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text  = formatDate(bill.date),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text  = "Nr. ${bill.id} · IBAN: ${bill.iban.takeLast(4).ifBlank { "–" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text       = formatCents(bill.provision),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                if (bill.billLink.isNotBlank()) {
                    TextButton(
                        onClick        = { onOpenPdf(bill.billLink) },
                        contentPadding = PaddingValues(0.dp),
                        modifier       = Modifier.height(28.dp),
                    ) {
                        Text("PDF", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
