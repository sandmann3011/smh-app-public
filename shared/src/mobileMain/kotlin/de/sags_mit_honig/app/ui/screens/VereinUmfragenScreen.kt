package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.media.rememberFileOpener
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

// ── Datenmodelle ──────────────────────────────────────────────────────────────

private data class UmfrageItem(
    val id:            Int,
    val title:         String,
    val question:      String,
    val allowMultiple: Boolean,
    val createdAt:     String,
    val creatorName:   String,
    val responseCount: Int,
    val lastVoteAt:    String?,
    val canDelete:     Boolean,
)

private data class UmfrageOption(
    val id:         Int,
    val optionText: String,
    val voteCount:  Int,
    val isMyVote:   Boolean,
)

private data class UmfrageDetail(
    val id:            Int,
    val title:         String,
    val question:      String,
    val allowMultiple: Boolean,
    val createdAt:     String,
    val options:       List<UmfrageOption>,
    val totalVoters:   Int,
    val hasVoted:      Boolean,
    val myVotes:       List<Int>,
    val canEdit:       Boolean = false,   // Ersteller bzw. Vereins-Konto: Reihenfolge der Antworten ändern
)

// ── Netzwerk ──────────────────────────────────────────────────────────────────

private fun cookies() = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun loadUmfragen(): List<UmfrageItem> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/umfragen").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val arr = JSONObject(raw).optJSONArray("umfragen") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            UmfrageItem(
                id            = o.optInt("id"),
                title         = o.optString("title"),
                question      = o.optString("question"),
                allowMultiple = o.optBoolean("allowMultiple"),
                createdAt     = o.optString("createdAt"),
                creatorName   = o.optString("creatorName"),
                responseCount = o.optInt("responseCount"),
                lastVoteAt    = if (o.isNull("lastVoteAt")) null else o.optString("lastVoteAt").ifBlank { null },
                canDelete     = o.optBoolean("canDelete"),
            )
        }
    } catch (e: Exception) { emptyList() }
}

private suspend fun loadDetail(umfrageId: Int): UmfrageDetail? = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/umfragen/detail?id=$umfrageId")
            .openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val j = JSONObject(raw)
        if (!j.optBoolean("success")) return@withContext null
        val optArr = j.optJSONArray("options") ?: JSONArray()
        val myVotesArr = j.optJSONArray("myVotes") ?: JSONArray()
        val myVotes = (0 until myVotesArr.length()).map { myVotesArr.getInt(it) }
        UmfrageDetail(
            id            = j.optInt("id"),
            title         = j.optString("title"),
            question      = j.optString("question"),
            allowMultiple = j.optBoolean("allowMultiple"),
            createdAt     = j.optString("createdAt"),
            options       = (0 until optArr.length()).map { i ->
                val o = optArr.getJSONObject(i)
                UmfrageOption(o.optInt("id"), o.optString("optionText"), o.optInt("voteCount"), o.optBoolean("isMyVote"))
            },
            totalVoters   = j.optInt("totalVoters"),
            hasVoted      = j.optBoolean("hasVoted"),
            myVotes       = myVotes,
            canEdit       = j.optBoolean("canEdit"),
        )
    } catch (e: Exception) { null }
}

