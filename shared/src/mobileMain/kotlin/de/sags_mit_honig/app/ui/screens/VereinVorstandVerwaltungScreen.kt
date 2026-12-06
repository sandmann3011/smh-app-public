package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class VorstandMitglied(
    val userId: Int,
    val name: String,
    val email: String,
    val isVorstand: Boolean,
)

private fun cookies() = CookieManager.getInstance()
    .getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun loadVorstand(): List<VorstandMitglied> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/vorstand").openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 15_000; readTimeout = 15_000; setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        val arr = json.optJSONArray("mitglieder") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            arr.getJSONObject(i).let {
                VorstandMitglied(
                    userId    = it.optInt("userId"),
                    name      = it.optString("name"),
                    email     = it.optString("email"),
                    isVorstand = it.optBoolean("isVorstand"),
                )
            }
        }
    } catch (_: Exception) { emptyList() }
}

private suspend fun setVorstand(userId: Int, action: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply { put("action", action); put("userId", userId) }.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/vorstand").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json"); setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

@Composable
fun VereinVorstandVerwaltungScreen(onBack: () -> Unit) {
    val scope   = rememberCoroutineScope()
    var members by remember { mutableStateOf<List<VorstandMitglied>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var snackMsg by remember { mutableStateOf<String?>(null) }
    var busy    by remember { mutableStateOf<Int?>(null) } // userId gerade in Bearbeitung

    fun reload() {
        scope.launch {
            loading = true
            members = loadVorstand()
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    Scaffold(
        topBar = {
            SmhTopBar(
                title = "Vorstandsmitglieder",
                canNavigateBack = true,
                onNavigateBack = onBack,
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                members.isEmpty() -> Text(
                    "Keine App-nutzenden Mitglieder gefunden.",
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    val vorstand = members.filter { it.isVorstand }
                    val rest     = members.filter { !it.isVorstand }
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (vorstand.isNotEmpty()) {
                            item { Text("Aktueller Vorstand", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 4.dp)) }
                            items(vorstand, key = { it.userId }) { m ->
                                MitgliedCard(m, busy == m.userId) {
                                    busy = m.userId
                                    scope.launch {
                                        val ok = setVorstand(m.userId, "remove")
                                        if (ok) reload() else snackMsg = "Fehler beim Entfernen."
                                        busy = null
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(12.dp)) }
                        }
                        if (rest.isNotEmpty()) {
                            item { Text("Weitere Mitglieder", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp)) }
                            items(rest, key = { it.userId }) { m ->
                                MitgliedCard(m, busy == m.userId) {
                                    busy = m.userId
                                    scope.launch {
                                        val ok = setVorstand(m.userId, "add")
                                        if (ok) reload() else snackMsg = "Fehler beim Hinzufügen."
                                        busy = null
                                    }
                                }
                            }
                        }
                    }
                }
            }
            snackMsg?.let { msg ->
                Snackbar(modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action = { TextButton(onClick = { snackMsg = null }) { Text("OK") } }) { Text(msg) }
            }
        }
    }
}

@Composable
private fun MitgliedCard(
    member: VorstandMitglied,
    busy: Boolean,
    onToggle: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (member.isVorstand)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(member.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(member.email, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (member.isVorstand) {
                    Text("Vorstandsmitglied", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onToggle) {
                    if (member.isVorstand) {
                        Icon(Icons.Default.PersonRemove, contentDescription = "Aus Vorstand entfernen",
                            tint = MaterialTheme.colorScheme.error)
                    } else {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Als Vorstandsmitglied markieren",
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
