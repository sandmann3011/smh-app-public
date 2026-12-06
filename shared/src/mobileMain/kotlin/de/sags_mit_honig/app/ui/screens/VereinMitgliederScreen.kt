package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.AdressbuchSearchList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ── Datenmodell ────────────────────────────────────────────────────────────────

private data class BeitrittsEintrag(
    val id: Int,
    val userId: Int,
    val name: String,
    val email: String,
    val status: String,
    val createdAt: String,
)

// ── Netzwerk ───────────────────────────────────────────────────────────────────

private data class MitgliederResult(
    val pending: List<BeitrittsEintrag>,
    val members: List<BeitrittsEintrag>,
    val isOvb: Boolean,
    val myUserId: Int = 0,
)

private suspend fun loadMitglieder(): MitgliederResult =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE_URL/smh-app/verein/mitglieder")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            if (!raw.trimStart().startsWith("{")) return@withContext MitgliederResult(emptyList(), emptyList(), false)
            val json = JSONObject(raw)
            fun parseList(key: String): List<BeitrittsEintrag> {
                val arr = json.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    BeitrittsEintrag(
                        id        = o.optInt("id"),
                        userId    = o.optInt("userId"),
                        name      = o.optString("name"),
                        email     = o.optString("email"),
                        status    = o.optString("status"),
                        createdAt = o.optString("createdAt"),
                    )
                }
            }
            MitgliederResult(parseList("pending"), parseList("members"), json.optBoolean("isOvb", false), json.optInt("myUserId", 0))
        } catch (e: Exception) {
            MitgliederResult(emptyList(), emptyList(), false)
        }
    }

private suspend fun startOrFindChat(otherUserId: Int): Int? =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val bodyBytes = """{"otherUserId":$otherUserId}""".toByteArray()
            val conn = URL("$BASE_URL/smh-app/verein/chat/new")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Content-Length", bodyBytes.size.toString())
                setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(bodyBytes) }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val j = JSONObject(raw)
            if (j.optBoolean("success")) j.optInt("chatId").takeIf { it > 0 } else null
        } catch (e: Exception) { null }
    }

private suspend fun sendMitgliederAction(id: Int, action: String): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val bodyBytes = """{"id":$id,"action":"$action"}""".toByteArray()
            val conn = URL("$BASE_URL/smh-app/verein/mitglieder/action")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Content-Length", bodyBytes.size.toString())
                setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(bodyBytes) }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) { false }
    }

// ── Detail-Dialog ──────────────────────────────────────────────────────────────

