package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.MaterialItem
import de.sags_mit_honig.app.utils.MaterialRepository
import de.sags_mit_honig.app.utils.MaterialResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject
import kotlin.math.abs

private fun formatCentsML(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private suspend fun createMaterialApi(name: String, description: String, priceEuro: String): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val priceInCent = (priceEuro.replace(",", ".").toDoubleOrNull() ?: 0.0) * 100
            val body = "name=${URLEncoder.encode(name, "UTF-8")}" +
                       "&description=${URLEncoder.encode(description, "UTF-8")}" +
                       "&price=${URLEncoder.encode(priceInCent.toInt().toString(), "UTF-8")}"
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/material/create")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies)
                outputStream.write(body.toByteArray())
            }
            val code = conn.responseCode
            val raw = (if (code < 400) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val json = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
            JSONObject(json).optBoolean("success", false)
        } catch (e: Exception) { false }
    }

@Composable
fun MaterialListScreen(onBack: () -> Unit, canCreate: Boolean = true) {
    val scope = rememberCoroutineScope()

    var result      by remember { mutableStateOf<MaterialResult.Success?>(null) }
    var errorMsg    by remember { mutableStateOf<String?>(null) }
    var isLoading   by remember { mutableStateOf(true) }
    var query       by remember { mutableStateOf("") }
    var selected    by remember { mutableStateOf<MaterialItem?>(null) }
    var showCreate  by remember { mutableStateOf(false) }
    var showCart    by remember { mutableStateOf(false) }
    var errorToast  by remember { mutableStateOf<String?>(null) }

    if (selected != null) {
        MaterialDetailScreen(
            item   = selected!!,
            onBack = { selected = null },
        )
        return
    }

    if (showCart) {
        CartScreen(onBack = { showCart = false })
        return
    }

    fun reload() {
        scope.launch {
            isLoading = true; errorMsg = null
            when (val r = MaterialRepository.loadList(verwaltung = canCreate)) {
                is MaterialResult.Success -> result   = r
                is MaterialResult.Failure -> errorMsg = r.reason
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    val filtered = remember(result, query) {
        val list = result?.materials ?: return@remember emptyList<MaterialItem>()
        if (query.isBlank()) list
        else {
            val q = query.trim().lowercase()
            list.filter { it.title.lowercase().contains(q) || it.description.lowercase().contains(q) }
        }
    }

    if (canCreate && showCreate) {
        MaterialCreateDialog(
            onDismiss = { showCreate = false },
            onSave    = { name, description, priceEuro, onResult ->
                scope.launch {
                    val ok = createMaterialApi(name, description, priceEuro)
                    onResult(ok)
                    if (ok) { showCreate = false; reload() }
                }
            },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Businessshop Produkte",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    IconButton(onClick = { showCart = true }) {
                        Icon(Icons.Outlined.ShoppingCart, contentDescription = "Warenkorb", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                },
            )
        },
        floatingActionButton = {
            if (canCreate) {
                FloatingActionButton(onClick = { showCreate = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Neues Produkt")
                }
            }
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
                    Text("Produkte konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    Button(onClick = { reload() }) { Text("Erneut versuchen") }
                }

                result != null -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value         = query,
                            onValueChange = { query = it },
                            placeholder   = { Text("Produkt suchen …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        Text(
                            if (canCreate) "${filtered.size} Produkte · ${filtered.count { it.status.equals("LIVE", true) }} live – Entwürfe sind im Businessshop ausgeblendet"
                            else "${filtered.size} Produkte",
                            style    = MaterialTheme.typography.labelMedium,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    errorToast?.let { meldung ->
                        item {
                            Text(meldung, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.clickable { errorToast = null })
                        }
                    }
                    items(filtered, key = { it.id }) { item ->
                        MaterialCard(
                            item    = item,
                            onClick = { selected = item },
                            // Dashboard (Admin): Schalter Live / Entwurf
                            onLive  = if (!canCreate) null else { live ->
                                scope.launch {
                                    val neu = if (live) "LIVE" else "DRAFT"
                                    val alt = item.status
                                    fun setze(st: String) {
                                        result = result?.let { r -> r.copy(materials = r.materials.map { if (it.id == item.id) it.copy(status = st) else it }) }
                                    }
                                    setze(neu)
                                    if (!MaterialRepository.setLive(item.id, live)) {
                                        setze(alt)
                                        errorToast = "Status konnte nicht geändert werden."
                                    }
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
private fun MaterialCard(item: MaterialItem, onClick: () -> Unit, onLive: ((Boolean) -> Unit)? = null) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
    ) {
        Row(
            modifier              = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (item.pictureUrl != null) {
                NetworkImage(
                    url                = item.pictureUrl,
                    contentDescription = item.title,
                    modifier           = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Surface(
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                    color    = MaterialTheme.colorScheme.surfaceVariant,
                ) {}
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    item.title,
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines   = 2,
                    overflow   = TextOverflow.Ellipsis,
                )
                if (item.description.isNotBlank()) {
                    Text(
                        item.description,
                        style    = MaterialTheme.typography.bodySmall,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    formatCentsML(item.price),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color      = MaterialTheme.colorScheme.primary,
                )
                if (onLive != null && item.eigen) {
                    Text(
                        "Eigenes Produkt: in deinem Businessmenü nicht sichtbar, für andere Händler schon",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onLive != null) {
                val live = item.status.equals("LIVE", ignoreCase = true)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(checked = live, onCheckedChange = { onLive(it) })
                    Text(
                        if (live) "Live" else "Entwurf",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MaterialCreateDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, priceEuro: String, onResult: (Boolean) -> Unit) -> Unit,
) {
    var name        by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var priceEuro   by remember { mutableStateOf("") }
    var busy        by remember { mutableStateOf(false) }
    var errorMsg    by remember { mutableStateOf<String?>(null) }

    val valid = name.isNotBlank() && description.isNotBlank() &&
                priceEuro.replace(",", ".").toDoubleOrNull()?.let { it > 0 } == true

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Neues Produkt anlegen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it; errorMsg = null },
                    label         = { Text("Name *") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = description,
                    onValueChange = { description = it; errorMsg = null },
                    label         = { Text("Beschreibung *") },
                    minLines      = 3,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = priceEuro,
                    onValueChange = { priceEuro = it; errorMsg = null },
                    label         = { Text("Preis in € *") },
                    placeholder   = { Text("z.B. 12,50") },
                    singleLine    = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier      = Modifier.fillMaxWidth(),
                )
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !busy,
                onClick = {
                    busy = true
                    errorMsg = null
                    onSave(name.trim(), description.trim(), priceEuro.trim()) { ok ->
                        busy = false
                        if (!ok) errorMsg = "Anlegen fehlgeschlagen. Bitte erneut versuchen."
                    }
                },
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Anlegen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") }
        },
    )
}
