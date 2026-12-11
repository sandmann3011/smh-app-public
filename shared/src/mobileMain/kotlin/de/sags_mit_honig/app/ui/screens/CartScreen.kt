package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.ui.draw.clip
import de.sags_mit_honig.app.ui.components.NetworkImage
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.CartData
import de.sags_mit_honig.app.utils.CartItem
import de.sags_mit_honig.app.utils.CartRepository
import de.sags_mit_honig.app.utils.ShopFilterState
import de.sags_mit_honig.app.utils.CartResult
import de.sags_mit_honig.app.utils.OwnVoucher
import de.sags_mit_honig.app.utils.DeliveryAddressRepository
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.outlined.Place
import de.sags_mit_honig.app.ui.components.LocationFilterSheet
import de.sags_mit_honig.app.utils.geocodePlzToCoords
import de.sags_mit_honig.app.utils.haversineKm
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "$euro,${cent.toString().padStart(2, '0')} €"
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

private val DELIVERY_OPTIONS = listOf(
    "Versand"            to "Versand",
    "Umkreislieferung"   to "Lieferung",
    "Abholung"           to "Abholung",
)

@Composable
fun CartScreen(onBack: () -> Unit, onLogout: () -> Unit = {}, forCustomer: Boolean = false) {
    val scope = rememberCoroutineScope()
    val locationFilter = ShopFilterState.locationFilter

    var result          by remember { mutableStateOf<CartResult.Success?>(null) }
    var errorMsg        by remember { mutableStateOf<String?>(null) }
    var isLoading       by remember { mutableStateOf(true) }
    var actionBusy      by remember { mutableStateOf(false) }
    // Abholung bei einem Händler mit Gutschein im Warenkorb: erst nach Bestätigung (kein E-Mail-Versand, Druck vor Ort)
    var abholungGutschein by remember { mutableStateOf<CartItem?>(null) }
    var reloadTrigger   by remember { mutableStateOf(0) }
    var selectedPayment by remember { mutableStateOf("") }

    var voucherCode     by remember { mutableStateOf("") }
    var voucherBusy     by remember { mutableStateOf(false) }
    // Kundenmodus: abgelaufener Gutschein wartet auf ausdrückliche Bestätigung des Admins
    var abgelaufenFrage by remember { mutableStateOf<Pair<String, CartRepository.VoucherApplyResult>?>(null) }
    var abgelaufenOk    by remember { mutableStateOf(false) }
    var ownVouchers     by remember { mutableStateOf<List<OwnVoucher>>(emptyList()) }

    var checkoutOverview       by remember { mutableStateOf<de.sags_mit_honig.app.utils.CheckoutOverview?>(null) }
    var orderCompleted         by remember { mutableStateOf(false) }
    var paypalApproveUrl       by remember { mutableStateOf<String?>(null) }
    var showDeliveryAddrScreen      by remember { mutableStateOf(false) }
    var showLastschriftPruefung     by remember { mutableStateOf(false) }
    // Callback der nach erfolgreicher Lastschrift-Prüfung ausgeführt wird
    var pendingLastschriftCheckout  by remember { mutableStateOf<(suspend () -> Unit)?>(null) }

    // Abholung-Entfernungswarnung
    data class AbholungWarning(val dealerName: String, val distanceKm: Int, val dealerPlz: String)
    var abholungWarnings       by remember { mutableStateOf<List<AbholungWarning>>(emptyList()) }
    var pendingCheckout        by remember { mutableStateOf<(() -> Unit)?>(null) }

    if (showDeliveryAddrScreen) {
        DeliveryAddressScreen(onBack = {
            showDeliveryAddrScreen = false
            reloadTrigger++
        })
        return
    }

    if (showLastschriftPruefung) {
        LastschriftPruefungScreen(
            onBack = { showLastschriftPruefung = false },
            onComplete = {
                showLastschriftPruefung = false
                val action = pendingLastschriftCheckout
                pendingLastschriftCheckout = null
                if (action != null) scope.launch { action() }
            },
        )
        return
    }

    if (paypalApproveUrl != null) {
        PayPalApprovalScreen(
            approveUrl  = paypalApproveUrl!!,
            onApproved  = { token ->
                paypalApproveUrl = null
                scope.launch {
                    actionBusy = true
                    val tokenSet = CartRepository.setPayPalToken(token)
                    if (tokenSet) {
                        val overview = CartRepository.selectPaymentAndGetOverview("paypal", forCustomer)
                        if (overview != null) checkoutOverview = overview
                        else errorMsg = "Checkout-Daten konnten nicht geladen werden"
                    } else {
                        errorMsg = "PayPal-Token konnte nicht gesetzt werden"
                    }
                    actionBusy = false
                }
            },
            onCancelled = { paypalApproveUrl = null },
        )
        return
    }

    if (orderCompleted) {
        OrderCompletedScreen(onBack = onBack)
        return
    }

    if (checkoutOverview != null) {
        CheckoutOverviewScreen(
            overview         = checkoutOverview!!,
            onBack           = { checkoutOverview = null },
            onOrderCompleted = { checkoutOverview = null; orderCompleted = true },
        )
        return
    }

    LaunchedEffect(reloadTrigger, locationFilter) {
        isLoading = true
        errorMsg  = null
        when (val r = CartRepository.load(forCustomer, locationFilter)) {
            is CartResult.Success -> {
                result = r
                // Nur beim ersten Laden vorauswählen; nach Versandart-Änderung muss neu gewählt werden
                if (reloadTrigger == 0 && r.data.paymentMethods.isNotEmpty()) {
                    selectedPayment = r.data.paymentMethods.first().key
                }
            }
            is CartResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
        // Eigene Gutscheine parallel nachladen (nur einmal beim ersten Load)
        if (reloadTrigger == 0) {
            ownVouchers = CartRepository.loadOwnVouchers()
        }
    }

    fun doAction(block: suspend () -> Boolean) {
        scope.launch {
            actionBusy = true
            block()
            actionBusy = false
            reloadTrigger++
        }
    }

    fun gutscheinEinloesen(code: String, bestaetigt: Boolean = false, onOk: () -> Unit = {}) {
        scope.launch {
            voucherBusy = true
            errorMsg = null
            val r = CartRepository.applyVoucher(code, forCustomer, bestaetigt)
            voucherBusy = false
            when {
                r.ok -> { onOk(); reloadTrigger++ }
                r.abgelaufenBis != null && forCustomer && !bestaetigt -> { abgelaufenOk = false; abgelaufenFrage = code to r }
                else -> errorMsg = r.error ?: "Gutschein konnte nicht eingelöst werden"
            }
        }
    }

    abgelaufenFrage?.let { (code, r) ->
        abholungGutschein?.let { item ->
            AlertDialog(
                onDismissRequest = { abholungGutschein = null },
                title = { Text("Gutschein bei Abholung") },
                text = {
                    Text("Bei Abholung wird der Gutschein nicht per E-Mail versendet. Er wird ausgedruckt und bei der Abholung übergeben. " +
                        "Die Zustellart gilt für alle Produkte dieses Imkers.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        abholungGutschein = null
                        selectedPayment = ""
                        doAction { CartRepository.changeDeliveryOption(item.slug, item.size, "Abholung", forCustomer, bestaetigt = true) }
                    }) { Text("Abholung bestätigen") }
                },
                dismissButton = { TextButton(onClick = { abholungGutschein = null }) { Text("Abbrechen") } },
            )
        }
        AlertDialog(
            onDismissRequest = { abgelaufenFrage = null },
            title = { Text("Gutschein abgelaufen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Der Gutschein $code war nur bis ${r.abgelaufenBis} gültig" +
                        (if (r.guthaben > 0) " (Guthaben ${formatCents(r.guthaben)})." else "."))
                    Text("Kunden können ihn nicht mehr einlösen. Als Admin kannst du ihn hier ausnahmsweise trotzdem anrechnen; das wird protokolliert.",
                        style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().clickable { abgelaufenOk = !abgelaufenOk },
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(abgelaufenOk, { abgelaufenOk = it })
                        Text("Ich bestätige die Anrechnung trotz Ablauf.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(enabled = abgelaufenOk, onClick = {
                    abgelaufenFrage = null
                    gutscheinEinloesen(code, bestaetigt = true) { voucherCode = "" }
                }) { Text("Trotzdem anrechnen") }
            },
            dismissButton = { TextButton(onClick = { abgelaufenFrage = null }) { Text("Abbrechen") } },
        )
    }

    if (abholungWarnings.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { abholungWarnings = emptyList(); pendingCheckout = null },
            title = { Text("Abholung — weite Entfernung") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Folgende Abholung-Produkte liegen mehr als 15 km von Ihrem Standort entfernt:")
                    abholungWarnings.forEach { w ->
                        Text("• ${w.dealerName} (PLZ ${w.dealerPlz}): ca. ${w.distanceKm} km",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Möchten Sie die Bestellung trotzdem als Abholung aufgeben, oder lieber auf Versand umstellen?",
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val action = pendingCheckout
                    abholungWarnings = emptyList()
                    pendingCheckout = null
                    action?.invoke()
                }) { Text("Trotzdem zur Kasse") }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    abholungWarnings = emptyList()
                    pendingCheckout = null
                }) { Text("Abbrechen") }
            },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = if (result?.data?.isCustomerMode == true) "Kundenwarenkorb" else "Warenkorb",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                errorMsg != null && result == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text("Warenkorb konnte nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    Button(onClick = { errorMsg = null; reloadTrigger++ }) { Text("Erneut versuchen") }
                }

                result != null -> {
                    val data = result!!.data
                    val needsDelivery  = data.items.any { it.slug != "gutschein" && (it.deliveryOption == "Versand" || it.deliveryOption == "Umkreislieferung") }   // Gutschein: per E-Mail
                    val addressMissing = needsDelivery && data.deliveryCity.isBlank()
                    if (data.items.isEmpty()) {
                        Text("Dein Warenkorb ist leer.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(
                            contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (data.isCustomerMode && data.customerName.isNotBlank()) {
                                item(key = "customer-banner") {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Person,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                            Text(
                                                text  = "Kunde: ${data.customerName}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }
                            }

                            items(data.items, key = { "${it.slug}_${it.size}_${it.path}" }) { item ->
                                CartItemCard(
                                    item       = item,
                                    busy       = actionBusy,
                                    onRemove   = { doAction { CartRepository.removeProduct(item.slug, item.size, item.path, forCustomer) } },
                                    onIncrease = { doAction { CartRepository.quantityIncrease(item.slug, item.size, item.path, forCustomer) } },
                                    onReduce   = { doAction { CartRepository.quantityReduce(item.slug, item.size, item.path, forCustomer) } },
                                    onSetQuantity = { n -> doAction { CartRepository.setQuantity(item.slug, item.size, item.path, n, forCustomer) } },
                                    onDelivery = { option ->
                                        if (option == "Abholung" && data.items.any { it.slug == "gutschein" && it.dealerName == item.dealerName }) {
                                            abholungGutschein = item
                                        } else {
                                            selectedPayment = ""
                                            doAction { CartRepository.changeDeliveryOption(item.slug, item.size, option, forCustomer) }
                                        }
                                    },
                                )
                            }

                            // Gutschein einlösen
                            item(key = "voucher-input") {
                                VoucherInputCard(
                                    voucherCode    = voucherCode,
                                    onCodeChange   = { voucherCode = it },
                                    ownVouchers    = ownVouchers,
                                    appliedCodes   = data.vouchers.map { it.code }.toSet(),
                                    busy           = voucherBusy || actionBusy,
                                    onApply        = {
                                        val code = voucherCode.trim()
                                        if (code.isBlank()) return@VoucherInputCard
                                        gutscheinEinloesen(code) { voucherCode = "" }
                                    },
                                    onApplyOwn     = { code ->
                                        gutscheinEinloesen(code)
                                    },
                                )
                            }

                            if (data.vouchers.isNotEmpty()) {
                                item(key = "vouchers") {
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text("Angerechnete Gutscheine",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.height(8.dp))
                                            data.vouchers.forEach { v ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(v.code, style = MaterialTheme.typography.bodySmall)
                                                        // Nur ein Teil angerechnet: Rest bleibt auf dem Gutschein
                                                        if (v.rest > 0) Text(
                                                            "${formatCents(v.amount)} von ${formatCents(v.guthaben)} angerechnet – " +
                                                                "${formatCents(v.rest)} bleiben auf dem Gutschein",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Text("−${formatCents(v.amount)}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = FontWeight.Medium,
                                                            color = MaterialTheme.colorScheme.error)
                                                        IconButton(
                                                            onClick = { doAction { CartRepository.removeVoucher(v.code, forCustomer) } },
                                                            enabled = !actionBusy,
                                                            modifier = Modifier.size(24.dp),
                                                        ) {
                                                            Icon(Icons.Outlined.Close, null,
                                                                modifier = Modifier.size(14.dp),
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Lieferadresse (auch im Customer-Modus anzeigen)
                            item(key = "delivery-address") {
                                DeliveryAddressCard(
                                    deliveryCity   = data.deliveryCity,
                                    needsDelivery  = needsDelivery,
                                    addressMissing = addressMissing,
                                    onEdit         = { showDeliveryAddrScreen = true },
                                )
                            }

                            // Rabatt: nur Admin bei einer Kundenbestellung, vor der Bezahlung
                            if (data.rabattMoeglich) {
                                item(key = "rabatt") {
                                    KundenRabattKarte(data.rabatt) { reloadTrigger++ }
                                }
                            }

                            item(key = "summary") {
                                CartSummary(data)
                            }

                            if (data.paymentMethods.isNotEmpty()) {
                                item(key = "payment-method") {
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text("Zahlungsart",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(bottom = 8.dp))
                                            HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))
                                            data.paymentMethods.forEach { method ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    RadioButton(
                                                        selected = selectedPayment == method.key,
                                                        onClick  = { selectedPayment = method.key },
                                                    )
                                                    Text(method.label,
                                                        style    = MaterialTheme.typography.bodyMedium,
                                                        modifier = Modifier.padding(start = 4.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "actions") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (data.paymentSum >= 0 && selectedPayment.isNotBlank()) {
                                        Button(
                                            onClick  = {
                                                scope.launch {
                                                    actionBusy = true
                                                    errorMsg = null

                                                    // Abholung-Entfernungsprüfung
                                                    val abholungItems = data.items.filter { it.deliveryOption == "Abholung" && it.dealerZipcode.isNotBlank() }
                                                    if (abholungItems.isNotEmpty()) {
                                                        val filter = locationFilter
                                                        val userLat: Double?
                                                        val userLng: Double?
                                                        if (filter?.lat != null && filter.lng != null) {
                                                            userLat = filter.lat; userLng = filter.lng
                                                        } else {
                                                            val userPlz = filter?.plz?.takeIf { it.length == 5 } ?: data.userPlz
                                                            val coords = if (userPlz.length == 5) geocodePlzToCoords(userPlz) else null
                                                            userLat = coords?.first; userLng = coords?.second
                                                        }
                                                        if (userLat != null && userLng != null) {
                                                            val warnings = mutableListOf<AbholungWarning>()
                                                            abholungItems.distinctBy { it.dealerZipcode }.forEach { item ->
                                                                val dc = geocodePlzToCoords(item.dealerZipcode)
                                                                if (dc != null) {
                                                                    val dist = haversineKm(userLat, userLng, dc.first, dc.second)
                                                                    if (dist > 15.0) warnings += AbholungWarning(item.dealerName, dist.roundToInt(), item.dealerZipcode)
                                                                }
                                                            }
                                                            if (warnings.isNotEmpty()) {
                                                                abholungWarnings = warnings
                                                                pendingCheckout = {
                                                                    scope.launch {
                                                                        actionBusy = true
                                                                        errorMsg = null
                                                                        if (selectedPayment == "paypal") {
                                                                            val r = CartRepository.createPayPalOrder()
                                                                            actionBusy = false
                                                                            if (r.approveUrl != null) paypalApproveUrl = r.approveUrl
                                                                            else errorMsg = r.error ?: "PayPal-Order konnte nicht erstellt werden"
                                                                        } else if (selectedPayment == "lastschrift") {
                                                                            actionBusy = false
                                                                            val status = loadLastschriftStatus()
                                                                            if (status.iban.isBlank() || status.bic.isBlank() || !status.mandatErteilt) {
                                                                                pendingLastschriftCheckout = {
                                                                                    actionBusy = true
                                                                                    val overview = CartRepository.selectPaymentAndGetOverview(selectedPayment, forCustomer)
                                                                                    actionBusy = false
                                                                                    if (overview != null) checkoutOverview = overview
                                                                                    else errorMsg = "Fehler bei der Zahlungsauswahl"
                                                                                }
                                                                                showLastschriftPruefung = true
                                                                            } else {
                                                                                actionBusy = true
                                                                                val overview = CartRepository.selectPaymentAndGetOverview(selectedPayment, forCustomer)
                                                                                actionBusy = false
                                                                                if (overview != null) checkoutOverview = overview
                                                                                else errorMsg = "Fehler bei der Zahlungsauswahl"
                                                                            }
                                                                        } else {
                                                                            val overview = CartRepository.selectPaymentAndGetOverview(selectedPayment, forCustomer)
                                                                            actionBusy = false
                                                                            if (overview != null) checkoutOverview = overview
                                                                            else errorMsg = "Fehler bei der Zahlungsauswahl"
                                                                        }
                                                                    }
                                                                }
                                                                actionBusy = false
                                                                return@launch
                                                            }
                                                        }
                                                    }

                                                    if (selectedPayment == "paypal") {
                                                        val result = CartRepository.createPayPalOrder()
                                                        actionBusy = false
                                                        if (result.approveUrl != null) paypalApproveUrl = result.approveUrl
                                                        else errorMsg = result.error ?: "PayPal-Order konnte nicht erstellt werden"
                                                    } else if (selectedPayment == "lastschrift") {
                                                        actionBusy = false
                                                        val status = loadLastschriftStatus()
                                                        if (status.iban.isBlank() || status.bic.isBlank() || !status.mandatErteilt) {
                                                            pendingLastschriftCheckout = {
                                                                actionBusy = true
                                                                val overview = CartRepository.selectPaymentAndGetOverview(selectedPayment, forCustomer)
                                                                actionBusy = false
                                                                if (overview != null) checkoutOverview = overview
                                                                else errorMsg = "Fehler bei der Zahlungsauswahl"
                                                            }
                                                            showLastschriftPruefung = true
                                                        } else {
                                                            actionBusy = true
                                                            val overview = CartRepository.selectPaymentAndGetOverview(selectedPayment, forCustomer)
                                                            actionBusy = false
                                                            if (overview != null) checkoutOverview = overview
                                                            else errorMsg = "Fehler bei der Zahlungsauswahl"
                                                        }
                                                    } else {
                                                        val overview = CartRepository.selectPaymentAndGetOverview(selectedPayment, forCustomer)
                                                        actionBusy = false
                                                        if (overview != null) checkoutOverview = overview
                                                        else errorMsg = "Fehler bei der Zahlungsauswahl"
                                                    }
                                                }
                                            },
                                            enabled  = !actionBusy && !addressMissing,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            if (actionBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                            else Text(if (selectedPayment == "paypal") "Weiter zu PayPal" else "Zur Kasse")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick  = onBack,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Weiter einkaufen") }
                                }
                            }
                        }
                    }
                }
            }

            if (errorMsg != null && result != null) {
                Snackbar(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                    dismissAction = {
                        TextButton(onClick = { errorMsg = null }) { Text("OK") }
                    },
                ) { Text(errorMsg ?: "") }
            }
        }
    }
}

@Composable
private fun CartItemCard(
    item: CartItem,
    busy: Boolean,
    onRemove: () -> Unit,
    onIncrease: () -> Unit,
    onReduce: () -> Unit,
    onDelivery: (String) -> Unit,
    onSetQuantity: (Int) -> Unit = {},
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Wunschmotiv-Bild anzeigen
            if (item.slug == "wunschmotiv" && item.path.length >= 11) {
                val hash = item.path.take(10)
                val ext  = item.path.drop(10)
                NetworkImage(
                    url                = "https://www.sags-mit-honig.de/storage/Wunschmotiv/$hash/1.$ext",
                    contentDescription = "Wunschmotiv",
                    modifier           = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Referenz-Nr.: $hash",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium)
                    Text("${item.dealerName} · ${item.dealerCity}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!item.isEvent && item.slug != "wunschmotiv") {
                        Text("Größe: ${if (item.groesseText.isNotBlank() && item.slug != "gutschein" && item.slug != "gastgeschenk" && !item.slug.lowercase().contains("patenschaft")) item.groesseText else sizeLabel(item.slug, item.size)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(
                    onClick  = onRemove,
                    enabled  = !busy,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Entfernen",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error)
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick  = onReduce,
                        enabled  = !busy && item.quantity > item.mengenSchritt,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(Icons.Outlined.Remove, null, modifier = Modifier.size(16.dp))
                    }
                    // Stückzahl direkt eingeben: übernehmen mit „Fertig“ oder dem Häkchen
                    var mengeText by remember(item.quantity) { mutableStateOf(item.quantity.toString()) }
                    val fokus = androidx.compose.ui.platform.LocalFocusManager.current
                    val neueMenge = mengeText.toIntOrNull()?.takeIf { it in 1..999 }
                    val geaendert = neueMenge != null && neueMenge != item.quantity
                    fun uebernehmen() {
                        if (geaendert) onSetQuantity(neueMenge!!) else mengeText = item.quantity.toString()
                        fokus.clearFocus()
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        value         = mengeText,
                        onValueChange = { v -> mengeText = v.filter { it.isDigit() }.take(3) },
                        enabled       = !busy,
                        singleLine    = true,
                        textStyle     = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { uebernehmen() }),
                        cursorBrush   = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                        modifier      = Modifier.width(48.dp).height(32.dp)
                            .border(1.dp, if (geaendert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(6.dp)),
                        decorationBox = { inner -> Box(contentAlignment = Alignment.Center) { inner() } },
                    )
                    IconButton(
                        onClick  = onIncrease,
                        enabled  = !busy,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                    }
                    if (geaendert) IconButton(onClick = { uebernehmen() }, enabled = !busy, modifier = Modifier.size(32.dp)) {
                        Icon(androidx.compose.material.icons.Icons.Default.Done, "Menge übernehmen",
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                }
                Text(formatCents(item.cartPrice),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
            }
            if (item.mengenSchritt > 1) {
                Text("Nur ganze Bogen: in ${item.mengenSchritt}er-Schritten (Eingaben werden aufgerundet).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))

            Text("Zustellung:", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DELIVERY_OPTIONS.forEach { (key, label) ->
                    val selected = item.deliveryOption == key
                    val colors = if (selected)
                        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                    else
                        MaterialTheme.colorScheme.surface to MaterialTheme.colorScheme.onSurfaceVariant

                    Surface(
                        shape    = MaterialTheme.shapes.small,
                        color    = colors.first,
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (selected) Modifier.border(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.shapes.small
                                ) else Modifier.border(
                                    0.5.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    MaterialTheme.shapes.small
                                )
                            )
                            .clickable(enabled = !busy && !selected) { onDelivery(key) },
                    ) {
                        Text(
                            text      = label,
                            style     = MaterialTheme.typography.labelSmall,
                            color     = colors.second,
                            textAlign = TextAlign.Center,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            modifier  = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoucherInputCard(
    voucherCode: String,
    onCodeChange: (String) -> Unit,
    ownVouchers: List<OwnVoucher>,
    appliedCodes: Set<String>,
    busy: Boolean,
    onApply: () -> Unit,
    onApplyOwn: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Outlined.LocalOffer,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Gutschein einlösen",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (expanded) "Zuklappen" else "Aufklappen",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

        if (expanded) Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {

            // Eigene verfügbare Gutscheine als Chips
            val available = ownVouchers.filter { it.code !in appliedCodes }
            if (available.isNotEmpty()) {
                Text(
                    "Meine Gutscheine",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 12.dp),
                ) {
                    items(available) { v ->
                        FilterChip(
                            selected = false,
                            onClick  = { if (!busy) onApplyOwn(v.code) },
                            enabled  = !busy,
                            label    = {
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Text(
                                        formatCents(v.amount),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        v.code,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(bottom = 12.dp))
                Text(
                    "Oder Code manuell eingeben:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value         = voucherCode,
                    onValueChange = onCodeChange,
                    modifier      = Modifier.weight(1f),
                    singleLine    = true,
                    enabled       = !busy,
                    placeholder   = { Text("XXXX-XXXX-XXXX-XXXX-XXXX",
                        style = MaterialTheme.typography.bodySmall) },
                    textStyle     = MaterialTheme.typography.bodySmall,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onApply() }),
                )
                Button(
                    onClick  = onApply,
                    enabled  = !busy && voucherCode.isNotBlank(),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Einlösen")
                }
            }
        } // end if (expanded)
        } // end outer Column
    }
}

@Composable
private fun DeliveryAddressCard(deliveryCity: String, needsDelivery: Boolean, addressMissing: Boolean, onEdit: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (addressMissing) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                 else CardDefaults.cardColors(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Outlined.Place,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = when {
                    addressMissing -> MaterialTheme.colorScheme.onErrorContainer
                    needsDelivery  -> MaterialTheme.colorScheme.primary
                    else           -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Lieferadresse",
                    style = MaterialTheme.typography.titleSmall,
                    color = when {
                        addressMissing -> MaterialTheme.colorScheme.onErrorContainer
                        needsDelivery  -> MaterialTheme.colorScheme.primary
                        else           -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(
                    text = when {
                        !needsDelivery            -> "n.r. (alle Artikel: Abholung)"
                        addressMissing            -> "Bitte Lieferadresse hinterlegen"
                        deliveryCity.isNotBlank() -> "Lieferung nach $deliveryCity"
                        else                      -> "Keine Adresse ausgewählt"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (addressMissing) MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (needsDelivery) {
                TextButton(
                    onClick = onEdit,
                    colors = if (addressMissing)
                        ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
                    else ButtonDefaults.textButtonColors(),
                ) { Text(if (addressMissing) "Hinzufügen" else "Ändern") }
            }
        }
    }
}

@Composable
private fun CartSummary(data: CartData) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Summe (${data.itemCount} Artikel)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatCents(data.cartSum),
                    style = MaterialTheme.typography.bodySmall)
            }
            data.rabatt?.let { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(r.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("−${formatCents(r.summe)}", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (data.vouchers.isNotEmpty()) {
                val voucherTotal = data.vouchers.sumOf { it.amount }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Gutscheine",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("−${formatCents(voucherTotal)}",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (data.deliveryCosts > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Versandkosten${if (data.deliveryCity.isNotBlank()) " nach ${data.deliveryCity}" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatCents(data.deliveryCosts),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Zu zahlen", style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
                Text(formatCents(data.paymentSum),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** Admin: Rabatt für die Kundenbestellung in % oder € eingeben (erscheint im Endbetrag und in der Rechnung). */
@Composable
private fun KundenRabattKarte(rabatt: de.sags_mit_honig.app.utils.KundenRabatt?, onGeaendert: () -> Unit) {
    val scope = rememberCoroutineScope()
    var art by remember(rabatt) { mutableStateOf(rabatt?.art ?: "prozent") }
    var wert by remember(rabatt) {
        mutableStateOf(rabatt?.let { r -> if (r.art == "prozent") r.wert.toString().removeSuffix(".0").replace('.', ',')
                                    else formatCents(r.wert.toInt()).replace("€", "").trim() } ?: "")
    }
    var fehler by remember { mutableStateOf<String?>(null) }
    var arbeitet by remember { mutableStateOf(false) }
    fun speichern(w: String) {
        arbeitet = true; fehler = null
        scope.launch {
            fehler = de.sags_mit_honig.app.utils.CartRepository.setRabatt(art, w.replace(" ", ""))
            arbeitet = false
            if (fehler == null) onGeaendert()
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Rabatt für diese Kundenbestellung", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = art == "prozent", onClick = { art = "prozent" }, label = { Text("%") })
                FilterChip(selected = art == "betrag", onClick = { art = "betrag" }, label = { Text("€") })
                OutlinedTextField(wert, { wert = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(8) },
                    label = { Text(if (art == "prozent") "Rabatt in %" else "Rabatt in €") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { speichern(wert) }, enabled = !arbeitet && wert.isNotBlank(), modifier = Modifier.weight(1f)) {
                    if (arbeitet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Übernehmen")
                }
                if (rabatt != null) OutlinedButton(onClick = { wert = ""; speichern("0") }, enabled = !arbeitet) { Text("Entfernen") }
            }
            fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text("Der Rabatt bezieht sich auf die Artikel (ohne Versand), erscheint im Endbetrag und auf der Rechnung " +
                "und wird anteilig je Händler und Steuersatz verrechnet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