@Composable
private fun MitgliedDetailSheet(
    eintrag: BeitrittsEintrag,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(eintrag.name, fontWeight = FontWeight.Bold) },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(eintrag.email, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Mitglied seit: ${deDate(eintrag.createdAt, withTime = false)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick  = { onAction("remove") },
                    modifier = Modifier.fillMaxWidth(),
                    colors   = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Default.PersonRemove, contentDescription = null,
                        modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Aus Vereinsgruppe entfernen")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

// ── Bestätigungs-Dialog ────────────────────────────────────────────────────────

@Composable
private fun ConfirmDialog(
    text: String,
    confirmLabel: String,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title   = { Text("Bestätigung") },
        text    = { Text(text) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors  = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) MaterialTheme.colorScheme.error
                                     else MaterialTheme.colorScheme.primary,
                ),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ── Haupt-Screen ───────────────────────────────────────────────────────────────

@Composable
fun VereinMitgliederScreen(
    onBack: () -> Unit,
    isAdminView: Boolean = true,
    showBackButton: Boolean = true,
    onStartChat: ((chatId: Int, title: String, otherUserId: Int) -> Unit)? = null,
) {
    val scope        = rememberCoroutineScope()
    var pending      by remember { mutableStateOf<List<BeitrittsEintrag>>(emptyList()) }
    var members      by remember { mutableStateOf<List<BeitrittsEintrag>>(emptyList()) }
    var isOvb        by remember { mutableStateOf(isAdminView) }
    var myUserId     by remember { mutableStateOf(0) }
    var loading      by remember { mutableStateOf(true) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }
    var selectedTab  by remember { mutableStateOf(0) }
    var detailItem   by remember { mutableStateOf<BeitrittsEintrag?>(null) }
    var confirmData  by remember { mutableStateOf<Pair<BeitrittsEintrag, String>?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            val result = loadMitglieder()
            pending = result.pending; members = result.members; isOvb = result.isOvb; myUserId = result.myUserId
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }
    // Im Chat-Modus direkt auf Mitgliederliste springen
    LaunchedEffect(isOvb) { if (isOvb && onStartChat != null) selectedTab = 1 }

    // Detail-Dialog für aktives Mitglied
    detailItem?.let { item ->
        MitgliedDetailSheet(
            eintrag   = item,
            onDismiss = { detailItem = null },
            onAction  = { action ->
                detailItem = null
                confirmData = Pair(item, action)
            },
        )
    }

    // Bestätigungs-Dialog
    confirmData?.let { (item, action) ->
        val (text, label, destructive) = when (action) {
            "approve" -> Triple(
                "\"${item.name}\" als Mitglied in die Vereinsgruppe aufnehmen?",
                "Aufnehmen", false)
            "remove"  -> Triple(
                "\"${item.name}\" aus der Vereinsgruppe entfernen?",
                "Entfernen", true)
            else      -> Triple("Aktion bestätigen?", "OK", false)
        }
        ConfirmDialog(
            text          = text,
            confirmLabel  = label,
            isDestructive = destructive,
            onConfirm     = {
                confirmData = null
                scope.launch {
                    val ok = sendMitgliederAction(item.id, action)
                    if (ok) reload()
                    else errorMsg = "Aktion fehlgeschlagen."
                }
            },
            onDismiss = { confirmData = null },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(title = "App-Nutzer im Verein",
                canNavigateBack = showBackButton, onNavigateBack = onBack)
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {

            if (isOvb) {
                // Tab-Leiste nur für OVB. Im Chat-Picker-Modus (onStartChat != null) ist
                // "Anträge" irrelevant - hier geht es nur um die Auswahl eines Chat-Partners,
                // nicht um Vereinsverwaltung.
                TabRow(selectedTabIndex = selectedTab) {
                    if (onStartChat == null) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick  = { selectedTab = 0 },
                            text     = {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Anträge")
                                    if (pending.isNotEmpty()) {
                                        Badge { Text(pending.size.toString()) }
                                    }
                                }
                            },
                        )
                    }
                    Tab(
                        selected = selectedTab == 1,
                        onClick  = { selectedTab = 1 },
                        text     = { Text("Mitglieder (${members.size})") },
                    )
                    if (onStartChat != null) {
                        Tab(
                            selected = selectedTab == 2,
                            onClick  = { selectedTab = 2 },
                            text     = { Text("Adressbuch") },
                        )
                    }
                }
            }

            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (isOvb) {
                when (selectedTab) {
                    0 -> AntraegeTab(
                        eintraege = pending,
                        onApprove = { confirmData = Pair(it, "approve") },
                        onReject  = { confirmData = Pair(it, "remove") },
                    )
                    1 -> MitgliederTab(
                        eintraege  = members,
                        showEmail  = true,
                        onTap      = if (onStartChat != null) { eintrag ->
                            scope.launch {
                                val chatId = startOrFindChat(eintrag.userId)
                                if (chatId != null) onStartChat(chatId, eintrag.name, eintrag.userId)
                                else errorMsg = "Chat konnte nicht gestartet werden."
                            }
                        } else { it -> detailItem = it },
                    )
                    2 -> if (onStartChat != null) AdressbuchChatTab(onStartChat = onStartChat, onError = { errorMsg = it })
                }
            } else {
                // Vereinsmitglied: Verein/Adressbuch-Tabs nur im Chat-Picker-Modus
                if (onStartChat != null) {
                    var memberTab by remember { mutableStateOf(0) }
                    TabRow(selectedTabIndex = memberTab) {
                        Tab(selected = memberTab == 0, onClick = { memberTab = 0 }, text = { Text("Verein") })
                        Tab(selected = memberTab == 1, onClick = { memberTab = 1 }, text = { Text("Adressbuch") })
                    }
                    if (memberTab == 0) {
                        MitgliederTab(
                            eintraege  = if (myUserId > 0) members.filter { it.userId != myUserId } else members,
                            showEmail  = false,
                            onTap      = { eintrag ->
                                scope.launch {
                                    val chatId = startOrFindChat(eintrag.userId)
                                    if (chatId != null) onStartChat(chatId, eintrag.name, eintrag.userId)
                                    else errorMsg = "Chat konnte nicht gestartet werden."
                                }; Unit
                            },
                        )
                    } else {
                        AdressbuchChatTab(onStartChat = onStartChat, onError = { errorMsg = it })
                    }
                } else {
                    MitgliederTab(eintraege = members, showEmail = false, onTap = null)
                }
            }
        }

        // Snackbar
        errorMsg?.let { msg ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Snackbar(
                    modifier = Modifier.padding(16.dp),
                    action   = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

// ── Tab: Anträge ───────────────────────────────────────────────────────────────

@Composable
private fun AntraegeTab(
    eintraege: List<BeitrittsEintrag>,
    onApprove: (BeitrittsEintrag) -> Unit,
    onReject:  (BeitrittsEintrag) -> Unit,
) {
    if (eintraege.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Keine offenen Anträge.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        contentPadding      = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(eintraege, key = { it.id }) { eintrag ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(eintrag.name, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyLarge)
                    Text(eintrag.email, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Antrag vom ${deDate(eintrag.createdAt, withTime = false)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick  = { onReject(eintrag) },
                            modifier = Modifier.weight(1f),
                            colors   = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null,
                                modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ablehnen")
                        }
                        Button(
                            onClick  = { onApprove(eintrag) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null,
                                modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Genehmigen")
                        }
                    }
                }
            }
        }
    }
}

// ── Tab: Mitglieder ────────────────────────────────────────────────────────────

@Composable
private fun MitgliederTab(
    eintraege: List<BeitrittsEintrag>,
    showEmail: Boolean = true,
    onTap:     ((BeitrittsEintrag) -> Unit)? = null,
) {
    if (eintraege.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Noch keine Mitglieder aufgenommen.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        contentPadding      = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(eintraege, key = { it.id }) { eintrag ->
            val cardModifier = if (onTap != null)
                Modifier.fillMaxWidth().clickable { onTap(eintrag) }
            else
                Modifier.fillMaxWidth()
            Card(modifier = cardModifier) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Default.Person, contentDescription = null,
                        tint     = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp))
                    Column(Modifier.weight(1f)) {
                        Text(eintrag.name, fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium)
                        if (showEmail) {
                            Text(eintrag.email, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (onTap != null) {
                        Icon(Icons.Default.ChevronRight, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// Adressbuch-Tab für den Direktchat-Picker: vereinsübergreifende Auswahl aus Nutzern,
// die die Kontaktfreigabe erteilt haben (siehe AdressbuchSearchList/-Repository).
@Composable
private fun AdressbuchChatTab(
    onStartChat: (chatId: Int, title: String, otherUserId: Int) -> Unit,
    onError: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    AdressbuchSearchList(modifier = Modifier.fillMaxSize()) { eintrag ->
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable {
                scope.launch {
                    val chatId = startOrFindChat(eintrag.userId)
                    if (chatId != null) onStartChat(chatId, eintrag.name, eintrag.userId)
                    else onError("Chat konnte nicht gestartet werden.")
                }
            },
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Default.Person, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(eintrag.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Text(eintrag.imkerverein.ifBlank { "Kein Verein hinterlegt" },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
