package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.app.utils.zahlungsartText
import de.sags_mit_honig.shared.format.deDate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.ui.rememberMapsNavigator
import de.sags_mit_honig.shared.web.LocalPlatformScreens
import kotlinx.coroutines.IO
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.MyOrder
import de.sags_mit_honig.app.utils.OrderProduct
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import de.sags_mit_honig.app.utils.MyOrdersRepository
import de.sags_mit_honig.app.utils.MyOrdersResult
import de.sags_mit_honig.app.utils.MyOrdersResult.Failure
import de.sags_mit_honig.app.utils.MyOrdersResult.Success
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun aktivePositionen(order: MyOrder) =
    order.products.filter { it.productstatus.lowercase() != "canceled" }
private fun orderStorniert(order: MyOrder) = order.status.lowercase() == "canceled" || aktivePositionen(order).isEmpty()
private fun orderBezahlt(order: MyOrder)   = aktivePositionen(order).let { it.isNotEmpty() && it.all { p -> p.bezahlt } }
private fun orderGeliefert(order: MyOrder) = aktivePositionen(order).let { it.isNotEmpty() && it.all { p -> p.geliefert } }

private fun statusColor(order: MyOrder, colors: ColorScheme) = when {
    orderStorniert(order)                       -> colors.errorContainer to colors.onErrorContainer
    orderBezahlt(order) && orderGeliefert(order) -> colors.tertiaryContainer to colors.onTertiaryContainer
    orderGeliefert(order)                       -> colors.errorContainer to colors.onErrorContainer
    orderBezahlt(order)                         -> colors.primaryContainer to colors.onPrimaryContainer
    else                                        -> colors.secondaryContainer to colors.onSecondaryContainer
}

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = kotlin.math.abs(cents % 100)
    return "$euro,${cent.toString().padStart(2, '0')} €"
}


