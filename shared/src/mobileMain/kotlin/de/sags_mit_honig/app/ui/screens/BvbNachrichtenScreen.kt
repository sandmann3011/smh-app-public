package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.AdressbuchSearchList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// Klon von LvbNachrichtenScreen.kt: gleiches Chat-UI/E2E (VereinChatScreen.kt), nur die
// drei Endpunkt-URLs (bvb/chat statt lvb/chat) und die Teilnehmerlisten sind BVB-spezifisch
// (Landesverband, Andere Bezirke, Meine Ortsvereine statt der vier LVB-Systemchats).

private data class BvbMitglied(val userId: Int, val name: String, val userRights: String)

private suspend fun loadBvbChatList(): List<VereinChat> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/bvb/chat").openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 12_000; readTimeout = 12_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val root = JSONObject(raw)
        val arr  = root.optJSONArray("chats") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            VereinChat(
                id             = o.optInt("id"),
                type           = o.optString("type"),
                title          = o.optString("title"),
                lastMessage    = o.optString("lastMessage"),
                lastSenderName = o.optString("lastSenderName"),
                lastMessageAt  = o.optString("lastMessageAt").take(16).replace("T", " "),
                hasUnread      = o.optBoolean("hasUnread", false),
                otherUserId    = o.optInt("otherUserId", 0),
                creatorUserId  = o.optInt("creatorUserId", 0),
                isSystemChat   = o.optBoolean("isSystemChat", false),
                direction      = o.optString("direction", "lvb_only"),
                pictureUrl     = o.optString("pictureUrl").takeIf { !it.isNullOrBlank() && it != "null" }
                    ?.let { "https://www.sags-mit-honig.de/index.php${it.removePrefix("/index.php")}" },
            )
        }
    } catch (_: Exception) { emptyList() }
}

private suspend fun loadBvbMitglieder(): List<BvbMitglied> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/bvb/chat/mitglieder").openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 10_000; readTimeout = 10_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val root = JSONObject(raw)
        val arr  = root.optJSONArray("members") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BvbMitglied(o.optInt("userId"), o.optString("name"), o.optString("userRights"))
        }
    } catch (_: Exception) { emptyList() }
}

