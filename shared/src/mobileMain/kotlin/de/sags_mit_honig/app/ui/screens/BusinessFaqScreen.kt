package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.media.RemoteVideo
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import de.sags_mit_honig.shared.web.PlatformPdfScreen
import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.FaqEntry
import de.sags_mit_honig.app.utils.FaqRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private val FAQ_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp")
private val FAQ_VIDEO_EXTS = setOf("mp4", "webm", "mov")

// ── Share-Datenmodell & Netzwerk ───────────────────────────────────────────────

private data class ShareableChat(
    val id: Int,
    val type: String,
    val title: String,
)

private suspend fun loadChatsForShare(): List<ShareableChat> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/verein/chat").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies)
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val arr = JSONObject(raw).optJSONArray("chats") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ShareableChat(o.optInt("id"), o.optString("type"), o.optString("title"))
        }
    } catch (e: Exception) { emptyList() }
}

private suspend fun sendFaqToChat(chatId: Int, text: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = JSONObject().put("chatId", chatId).put("message", text).toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/chat/messages").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

// ── FAQ-Liste ──────────────────────────────────────────────────────────────────

@Composable
fun BusinessFaqScreen(onBack: () -> Unit) {
    var entries by remember { mutableStateOf<List<FaqEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var detail  by remember { mutableStateOf<FaqEntry?>(null) }

    LaunchedEffect(Unit) {
        entries = FaqRepository.liveList()
        loading = false
    }

    detail?.let { entry ->
        FaqDetailView(entry = entry, onBack = { detail = null })
        return
    }

    Scaffold(
        topBar = { SmhTopBar(title = "FAQ für Imker", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            entries.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Keine FAQ-Einträge vorhanden.", style = MaterialTheme.typography.bodyMedium)
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(entries, key = { it.id }) { entry ->
                    FaqBusinessCard(entry = entry, onClick = { detail = entry })
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}

@Composable
private fun FaqBusinessCard(entry: FaqEntry, onClick: () -> Unit) {
    Card(
        onClick   = onClick,
        modifier  = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier          = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.titel, style = MaterialTheme.typography.titleSmall)
                if (entry.inhalt.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text     = entry.inhalt,
                        style    = MaterialTheme.typography.bodySmall,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
                if (entry.dateipfad.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.AttachFile, contentDescription = null,
                            modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(entry.dateipfad.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary)
        }
    }
}

// ── FAQ-Detail mit Share-Funktion ─────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FaqDetailView(entry: FaqEntry, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var showPdf  by remember { mutableStateOf(false) }
    var showHtml by remember { mutableStateOf(false) }

    // Share-State
    var showShareSheet  by remember { mutableStateOf(false) }
    var chats           by remember { mutableStateOf<List<ShareableChat>>(emptyList()) }
    var chatsLoading    by remember { mutableStateOf(false) }
    var sendingChatId   by remember { mutableStateOf<Int?>(null) }
    var successMsg      by remember { mutableStateOf<String?>(null) }
    var errorMsg        by remember { mutableStateOf<String?>(null) }
    val sheetState      = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    if (showPdf && entry.dateipfad.isNotBlank()) {
        val url = FaqRepository.mediaUrl(entry.dateipfad)
        PlatformPdfScreen(url = url, title = entry.dateipfad.substringAfterLast('/'), onBack = { showPdf = false })
        return
    }

    if (showHtml && entry.dateipfad.isNotBlank()) {
        val url = FaqRepository.mediaUrl(entry.dateipfad)
        PlatformWebViewScreen(title = entry.dateipfad.substringAfterLast('/'), url = url, onBack = { showHtml = false })
        return
    }

    // Share-Sheet öffnen und Chats laden
    if (showShareSheet) {
        ModalBottomSheet(
            onDismissRequest = { showShareSheet = false },
            sheetState       = sheetState,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    "In Chat weiterleiten",
                    style    = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider()

                when {
                    chatsLoading -> Box(
                        Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }

                    chats.isEmpty() -> Box(
                        Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Keine Chats verfügbar.\nDu bist noch keiner Ortsgruppe beigetreten.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }

                    else -> LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        modifier       = Modifier.heightIn(max = 400.dp),
                    ) {
                        items(chats, key = { it.id }) { chat ->
                            val isSending = sendingChatId == chat.id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = sendingChatId == null) {
                                        sendingChatId = chat.id
                                        val message = buildString {
                                            append("📌 FAQ: ${entry.titel}")
                                            if (entry.inhalt.isNotBlank()) {
                                                append("\n\n${entry.inhalt}")
                                            }
                                            if (entry.dateipfad.isNotBlank()) {
                                                append("\n\n📎 ${entry.dateipfad.substringAfterLast('/')}")
                                            }
                                        }
                                        scope.launch {
                                            val ok = sendFaqToChat(chat.id, message)
                                            sendingChatId = null
                                            showShareSheet = false
                                            if (ok) successMsg = "Weitergeleitet an: ${chat.title}"
                                            else errorMsg = "Weiterleiten fehlgeschlagen."
                                        }
                                    }
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment     = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (chat.type == "group")
                                        MaterialTheme.colorScheme.primaryContainer
                                    else
                                        MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (chat.type == "group")
                                                Icons.Default.Groups else Icons.Default.Person,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = if (chat.type == "group")
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            else
                                                MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                                Text(
                                    chat.title,
                                    style    = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSending) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = entry.titel,
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = {
                    IconButton(onClick = {
                        showShareSheet = true
                        if (chats.isEmpty()) {
                            chatsLoading = true
                            scope.launch {
                                chats = loadChatsForShare()
                                chatsLoading = false
                            }
                        }
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "In Chat weiterleiten")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(entry.inhalt, style = MaterialTheme.typography.bodyMedium)

                if (entry.dateipfad.isNotBlank()) {
                    HorizontalDivider()
                    FaqAttachment(
                        dateipfad  = entry.dateipfad,
                        onOpenPdf  = { showPdf  = true },
                        onOpenHtml = { showHtml = true },
                    )
                }

                Spacer(Modifier.height(88.dp))
            }

            // Feedback-Snackbars
            successMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { successMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
            errorMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

// ── Anhang ────────────────────────────────────────────────────────────────────

@Composable
private fun FaqAttachment(dateipfad: String, onOpenPdf: () -> Unit, onOpenHtml: () -> Unit = {}) {
    val ext      = dateipfad.substringAfterLast('.').lowercase()
    val mediaUrl = FaqRepository.mediaUrl(dateipfad)

    Text("Anhang", style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)

    when {
        ext in FAQ_IMAGE_EXTS -> {
            NetworkImage(
                url                = mediaUrl,
                contentDescription = dateipfad.substringAfterLast('/'),
                modifier           = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        }

        ext in FAQ_VIDEO_EXTS -> {
            FaqVideoPlayer(url = mediaUrl, cacheKey = dateipfad.substringAfterLast('/'))
        }

        ext == "pdf" -> {
            OutlinedButton(onClick = onOpenPdf, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(dateipfad.substringAfterLast('/'))
            }
        }

        ext == "html" || ext == "htm" -> {
            OutlinedButton(onClick = onOpenHtml, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(dateipfad.substringAfterLast('/'))
            }
        }

        else -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(dateipfad.substringAfterLast('/'), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

// ── Video-Player ──────────────────────────────────────────────────────────────

@Composable
private fun FaqVideoPlayer(url: String, cacheKey: String) {
    RemoteVideo(
        url      = url,
        fileName = cacheKey,
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
    )
}
