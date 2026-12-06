package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import androidx.compose.ui.graphics.ImageBitmap
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

internal data class VereinChat(
    val id: Int,
    val type: String,
    val title: String,
    val lastMessage: String,
    val lastSenderName: String,
    val lastMessageAt: String,
    val hasUnread: Boolean = false,
    val otherUserId: Int = 0,           // nur bei Direktchats
    val creatorUserId: Int = 0,         // nur bei custom_group
    val pictureUrl: String? = null,     // Gruppen- oder Profilbild-URL
    val isSystemChat: Boolean = false,  // LVB-Systemchat (nicht löschbar)
    val direction: String = "both",     // "both" | "lvb_only"
    val targetGroup: String? = null,    // nur bei custom_group-Systemchats gesetzt
)

internal suspend fun loadChatList(context: Context): List<VereinChat> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE_URL/smh-app/verein/chat")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val root    = JSONObject(raw)
            val myUserId = root.optInt("myUserId", 0)
            val arr     = root.optJSONArray("chats") ?: return@withContext emptyList()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val lastMsgId   = o.optInt("lastMessageId", 0)
                val rawLastMsg  = o.optString("lastMessage")
                val lastMessage = if (rawLastMsg == "[Verschlüsselt]" && lastMsgId > 0 && myUserId > 0) {
                    ChatBridge.cachedPlaintext(myUserId, lastMsgId) ?: rawLastMsg
                } else {
                    rawLastMsg
                }
                VereinChat(
                    id             = o.optInt("id"),
                    type           = o.optString("type"),
                    title          = o.optString("title"),
                    lastMessage    = lastMessage,
                    lastSenderName = o.optString("lastSenderName"),
                    lastMessageAt  = o.optString("lastMessageAt").take(16).replace("T", " "),
                    hasUnread      = o.optBoolean("hasUnread", false),
                    otherUserId    = o.optInt("otherUserId", 0),
                    creatorUserId  = o.optInt("creatorUserId", 0),
                    isSystemChat   = o.optBoolean("isSystemChat", false),
                    direction      = o.optString("direction", "both"),
                    targetGroup    = o.optString("targetGroup").takeIf { it.isNotBlank() && it != "null" },
                    pictureUrl     = run {
                        val type    = o.optString("type")
                        val otherId = o.optInt("otherUserId", 0)
                        if (type == "direct" && otherId > 0) {
                            // Profilbild des anderen Nutzers — 404 wenn keins vorhanden
                            "https://www.sags-mit-honig.de/index.php/smh-app/profilePicture?userId=$otherId"
                        } else {
                            val raw = o.optString("pictureUrl")
                            if (raw.isNullOrBlank() || raw == "null") null
                            else "https://www.sags-mit-honig.de/index.php${raw.removePrefix("/index.php")}"
                        }
                    },
                )
            }
        } catch (e: Exception) { emptyList() }
    }

