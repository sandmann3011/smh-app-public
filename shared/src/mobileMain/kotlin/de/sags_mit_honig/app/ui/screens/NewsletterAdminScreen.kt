package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.media.PickedFile
import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ─── Models ──────────────────────────────────────────────────────────────────

private data class NlPost(
    val id: Int,
    val subject: String,
    val status: String,
    val createdAt: String,
    val sentAt: String,
)

private data class NlAttachment(
    val id: Int,
    val filename: String,
    val originalName: String,
    val mimeType: String,
)

private data class NlDetail(
    val id: Int,
    val subject: String,
    val content: String,
    val status: String,
    val createdAt: String,
    val sentAt: String,
    val attachments: List<NlAttachment>,
)

// ─── Network ──────────────────────────────────────────────────────────────────

private const val BASE = "https://www.sags-mit-honig.de/index.php"
private fun nlCookies() = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private fun openConn(url: String): HttpURLConnection =
    (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12000; readTimeout = 12000
        setRequestProperty("Cookie", nlCookies())
    }

private suspend fun nlGet(path: String): JSONObject = withContext(Dispatchers.IO) {
    val conn = openConn("$BASE$path")
    val body = conn.inputStream.bufferedReader().readText()
    conn.disconnect()
    JSONObject(body)
}

private suspend fun nlPost(path: String, params: Map<String, String> = emptyMap()): JSONObject =
    withContext(Dispatchers.IO) {
        val body = params.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
        }
        val conn = openConn("$BASE$path")
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.outputStream.write(body.toByteArray())
        val resp = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        JSONObject(resp)
    }

private suspend fun fetchPosts(): List<NlPost> {
    val json = nlGet("/smh-app/newsletter/posts")
    val arr = json.getJSONArray("posts")
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        NlPost(o.getInt("id"), o.optString("subject"), o.optString("status"),
            o.optString("created_at"), o.optString("sent_at"))
    }
}

private suspend fun fetchDetail(id: Int): NlDetail {
    val json = nlGet("/smh-app/newsletter/post/detail/$id")
    val attArr = json.getJSONArray("attachments")
    val atts = (0 until attArr.length()).map { i ->
        val a = attArr.getJSONObject(i)
        NlAttachment(a.getInt("id"), a.optString("filename"),
            a.optString("original_name"), a.optString("mime_type"))
    }
    return NlDetail(json.getInt("id"), json.optString("subject"), json.optString("content"),
        json.optString("status"), json.optString("created_at"), json.optString("sent_at"), atts)
}

