package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.app.navigation.BASE_URL

private const val BASE = "https://www.sags-mit-honig.de/index.php"

private data class DeliveryAddress(
    val id: Int,
    val recipient: String,
    val street: String,
    val streetNumber: String,
    val zipCode: String,
    val city: String,
    val status: String = "active",
)

// ── Netzwerk-Helfer ────────────────────────────────────────────────────────────

private suspend fun fetchAddresses(): List<DeliveryAddress> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("$BASE/smh-app/deliveryAddresses").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val body = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val root = JSONObject(body)
        if (!root.optBoolean("success", false)) return@withContext emptyList()
        val arr = root.optJSONArray("addresses") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            DeliveryAddress(
                id           = o.optInt("id"),
                recipient    = o.optString("recipient"),
                street       = o.optString("street"),
                streetNumber = o.optString("streetNumber"),
                zipCode      = o.optString("zipCode"),
                city         = o.optString("city"),
                status       = o.optString("status", "active"),
            )
        }
    } catch (e: Exception) { emptyList() }
}

private suspend fun addAddress(
    recipient: String, street: String, streetNumber: String,
    zipcode: String, city: String,
): String? = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val body = JSONObject().apply {
            put("recipient", recipient); put("street", street)
            put("streetNumber", streetNumber); put("zipcode", zipcode); put("city", city)
        }.toString().toByteArray()
        val conn = URL("$BASE/smh-app/deliveryAddress/add").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val resp = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        if (resp.optBoolean("success", false)) null else resp.optString("error", "Fehler")
    } catch (e: Exception) { e.message }
}

private suspend fun updateAddress(
    id: Int, recipient: String, street: String, streetNumber: String,
    zipcode: String, city: String,
): String? = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val body = JSONObject().apply {
            put("id", id); put("recipient", recipient); put("street", street)
            put("streetNumber", streetNumber); put("zipcode", zipcode); put("city", city)
        }.toString().toByteArray()
        val conn = URL("$BASE/smh-app/deliveryAddress/update").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val resp = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        if (resp.optBoolean("success", false)) null else resp.optString("error", "Fehler")
    } catch (e: Exception) { e.message }
}

private suspend fun deleteAddress(id: Int): String? = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("$BASE/smh-app/deliveryAddress/delete/$id").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "DELETE"
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val resp = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        if (resp.optBoolean("success", false)) null else resp.optString("error", "Fehler")
    } catch (e: Exception) { e.message }
}