private suspend fun hideChat(chatId: Int) = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = """{"chatId":$chatId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/chat/hide")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        try { conn.inputStream } catch (_: Exception) { conn.errorStream }?.bufferedReader()?.readText()
        conn.disconnect()
    } catch (_: Exception) {}
}

/** Reihenfolge der Chatlisten: ungelesene zuerst, dann neueste Nachricht oben (Zeit als „JJJJ-MM-TT HH:MM“). */
internal val chatListOrder: Comparator<VereinChat> =
    compareByDescending<VereinChat> { it.hasUnread }.thenByDescending { it.lastMessageAt }

// Vereins-Hauptgruppe und Systemchats lassen sich nicht ausblenden (kein Swipe-to-hide).
private fun VereinChat.isPinnedChat() = type == "group" || (isSystemChat && direction != "lvb_only")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VereinNachrichtenScreen(onBack: () -> Unit, initialChatId: Int? = null) {
    val context      = LocalContext.current
    val scope        = rememberCoroutineScope()
    var chats        by remember { mutableStateOf<List<VereinChat>>(emptyList()) }
    var loading      by remember { mutableStateOf(true) }
    var openChatId         by remember { mutableStateOf<Int?>(initialChatId) }
    var openChatTitle      by remember { mutableStateOf("") }
    var openOtherUserId    by remember { mutableStateOf(0) }   // Fallback wenn Chat noch nicht in Liste
    var openCreatorUserId  by remember { mutableStateOf(0) }
    var openIsCustomGroup  by remember { mutableStateOf(false) }
    var showMitglieder     by remember { mutableStateOf(false) }
    var showCreateGroup    by remember { mutableStateOf(false) }
    var showFabMenu        by remember { mutableStateOf(false) }
    var refreshing         by remember { mutableStateOf(false) }

    // Angepinnte Chats (Hauptgruppe/Systemchats) fest oben, darunter ungelesene, sonst neueste zuerst
    val sortedChats = remember(chats) { chats.sortedWith(compareByDescending<VereinChat> { it.isPinnedChat() }.then(chatListOrder)) }
    val chatListState = rememberLazyListState()

    fun reload() { scope.launch { chats = loadChatList(context); loading = false } }
    LaunchedEffect(Unit) {
        val loaded = loadChatList(context)
        chats = loaded
        loading = false
        if (initialChatId != null) {
            openChatTitle = loaded.find { it.id == initialChatId }?.title ?: "Chat"
        }
    }

    // Konto ohne Passwort: beim ersten Aufruf der Chats nach dem Sicherungs-Kennwort fragen
    de.sags_mit_honig.shared.ui.SicherungsKennwortAbfrage(UserSessionState.chatUserId)

    // Chat öffnen – über eine Push-Mitteilung erst, wenn die Liste da ist: Ohne sie ist der
    // Chattyp unbekannt und ein Direktchat würde als Gruppe entschlüsselt (und scheitern)
    val chatTypeKnown = !loading || chats.any { it.id == openChatId } || openOtherUserId > 0
    if (openChatId != null && !chatTypeKnown) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (openChatId != null) {
        val openedChat      = chats.find { it.id == openChatId }
        val isCustomGroup   = openedChat?.type == "custom_group" || openIsCustomGroup
        val chatType        = when {
            openedChat?.type == "direct" || openOtherUserId > 0 -> ChatType.DIRECT
            else -> ChatType.GROUP
        }
        val recipientUserId = openedChat?.otherUserId ?: openOtherUserId
        val creatorUserId   = openedChat?.creatorUserId ?: openCreatorUserId
        PlatformChatScreen(
            chatId          = openChatId!!,
            chatTitle       = openChatTitle,
            chatType        = chatType,
            recipientUserId = recipientUserId,
            isCustomGroup   = isCustomGroup,
            creatorUserId   = creatorUserId,
            // Direktchats (auch vereinsübergreifend übers Adressbuch) sind immer beidseitig
            // beschreibbar. Nur Broadcast-Gruppen (custom_group, lvb_only) sind einseitig -
            // außer explizit bidirektionalen wie "Bezirk → Ortsgruppen" (ovb_in_bezirk).
            readOnly        = openedChat != null &&
                               openedChat.type == "custom_group" &&
                               openedChat.direction == "lvb_only" &&
                               openedChat.targetGroup != "ovb_in_bezirk",
            chatLevel         = ChatLevel.VEREIN,
            isSystemChat      = openedChat?.isSystemChat ?: false,
            loadOrgCandidates = { loadVereinMitgliederFuerGruppe().map { it.userId to it.name } },
            onBack          = {
                openChatId         = null
                openOtherUserId    = 0
                openCreatorUserId  = 0
                openIsCustomGroup  = false
                reload()
                scope.launch { refreshUnreadChats() }
            },
        )
        return
    }

    // Gruppe erstellen
    if (showCreateGroup) {
        VereinGruppeErstellenScreen(
            onBack         = { showCreateGroup = false },
            onGroupCreated = { chatId, name ->
                showCreateGroup  = false
                openChatId       = chatId
                openChatTitle    = name
                openIsCustomGroup = true
            },
        )
        return
    }

    // Mitgliederauswahl für neuen Direktchat
    if (showMitglieder) {
        VereinMitgliederScreen(
            onBack         = { showMitglieder = false },
            isAdminView    = false,
            showBackButton = true,
            onStartChat    = { chatId, title, otherUserId ->
                showMitglieder  = false
                openChatId      = chatId
                openChatTitle   = title
                openOtherUserId = otherUserId
            },
        )
        return
    }

    Scaffold(
        topBar = {
            SmhTopBar(title = "Vereinsnachrichten", canNavigateBack = true, onNavigateBack = onBack, showProfilePicture = true)
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { showFabMenu = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Neuer Chat")
                }
                DropdownMenu(
                    expanded          = showFabMenu,
                    onDismissRequest  = { showFabMenu = false },
                ) {
                    DropdownMenuItem(
                        text         = { Text("Direktnachricht") },
                        onClick      = { showFabMenu = false; showMitglieder = true },
                        leadingIcon  = { Icon(Icons.Default.Person, contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text         = { Text("Gruppe erstellen") },
                        onClick      = { showFabMenu = false; showCreateGroup = true },
                        leadingIcon  = { Icon(Icons.Default.Groups, contentDescription = null) },
                    )
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh    = {
                refreshing = true
                scope.launch {
                    chats      = loadChatList(context)
                    refreshing = false
                }
            },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (chats.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Noch keine Chats.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state               = chatListState,
                contentPadding      = PaddingValues(vertical = 8.dp),
                modifier            = Modifier.fillMaxSize(),
            ) {
                items(sortedChats, key = { it.id }) { chat ->
                    if (chat.isPinnedChat()) {
                        // Vereins-Hauptgruppe: kein Swipe-to-hide, nicht ziehbar
                        ChatListItem(
                            chat    = chat,
                            onClick = { openChatId = chat.id; openChatTitle = chat.title },
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        return@items
                    }
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                scope.launch {
                                    hideChat(chat.id)
                                    reload()
                                }
                                true
                            } else false
                        }
                    )
                    Box {
                        SwipeToDismissBox(
                            state            = dismissState,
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
                                    Icon(
                                        imageVector        = Icons.Default.Delete,
                                        contentDescription = "Löschen",
                                        tint               = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier           = Modifier.size(24.dp),
                                    )
                                }
                            },
                        ) {
                            Row(
                                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.weight(1f)) {
                                    ChatListItem(
                                        chat    = chat,
                                        onClick = { openChatId = chat.id; openChatTitle = chat.title },
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        } // PullToRefreshBox
    }
}

// Einfacher In-Memory-Cache für geladene Avatare (öffentlich für Cache-Invalidierung aus Androids VereinChatScreen)
val chatAvatarCache = mutableMapOf<String, ImageBitmap?>().also { cache ->
    // Avatare gehören zum Konto: beim Kontowechsel verwerfen
    UserSessionState.onReset += { cache.clear() }
}

@Composable
private fun ChatAvatar(
    url: String?,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    iconTint: androidx.compose.ui.graphics.Color,
) {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = if (url != null) chatAvatarCache[url] else null,
        key1 = url,
    ) {
        if (url != null && !chatAvatarCache.containsKey(url)) {
            value = withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val cookies = CookieManager.getInstance()
                        .getCookie("https://www.sags-mit-honig.de") ?: ""
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.apply { connectTimeout = 6_000; readTimeout = 6_000; setRequestProperty("Cookie", cookies) }
                    if (conn.responseCode != 200) { conn.disconnect(); null }
                    else { val bytes = conn.inputStream.use { it.readBytes() }; conn.disconnect(); bytes.decodeImageBitmap() }
                } catch (_: Exception) { null }
            }
            if (value != null) chatAvatarCache[url] = value
        }
    }
    Surface(
        shape    = androidx.compose.foundation.shape.CircleShape,
        color    = if (bitmap != null) androidx.compose.ui.graphics.Color.Transparent else containerColor,
        modifier = Modifier.size(44.dp),
    ) {
        if (bitmap != null) {
            Image(
                bitmap             = bitmap!!,
                contentDescription = null,
                contentScale       = ContentScale.Crop,
                modifier           = Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(imageVector = fallbackIcon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
internal fun ChatListItem(chat: VereinChat, onClick: () -> Unit, onRead: () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Avatar
        val isGroupChat = chat.type == "group" || chat.type == "custom_group"
        ChatAvatar(
            url            = chat.pictureUrl,
            fallbackIcon   = if (isGroupChat) Icons.Default.Groups else Icons.Default.Person,
            containerColor = if (isGroupChat) MaterialTheme.colorScheme.primaryContainer
                             else MaterialTheme.colorScheme.secondaryContainer,
            iconTint       = if (isGroupChat) MaterialTheme.colorScheme.onPrimaryContainer
                             else MaterialTheme.colorScheme.onSecondaryContainer,
        )

        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text       = chat.title,
                    fontWeight = if (chat.hasUnread) FontWeight.Bold else FontWeight.SemiBold,
                    style      = MaterialTheme.typography.bodyMedium,
                    color      = if (chat.hasUnread) MaterialTheme.colorScheme.onSurface
                                 else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis,
                    modifier   = Modifier.weight(1f),
                )
                if (chat.hasUnread) {
                    Spacer(Modifier.width(6.dp))
                    Badge {}
                }
                Text(
                    text     = deDate(chat.lastMessageAt),
                    fontSize = 11.sp,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (chat.lastMessage.isNotBlank()) {
                Text(
                    text     = if (chat.lastSenderName.isNotBlank()) "${chat.lastSenderName}: ${chat.lastMessage}"
                               else chat.lastMessage,
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
