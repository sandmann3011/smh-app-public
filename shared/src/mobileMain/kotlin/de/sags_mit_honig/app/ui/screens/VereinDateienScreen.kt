package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.media.PickedFile
import de.sags_mit_honig.shared.media.guessMimeType
import de.sags_mit_honig.shared.media.rememberFileOpener
import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ── Data classes ─────────────────────────────────────────────────────────────

/** Speicherbelegung und Grenzen (Portal-Parameter auf dem Server). */
private data class VereinSpeicher(val belegt: Long, val max: Long, val maxDatei: Long)

private var letzterSpeicher: VereinSpeicher? = null

private data class VereinOrdner(val id: Int, val name: String, val dateiCount: Int)
private data class VereinDatei(
    val id: Int, val name: String, val sizeBytes: Long,
    val createdAt: String, val uploadedBy: String, val canDelete: Boolean,
)

// ── Network helpers ───────────────────────────────────────────────────────────

private fun cookies() = CookieManager.getInstance()
    .getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun loadDateien(
    type: String, ordnerId: Int?,
): Triple<List<VereinOrdner>, List<VereinDatei>, Boolean> = withContext(Dispatchers.IO) {
    try {
        val q = "$BASE_URL/smh-app/verein/dateien?type=$type" + (if (ordnerId != null) "&ordnerId=$ordnerId" else "")
        val conn = URL(q).openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 15_000; readTimeout = 15_000; setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        val ordner = (0 until (json.optJSONArray("ordner")?.length() ?: 0)).map { i ->
            json.getJSONArray("ordner").getJSONObject(i).let {
                VereinOrdner(it.optInt("id"), it.optString("name"), it.optInt("dateiCount"))
            }
        }
        val dateien = (0 until (json.optJSONArray("dateien")?.length() ?: 0)).map { i ->
            json.getJSONArray("dateien").getJSONObject(i).let {
                VereinDatei(it.optInt("id"), it.optString("name"), it.optLong("sizeBytes"),
                    it.optString("createdAt"), it.optString("uploadedBy"), it.optBoolean("canDelete"))
            }
        }
        letzterSpeicher = json.optJSONObject("speicher")?.let {
            VereinSpeicher(it.optLong("belegtBytes"), it.optLong("maxBytes"), it.optLong("maxDateiBytes"))
        }
        Triple(ordner, dateien, json.optBoolean("canCreateFolder", false))
    } catch (_: Exception) { Triple(emptyList(), emptyList(), false) }
}

private suspend fun createOrdner(type: String, name: String): VereinOrdner? = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply { put("action","createFolder"); put("type",type); put("name",name) }.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/dateien").openConnection() as HttpURLConnection
        conn.apply { requestMethod="POST"; doOutput=true; connectTimeout=10_000; readTimeout=10_000
            setRequestProperty("Content-Type","application/json"); setRequestProperty("Cookie",cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        if (!json.optBoolean("success")) return@withContext null
        val o = json.optJSONObject("ordner") ?: return@withContext null
        VereinOrdner(o.optInt("id"), o.optString("name"), 0)
    } catch (_: Exception) { null }
}