private suspend fun castVote(umfrageId: Int, optionIds: List<Int>): Boolean = withContext(Dispatchers.IO) {
    try {
        val arr  = JSONArray().also { a -> optionIds.forEach { a.put(it) } }
        val body = JSONObject().put("umfrageId", umfrageId).put("optionIds", arr).toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/umfragen/vote").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

/** Neue Reihenfolge der Antworten speichern. null = gespeichert, sonst Fehlertext. */
private suspend fun sortOptions(umfrageId: Int, optionIds: List<Int>): String? = try {
    val arr  = JSONArray().also { a -> optionIds.forEach { a.put(it) } }
    val body = JSONObject().put("umfrageId", umfrageId).put("optionIds", arr).toString()
    val b = de.sags_mit_honig.shared.net.SmhApi.postJson("$BASE_URL/smh-app/verein/umfragen/sort", body, timeoutMs = 12_000).body
    val j = JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
    if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Reihenfolge konnte nicht gespeichert werden." }
} catch (e: Exception) { "Keine Verbindung zum Server." }

private suspend fun deleteUmfrage(umfrageId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = """{"umfrageId":$umfrageId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/umfragen/delete").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

private data class VoterInfo(val userId: Int, val name: String)
private data class OptionVoters(val id: Int, val optionText: String, val voters: List<VoterInfo>)

/** Stimmübersicht als HTML laden; (Dateiname, Inhalt) oder null. */
private suspend fun downloadUmfragenDruckliste(umfrageId: Int, titel: String): Pair<String, ByteArray>? =
    try {
        val resp = SmhHttp.detached { SmhHttp.client.get("$BASE_URL/smh-app/verein/umfragen/voters?id=$umfrageId&format=html") }
        if (resp.status.value != 200) null
        else {
            val safeName = titel.replace(Regex("[^a-zA-Z0-9_\\- ]"), "_")
            "Stimmübersicht_$safeName.html" to resp.readRawBytes()
        }
    } catch (_: Exception) { null }

private suspend fun loadVoters(umfrageId: Int): List<OptionVoters>? = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/umfragen/voters?id=$umfrageId")
            .openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val j = JSONObject(raw)
        if (!j.optBoolean("success")) return@withContext null
        val arr = j.optJSONArray("options") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val voterArr = o.optJSONArray("voters") ?: JSONArray()
            OptionVoters(
                id         = o.optInt("id"),
                optionText = o.optString("optionText"),
                voters     = (0 until voterArr.length()).map { vi ->
                    val v = voterArr.getJSONObject(vi)
                    VoterInfo(v.optInt("userId"), v.optString("name"))
                },
            )
        }
    } catch (e: Exception) { null }
}

private suspend fun createUmfrage(
    title: String, question: String, options: List<String>, allowMultiple: Boolean
): Pair<Int?, String?> = withContext(Dispatchers.IO) {
    try {
        val optArr = JSONArray().also { a -> options.forEach { a.put(it) } }
        val body = JSONObject()
            .put("title", title).put("question", question)
            .put("options", optArr).put("allowMultiple", allowMultiple)
            .toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/umfragen").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val j = JSONObject(raw)
        if (j.optBoolean("success")) {
            val id = j.optInt("umfrageId").takeIf { it > 0 }
            Pair(id, if (id == null) "Server: kein umfrageId zurückgegeben" else null)
        } else {
            val err = if (!j.isNull("error")) j.optString("error") else raw.take(200)
            Pair(null, err)
        }
    } catch (e: Exception) { Pair(null, e.message) }
}

// ── Navigationshülle ──────────────────────────────────────────────────────────

private sealed interface UmfragenNav {
    object List : UmfragenNav
    object Neu  : UmfragenNav
    data class Detail(val id: Int) : UmfragenNav
}

@Composable
fun VereinUmfragenScreen(onBack: () -> Unit) {
    var nav by remember { mutableStateOf<UmfragenNav>(UmfragenNav.List) }

    when (val n = nav) {
        is UmfragenNav.List   -> UmfragenListScreen(
            onBack      = onBack,
            onNeu       = { nav = UmfragenNav.Neu },
            onOpen      = { id -> nav = UmfragenNav.Detail(id) },
        )
        is UmfragenNav.Neu    -> UmfrageNeuScreen(
            onBack      = { nav = UmfragenNav.List },
            onCreated   = { nav = UmfragenNav.List },
        )
        is UmfragenNav.Detail -> UmfrageDetailScreen(
            umfrageId   = n.id,
            onBack      = { nav = UmfragenNav.List },
        )
    }
}

// ── Übersichtsscreen ──────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UmfragenListScreen(
    onBack:  () -> Unit,
    onNeu:   () -> Unit,
    onOpen:  (Int) -> Unit,
) {
    val scope   = rememberCoroutineScope()
    var items   by remember { mutableStateOf<List<UmfrageItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun reload() { scope.launch { items = loadUmfragen(); loading = false } }
    LaunchedEffect(Unit) { reload() }

    Scaffold(
        topBar = { SmhTopBar(title = "Umfragen & Abstimmungen", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = onNeu) { Icon(Icons.Default.Add, contentDescription = "Neue Umfrage") }
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Poll, contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Noch keine Umfragen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onNeu) { Text("Erste Umfrage erstellen") }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier       = Modifier.fillMaxSize().padding(padding),
            ) {
                items(items, key = { it.id }) { item ->
                    if (item.canDelete) {
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    scope.launch { if (deleteUmfrage(item.id)) reload() }
                                    true
                                } else false
                            }
                        )
                        SwipeToDismissBox(
                            state                      = dismissState,
                            enableDismissFromStartToEnd = false,
                            backgroundContent          = {
                                val color by animateColorAsState(
                                    if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart)
                                        MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.surface,
                                    label = "swipeColor",
                                )
                                Box(Modifier.fillMaxSize().background(color).padding(end = 20.dp),
                                    contentAlignment = Alignment.CenterEnd) {
                                    Icon(Icons.Default.Delete, contentDescription = "Löschen",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(24.dp))
                                }
                            },
                        ) { UmfrageListItem(item, onClick = { onOpen(item.id) }) }
                    } else {
                        UmfrageListItem(item, onClick = { onOpen(item.id) })
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UmfrageListItem(item: UmfrageItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Poll, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top) {
                Text(item.title, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                Text(deDate(item.createdAt, withTime = false), fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(item.question, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            // FlowRow: bricht bei schmalem Platz um, statt das Abzeichen zu quetschen
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text("${item.responseCount} Teilnehmer",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium)
                if (item.lastVoteAt != null) {
                    Text("Letzte Abstimmung: ${deDate(item.lastVoteAt, withTime = false)}",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (item.allowMultiple) {
                    Surface(shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text("Mehrfach", fontSize = 10.sp, maxLines = 1, softWrap = false,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                }
            }
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ── Detailscreen ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UmfrageDetailScreen(umfrageId: Int, onBack: () -> Unit) {
    val scope          = rememberCoroutineScope()
    var detail         by remember { mutableStateOf<UmfrageDetail?>(null) }
    var loading        by remember { mutableStateOf(true) }
    var saving         by remember { mutableStateOf(false) }
    var errorMsg       by remember { mutableStateOf<String?>(null) }
    var selectedIds    by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showVoters     by remember { mutableStateOf(false) }
    var votersData     by remember { mutableStateOf<List<OptionVoters>?>(null) }
    var loadingVoters  by remember { mutableStateOf(false) }
    val openFileWith = rememberFileOpener()
    var druckLoading   by remember { mutableStateOf(false) }
    val context        = LocalContext.current
    // Reihenfolge ändern (nur Ersteller): Arbeitskopie der Antworten
    var sortieren      by remember { mutableStateOf(false) }
    var reihenfolge    by remember { mutableStateOf<List<UmfrageOption>>(emptyList()) }
    var sortSpeichert  by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            val d = loadDetail(umfrageId)
            detail = d
            if (d != null) selectedIds = d.myVotes.toSet()
            loading = false
        }
    }
    LaunchedEffect(umfrageId) { reload() }

    if (showVoters) {
        ModalBottomSheet(onDismissRequest = { showVoters = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text(
                    "Stimmübersicht",
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier   = Modifier.padding(bottom = 16.dp),
                )
                if (loadingVoters) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (votersData == null) {
                    Text("Konnte nicht geladen werden.", color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 16.dp))
                } else {
                    votersData!!.forEachIndexed { idx, opt ->
                        if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 12.dp),
                            thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 6.dp)) {
                            Icon(Icons.Default.Poll, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp))
                            Text(
                                opt.optionText,
                                style      = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier   = Modifier.weight(1f),
                            )
                            Text(
                                "${opt.voters.size} Stimme${if (opt.voters.size != 1) "n" else ""}",
                                fontSize = 12.sp,
                                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (opt.voters.isEmpty()) {
                            Text("Noch keine Stimmen",
                                fontSize = 13.sp,
                                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 24.dp, bottom = 4.dp))
                        } else {
                            opt.voters.forEach { voter ->
                                Row(
                                    verticalAlignment     = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier              = Modifier.padding(start = 24.dp, bottom = 4.dp),
                                ) {
                                    Icon(Icons.Default.Person, contentDescription = null,
                                        tint     = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp))
                                    Text(voter.name, fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = {
                            druckLoading = true
                            scope.launch {
                                downloadUmfragenDruckliste(umfrageId, detail?.title ?: "Umfrage")
                                    ?.let { (name, bytes) -> openFileWith(name, "text/html", bytes) }
                                druckLoading = false
                            }
                        },
                        enabled = !druckLoading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (druckLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else {
                            Icon(Icons.Default.Print, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stimmübersicht drucken")
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = detail?.title ?: "Umfrage",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = {
                    IconButton(onClick = {
                        showVoters = true
                        if (votersData == null && !loadingVoters) {
                            loadingVoters = true
                            scope.launch {
                                votersData    = loadVoters(umfrageId)
                                loadingVoters = false
                            }
                        }
                    }) {
                        Icon(Icons.Default.HowToVote, contentDescription = "Stimmübersicht")
                    }
                },
            )
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        val d = detail
        if (d == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Umfrage konnte nicht geladen werden.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        val totalVotes = d.options.sumOf { it.voteCount }.coerceAtLeast(1)

        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Frage
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (d.allowMultiple) {
                        Surface(shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer) {
                            Text("Mehrfachauswahl erlaubt", fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                        }
                    }
                    Text(d.question, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text("Erstellt am ${deDate(d.createdAt, withTime = false)} · ${d.totalVoters} Teilnehmer",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Optionen
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (sortieren) "Reihenfolge der Antworten:" else "Deine Auswahl:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (d.canEdit && !sortieren && d.options.size > 1) {
                    TextButton(onClick = { reihenfolge = d.options; sortieren = true; errorMsg = null }) {
                        Icon(Icons.Default.SwapVert, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                        Text("Reihenfolge ändern")
                    }
                }
            }

            if (sortieren) {
                // Antworten mit Pfeilen verschieben; Stimmen bleiben erhalten
                reihenfolge.forEachIndexed { i, opt ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}.", fontWeight = FontWeight.SemiBold, modifier = Modifier.width(28.dp))
                            Text(opt.optionText, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                reihenfolge = reihenfolge.getauscht(i, i - 1)
                            }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Nach oben") }
                            IconButton(onClick = {
                                reihenfolge = reihenfolge.getauscht(i, i + 1)
                            }, enabled = i < reihenfolge.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, "Nach unten") }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { sortieren = false; errorMsg = null }, enabled = !sortSpeichert,
                        modifier = Modifier.weight(1f)) { Text("Abbrechen") }
                    Button(onClick = {
                        scope.launch {
                            sortSpeichert = true; errorMsg = null
                            val fehler = sortOptions(d.id, reihenfolge.map { it.id })
                            sortSpeichert = false
                            if (fehler == null) { sortieren = false; reload() } else errorMsg = fehler
                        }
                    }, enabled = !sortSpeichert && reihenfolge.map { it.id } != d.options.map { it.id },
                        modifier = Modifier.weight(1f)) {
                        if (sortSpeichert) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("Reihenfolge speichern")
                    }
                }
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                return@Column
            }

            d.options.forEach { opt ->
                val isSelected = opt.id in selectedIds
                val pct = if (d.totalVoters > 0) opt.voteCount.toFloat() / totalVotes else 0f

                Card(
                    onClick = {
                        selectedIds = if (d.allowMultiple) {
                            if (isSelected) selectedIds - opt.id else selectedIds + opt.id
                        } else {
                            setOf(opt.id)
                        }
                    },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                         else MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (d.allowMultiple) {
                                Checkbox(checked = isSelected, onCheckedChange = null)
                            } else {
                                RadioButton(selected = isSelected, onClick = null)
                            }
                            Text(opt.optionText, modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${opt.voteCount} Stimme${if (opt.voteCount != 1) "n" else ""}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        // Ergebnisbalken
                        if (d.totalVoters > 0) {
                            LinearProgressIndicator(
                                progress          = { pct },
                                modifier          = Modifier.fillMaxWidth().height(6.dp),
                                trackColor        = MaterialTheme.colorScheme.surface.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
            }

            // Abstimmen-Button
            Button(
                onClick = {
                    if (selectedIds.isEmpty()) { errorMsg = "Bitte mindestens eine Option auswählen."; return@Button }
                    saving = true; errorMsg = null
                    scope.launch {
                        val ok = castVote(umfrageId, selectedIds.toList())
                        if (ok) reload() else errorMsg = "Abstimmen fehlgeschlagen."
                        saving = false
                    }
                },
                enabled  = selectedIds.isNotEmpty() && !saving,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (d.hasVoted) "Auswahl aktualisieren" else "Abstimmen",
                    fontWeight = FontWeight.SemiBold)
            }

            errorMsg?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ── Neu-Screen ────────────────────────────────────────────────────────────────

@Composable
private fun UmfrageNeuScreen(onBack: () -> Unit, onCreated: () -> Unit) {
    val scope          = rememberCoroutineScope()
    var title          by remember { mutableStateOf("") }
    var question       by remember { mutableStateOf("") }
    val options: SnapshotStateList<String> = remember { mutableStateListOf("", "") }
    var allowMultiple  by remember { mutableStateOf(false) }
    var saving         by remember { mutableStateOf(false) }
    var errorMsg       by remember { mutableStateOf<String?>(null) }

    // Sichtbare Optionen: alle bis zur letzten befüllten + 1 leere (max unbegrenzt)
    val visibleOptionCount = remember(options.toList()) {
        val lastFilled = options.indexOfLast { it.isNotBlank() }
        (lastFilled + 2).coerceAtLeast(2).coerceAtMost(options.size + 1)
    }
    // Optionsliste auf visibleOptionCount aufstocken
    while (options.size < visibleOptionCount) options.add("")

    val filledOptions = options.filter { it.isNotBlank() }
    val canSave = title.isNotBlank() && question.isNotBlank() && filledOptions.size >= 2 && !saving

    Scaffold(
        topBar = { SmhTopBar(title = "Neue Umfrage", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Titel
            OutlinedTextField(
                value         = title,
                onValueChange = { title = it },
                label         = { Text("Titel der Umfrage") },
                placeholder   = { Text("z.B. Vereinsausflug 2025") },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth(),
            )

            // Frage
            OutlinedTextField(
                value         = question,
                onValueChange = { question = it },
                label         = { Text("Frage") },
                placeholder   = { Text("z.B. Welches Datum passt euch am besten?") },
                singleLine    = false,
                minLines      = 2,
                maxLines      = 4,
                modifier      = Modifier.fillMaxWidth(),
            )

            // Optionen
            Text("Antwortoptionen", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            for (i in 0 until visibleOptionCount) {
                val isLast = i == visibleOptionCount - 1
                val befuellt = options.getOrElse(i) { "" }.isNotBlank()
                val naechsteBefuellt = options.getOrElse(i + 1) { "" }.isNotBlank()
                Row(verticalAlignment = Alignment.CenterVertically) {
                // Reihenfolge: befüllte Optionen mit den Pfeilen verschieben
                Column(Modifier.width(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (befuellt && i > 0) IconButton(onClick = { options.tauschen(i, i - 1) },
                        modifier = Modifier.size(28.dp)) { Icon(Icons.Default.KeyboardArrowUp, "Option ${i + 1} nach oben") }
                    if (befuellt && naechsteBefuellt) IconButton(onClick = { options.tauschen(i, i + 1) },
                        modifier = Modifier.size(28.dp)) { Icon(Icons.Default.KeyboardArrowDown, "Option ${i + 1} nach unten") }
                }
                OutlinedTextField(
                    value         = options.getOrElse(i) { "" },
                    onValueChange = { v ->
                        while (options.size <= i) options.add("")
                        options[i] = v
                    },
                    label       = { Text("Option ${i + 1}${if (isLast && i >= 2) " (optional)" else ""}") },
                    singleLine  = true,
                    trailingIcon = if (i >= 2 && options.getOrElse(i) { "" }.isBlank()) null else
                        if (i >= 2) ({
                            IconButton(onClick = {
                                if (i < options.size) { options.removeAt(i) }
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Entfernen",
                                    modifier = Modifier.size(18.dp))
                            }
                        }) else null,
                    modifier    = Modifier.weight(1f),
                )
                }
            }

            // Mehrfachauswahl-Toggle
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Mehrfachauswahl erlaubt",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium)
                        Text("Teilnehmer dürfen mehrere Optionen wählen",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = allowMultiple, onCheckedChange = { allowMultiple = it })
                }
            }

            // Speichern-Button
            Button(
                onClick  = {
                    val opts = options.filter { it.isNotBlank() }
                    if (opts.size < 2) { errorMsg = "Mindestens 2 Optionen erforderlich."; return@Button }
                    saving = true; errorMsg = null
                    scope.launch {
                        val (id, err) = createUmfrage(title.trim(), question.trim(), opts, allowMultiple)
                        if (id != null) onCreated()
                        else { errorMsg = err ?: "Umfrage konnte nicht gespeichert werden."; saving = false }
                    }
                },
                enabled  = canSave,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Umfrage veröffentlichen", fontWeight = FontWeight.SemiBold)
            }

            errorMsg?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Zwei Einträge tauschen (für das Verschieben der Antwortmöglichkeiten). */
private fun <T> List<T>.getauscht(a: Int, b: Int): List<T> = toMutableList().also { it.tauschen(a, b) }
private fun <T> MutableList<T>.tauschen(a: Int, b: Int) { val t = this[a]; this[a] = this[b]; this[b] = t }