private suspend fun uploadAttachment(newsletterId: Int, file: PickedFile): String? =
    withContext(Dispatchers.IO) {
        try {
            val fileName = file.fileName
            val mime = file.mimeType
            val boundary = "smh_nl_${System.currentTimeMillis()}"
            val conn = openConn("$BASE/smh-app/newsletter/post/upload/$newsletterId")
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            val CRLF = "\r\n"
            conn.outputStream.use { out ->
                val header = "--$boundary$CRLF" +
                    "Content-Disposition: form-data; name=\"file\"; filename=\"$fileName\"$CRLF" +
                    "Content-Type: $mime$CRLF$CRLF"
                out.write(header.toByteArray(Charsets.UTF_8))
                out.write(file.bytes)
                out.write(("$CRLF--$boundary--$CRLF").toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val resp = try { JSONObject(body) } catch (_: Exception) {
                return@withContext "Server-Antwort ungültig: $body"
            }
            if (resp.optBoolean("success", false)) null
            else resp.optString("error", "Unbekannter Fehler (HTTP $code)")
        } catch (e: Exception) { e.message ?: "Ausnahme beim Upload" }
    }

// ─── List Screen ─────────────────────────────────────────────────────────────

@Composable
fun NewsletterAdminScreen(onBack: () -> Unit) {
    var posts      by remember { mutableStateOf<List<NlPost>?>(null) }
    var loading    by remember { mutableStateOf(true) }
    var error      by remember { mutableStateOf<String?>(null) }
    var detailId   by remember { mutableStateOf<Int?>(null) }
    var deleteId   by remember { mutableStateOf<Int?>(null) }
    val scope      = rememberCoroutineScope()

    fun load() { scope.launch { loading = true; error = null
        try { posts = fetchPosts() } catch (e: Exception) { error = e.message }
        loading = false } }

    LaunchedEffect(Unit) { load() }

    if (detailId != null) {
        NlDetailScreen(id = detailId!!, onBack = { detailId = null; load() })
        return
    }

    if (deleteId != null) {
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Löschen?") },
            text  = { Text("Newsletter-Eintrag wirklich löschen?") },
            confirmButton = {
                TextButton(onClick = {
                    val id = deleteId!!; deleteId = null
                    scope.launch { nlPost("/smh-app/newsletter/post/delete/$id"); load() }
                }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Abbrechen") } }
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Newsletter", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                scope.launch {
                    try {
                        val json = nlPost("/smh-app/newsletter/post/create")
                        val id = json.optInt("id", 0)
                        if (id > 0) detailId = id
                    } catch (_: Exception) {}
                }
            }) { Icon(Icons.Default.Add, "Neu") }
        }
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                if (posts.isNullOrEmpty()) {
                    item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("Noch keine Newsletter-Einträge", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }}
                }
                items(posts ?: emptyList(), key = { it.id }) { post ->
                    NlListItem(post,
                        onClick   = { detailId = post.id },
                        onDelete  = { deleteId = post.id })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun NlListItem(post: NlPost, onClick: () -> Unit, onDelete: () -> Unit) {
    val isSent = post.status == "sent"
    ListItem(
        headlineContent = {
            Text(post.subject.ifBlank { "(kein Betreff)" },
                maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
        },
        supportingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(deDate(post.createdAt, withTime = false), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NlStatusChip(post.status)
            }
        },
        trailingContent = {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, "Löschen", tint = MaterialTheme.colorScheme.error)
            }
        },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    )
}