private suspend fun createBvbDirectChat(otherUserId: Int): Int? = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = """{"otherUserId":$otherUserId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/bvb/chat/new").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optInt("chatId", 0).takeIf { it > 0 }
    } catch (_: Exception) { null }
}

private suspend fun createBvbGroup(name: String, memberIds: List<Int>): Pair<Int?, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val idsJson = memberIds.joinToString(",")
            val bodyStr = """{"name":${JSONObject.quote(name)},"memberUserIds":[$idsJson]}"""
            val body = bodyStr.toByteArray()
            val conn = URL("$BASE_URL/smh-app/bvb/chat/group/new").openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(body) }
            val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val json = JSONObject(raw)
            Pair(json.optInt("chatId", 0).takeIf { it > 0 }, json.optString("name").takeIf { it.isNotBlank() })
        } catch (_: Exception) { Pair(null, null) }
    }

private suspend fun hideBvbChat(chatId: Int) = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = """{"chatId":$chatId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/chat/hide").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        try { conn.inputStream } catch (_: Exception) { conn.errorStream }?.bufferedReader()?.readText()
        conn.disconnect()
    } catch (_: Exception) {}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BvbNachrichtenScreen(onBack: () -> Unit) {
    val scope   = rememberCoroutineScope()
    var chats   by remember { mutableStateOf<List<VereinChat>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }

    // Angepinnte Chats (Hauptgruppe/Systemchats) fest oben, darunter ungelesene, sonst neueste zuerst
    val sortedChats = remember(chats) { chats.sortedWith(compareByDescending<VereinChat> { it.isSystemChat }.then(chatListOrder)) }
    val chatListState = rememberLazyListState()

    var openChatId        by remember { mutableStateOf<Int?>(null) }
    var openChatTitle     by remember { mutableStateOf("") }
    var openOtherUserId   by remember { mutableStateOf(0) }
    var openIsCustomGroup by remember { mutableStateOf(false) }

    var showFabMenu       by remember { mutableStateOf(false) }
    var showMitglieder    by remember { mutableStateOf(false) }
    var showCreateGroup   by remember { mutableStateOf(false) }

    fun reload() { scope.launch { chats = loadBvbChatList(); loading = false } }
    LaunchedEffect(Unit) { chats = loadBvbChatList(); loading = false }

    // Chat öffnen
    if (openChatId != null) {
        val openedChat    = chats.find { it.id == openChatId }
        val chatType      = if (openedChat?.type == "direct" || openOtherUserId > 0) ChatType.DIRECT else ChatType.GROUP
        val recipientId   = openedChat?.otherUserId ?: openOtherUserId
        val creatorId     = openedChat?.creatorUserId ?: 0
        val isCustomGroup = openedChat?.type == "custom_group" || openIsCustomGroup
        PlatformChatScreen(
            chatId          = openChatId!!,
            chatTitle       = openChatTitle,
            chatType        = chatType,
            recipientUserId = recipientId,
            isCustomGroup   = isCustomGroup,
            creatorUserId   = creatorId,
            readOnly        = false, // BVB kann immer schreiben
            chatLevel         = ChatLevel.BVB,
            isSystemChat      = openedChat?.isSystemChat ?: false,
            loadOrgCandidates = { loadBvbMitglieder().map { it.userId to it.name } },
            onBack          = {
                openChatId        = null
                openOtherUserId   = 0
                openIsCustomGroup = false
                reload()
            },
        )
        return
    }

    // Mitgliederauswahl für Direktchat
    if (showMitglieder) {
        BvbMitgliederAuswahlScreen(
            onBack = { showMitglieder = false },
            onSelect = { mitglied ->
                showMitglieder = false
                scope.launch {
                    val chatId = createBvbDirectChat(mitglied.userId)
                    if (chatId != null) {
                        openChatId      = chatId
                        openChatTitle   = mitglied.name
                        openOtherUserId = mitglied.userId
                        reload()
                    }
                }
            },
        )
        return
    }

    // Gruppe erstellen
    if (showCreateGroup) {
        BvbGruppeErstellenScreen(
            onBack = { showCreateGroup = false },
            onCreated = { chatId, name ->
                showCreateGroup  = false
                openChatId       = chatId
                openChatTitle    = name
                openIsCustomGroup = true
                reload()
            },
        )
        return
    }

    Scaffold(
        topBar = {
            SmhTopBar(title = "Nachrichten", canNavigateBack = true, onNavigateBack = onBack)
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { showFabMenu = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Neuer Chat")
                }
                DropdownMenu(expanded = showFabMenu, onDismissRequest = { showFabMenu = false }) {
                    DropdownMenuItem(
                        text        = { Text("Direktnachricht") },
                        onClick     = { showFabMenu = false; showMitglieder = true },
                        leadingIcon = { Icon(Icons.Default.Person, null) },
                    )
                    DropdownMenuItem(
                        text        = { Text("Gruppe erstellen") },
                        onClick     = { showFabMenu = false; showCreateGroup = true },
                        leadingIcon = { Icon(Icons.Default.Groups, null) },
                    )
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh    = { refreshing = true; scope.launch { chats = loadBvbChatList(); refreshing = false } },
            modifier     = Modifier.fillMaxSize().padding(padding),
        ) {
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (chats.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Noch keine Chats.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), state = chatListState, contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(sortedChats, key = { it.id }) { chat ->
                        if (chat.isSystemChat) {
                            // Systemchats (Landesverband/Andere Bezirke/Meine Ortsvereine): kein Swipe, nicht ziehbar
                            BvbSystemChatItem(chat = chat, onClick = {
                                openChatId    = chat.id
                                openChatTitle = chat.title
                                openIsCustomGroup = true
                            })
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            return@items
                        }
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    scope.launch { hideBvbChat(chat.id); reload() }
                                    true
                                } else false
                            }
                        )
                        Box {
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    val color by animateColorAsState(
                                        if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart)
                                            MaterialTheme.colorScheme.errorContainer
                                        else MaterialTheme.colorScheme.surface,
                                        label = "swipeColor"
                                    )
                                    Box(
                                        Modifier.fillMaxSize().background(color).padding(end = 20.dp),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        Icon(Icons.Default.Delete, "Löschen",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(24.dp))
                                    }
                                },
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.weight(1f)) {
                                        ChatListItem(chat = chat, onClick = {
                                            openChatId        = chat.id
                                            openChatTitle     = chat.title
                                            openOtherUserId   = chat.otherUserId
                                            openIsCustomGroup = (chat.type == "custom_group")
                                        })
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun BvbSystemChatItem(chat: VereinChat, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Groups, null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(chat.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Default.Lock, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp))
            }
            if (chat.lastMessage.isNotBlank()) {
                Text(
                    "${if (chat.lastSenderName.isNotBlank()) "${chat.lastSenderName}: " else ""}${chat.lastMessage}",
                    style   = MaterialTheme.typography.bodySmall,
                    color   = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (chat.lastMessageAt.isNotBlank()) {
                Text(chat.lastMessageAt.takeLast(5),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (chat.hasUnread) {
                Badge { Text(chat.hasUnread.toString()) }
            }
        }
    }
}

// ── Mitgliederauswahl für Direktchat ──────────────────────────────────────────

@Composable
private fun BvbMitgliederAuswahlScreen(
    onBack:    () -> Unit,
    onSelect:  (BvbMitglied) -> Unit,
) {
    var mitglieder by remember { mutableStateOf<List<BvbMitglied>>(emptyList()) }
    var loading    by remember { mutableStateOf(true) }
    var tab        by remember { mutableStateOf(0) } // 0 = Bezirksverband, 1 = Adressbuch
    val scope      = rememberCoroutineScope()

    LaunchedEffect(Unit) { mitglieder = loadBvbMitglieder(); loading = false }

    Scaffold(
        topBar = { SmhTopBar(title = "Direktnachricht senden", canNavigateBack = true, onNavigateBack = onBack) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Bezirksverband") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Adressbuch") })
            }
            if (tab == 0) {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(mitglieder, key = { it.userId }) { m ->
                            ListItem(
                                headlineContent   = { Text(m.name) },
                                supportingContent = { Text(m.userRights, style = MaterialTheme.typography.bodySmall) },
                                leadingContent    = {
                                    Icon(Icons.Default.Person, null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                },
                                modifier = Modifier.clickable { onSelect(m) },
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            } else {
                AdressbuchSearchList(modifier = Modifier.fillMaxSize()) { eintrag ->
                    ListItem(
                        headlineContent   = { Text(eintrag.name) },
                        supportingContent = { Text(eintrag.imkerverein.ifBlank { "Kein Verein hinterlegt" }, style = MaterialTheme.typography.bodySmall) },
                        leadingContent    = {
                            Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        },
                        modifier = Modifier.clickable {
                            onSelect(BvbMitglied(eintrag.userId, eintrag.name, "Adressbuch"))
                        },
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

// ── Gruppe erstellen ──────────────────────────────────────────────────────────

@Composable
private fun BvbGruppeErstellenScreen(
    onBack:    () -> Unit,
    onCreated: (chatId: Int, name: String) -> Unit,
) {
    var mitglieder  by remember { mutableStateOf<List<BvbMitglied>>(emptyList()) }
    var loading     by remember { mutableStateOf(true) }
    var groupName   by remember { mutableStateOf("") }
    var selected    by remember { mutableStateOf(setOf<Int>()) }
    var creating    by remember { mutableStateOf(false) }
    var tab         by remember { mutableStateOf(0) } // 0 = Bezirksverband, 1 = Adressbuch
    val scope       = rememberCoroutineScope()
    val snack       = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { mitglieder = loadBvbMitglieder(); loading = false }

    Scaffold(
        topBar = { SmhTopBar(title = "Gruppe erstellen", canNavigateBack = true, onNavigateBack = onBack) },
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            if (!loading) FloatingActionButton(
                onClick = {
                    if (groupName.isBlank() || selected.isEmpty()) {
                        scope.launch { snack.showSnackbar("Name und mindestens ein Mitglied erforderlich.") }
                        return@FloatingActionButton
                    }
                    creating = true
                    scope.launch {
                        val (chatId, name) = createBvbGroup(groupName.trim(), selected.toList())
                        creating = false
                        if (chatId != null && name != null) onCreated(chatId, name)
                        else snack.showSnackbar("Fehler beim Erstellen der Gruppe.")
                    }
                },
                containerColor = if (groupName.isNotBlank() && selected.isNotEmpty())
                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                if (creating) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Groups, "Erstellen")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value         = groupName,
                onValueChange = { groupName = it },
                label         = { Text("Gruppenname") },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth().padding(16.dp),
            )
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Bezirksverband") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Adressbuch") })
            }
            if (tab == 0) {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(mitglieder, key = { it.userId }) { m ->
                            val isSelected = m.userId in selected
                            ListItem(
                                headlineContent = { Text(m.name) },
                                leadingContent  = {
                                    Checkbox(checked = isSelected, onCheckedChange = {
                                        selected = if (it) selected + m.userId else selected - m.userId
                                    })
                                },
                                modifier = Modifier.clickable {
                                    selected = if (m.userId in selected) selected - m.userId else selected + m.userId
                                },
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            } else {
                AdressbuchSearchList(modifier = Modifier.fillMaxSize()) { eintrag ->
                    val isSelected = eintrag.userId in selected
                    ListItem(
                        headlineContent   = { Text(eintrag.name) },
                        supportingContent = { Text(eintrag.imkerverein.ifBlank { "Kein Verein hinterlegt" }, style = MaterialTheme.typography.bodySmall) },
                        leadingContent    = {
                            Checkbox(checked = isSelected, onCheckedChange = {
                                selected = if (it) selected + eintrag.userId else selected - eintrag.userId
                            })
                        },
                        modifier = Modifier.clickable {
                            selected = if (eintrag.userId in selected) selected - eintrag.userId else selected + eintrag.userId
                        },
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
