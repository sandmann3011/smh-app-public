package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private data class MandatLogEntry(
    val id: Int,
    val userId: Int,
    val email: String,
    val firstname: String,
    val lastname: String,
    val aktion: String,
    val screen: String,
    val mandatId: String,
    val ipv6: String,
    val createdAt: String,
)

private suspend fun loadMandatLog(search: String): List<MandatLogEntry> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val query = if (search.isBlank()) "" else "?search=${URLEncoder.encode(search, "UTF-8")}"
        val conn = URL("$BASE_URL/smh-app/mandat/log$query").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        if (conn.responseCode != 200) { conn.disconnect(); return@withContext emptyList() }
        val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
        val json = JSONObject(body)
        val arr: JSONArray = json.optJSONArray("entries") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val e = arr.getJSONObject(i)
            MandatLogEntry(
                id        = e.optInt("id"),
                userId    = e.optInt("userId"),
                email     = e.optString("email"),
                firstname = e.optString("firstname"),
                lastname  = e.optString("lastname"),
                aktion    = e.optString("aktion"),
                screen    = e.optString("screen"),
                mandatId  = e.optString("mandat_id"),
                ipv6      = e.optString("ipv6"),
                createdAt = e.optString("created_at"),
            )
        }
    } catch (_: Exception) { emptyList() }
}

@Composable
fun MandatLogScreen(onBack: () -> Unit) {
    var entries      by remember { mutableStateOf<List<MandatLogEntry>>(emptyList()) }
    var isLoading    by remember { mutableStateOf(true) }
    var search       by remember { mutableStateOf("") }
    var pendingSearch by remember { mutableStateOf("") }
    var detailUrl    by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(search) {
        isLoading = true
        entries = loadMandatLog(search)
        isLoading = false
    }

    // Detail-WebView
    if (detailUrl != null) {
        PlatformWebViewScreen(
            title      = "Mandatsdetail",
            url        = detailUrl!!,
            onBack     = { detailUrl = null },
            enableZoom = true,
            shareUrl   = detailUrl,
        )
        return
    }

    Scaffold(
        topBar = {
            de.sags_mit_honig.app.ui.components.SmhTopBar(
                title           = "Mandatsprotokoll",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Suchzeile
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value         = pendingSearch,
                    onValueChange = { pendingSearch = it },
                    label         = { Text("Suche (Name, E-Mail, Aktion, Mandat-ID …)") },
                    singleLine    = true,
                    modifier      = Modifier.weight(1f),
                )
                IconButton(onClick = { search = pendingSearch }) {
                    Icon(Icons.Filled.Search, contentDescription = "Suchen")
                }
            }

            if (isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Keine Einträge gefunden.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding      = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { it.id }) { e ->
                        val isErteilung = e.aktion.contains("erteilt", ignoreCase = true)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    detailUrl = "https://www.sags-mit-honig.de/index.php/smh-app/mandat/log/detail/${e.id}"
                                },
                        ) {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment     = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        e.aktion,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isErteilung) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.error,
                                    )
                                    Text(
                                        deDate(e.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    "${e.firstname} ${e.lastname}",
                                    style      = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    e.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (e.mandatId.isNotBlank()) {
                                    Text(
                                        "Mandat-ID: ${e.mandatId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    if (e.screen.isNotBlank()) Text(
                                        "Maske: ${e.screen}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "Details →",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