private suspend fun deleteDatei(dateiId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply { put("action","delete"); put("dateiId",dateiId) }.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/dateien").openConnection() as HttpURLConnection
        conn.apply { requestMethod="POST"; doOutput=true; connectTimeout=10_000; readTimeout=10_000
            setRequestProperty("Content-Type","application/json"); setRequestProperty("Cookie",cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

private suspend fun renameDatei(dateiId: Int, newName: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply { put("action","rename"); put("dateiId",dateiId); put("name",newName) }.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/dateien").openConnection() as HttpURLConnection
        conn.apply { requestMethod="POST"; doOutput=true; connectTimeout=10_000; readTimeout=10_000
            setRequestProperty("Content-Type","application/json"); setRequestProperty("Cookie",cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

private suspend fun shareDateiToChat(dateiId: Int, chatId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply { put("action","share"); put("dateiId",dateiId); put("chatId",chatId) }.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/dateien").openConnection() as HttpURLConnection
        conn.apply { requestMethod="POST"; doOutput=true; connectTimeout=10_000; readTimeout=10_000
            setRequestProperty("Content-Type","application/json"); setRequestProperty("Cookie",cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

/** Lädt eine Vereinsdatei (mit Sitzung); null bei Fehler. */
internal suspend fun downloadDatei(dateiId: Int): ByteArray? =
    try {
        val resp = SmhHttp.detached {
            SmhHttp.client.get("$BASE_URL/smh-app/verein/dateien/serve?id=$dateiId") {
                timeout { requestTimeoutMillis = 60_000; socketTimeoutMillis = 60_000 }
            }
        }
        if (resp.status.value == 200) resp.readRawBytes() else null
    } catch (_: Exception) { null }

/** Lädt hoch; null = erfolgreich, sonst Fehlermeldung (z. B. Datei zu groß, Speicher voll). */
private suspend fun uploadDatei(type: String, ordnerId: Int?, file: PickedFile): String? =
    try {
        val fields = buildMap {
            put("type", type)
            if (ordnerId != null) put("ordnerId", ordnerId.toString())
        }
        val resp = SmhApi.postMultipart(
            url       = "$BASE_URL/smh-app/verein/dateien",
            fields    = fields,
            fileField = "file",
            fileName  = file.fileName.ifBlank { "file" },
            mimeType  = "application/octet-stream",
            fileBytes = file.bytes,
            timeoutMs = 60_000,
        )
        val j = JSONObject(resp.body.substring(resp.body.indexOf('{').coerceAtLeast(0)))
        if (j.optBoolean("success", false)) null else j.optString("error").ifBlank { "Upload fehlgeschlagen." }
    } catch (_: Exception) { "Upload fehlgeschlagen." }

// ── Hilfsfunktion: Dateigröße lesbar ────────────────────────────────────────

private fun formatSize(bytes: Long): String = when {
    bytes < 1024        -> "${bytes} B"
    bytes < 1024 * 1024 -> "${"%.1f".format(bytes / 1024.0)} KB"
    else                -> "${"%.1f".format(bytes / (1024.0 * 1024))} MB"
}

// ── Haupt-Screen ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VereinDateienScreen(
    type: String,
    onBack: () -> Unit,
) {
    val context    = LocalContext.current
    val scope      = rememberCoroutineScope()
    val isOvb      = UserSessionState.hasVereinsZugang
    val isVorstand = UserSessionState.isVorstand
    val title      = if (type == "vorstand") "Vorstandsdateien" else "Gemeinsame Dateien"

    var ordner          by remember { mutableStateOf<List<VereinOrdner>>(emptyList()) }
    var dateien         by remember { mutableStateOf<List<VereinDatei>>(emptyList()) }
    var canCreateFolder by remember { mutableStateOf(false) }
    var speicher        by remember { mutableStateOf<VereinSpeicher?>(null) }
    var loading         by remember { mutableStateOf(true) }
    var currentOrdner   by remember { mutableStateOf<VereinOrdner?>(null) }
    var errorMsg        by remember { mutableStateOf<String?>(null) }
    var snackMsg        by remember { mutableStateOf<String?>(null) }

    // Dialoge
    var showNewFolder   by remember { mutableStateOf(false) }
    var newFolderName   by remember { mutableStateOf("") }
    var deleteConfirm   by remember { mutableStateOf<VereinDatei?>(null) }
    var renameFile      by remember { mutableStateOf<VereinDatei?>(null) }
    var renameInput     by remember { mutableStateOf("") }
    var shareFile       by remember { mutableStateOf<VereinDatei?>(null) }
    var openFile        by remember { mutableStateOf<VereinDatei?>(null) }
    var uploadLoading   by remember { mutableStateOf(false) }

    // Chat-Auswahl beim Teilen
    var shareChats      by remember { mutableStateOf<List<VereinChat>>(emptyList()) }
    var shareLoading    by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            loading = true
            val (o, d, c) = loadDateien(type, currentOrdner?.id)
            ordner = o; dateien = d; canCreateFolder = c; speicher = letzterSpeicher
            loading = false
        }
    }
    LaunchedEffect(currentOrdner) { reload() }

    // Datei-Picker
    val filePicker = rememberFilePicker { picked ->
        // Grenzen vorab prüfen (der Server prüft zusätzlich)
        val sp = speicher
        val groesse = picked.bytes.size.toLong()
        when {
            sp != null && sp.maxDatei > 0 && groesse > sp.maxDatei ->
                snackMsg = "Datei zu groß (${formatSize(groesse)}). Erlaubt sind höchstens ${formatSize(sp.maxDatei)} je Datei."
            sp != null && sp.max > 0 && sp.belegt + groesse > sp.max ->
                snackMsg = "Der Speicher ist voll: frei ${formatSize((sp.max - sp.belegt).coerceAtLeast(0))}, die Datei hat ${formatSize(groesse)}."
            else -> {
                uploadLoading = true
                scope.launch {
                    val fehler = uploadDatei(type, currentOrdner?.id, picked)
                    uploadLoading = false
                    if (fehler == null) reload() else snackMsg = fehler
                }
            }
        }
    }
    val openFileWith = rememberFileOpener()

    // Datei öffnen nach Download
    LaunchedEffect(openFile) {
        val df = openFile ?: return@LaunchedEffect
        scope.launch {
            snackMsg = "Lade Datei herunter…"
            val bytes = downloadDatei(df.id)
            openFile = null
            if (bytes != null) {
                openFileWith(df.name, guessMimeType(df.name), bytes)
                snackMsg = null
            } else snackMsg = "Download fehlgeschlagen."
        }
    }

    // Share-Sheet: Chatliste laden
    LaunchedEffect(shareFile) {
        if (shareFile != null) {
            shareLoading = true
            shareChats = loadChatList(context)
            shareLoading = false
        }
    }

    // ── Dialog: Neuer Ordner ──────────────────────────────────────────────────
    if (showNewFolder) {
        AlertDialog(
            onDismissRequest = { showNewFolder = false; newFolderName = "" },
            title = { Text("Neuer Ordner") },
            text  = {
                OutlinedTextField(
                    value = newFolderName, onValueChange = { newFolderName = it },
                    label = { Text("Ordnername") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(enabled = newFolderName.isNotBlank(), onClick = {
                    val name = newFolderName; showNewFolder = false; newFolderName = ""
                    scope.launch {
                        val o = createOrdner(type, name)
                        if (o != null) ordner = ordner + o
                        else snackMsg = "Ordner konnte nicht erstellt werden."
                    }
                }) { Text("Erstellen") }
            },
            dismissButton = { TextButton(onClick = { showNewFolder = false; newFolderName = "" }) { Text("Abbrechen") } },
        )
    }

    // ── Dialog: Umbenennen ───────────────────────────────────────────────────
    renameFile?.let { df ->
        AlertDialog(
            onDismissRequest = { renameFile = null; renameInput = "" },
            title = { Text("Datei umbenennen") },
            text = {
                OutlinedTextField(
                    value = renameInput, onValueChange = { renameInput = it },
                    label = { Text("Neuer Name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(enabled = renameInput.isNotBlank() && renameInput != df.name, onClick = {
                    val target = df; val newName = renameInput
                    renameFile = null; renameInput = ""
                    scope.launch {
                        if (renameDatei(target.id, newName)) reload()
                        else snackMsg = "Umbenennen fehlgeschlagen."
                    }
                }) { Text("Umbenennen") }
            },
            dismissButton = { TextButton(onClick = { renameFile = null; renameInput = "" }) { Text("Abbrechen") } },
        )
    }

    // ── Dialog: Löschen bestätigen ────────────────────────────────────────────
    deleteConfirm?.let { df ->
        AlertDialog(
            onDismissRequest = { deleteConfirm = null },
            title = { Text("Datei löschen") },
            text  = { Text("\"${df.name}\" wirklich löschen?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val target = df; deleteConfirm = null
                        scope.launch {
                            if (deleteDatei(target.id)) reload()
                            else snackMsg = "Löschen fehlgeschlagen."
                        }
                    },
                ) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { deleteConfirm = null }) { Text("Abbrechen") } },
        )
    }

    // ── BottomSheet: Datei teilen ─────────────────────────────────────────────
    if (shareFile != null) {
        ModalBottomSheet(
            onDismissRequest = { shareFile = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(modifier = Modifier.padding(16.dp).navigationBarsPadding()) {
                Text("In Chat teilen:", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 12.dp))
                if (shareLoading) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                } else if (shareChats.isEmpty()) {
                    Text("Keine Chats verfügbar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    shareChats.forEach { chat ->
                        ListItem(
                            headlineContent = { Text(chat.title) },
                            leadingContent = {
                                Icon(if (chat.type == "group") Icons.Default.Groups else Icons.Default.Person,
                                    contentDescription = null)
                            },
                            modifier = Modifier.clickable {
                                val df = shareFile ?: return@clickable
                                shareFile = null
                                scope.launch {
                                    val ok = shareDateiToChat(df.id, chat.id)
                                    snackMsg = if (ok) "Geteilt in: ${chat.title}" else "Teilen fehlgeschlagen."
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = if (currentOrdner != null) currentOrdner!!.name else title,
                canNavigateBack = true,
                onNavigateBack  = {
                    if (currentOrdner != null) currentOrdner = null
                    else onBack()
                },
                actions = {
                    if (canCreateFolder && currentOrdner == null) {
                        IconButton(onClick = { showNewFolder = true }) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = "Neuer Ordner")
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!loading) {
                FloatingActionButton(onClick = { filePicker.pick() }) {
                    if (uploadLoading) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                    else Icon(Icons.Default.Upload, contentDescription = "Hochladen")
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
        speicher?.takeIf { it.max > 0 }?.let { sp ->
            val anteil = (sp.belegt.toFloat() / sp.max).coerceIn(0f, 1f)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Speicher: ${formatSize(sp.belegt)} von ${formatSize(sp.max)} belegt · höchstens ${formatSize(sp.maxDatei)} je Datei",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (anteil >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress = { anteil }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = if (anteil >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        }
        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh    = { reload() },
            modifier     = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                errorMsg != null -> Text(errorMsg!!, modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    color = MaterialTheme.colorScheme.error)
                else -> {
                    val hasContent = ordner.isNotEmpty() || dateien.isNotEmpty()
                    if (!hasContent) {
                        Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            Text("Noch keine Dateien", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Tippe auf + zum Hochladen", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            // Ordner (nur in Root-Ansicht)
                            if (currentOrdner == null && ordner.isNotEmpty()) {
                                item { Text("Ordner", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) }
                                items(ordner, key = { "ord_${it.id}" }) { o ->
                                    Card(modifier = Modifier.fillMaxWidth().clickable { currentOrdner = o }) {
                                        ListItem(
                                            headlineContent = { Text(o.name, fontWeight = FontWeight.Medium) },
                                            supportingContent = { Text("${o.dateiCount} Datei${if (o.dateiCount != 1) "en" else ""}") },
                                            leadingContent = { Icon(Icons.Default.Folder, contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary) },
                                            trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                                        )
                                    }
                                }
                            }

                            // Dateien
                            if (dateien.isNotEmpty()) {
                                item { Text("Dateien", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                                items(dateien, key = { "dat_${it.id}" }) { df ->
                                    DateiRow(
                                        datei     = df,
                                        onOpen    = { openFile = df },
                                        onShare   = { shareFile = df },
                                        onRename  = if (df.canDelete) {{ renameFile = df; renameInput = df.name }} else null,
                                        onDelete  = if (df.canDelete) {{ deleteConfirm = df }} else null,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            snackMsg?.let { msg ->
                Snackbar(modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action = { TextButton(onClick = { snackMsg = null }) { Text("OK") } }
                ) { Text(msg) }
            }
            } // Box
        } // PullToRefreshBox
        } // Column
    }
}

@Composable
private fun DateiRow(
    datei: VereinDatei,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val icon = when {
        datei.name.endsWith(".pdf", true)                  -> Icons.Default.PictureAsPdf
        datei.name.endsWith(".jpg",true)||datei.name.endsWith(".jpeg",true)||
        datei.name.endsWith(".png",true)||datei.name.endsWith(".gif",true) -> Icons.Default.Image
        datei.name.endsWith(".doc",true)||datei.name.endsWith(".docx",true) -> Icons.Default.Description
        datei.name.endsWith(".xls",true)||datei.name.endsWith(".xlsx",true) -> Icons.Default.TableChart
        else                                               -> Icons.Default.InsertDriveFile
    }
    Card(modifier = Modifier.fillMaxWidth().clickable { onOpen() }) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(datei.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2)
                Text("${formatSize(datei.sizeBytes)} · ${deDate(datei.createdAt)} · ${datei.uploadedBy}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Default.Share, contentDescription = "Teilen",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onRename != null) {
                IconButton(onClick = onRename) {
                    Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Umbenennen",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Löschen",
                        tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
