package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.CartRepository
import de.sags_mit_honig.app.utils.CheckoutOverview
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "$euro,${cent.toString().padStart(2, '0')} €"
}

private fun paymentLabel(method: String) = when (method) {
    "paypal"      -> "PayPal"
    "lastschrift" -> "Lastschrift"
    "vorkasse"    -> "Vorkasse"
    "gutschein"   -> "Gutschein"
    else          -> method
}

private val GRAM_SLUGS = setOf("honig", "blueten", "waldhonig", "rapshonig", "lindenblueten",
    "akazienhonig", "sommerhonig", "fruehlingshonig", "goldenestroepfchen", "gastgeschenk")

private fun sizeLabel(slug: String, size: String): String {
    val isGram = GRAM_SLUGS.any { slug.lowercase().contains(it) }
    val isPaten = slug.lowercase().contains("patenschaft")
    return when {
        slug == "gutschein" -> when (size) { "1" -> "Promo"; "2" -> "Small"; else -> "Normal" }
        slug == "gastgeschenk" -> "30g"
        isPaten -> when (size) { "2" -> "Zum Verschenken"; else -> "Für mich" }
        isGram -> when (size) { "1" -> "30g"; "2" -> "250g"; else -> "500g" }
        else -> when (size) { "2" -> "Small"; else -> "Normal" }
    }
}

@Composable
fun CheckoutOverviewScreen(
    overview: CheckoutOverview,
    onBack: () -> Unit,
    onOrderCompleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sendConfirmation by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Bestellübersicht",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── Kundenbestellung ─────────────────────────────────
            if (overview.isCustomerMode && overview.customerName.isNotBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Bestellung für Kunden",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(overview.customerName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }

            // ── Zahlungsart ──────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Zahlungsart", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(paymentLabel(overview.paymentMethod),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium)
                }
            }

            // ── Artikel ──────────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Artikel", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp))
                    HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))

                    overview.items.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text("${item.quantity}×",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(28.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium)
                                Text(
                                    if (item.isEvent) item.dealerName
                                    else "${item.dealerName} · ${if (item.groesseText.isNotBlank() && item.slug != "gutschein" && item.slug != "gastgeschenk" && !item.slug.lowercase().contains("patenschaft")) item.groesseText else sizeLabel(item.slug, item.size)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(item.deliveryOption,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(formatCents(item.cartPrice),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            // ── Zusammenfassung ───────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Summe (${overview.itemCount} Artikel)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatCents(overview.cartSum),
                            style = MaterialTheme.typography.bodySmall)
                    }

                    if (overview.deliveryCosts > 0) {
                        val dest = listOf(overview.deliveryZip, overview.deliveryCity)
                            .filter { it.isNotBlank() }.joinToString(" ")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Lieferkosten${if (dest.isNotBlank()) " nach $dest" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatCents(overview.deliveryCosts),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }

            overview.rabatt?.let { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(r.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("−${formatCents(r.summe)}", style = MaterialTheme.typography.bodySmall)
                }
            }
                    if (overview.vouchers.isNotEmpty()) {
                        overview.vouchers.forEach { v ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("Gutschein ${v.code}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (v.rest > 0) Text("Restguthaben danach: ${formatCents(v.rest)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("−${formatCents(v.amount)}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Zu bezahlender Betrag",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium)
                        Text(formatCents(overview.paymentSum),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            if (error != null) {
                Text(error ?: "", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }

            // ── E-Mail-Bestätigung (nur Customer-Modus) ─────────
            if (overview.isCustomerMode) {
                Row(
                    modifier          = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked         = sendConfirmation,
                        onCheckedChange = { sendConfirmation = it },
                    )
                    Text("Bestellbestätigung per E-Mail senden",
                        style    = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 4.dp))
                }
            }

            // ── Aktionen ──────────────────────────────────────────
            Button(
                onClick  = {
                    scope.launch {
                        busy = true
                        error = null
                        val ok = CartRepository.completeOrder(
                            isCustomerMode   = overview.isCustomerMode,
                            sendConfirmation = sendConfirmation,
                        )
                        busy = false
                        if (ok) onOrderCompleted()
                        else error = "Bestellung konnte nicht abgeschlossen werden."
                    }
                },
                enabled  = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (overview.isCustomerMode) "Bestellung absenden" else "Kostenpflichtig bestellen")
            }

            OutlinedButton(
                onClick  = onBack,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Abbrechen") }

            Spacer(Modifier.height(88.dp))
        }
    }
}
