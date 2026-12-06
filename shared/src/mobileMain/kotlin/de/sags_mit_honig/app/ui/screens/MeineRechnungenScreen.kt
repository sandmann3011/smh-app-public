package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import de.sags_mit_honig.shared.web.PlatformPdfScreen
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.DealerBill
import de.sags_mit_honig.app.utils.MyDealerBillsRepository
import de.sags_mit_honig.app.utils.MyDealerBillsResult
import kotlin.math.abs

private fun formatCentsMR(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private fun formatDateMR(iso: String): String = deDate(iso, withTime = false)

@Composable
fun MeineRechnungenScreen(onBack: () -> Unit) {
    var result    by remember { mutableStateOf<MyDealerBillsResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var pdfUrl    by remember { mutableStateOf<String?>(null) }

    if (pdfUrl != null) {
        PlatformPdfScreen(
            title  = "Meine Rechnung",
            url    = pdfUrl!!,
            onBack = { pdfUrl = null },
        )
        return
    }

    LaunchedEffect(Unit) {
        when (val r = MyDealerBillsRepository.load()) {
            is MyDealerBillsResult.Success -> result   = r
            is MyDealerBillsResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Meine Rechnungen",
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
                    Text("Rechnungen konnten nicht geladen werden.")
                    Text(
                        errorMsg ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                result != null -> {
                    val bills = result!!.data.bills
                    if (bills.isEmpty()) {
                        Text(
                            text     = "Keine Rechnungen vorhanden.",
                            modifier = Modifier.align(Alignment.Center),
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            contentPadding      = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item {
                                Text(
                                    text     = "${bills.size} Rechnung${if (bills.size != 1) "en" else ""}",
                                    style    = MaterialTheme.typography.labelMedium,
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            items(bills, key = { it.id }) { bill ->
                                MyBillCard(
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

@Composable
private fun MyBillCard(bill: DealerBill, onOpenPdf: (String) -> Unit) {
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
                    text       = formatDateMR(bill.date),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text  = "Nr. ${bill.id}  ·  ${bill.status}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text       = formatCentsMR(bill.provision),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                if (bill.billLink.isNotBlank()) {
                    TextButton(
                        onClick        = { onOpenPdf(bill.billLink) },
                        contentPadding = PaddingValues(0.dp),
                        modifier       = Modifier.height(28.dp),
                    ) {
                        Text("PDF öffnen", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