@Composable
private fun NlStatusChip(status: String) {
    val (bg, fg) = when (status) {
        "sent"  -> Pair(Color(0xFF2E7D32).copy(alpha = 0.15f), Color(0xFF2E7D32))
        else    -> Pair(Color(0xFF1565C0).copy(alpha = 0.15f), Color(0xFF1565C0))
    }
    Surface(color = bg, shape = MaterialTheme.shapes.extraSmall) {
        Text(if (status == "sent") "Gesendet" else "Entwurf",
            color = fg, fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

// ─── Detail Screen ────────────────────────────────────────────────────────────

@Composable
private fun NlDetailScreen(id: Int, onBack: () -> Unit) {
    var detail     by remember { mutableStateOf<NlDetail?>(null) }
    var loading    by remember { mutableStateOf(true) }
    var subject    by remember { mutableStateOf("") }
    var content    by remember { mutableStateOf("") }
    var saving     by remember { mutableStateOf(false) }
    var sending    by remember { mutableStateOf(false) }
    var uploading  by remember { mutableStateOf(false) }
    var snackMsg   by remember { mutableStateOf<String?>(null) }
    val snackState = remember { SnackbarHostState() }
    val scope      = rememberCoroutineScope()
    val context    = LocalContext.current

    fun reload() { scope.launch { loading = true
        try {
            val d = fetchDetail(id); detail = d
            if (d.status == "draft") { subject = d.subject; content = d.content }
        } catch (e: Exception) { snackMsg = "Ladefehler: ${e.message}" }
        loading = false } }

    var previewBitmap  by remember { mutableStateOf<ImageBitmap?>(null) }
    var previewLoading by remember { mutableStateOf(false) }

    fun loadPreview(attId: Int) {
        scope.launch {
            previewLoading = true
            val bmp = withContext(Dispatchers.IO) {
                try {
                    val conn = openConn("$BASE/smh-app/newsletter/attachment/file/$attId")
                    val code = conn.responseCode
                    if (code != 200) { conn.disconnect(); return@withContext null }
                    val bytes = conn.inputStream.use { it.readBytes() }
                    conn.disconnect()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                } catch (_: Exception) { null }
            }
            previewLoading = false
            if (bmp != null) previewBitmap = bmp
            else snackMsg = "Vorschau nicht möglich"
        }
    }

    LaunchedEffect(id) { reload() }
    LaunchedEffect(snackMsg) { snackMsg?.let { snackState.showSnackbar(it); snackMsg = null } }

    val filePicker = rememberFilePicker { file ->
        scope.launch {
            uploading = true
            val err = uploadAttachment(id, file)
            snackMsg = if (err == null) "Datei hochgeladen" else "Fehler: $err"
            if (err == null) reload()
            uploading = false
        }
    }

    val d = detail
    val isSent = d?.status == "sent"

    Scaffold(
        topBar = { SmhTopBar(
            title = if (d == null) "Newsletter" else if (isSent) "Newsletter (gesendet)" else "Newsletter (Entwurf)",
            canNavigateBack = true, onNavigateBack = onBack)
        },
        snackbarHost = { SnackbarHost(snackState) },
    ) { padding ->
        when {
            loading && d == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            d == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Fehler beim Laden", color = MaterialTheme.colorScheme.error)
            }
            else -> Column(
                modifier = Modifier
                    .padding(padding)
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Status + Datum
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NlStatusChip(d.status)
                    Text("Erstellt: ${deDate(d.createdAt, withTime = false)}", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isSent && d.sentAt.isNotBlank()) {
                    Text("Gesendet: ${deDate(d.sentAt, withTime = false)}", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                // Betreff
                OutlinedTextField(
                    value = subject,
                    onValueChange = { if (!isSent) subject = it },
                    label = { Text("Betreff") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    readOnly = isSent,
                )

                // Inhalt
                OutlinedTextField(
                    value = content,
                    onValueChange = { if (!isSent) content = it },
                    label = { Text("Inhalt") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
                    maxLines = 20,
                    readOnly = isSent,
                )

                // Anhänge
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Anhänge", style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary)
                            if (!isSent) {
                                IconButton(
                                    onClick = { filePicker.pick(listOf("*/*")) },
                                    enabled = !uploading,
                                ) {
                                    if (uploading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    else Icon(Icons.Outlined.AttachFile, "Datei anhängen")
                                }
                            }
                        }
                        if (d.attachments.isEmpty()) {
                            Text("Keine Anhänge", fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        d.attachments.forEach { att ->
                            val isImage = att.mimeType.startsWith("image/")
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Default.AttachFile, null, Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(att.originalName.ifBlank { att.filename },
                                    fontSize = 13.sp,
                                    color = if (isImage) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f).then(
                                        if (isImage) Modifier.clickable { loadPreview(att.id) }
                                        else Modifier
                                    ),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!isSent) {
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                nlPost("/smh-app/newsletter/attachment/delete/${att.id}")
                                                reload()
                                            }
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(Icons.Default.Close, "Löschen",
                                            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }

                // Aktions-Buttons
                if (!isSent) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    saving = true
                                    try {
                                        val r = nlPost("/smh-app/newsletter/post/save/$id",
                                            mapOf("subject" to subject, "content" to content))
                                        snackMsg = if (r.optBoolean("success")) "Gespeichert" else "Fehler beim Speichern"
                                        reload()
                                    } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                                    saving = false
                                }
                            },
                            enabled = !saving && !sending,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            else { Icon(Icons.Default.Save, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Speichern") }
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    sending = true
                                    try {
                                        // Zuerst aktuelle Werte speichern
                                        nlPost("/smh-app/newsletter/post/save/$id",
                                            mapOf("subject" to subject, "content" to content))
                                        val r = nlPost("/smh-app/newsletter/post/send/$id")
                                        snackMsg = if (r.optBoolean("success")) "Newsletter gesendet!" else "Fehler beim Senden"
                                        reload()
                                    } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                                    sending = false
                                }
                            },
                            enabled = !saving && !sending && subject.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (sending) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary)
                            else { Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Senden") }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Bild-Vorschau-Dialog
    if (previewLoading) {
        Dialog(onDismissRequest = { previewLoading = false }) {
            CircularProgressIndicator()
        }
    }
    if (previewBitmap != null) {
        Dialog(onDismissRequest = { previewBitmap = null }) {
            Image(
                bitmap             = previewBitmap!!,
                contentDescription = "Anhang-Vorschau",
                contentScale       = ContentScale.Fit,
                modifier           = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { previewBitmap = null },
            )
        }
    }
}
