package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.app.utils.zahlungsartText
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.web.PlatformPdfScreen
import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.AdminOrderDetailResult
import de.sags_mit_honig.app.utils.AdminOrdersRepository
import de.sags_mit_honig.app.utils.OrderInvoice
import de.sags_mit_honig.app.utils.OrderPayment
import de.sags_mit_honig.app.utils.OrderProduct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private val PAYMENT_TYPES = listOf(
    "bar"          to "Bar",
    "karte"        to "Karte",
    "vorkasse"     to "Vorkasse / Überweisung",
    "paypal"       to "PayPal",
    "Patenschaft"  to "Bestandteil der Patenschaft",
)

private suspend fun orderAction(url: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout    = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..399
    } catch (e: Exception) { false }
}

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

@Composable
fun AdminOrderDetailScreen(
    orderId: Int,
    onBack: () -> Unit,
    onLogout: () -> Unit = {},
) {
    var result    by remember { mutableStateOf<AdminOrderDetailResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    var invoiceUrl       by remember { mutableStateOf<String?>(null) }
    var webViewUrl       by remember { mutableStateOf<String?>(null) }
    var webViewTitle     by remember { mutableStateOf("") }
    var actionBusy       by remember { mutableStateOf(false) }
    var showPayDialog    by remember { mutableStateOf(false) }
    val scope            = rememberCoroutineScope()
    // Rechnung neu erzeugen (Admin): gewählte Rechnung, Zahlart, laufende Anfrage, Meldung
    var neuRechnung      by remember { mutableStateOf<OrderInvoice?>(null) }
    var neuZahlart       by remember { mutableStateOf("vorkasse") }
    var neuLaeuft        by remember { mutableStateOf<String?>(null) }
    var pdfStand         by remember { mutableStateOf(0L) }   // neu erzeugte PDF nicht aus dem Cache zeigen
    val snack            = remember { SnackbarHostState() }
    var meldung          by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(meldung) { meldung?.let { snack.showSnackbar(it); meldung = null } }

    if (invoiceUrl != null) {
        PlatformPdfScreen(title = "Rechnung", url = invoiceUrl!!, onBack = { invoiceUrl = null })
        return
    }

    if (webViewUrl != null) {
        PlatformWebViewScreen(
            title    = webViewTitle,
            url      = webViewUrl!!,
            onBack   = { webViewUrl = null },
            onLogout = onLogout,
        )
        return
    }

    var reloadTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(orderId, reloadTrigger) {
        isLoading = true
        result    = null
        errorMsg  = null
        when (val r = AdminOrdersRepository.loadDetail(orderId)) {
            is AdminOrderDetailResult.Success -> result   = r
            is AdminOrderDetailResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Bestellung #$orderId",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                errorMsg != null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text("Details konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null -> {
                    val d = result!!.detail
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // ── Status ───────────────────────────────────────────
                        DetailSection("Bestellung") {
                            InfoRow("Datum", d.orderDateFormatted)
                            InfoRow("Lieferung", d.deliveryDateFormatted)
                            InfoRow("Status", statusLabel(d.status))
                            if (d.deliveryCosts > 0)
                                InfoRow("Lieferkosten", formatCents(d.deliveryCosts))
                        }

                        // ── Produkte ─────────────────────────────────────────
                        DetailSection("Produkte") {
                            d.products.forEach { p ->
                                ProductRow(p)
                                if (p != d.products.last()) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            }
                        }

                        // ── Lieferadresse ─────────────────────────────────────
                        if (d.deliveryRecipient.isNotBlank()) {
                            DetailSection("Lieferadresse") {
                                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.LocationOn, null, modifier = Modifier.size(16.dp).padding(top = 2.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Column {
                                        Text(d.deliveryRecipient, style = MaterialTheme.typography.bodyMedium)
                                        Text("${d.deliveryStreet}, ${d.deliveryZip} ${d.deliveryCity}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        // ── Zahlungen ─────────────────────────────────────────
                        if (d.payments.isNotEmpty()) {
                            DetailSection("Zahlungen") {
                                d.payments.forEach { p -> PaymentRow(p) }
                            }
                        }

                        // ── Kunde ─────────────────────────────────────────────
                        DetailSection("Kunde") {
                            val c = d.customer
                            InfoRow("Name", "${c.firstname} ${c.lastname}")
                            InfoRow("Kundennr.", c.customerNumber)
                            if (c.email.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(vertical = 3.dp)) {
                                    Icon(Icons.Outlined.Email, null, modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(c.email, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (c.telefon.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(vertical = 3.dp)) {
                                    Icon(Icons.Outlined.Phone, null, modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(c.telefon, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (c.street.isNotBlank()) {
                                InfoRow("Adresse", "${c.street} ${c.streetnumber}, ${c.zipcode} ${c.city}")
                            }
                        }

                        // ── Aktionen ──────────────────────────────────────────
                        DetailSection("Aktionen") {
                            d.invoices.forEach { inv ->
                                val nummer = "$orderId-${inv.dealerId}"
                                OutlinedButton(
                                    onClick  = { invoiceUrl = "https://www.sags-mit-honig.de/storage${inv.invoicePath}" +
                                        (if (pdfStand > 0) "?v=$pdfStand" else "") },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Rechnung: ${inv.dealerName}") }
                                OutlinedButton(
                                    onClick  = { neuZahlart = zahlartAusZahlungen(d.payments); neuRechnung = inv },
                                    enabled  = neuLaeuft == null,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (neuLaeuft == nummer) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp)); Text("Rechnung $nummer wird erzeugt …")
                                    } else Text("Rechnung $nummer neu erzeugen")
                                }
                            }
                            neuRechnung?.let { inv ->
                                val nummer = "$orderId-${inv.dealerId}"
                                AlertDialog(
                                    onDismissRequest = { neuRechnung = null },
                                    title = { Text("Rechnung $nummer neu erzeugen") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text("Die Rechnung wird mit dem aktuellen Layout neu erstellt. Die bisherige Fassung wird auf dem Server gesichert.",
                                                style = MaterialTheme.typography.bodySmall)
                                            Spacer(Modifier.height(6.dp))
                                            Text("Zahlungshinweis auf der Rechnung:", style = MaterialTheme.typography.labelLarge)
                                            ZAHLARTEN.forEach { (wert, text) ->
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    RadioButton(selected = neuZahlart == wert, onClick = { neuZahlart = wert })
                                                    Text(text, style = MaterialTheme.typography.bodyMedium)
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            neuRechnung = null
                                            neuLaeuft = nummer
                                            scope.launch {
                                                val r = try {
                                                    de.sags_mit_honig.shared.net.SmhApi.get(
                                                        "https://www.sags-mit-honig.de/admin/rechnung-neu/$nummer?zahlart=$neuZahlart", timeoutMs = 60_000)
                                                } catch (e: Exception) { null }
                                                neuLaeuft = null
                                                if (r != null && r.code == 200) {
                                                    pdfStand = kotlin.time.Clock.System.now().toEpochMilliseconds()
                                                    meldung = "Rechnung $nummer neu erzeugt"
                                                } else meldung = r?.body?.trim()?.lineSequence()?.firstOrNull()?.take(160)
                                                    ?.ifBlank { null } ?: "Rechnung konnte nicht erzeugt werden"
                                            }
                                        }) { Text("Neu erzeugen") }
                                    },
                                    dismissButton = { TextButton(onClick = { neuRechnung = null }) { Text("Abbrechen") } },
                                )
                            }
                            if (d.invoices.isEmpty() && d.invoiceLink.isNotBlank()) {
                                OutlinedButton(
                                    onClick  = { invoiceUrl = d.invoiceLink },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Rechnung öffnen") }
                            }
                            OutlinedButton(
                                onClick  = {
                                    webViewTitle = "Kundenseite"
                                    webViewUrl   = "$BASE_URL/customer/search?userId=${d.customer.id}"
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Kundenseite öffnen") }

                            if (d.status != "delivered" && d.status != "canceled") {
                                FilledTonalButton(
                                    onClick  = {
                                        scope.launch {
                                            actionBusy = true
                                            val ok = orderAction("https://www.sags-mit-honig.de/index.php/orders/markAsDelivered/$orderId")
                                            actionBusy = false
                                            if (ok) reloadTrigger++
                                        }
                                    },
                                    enabled  = !actionBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (actionBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    else Text("Als geliefert markieren")
                                }
                            }

                            val hasRealPayment = d.payments.any { it.amount != 0 }
                            if (d.status != "canceled" && !hasRealPayment) {
                                FilledTonalButton(
                                    onClick  = { showPayDialog = true },
                                    enabled  = !actionBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Als bezahlt markieren …") }
                            }

                            if (d.status != "canceled") {
                                Button(
                                    onClick  = {
                                        webViewTitle = "Storno"
                                        webViewUrl   = d.cancelInvoiceUrl
                                    },
                                    colors   = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor   = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Bestellung stornieren") }
                            }
                        }

                        if (showPayDialog) {
                            AlertDialog(
                                onDismissRequest = { showPayDialog = false },
                                title = { Text("Zahlungsart wählen") },
                                text  = {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        PAYMENT_TYPES.forEach { (key, label) ->
                                            OutlinedButton(
                                                onClick  = {
                                                    showPayDialog = false
                                                    scope.launch {
                                                        actionBusy = true
                                                        val ok = orderAction(
                                                            "https://www.sags-mit-honig.de/index.php/orders/markAsPaid/$orderId/$key"
                                                        )
                                                        actionBusy = false
                                                        if (ok) reloadTrigger++
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) { Text(label) }
                                        }
                                    }
                                },
                                confirmButton = {},
                                dismissButton = {
                                    TextButton(onClick = { showPayDialog = false }) { Text("Abbrechen") }
                                },
                            )
                        }

                        Spacer(Modifier.height(88.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text     = title,
                style    = MaterialTheme.typography.titleSmall,
                color    = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ProductRow(p: OrderProduct) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text("${p.quantity}×", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text("${p.dealerName} · ${p.dealerCity}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(p.deliveryOption, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (p.productstatus.lowercase() == "canceled") "Storniert"
                 else (if (p.bezahlt) "bezahlt ✓" else "nicht bezahlt") + " · " + (if (p.geliefert) "geliefert ✓" else "nicht geliefert"),
                style = MaterialTheme.typography.labelSmall,
                color = if (p.bezahlt && p.geliefert) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
            p.druckdatei?.let { DruckdateiKnopf(it) }
        }
        Text(formatCents(p.price), style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PaymentRow(p: OrderPayment) {
    val sign = if (p.amount < 0) "−" else "+"
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("$sign${formatCents(abs(p.amount))} · ${zahlungsartText(p.paymentType)}",
            style = MaterialTheme.typography.bodySmall)
        Text(deDate(p.paymentDate), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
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

/** Zahlarten für den Zahlungshinweis der Rechnung (Wert für den Server, Anzeige). */
private val ZAHLARTEN = listOf(
    "vorkasse" to "Vorkasse (Überweisung mit Bankverbindung und QR-Code)",
    "paypal" to "PayPal (bereits bezahlt)",
    "bar" to "Barzahlung bei Abholung",
    "karte" to "Kartenzahlung",
    "gutschein" to "Einkaufsgutschein",
)

/** Vorbelegung der Zahlart aus den gebuchten Zahlungen der Bestellung. */
private fun zahlartAusZahlungen(zahlungen: List<OrderPayment>): String {
    val typen = zahlungen.map { it.paymentType.lowercase() }
    return when {
        "paypal" in typen -> "paypal"
        "barzahlung" in typen -> "bar"
        "karte" in typen -> "karte"
        typen.any { it == "gutschein" } && typen.none { it == "lastschrift" } -> "gutschein"
        else -> "vorkasse"
    }
}