@Composable
fun MyOrdersScreen(onBack: () -> Unit, onLogout: () -> Unit = {}, onLoginRequired: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()

    var invoiceUrl       by remember { mutableStateOf<String?>(null) }
    var showCart         by remember { mutableStateOf(false) }
    var reorderBusy      by remember { mutableStateOf(false) }
    var reorderError     by remember { mutableStateOf<String?>(null) }
    var showLoginDialog  by remember { mutableStateOf(false) }
    var selectedStatuses by remember { mutableStateOf(zahlungLieferungStandard) }

    if (invoiceUrl != null) {
        LocalPlatformScreens.current.PdfDocument(
            title  = "Rechnung",
            url    = invoiceUrl!!,
            onBack = { invoiceUrl = null },
        )
        return
    }

    if (showCart) {
        CartScreen(onBack = { showCart = false }, onLogout = onLogout)
        return
    }

    var result    by remember { mutableStateOf<MyOrdersResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadTrigger by remember { mutableStateOf(0) }

    fun reload() { reloadTrigger++ }

    LaunchedEffect(reloadTrigger) {
        isLoading = true; errorMsg = null
        when (val r = MyOrdersRepository.load()) {
            is MyOrdersResult.Success -> result  = r
            is MyOrdersResult.Failure -> {
                if (r.reason.contains("302") || r.reason.contains("Redirect")) {
                    showLoginDialog = true
                } else {
                    errorMsg = r.reason
                }
            }
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Meine Bestellungen",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    OrderStatusFilterMenu(
                        options  = zahlungLieferungOptionen,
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
                    Text(
                        text  = "Bestellungen konnten nicht geladen werden.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text  = errorMsg ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(onClick = {
                        isLoading = true; errorMsg = null
                        scope.launch {
                            when (val r = MyOrdersRepository.load()) {
                                is MyOrdersResult.Success -> result   = r
                                is MyOrdersResult.Failure -> errorMsg = r.reason
                            }
                            isLoading = false
                        }
                    }) { Text("Erneut versuchen") }
                }

                result != null -> {
                    val orders = result!!.orders.filter { zahlungLieferungPasst(orderBezahlt(it), orderGeliefert(it), orderStorniert(it), selectedStatuses) }
                    val konto  = result!!.konto
                    if (orders.isEmpty()) {
                        Text(
                            text     = "Noch keine Bestellungen vorhanden.",
                            modifier = Modifier.align(Alignment.Center).padding(32.dp),
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            contentPadding  = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item {
                                Text(
                                    text     = "Hallo, $konto",
                                    style    = MaterialTheme.typography.labelMedium,
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            items(orders, key = { it.id }) { order ->
                                OrderCard(
                                    order       = order,
                                    reorderBusy = reorderBusy,
                                    onReload    = { reload() },
                                    onReorder   = { products ->
                                        scope.launch {
                                            reorderBusy  = true
                                            reorderError = null
                                            val failed = products.count { !addToCart(it.productId, it.size) }
                                            reorderBusy = false
                                            when {
                                                failed == 0 -> showCart = true
                                                failed < products.size -> {
                                                    reorderError = "$failed von ${products.size} Produkten konnten nicht in den Warenkorb gelegt werden."
                                                }
                                                else -> reorderError = if (products.size == 1)
                                                    "Produkt konnte nicht in den Warenkorb gelegt werden."
                                                    else "Produkte konnten nicht in den Warenkorb gelegt werden."
                                            }
                                        }
                                    },
                                    onInvoice   = { invoicePath ->
                                        invoiceUrl = "https://www.sags-mit-honig.de/storage$invoicePath"
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (reorderError != null) {
                Snackbar(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                    dismissAction = {
                        TextButton(onClick = { reorderError = null }) { Text("OK") }
                    },
                ) { Text(reorderError ?: "") }
            }

            if (showLoginDialog) {
                AlertDialog(
                    onDismissRequest = { showLoginDialog = false; onBack() },
                    title = { Text("Anmeldung erforderlich") },
                    text  = {
                        Text("Um deine Bestellungen zu sehen, musst du dich anmelden oder ein neues Konto erstellen.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showLoginDialog = false
                            onLoginRequired?.invoke() ?: onBack()
                        }) { Text("Anmelden") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showLoginDialog = false; onBack() }) { Text("Abbrechen") }
                    },
                )
            }
        }
    }
}

private suspend fun addToCart(productId: Int, size: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val code = SmhApi.get("https://www.sags-mit-honig.de/index.php/cart/add/${productId}_$size").code
        code in 200..399
    } catch (e: Exception) {
        false
    }
}

@Composable
private fun OrderCard(
    order: MyOrder,
    reorderBusy: Boolean,
    onReorder: (List<OrderProduct>) -> Unit,
    onInvoice: (String) -> Unit,
    onReload: () -> Unit = {},
) {
    val colors      = MaterialTheme.colorScheme
    val navigateTo  = rememberMapsNavigator()
    var expanded    by remember { mutableStateOf(false) }
    var showReorderPicker by remember { mutableStateOf(false) }
    val (badgeBg, badgeFg) = statusColor(order, colors)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            // ── Header ──────────────────────────────────────────────────────
            Row(
                modifier            = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment   = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text  = "Bestellung #${order.id}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text  = order.orderDateFormatted,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = badgeBg,
                ) {
                    Text(
                        text     = zahlungLieferungText(orderBezahlt(order), orderGeliefert(order), orderStorniert(order)),
                        color    = badgeFg,
                        style    = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            HorizontalDivider()

            // ── Produkte ─────────────────────────────────────────────────────
            order.products.forEach { product ->
                Row(
                    modifier  = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text      = "${product.quantity}×",
                        style     = MaterialTheme.typography.bodyMedium,
                        color     = colors.onSurfaceVariant,
                        modifier  = Modifier.width(32.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text  = product.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text  = "${product.dealerName} · ${product.dealerCity}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            text  = product.deliveryOption,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Text(
                        text  = formatCents(product.price),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // ── Veranstaltungsort (Navigation) ──────────────────────────────
            order.veranstaltung?.let { v ->
                HorizontalDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text  = v.titel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (v.ortName.isNotBlank() || v.ortAdresse.isNotBlank()) {
                        Text(
                            text  = listOf(v.ortName, v.ortAdresse).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (v.ortAdresse.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                navigateTo(v.ortAdresse)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Navigation, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Navigation zum Veranstaltungsort")
                        }
                    }
                }
            }

            // ── Lieferinfo / Vorschlag ───────────────────────────────────────
            val showProposal = order.liefervorschlagFormatted.isNotBlank() &&
                !orderGeliefert(order) && !orderStorniert(order)
            if (showProposal) {
                HorizontalDivider()
                DeliveryProposalSection(order = order, onReload = onReload)
            } else {
                Text(
                    text     = "Lieferung: ${order.deliveryDateFormatted}",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                )
            }

            // ── Zahlungen & Rechnungen (aufklappbar) ─────────────────────────
            if (order.payments.isNotEmpty() || order.invoices.isNotEmpty()) {
                HorizontalDivider()
                TextButton(
                    onClick  = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                ) {
                    Text(if (expanded) "Details ausblenden" else "Zahlungen & Rechnungen")
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp
                                      else Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                    )
                }

                if (expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        order.payments.forEach { payment ->
                            val sign = if (payment.amount < 0) "−" else "+"
                            val abs  = formatCents(kotlin.math.abs(payment.amount))
                            Text(
                                text  = "$sign$abs · ${zahlungsartText(payment.paymentType)} · ${deDate(payment.paymentDate)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        order.invoices.forEach { invoice ->
                            OutlinedButton(
                                onClick  = { onInvoice(invoice.invoicePath) },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            ) {
                                Text("Rechnung: ${invoice.dealerName}")
                            }
                        }
                    }
                }
            }

            // ── Aktionen ─────────────────────────────────────────────────────
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                // Ein Button je Bestellung; bei mehreren Produkten erst auswählen
                FilledTonalButton(
                    onClick  = {
                        if (order.products.size == 1) onReorder(order.products)
                        else showReorderPicker = true
                    },
                    enabled  = !reorderBusy && order.products.isNotEmpty(),
                ) {
                    if (reorderBusy) {
                        CircularProgressIndicator(
                            modifier    = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector        = Icons.Outlined.ShoppingCart,
                            contentDescription = null,
                            modifier           = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Erneut kaufen")
                }
            }

            if (showReorderPicker) {
                ReorderPickerDialog(
                    products  = order.products,
                    onDismiss = { showReorderPicker = false },
                    onConfirm = { selected -> showReorderPicker = false; onReorder(selected) },
                )
            }
        }
    }
}

/** Auswahl, welche Produkte einer Bestellung erneut in den Warenkorb sollen. */
@Composable
private fun ReorderPickerDialog(
    products: List<OrderProduct>,
    onDismiss: () -> Unit,
    onConfirm: (List<OrderProduct>) -> Unit,
) {
    var selected by remember(products) { mutableStateOf(products.indices.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Erneut kaufen") },
        text  = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Welche Produkte möchtest du erneut in den Warenkorb legen?",
                    style    = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                products.forEachIndexed { i, product ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value         = i in selected,
                                onValueChange = { on -> selected = if (on) selected + i else selected - i },
                                role          = Role.Checkbox,
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = i in selected, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(product.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${product.dealerName} · ${formatCents(product.price)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(products.filterIndexed { i, _ -> i in selected }) },
                enabled = selected.isNotEmpty(),
            ) { Text("In den Warenkorb") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun DeliveryProposalSection(order: MyOrder, onReload: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy  by remember(order.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Liefer-/Abholvorschlag",
            style      = MaterialTheme.typography.labelMedium,
            color      = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )

        val cs = MaterialTheme.colorScheme
        when (order.liefervorschlagStatus) {
            "confirmed" -> Surface(
                color    = cs.tertiaryContainer,
                shape    = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "✓ Bestätigt: ${order.liefervorschlagFormatted}",
                    color    = cs.onTertiaryContainer,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            "rejected" -> Surface(
                color    = cs.errorContainer,
                shape    = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "✗ Abgelehnt: ${order.liefervorschlagFormatted}",
                    color    = cs.onErrorContainer,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            else -> {
                Surface(
                    color    = cs.secondaryContainer,
                    shape    = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Vorschlag: ${order.liefervorschlagFormatted}",
                        color    = cs.onSecondaryContainer,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick  = {
                            scope.launch {
                                busy = true
                                val ok = MyOrdersRepository.respondDelivery(order.id, "confirmed")
                                busy = false
                                if (ok) onReload()
                            }
                        },
                        enabled  = !busy,
                        modifier = Modifier.weight(1f),
                        colors   = ButtonDefaults.filledTonalButtonColors(
                            containerColor = androidx.compose.ui.graphics.Color(0xFF388E3C),
                            contentColor   = androidx.compose.ui.graphics.Color.White,
                        ),
                    ) {
                        Icon(Icons.Outlined.ThumbUp, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Zusagen")
                    }
                    FilledTonalButton(
                        onClick  = {
                            scope.launch {
                                busy = true
                                val ok = MyOrdersRepository.respondDelivery(order.id, "rejected")
                                busy = false
                                if (ok) onReload()
                            }
                        },
                        enabled  = !busy,
                        modifier = Modifier.weight(1f),
                        colors   = ButtonDefaults.filledTonalButtonColors(
                            containerColor = cs.errorContainer,
                            contentColor   = cs.onErrorContainer,
                        ),
                    ) {
                        Icon(Icons.Outlined.ThumbDown, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Absagen")
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
