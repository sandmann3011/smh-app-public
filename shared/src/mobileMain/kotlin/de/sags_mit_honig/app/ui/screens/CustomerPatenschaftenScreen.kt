package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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

// ─── Model ───────────────────────────────────────────────────────────────────

private data class CustomerPatenschaft(
    val patenschaftId: Int,
    val title: String,
    val status: String,
    val startDatum: String,
    val endeDatum: String,
    val abschlussdatum: String,
    val amount: Int,
    val patenvolk: Int,
)

// ─── Network ─────────────────────────────────────────────────────────────────

private fun cpCookies() =
    CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun fetchCustomerPatenschaften(customerId: Int): List<CustomerPatenschaft> =
    withContext(Dispatchers.IO) {
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/patenschaft/forUser/$customerId")
            .openConnection() as HttpURLConnection
        conn.apply {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Cookie", cpCookies())
        }
        val json = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        val arr = json.optJSONArray("patenschaften") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            CustomerPatenschaft(
                patenschaftId = o.optInt("PatenschaftsId"),
                title         = o.optString("title"),
                status        = o.optString("status"),
                startDatum    = o.optString("startDatum"),
                endeDatum     = o.optString("endeDatum"),
                abschlussdatum = o.optString("Abschlussdatum"),
                amount        = o.optInt("amount"),
                patenvolk     = o.optInt("Patenvolk"),
            )
        }
    }

// ─── Helpers ─────────────────────────────────────────────────────────────────

private fun cpFormatDate(iso: String): String {
    val p = iso.split("-")
    return if (p.size == 3) "${p[2]}.${p[1]}.${p[0]}" else iso
}

private val CP_ACTIVE_STATUSES = setOf("aktiv", "gekündigt")

@Composable
private fun cpStatusColors(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "aktiv"      -> cs.tertiaryContainer    to cs.onTertiaryContainer
        "gekündigt"  -> cs.errorContainer       to cs.onErrorContainer
        "canceled"   -> cs.errorContainer       to cs.onErrorContainer
        "abgelaufen" -> cs.secondaryContainer   to cs.onSecondaryContainer
        else         -> cs.secondaryContainer   to cs.onSecondaryContainer
    }
}

// ─── Screen ──────────────────────────────────────────────────────────────────

@Composable
fun CustomerPatenschaftenScreen(
    customerId: Int,
    customerName: String,
    onBack: () -> Unit,
    onBuyPatenschaft: () -> Unit,
) {
    var patenschaften by remember { mutableStateOf<List<CustomerPatenschaft>?>(null) }
    var loading       by remember { mutableStateOf(true) }
    var error         by remember { mutableStateOf<String?>(null) }
    var detailId      by remember { mutableStateOf<Int?>(null) }
    var reloadTrigger by remember { mutableStateOf(0) }
    val scope         = rememberCoroutineScope()

    LaunchedEffect(reloadTrigger) {
        loading = true; error = null
        try { patenschaften = fetchCustomerPatenschaften(customerId) }
        catch (e: Exception) { error = e.message }
        loading = false
    }

    if (detailId != null) {
        PatenschaftDetailScreen(
            patenschaftId = detailId!!,
            onBack        = { detailId = null; reloadTrigger++ },
        )
        return
    }

    val active   = patenschaften?.filter { it.status.lowercase() in CP_ACTIVE_STATUSES } ?: emptyList()
    val archived = patenschaften?.filter { it.status.lowercase() !in CP_ACTIVE_STATUSES } ?: emptyList()
    var archiveExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Patenschaften · $customerName",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onBuyPatenschaft) {
                Icon(Icons.Default.Add, contentDescription = "Patenschaft kaufen")
            }
        },
    ) { padding ->
        when {
            loading -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }

            error != null -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) { Text("Fehler: $error", color = MaterialTheme.colorScheme.error) }

            patenschaften.isNullOrEmpty() -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        "Keine Patenschaften vorhanden",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onBuyPatenschaft) { Text("Patenschaft kaufen") }
                }
            }

            else -> LazyColumn(
                contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier            = Modifier.fillMaxSize().padding(padding),
            ) {
                item {
                    Text(
                        "${active.size} aktiv · ${archived.size} archiviert",
                        style    = MaterialTheme.typography.labelMedium,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                items(active, key = { it.patenschaftId }) { p ->
                    CpPatenCard(p, onClick = { detailId = p.patenschaftId })
                }

                if (archived.isNotEmpty()) {
                    item(key = "archive-header") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            elevation = CardDefaults.cardElevation(0.dp),
                            onClick  = { archiveExpanded = !archiveExpanded },
                        ) {
                            Row(
                                modifier          = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Abgelaufen & Storniert (${archived.size})",
                                    style    = MaterialTheme.typography.titleMedium,
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    if (archiveExpanded) {
                        items(archived, key = { it.patenschaftId }) { p ->
                            CpPatenCard(p, onClick = { detailId = p.patenschaftId })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CpPatenCard(p: CustomerPatenschaft, onClick: () -> Unit) {
    val (badgeBg, badgeFg) = cpStatusColors(p.status)
    Card(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically,
            ) {
                Text(
                    p.title.ifBlank { "Patenschaft #${p.patenschaftId}" },
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier   = Modifier.weight(1f),
                )
                Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
                    Text(
                        p.status,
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
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Laufzeit", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${cpFormatDate(p.startDatum)} – ${cpFormatDate(p.endeDatum)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (p.abschlussdatum.isNotBlank()) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Abschluss", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(cpFormatDate(p.abschlussdatum), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (p.patenvolk > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Patenvolk #${p.patenvolk}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