// ── Haupt-Screen ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDeliveryAddressesNativeScreen(onBack: () -> Unit) {
    var addresses  by remember { mutableStateOf<List<DeliveryAddress>>(emptyList()) }
    var loading    by remember { mutableStateOf(true) }
    var errorMsg   by remember { mutableStateOf<String?>(null) }
    var editTarget by remember { mutableStateOf<DeliveryAddress?>(null) }
    var showForm   by remember { mutableStateOf(false) }  // true = Formular offen
    var isNew      by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun reload() {
        loading = true; errorMsg = null
        scope.launch {
            addresses = fetchAddresses()
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    // ── Formular-Dialog ──────────────────────────────────────────────────────
    if (showForm) {
        AddressFormScreen(
            initial  = editTarget,
            onBack   = { showForm = false; editTarget = null },
            onSave   = { recipient, street, streetNumber, zipcode, city ->
                scope.launch {
                    val err = if (isNew)
                        addAddress(recipient, street, streetNumber, zipcode, city)
                    else
                        updateAddress(editTarget!!.id, recipient, street, streetNumber, zipcode, city)
                    if (err == null) { showForm = false; editTarget = null; reload() }
                    else errorMsg = err
                }
            },
        )
        return
    }

    // ── Listenansicht ────────────────────────────────────────────────────────
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lieferadressen") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                isNew = true; editTarget = null; showForm = true
            }) {
                Icon(Icons.Filled.Add, contentDescription = "Adresse hinzufügen")
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                errorMsg != null -> Text(
                    "Fehler: $errorMsg",
                    color    = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
                addresses.isEmpty() -> Text(
                    "Keine Lieferadressen vorhanden.",
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
                else -> {
                    LazyColumn(
                        contentPadding      = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(addresses, key = { it.id }) { addr ->
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart && addr.status != "deleted") {
                                        scope.launch {
                                            val err = deleteAddress(addr.id)
                                            if (err == null) reload() else errorMsg = err
                                        }
                                        true
                                    } else false
                                },
                            )
                            SwipeToDismissBox(
                                state                       = dismissState,
                                enableDismissFromStartToEnd = false,
                                enableDismissFromEndToStart = addr.status != "deleted",
                                backgroundContent = {
                                    Box(
                                        modifier         = Modifier
                                            .fillMaxSize()
                                            .background(
                                                MaterialTheme.colorScheme.errorContainer,
                                                MaterialTheme.shapes.medium,
                                            )
                                            .padding(end = 20.dp),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "Löschen",
                                                tint     = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                "Löschen",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    }
                                },
                            ) {
                                AddressCard(
                                    address = addr,
                                    onEdit  = { isNew = false; editTarget = addr; showForm = true },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Adress-Karte ──────────────────────────────────────────────────────────────

@Composable
private fun AddressCard(
    address: DeliveryAddress,
    onEdit: () -> Unit,
) {
    val isDeleted = address.status == "deleted"

    val cardColors = if (isDeleted)
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f))
    else
        CardDefaults.cardColors()

    Card(modifier = Modifier.fillMaxWidth(), colors = cardColors) {
        Row(
            modifier              = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    address.recipient,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isDeleted) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "${address.street} ${address.streetNumber}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${address.zipCode} ${address.city}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isDeleted) {
                    Text(
                        "Gelöscht",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (!isDeleted) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Bearbeiten",
                        tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

// ── Formular-Screen ───────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddressFormScreen(
    initial: DeliveryAddress?,
    onBack: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit,
) {
    var recipient    by remember { mutableStateOf(initial?.recipient    ?: "") }
    var street       by remember { mutableStateOf(initial?.street       ?: "") }
    var streetNumber by remember { mutableStateOf(initial?.streetNumber ?: "") }
    var zipCode      by remember { mutableStateOf(initial?.zipCode      ?: "") }
    var city         by remember { mutableStateOf(initial?.city         ?: "") }
    var busy         by remember { mutableStateOf(false) }

    val title = if (initial == null) "Neue Lieferadresse" else "Adresse bearbeiten"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier            = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value         = recipient,
                onValueChange = { recipient = it },
                label         = { Text("Empfänger *") },
                modifier      = Modifier.fillMaxWidth(),
                singleLine    = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value         = street,
                    onValueChange = { street = it },
                    label         = { Text("Straße *") },
                    modifier      = Modifier.weight(2f),
                    singleLine    = true,
                )
                OutlinedTextField(
                    value         = streetNumber,
                    onValueChange = { streetNumber = it },
                    label         = { Text("Nr. *") },
                    modifier      = Modifier.weight(1f),
                    singleLine    = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value         = zipCode,
                    onValueChange = { zipCode = it },
                    label         = { Text("PLZ *") },
                    modifier      = Modifier.weight(1f),
                    singleLine    = true,
                )
                OutlinedTextField(
                    value         = city,
                    onValueChange = { city = it },
                    label         = { Text("Ort *") },
                    modifier      = Modifier.weight(2f),
                    singleLine    = true,
                )
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick  = {
                    busy = true
                    onSave(recipient.trim(), street.trim(), streetNumber.trim(), zipCode.trim(), city.trim())
                },
                enabled  = !busy && recipient.isNotBlank() && street.isNotBlank()
                        && streetNumber.isNotBlank() && zipCode.isNotBlank() && city.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Speichern")
            }

            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Abbrechen")
            }
        }
    }
}
