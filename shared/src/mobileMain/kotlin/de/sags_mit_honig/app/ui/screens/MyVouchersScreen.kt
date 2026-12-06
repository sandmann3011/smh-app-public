package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.IO
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import kotlin.math.abs

private const val TAG = "MyVouchersScreen"

private data class Voucher(
    val id: Int,
    val voucherCode: String,
    val amount: Int,
    val orderId: Int,
    val status: String,
)

private sealed class VouchersResult {
    data class Success(val vouchers: List<Voucher>) : VouchersResult()
    data class Failure(val reason: String) : VouchersResult()
}

private suspend fun loadVouchers(): VouchersResult = withContext(Dispatchers.IO) {
    try {
        val response = SmhApi.get("https://www.sags-mit-honig.de/index.php/smh-app/myvouchers")
        val code = response.code
        val location = response.location ?: ""
        if (code != 200) {
            val reason = if (code in 300..399) "HTTP $code → Redirect nach: $location" else "HTTP $code"
            return@withContext VouchersResult.Failure(reason)
        }
        val body = response.body
        val root = JSONObject(body)
        if (root.has("error")) return@withContext VouchersResult.Failure(root.optString("error"))

        val arr = root.optJSONArray("vouchers") ?: JSONArray()
        val vouchers = mutableListOf<Voucher>()
        for (i in 0 until arr.length()) {
            val v = arr.optJSONObject(i) ?: continue
            vouchers += Voucher(
                id          = v.optInt("id"),
                voucherCode = v.optString("voucherCode"),
                amount      = v.optInt("ammount"),
                orderId     = v.optInt("orderId"),
                status      = v.optString("status"),
            )
        }
        VouchersResult.Success(vouchers)
    } catch (e: Exception) {
        logError(TAG, "load failed", e)
        VouchersResult.Failure("${e::class.simpleName}: ${e.message}")
    }
}

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "$euro,${cent.toString().padStart(2, '0')} €"
}

private fun statusLabel(s: String) = when (s.lowercase()) {
    "sent"     -> "Verfügbar"
    "used"     -> "Eingelöst"
    "expired"  -> "Abgelaufen"
    "canceled" -> "Storniert"
    else       -> s
}

@Composable
private fun statusColors(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "sent"     -> cs.tertiaryContainer to cs.onTertiaryContainer
        "used"     -> cs.secondaryContainer to cs.onSecondaryContainer
        "expired"  -> cs.secondaryContainer to cs.onSecondaryContainer
        "canceled" -> cs.errorContainer to cs.onErrorContainer
        else       -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

@Composable
fun MyVouchersScreen(onBack: () -> Unit, onLoginRequired: (() -> Unit)? = null, onBuyVoucher: (() -> Unit)? = null) {
    var result          by remember { mutableStateOf<VouchersResult.Success?>(null) }
    var errorMsg        by remember { mutableStateOf<String?>(null) }
    var isLoading       by remember { mutableStateOf(true) }
    var query           by remember { mutableStateOf("") }
    var showLoginDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        when (val r = loadVouchers()) {
            is VouchersResult.Success -> result = r
            is VouchersResult.Failure -> {
                if (r.reason.contains("302") || r.reason.contains("Redirect"))
                    showLoginDialog = true
                else errorMsg = r.reason
            }
        }
        isLoading = false
    }

    val filtered = remember(result, query) {
        result?.vouchers?.filter { v ->
            if (query.isBlank()) return@filter true
            val q = query.trim().lowercase()
            v.voucherCode.lowercase().contains(q) ||
            v.id.toString().contains(q) ||
            v.orderId.toString().contains(q) ||
            statusLabel(v.status).lowercase().contains(q)
        } ?: emptyList()
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Meine Gutscheine",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        floatingActionButton = {
            if (!isLoading && result != null && result!!.vouchers.isEmpty() && onBuyVoucher != null) {
                FloatingActionButton(onClick = onBuyVoucher) {
                    Icon(Icons.Default.Add, contentDescription = "Gutschein kaufen")
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                errorMsg != null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Gutscheine konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null && filtered.isEmpty() && query.isBlank() -> {
                    Text("Du hast noch keine Gutscheine.",
                        modifier = Modifier.align(Alignment.Center).padding(32.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                result != null -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value         = query,
                            onValueChange = { query = it },
                            placeholder   = { Text("Gutscheincode suchen …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        Text("${filtered.size} Gutscheine",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp))
                    }

                    items(filtered, key = { it.id }) { voucher ->
                        VoucherCard(voucher)
                    }
                }
            }

            if (showLoginDialog) {
                AlertDialog(
                    onDismissRequest = { showLoginDialog = false; onBack() },
                    title = { Text("Anmeldung erforderlich") },
                    text  = {
                        Text("Um deine Gutscheine zu sehen, musst du dich anmelden oder ein neues Konto erstellen.")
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

@Composable
private fun VoucherCard(voucher: Voucher) {
    val (badgeBg, badgeFg) = statusColors(voucher.status)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text       = voucher.voucherCode,
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
                    Text(
                        text     = statusLabel(voucher.status),
                        color    = badgeFg,
                        style    = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text       = formatCents(voucher.amount),
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color      = MaterialTheme.colorScheme.primary,
                )
                if (voucher.orderId > 0) {
                    Text(
                        text  = "Bestellung #${voucher.orderId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
