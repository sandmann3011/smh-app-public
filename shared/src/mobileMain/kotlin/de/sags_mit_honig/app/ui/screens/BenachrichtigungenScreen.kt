package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class Benachrichtigung(
    val type: String,
    val id: Int,
    val title: String,
    val subtitle: String,
    val createdAt: String,
)

private suspend fun loadBenachrichtigungen(): List<Benachrichtigung> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/benachrichtigungen")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies)
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val arr = JSONObject(raw).optJSONArray("items") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            Benachrichtigung(
                type      = obj.optString("type"),
                id        = obj.optInt("id"),
                title     = obj.optString("title"),
                subtitle  = obj.optString("subtitle"),
                createdAt = obj.optString("createdAt"),
            )
        }
    } catch (e: Exception) { emptyList() }
}

private suspend fun submitAction(antragId: Int, action: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = """{"antragId":$antragId,"action":"$action"}""".toByteArray()
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/verein/antrag/approve")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

@Composable
fun BenachrichtigungenScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var items   by remember { mutableStateOf<List<Benachrichtigung>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var processingId by remember { mutableStateOf<Int?>(null) }

    fun reload() {
        scope.launch {
            loading = true; errorMsg = null
            items = loadBenachrichtigungen()
            refreshBenachrichtigungenCount()
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(topBar = { SmhTopBar(title = "Neue Benachrichtigungen", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                items.isEmpty() -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp))
                    Text("Keine neuen Benachrichtigungen",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text("${items.size} ausstehende${if (items.size == 1) "" else " Benachrichtigungen"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(items, key = { "${it.type}_${it.id}" }) { item ->
                        BenachrichtigungCard(
                            item        = item,
                            processing  = processingId == item.id,
                            onApprove   = {
                                scope.launch {
                                    processingId = item.id
                                    val ok = submitAction(item.id, "approve")
                                    processingId = null
                                    if (ok) reload() else errorMsg = "Freigabe fehlgeschlagen."
                                }
                            },
                            onReject = {
                                scope.launch {
                                    processingId = item.id
                                    val ok = submitAction(item.id, "reject")
                                    processingId = null
                                    if (ok) reload() else errorMsg = "Ablehnung fehlgeschlagen."
                                }
                            },
                        )
                    }
                }
            }
            errorMsg?.let {
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action = { TextButton(onClick = { errorMsg = null }) { Text("OK") } }
                ) { Text(it) }
            }
        }
    }
}

@Composable
private fun BenachrichtigungCard(
    item: Benachrichtigung,
    processing: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(item.subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SuggestionChip(
                    onClick = {},
                    label = { Text("Vereinsantrag", style = MaterialTheme.typography.labelSmall) },
                )
            }
            if (item.createdAt.isNotBlank()) {
                Text("Eingegangen: ${deDate(item.createdAt, withTime = false)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (processing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick  = onApprove,
                        modifier = Modifier.weight(1f),
                        colors   = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary),
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Freigeben")
                    }
                    OutlinedButton(
                        onClick  = onReject,
                        modifier = Modifier.weight(1f),
                        colors   = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ablehnen")
                    }
                }
            }
        }
    }
}
