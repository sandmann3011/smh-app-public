package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.ui.withLinks
import de.sags_mit_honig.shared.e2e.ChatSendStatus
import de.sags_mit_honig.shared.e2e.ChatTransport
import de.sags_mit_honig.shared.e2e.DeviceAddress
import de.sags_mit_honig.shared.format.deDate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import de.sags_mit_honig.app.ui.components.AdressbuchSearchList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.IO
import de.sags_mit_honig.shared.compat.*
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.e2e.ChatBackup
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.PickedFile
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.media.guessMimeType
import de.sags_mit_honig.shared.media.rememberFileOpener
import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.media.MAX_UPLOAD_BYTES
import de.sags_mit_honig.shared.media.RequestGallerySavePermission
import de.sags_mit_honig.shared.media.isGalleryMedia
import de.sags_mit_honig.shared.media.saveToGallery
import de.sags_mit_honig.shared.media.rememberAudioRecorder
import de.sags_mit_honig.shared.media.rememberVideoRecorder
import androidx.compose.ui.graphics.ImageBitmap

// ── Emoji-Picker ──────────────────────────────────────────────────────────────

private data class EmojiCategory(val icon: String, val emojis: List<String>)

private val EMOJI_CATEGORIES = listOf(
    EmojiCategory("😀", "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 😊 😇 🥰 😍 🤩 😘 😗 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 😐 😑 😶 😏 😒 🙄 😬 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤧 🥵 🥶 😵 🤯 🤠 🥳 😎 🤓 😕 😟 🙁 😮 😲 😳 🥺 😦 😨 😰 😥 😢 😭 😱 😣 😞 😓 😩 😫 😤 😡 😠 🤬 😈 💀 💩 🤡 👻 👽 🤖".split(" ")),
    EmojiCategory("👍", "👍 👎 👏 🙌 🤝 🤞 ✌ 🤟 🤘 🤙 ☝ 👆 👇 👈 👉 👋 🤚 ✋ 🖐 🖖 💪 👊 ✊ 🤜 🤛 🙏 ✍ 💅 🤳 💆 💇 🚶 🏃 💃 🕺 🧘 🛀".split(" ")),
    EmojiCategory("❤", "❤ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣ 💕 💞 💓 💗 💖 💘 💝 💟 💋 😻 💌".split(" ")),
    EmojiCategory("🎉", "🎉 🎊 🎈 🎁 🎀 🏆 🥇 🥈 🥉 🏅 🎖 🎪 🎭 🎨 🎬 🎤 🎧 🎮 🎲 ♟ 🎯 🎳 🎰 🧩 🪄 🧨 🎆 🎇 🧧 🎃 🎄".split(" ")),
    EmojiCategory("🐶", "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐴 🦄 🐝 🦋 🐌 🐞 🦂 🐢 🦎 🐍 🐙 🦑 🐡 🐠 🐟 🐬 🐳 🦈 🐊 🐘 🦒 🦘 🐕 🐈 🦜 🐇 🦝 🐁 🦔".split(" ")),
    EmojiCategory("🍕", "🍕 🍔 🌮 🌯 🥙 🥚 🍳 🥘 🍲 🥗 🍿 🧇 🥞 🥓 🥩 🍗 🍖 🌭 🥪 🥐 🍞 🥖 🧁 🍰 🎂 🍭 🍬 🍫 🍩 🍪 🍯 🍎 🍊 🍋 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥦 🥬 🥒 🌽 🥕 🍵 ☕ 🍶 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🧃 🥛 🧉".split(" ")),
    EmojiCategory("🚗", "🚗 🚕 🚙 🛻 🚌 🏎 🚓 🚑 🚒 🛵 🚲 🛴 ⛽ 🚨 🚥 🚦 ⚓ ⛵ 🚤 🚢 ✈ 🛩 🛫 🛬 🛰 🚀 🛸 🚁 🚂 🚆 🚇 🏔 ⛰ 🌋 🏕 🏖 🏝 🏟 🏛 🏘 🏠 🏡 🏢 🏥 🏦 🏨 🏪 🏫 🏭 🏰 🗼 🗽 ⛪ ⛲ ⛺ 🌁 🏙 🌄 🌅 🌃 🌉 🌌 🌈 🌊 🌀 ⛅ ❄".split(" ")),
    EmojiCategory("📱", "📱 💻 🖥 📷 📸 📹 🎥 📺 📻 📞 ☎ 📟 📡 🔋 🔌 💡 🔦 💰 💳 💎 🔧 🔨 🛠 🔩 💣 🔫 🔪 ⚔ 🛡 🔒 🔓 🔑 🛒 📦 📫 📬 📮 ✏ 📝 📌 📍 📎 📏 📐 ✂ 📋 📊 📈 📉 📆 📅 🔍 🔎 💊 💉 🩺 🩹".split(" ")),
)

// ── Datenmodell ───────────────────────────────────────────────────────────────

private data class ChatMessage(
    val id: Int,
    val senderId: Int,
    val senderName: String,
    val message: String,       // bereits entschlüsselt (oder Klartext-Fallback)
    val createdAt: String,
    val isOwn: Boolean,
    val attachmentName: String?,
    val attachmentUrl: String?,
    val isEncrypted: Boolean = false,    // true = E2E-geschützte Nachricht
    val decryptFailed: Boolean = false,  // true = konnte nicht entschlüsselt werden
    val status: Int = 0,                 // 0=gesendet, 2=gelesen (readStatus vom Server)
)

/** Chat-Typ beeinflusst die Verschlüsselungsstrategie */

/** Welche Ebene diesen Chat verwaltet - bestimmt die Basis-URL für Gruppenpflege (Phase D). */

// ── Netzwerk ──────────────────────────────────────────────────────────────────

private data class LoadResult(
    val messages: List<ChatMessage>,
    val memberUserIds: List<Int> = emptyList(),
)

// Ziel-Geräte für die Sender-Key-Verteilung je Gruppenchat (aus dem letzten Laden)
private val chatMemberDevices = mutableMapOf<Int, Pair<Boolean, List<DeviceAddress>>>()
// Letztes erfolgreiches Ladeergebnis je Chat: Ein fehlgeschlagener Ladevorgang (Netz,
// Serverfehler) darf die angezeigte Liste nicht leeren.
private val lastGoodLoad = mutableMapOf<Int, LoadResult>()

/** Lädt und entschlüsselt die Nachrichten (gemeinsame Logik: ChatTransport). */
private suspend fun loadMessages(
    chatId: Int,
    chatType: ChatType,
): LoadResult {
    val loaded = ChatTransport.load(chatId, direct = chatType == ChatType.DIRECT)
        ?: return lastGoodLoad[chatId] ?: LoadResult(emptyList())
    chatMemberDevices[chatId] = loaded.groupE2E to loaded.memberDevices
    val messages = loaded.messages.map { m ->
        ChatMessage(
            id             = m.id,
            senderId       = m.senderId,
            senderName     = m.senderName,
            message        = m.text,
            createdAt      = m.createdAt,
            isOwn          = m.isOwn,
            attachmentName = m.attachmentName,
            attachmentUrl  = m.attachmentUrl,
            isEncrypted    = m.isEncrypted,
            decryptFailed  = m.decryptFailed,
            status         = m.readStatus,
        )
    }
    // Gruppen-Mitglieder (mit Schlüsseln) für die Bestandslogik des Bildschirms
    val memberIds = loaded.memberDevices.map { it.userId }.distinct().ifEmpty {
        if (loaded.groupE2E) listOf(loaded.myUserId) else emptyList()
    }
    return LoadResult(messages = messages, memberUserIds = memberIds).also { lastGoodLoad[chatId] = it }
}

/**
 * Bewahrt für eigene Nachrichten, deren Klartext lokal bereits bekannt ist (z.B. direkt
 * nach dem Senden), diesen Text – auch wenn ein Server-Reload (Polling, Datei-Upload, ...)
 * zwischenzeitlich nur den Platzhalter "[Verschlüsselt]" liefert, weil der lokale
 * Entschlüsselungs-Cache diesen konkreten Aufruf (noch) nicht getroffen hat. Verhindert,
 * dass eine bereits korrekt angezeigte eigene Nachricht durch einen Reload wieder auf den
 * Platzhalter zurückfällt – die lokal bekannte Version ist für eigene Nachrichten immer
 * maßgeblich, ein Reload dient hier nur noch für ID/Zeitstempel/Status.
 */
private fun mergeOwnMessages(local: List<ChatMessage>, fresh: List<ChatMessage>): List<ChatMessage> {
    val localById = local.associateBy { it.id }
    return fresh.map { f ->
        val l = localById[f.id]
        if (f.isOwn && l != null && l.message.isNotBlank() &&
            l.message != ChatTransport.TEXT_ENCRYPTED_PLACEHOLDER && l.message != ChatTransport.TEXT_NOT_DECRYPTABLE
        ) f.copy(message = l.message) else f
    }
}

private enum class SendStatus { SUCCESS, FAILED, NEEDS_PLAINTEXT_CONFIRM }
private data class SendOutcome(val status: SendStatus, val messageId: Int = 0)

/** Verschlüsselt und sendet (gemeinsame Logik: ChatTransport, pro Gerät bzw. per Sender-Key). */
private suspend fun sendMessage(
    chatId: Int,
    chatType: ChatType,
    recipientUserId: Int,   // für Direktchat; bei Gruppe ignoriert
    myUserId: Int,
    text: String,
    groupMemberIds: List<Int> = emptyList(),
    allowPlaintext: Boolean = true,
): SendOutcome {
    val (groupE2E, devices) = chatMemberDevices[chatId] ?: (groupMemberIds.isNotEmpty() to emptyList())
    val result = ChatTransport.send(
        chatId          = chatId,
        direct          = chatType == ChatType.DIRECT,
        recipientUserId = recipientUserId,
        myUserId        = myUserId,
        text            = text,
        groupE2E        = groupE2E,
        memberDevices   = devices,
        allowPlaintext  = allowPlaintext,
    )
    return when (result.status) {
        ChatSendStatus.SUCCESS                 -> SendOutcome(SendStatus.SUCCESS, result.messageId)
        ChatSendStatus.NEEDS_PLAINTEXT_CONFIRM -> SendOutcome(SendStatus.NEEDS_PLAINTEXT_CONFIRM)
        ChatSendStatus.FAILED                  -> SendOutcome(SendStatus.FAILED)
    }
}

private suspend fun uploadFile(chatId: Int, fileName: String, mimeType: String, fileBytes: ByteArray): Boolean =
    try {
        val response = SmhApi.postMultipart(
            url       = "$BASE_URL/smh-app/verein/chat/upload",
            fields    = mapOf("chatId" to chatId.toString()),
            fileField = "file",
            fileName  = fileName,
            mimeType  = mimeType,
            fileBytes = fileBytes,
        )
        JSONObject(response.body).optBoolean("success", false)
    } catch (e: Exception) { false }

private suspend fun hideMessage(messageId: Int): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val bodyBytes = """{"messageId":$messageId}""".toByteArray()
            val conn = URL("$BASE_URL/smh-app/verein/chat/message/hide")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 10_000; readTimeout = 10_000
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

// ── Moderation: Melden und Blockieren (App-Store-Richtlinie 1.2) ─────────────
private const val MODERATION_URL = "$BASE_URL/smh-app/chat/moderation"

/** Nachricht melden; [inhalt] = angezeigter (entschlüsselter) Text, den der Meldende freigibt. null = ok, sonst Fehlertext. */
internal suspend fun chatMelden(messageId: Int, grund: String, kommentar: String, inhalt: String, anhang: String?): String? = try {
    val b = SmhApi.postJson(MODERATION_URL, JSONObject().put("aktion", "melden").put("messageId", messageId).put("grund", grund)
        .put("kommentar", kommentar).put("inhalt", inhalt).put("anhang", anhang ?: "").toString(), timeoutMs = 15_000).body
    val j = JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
    if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Melden fehlgeschlagen." }
} catch (_: Exception) { "Keine Verbindung zum Server." }

/** Nutzer blockieren ([blockieren] = true) oder freigeben. */
internal suspend fun chatBlockieren(userId: Int, blockieren: Boolean): Boolean = try {
    val b = SmhApi.postJson(MODERATION_URL, JSONObject().put("aktion", if (blockieren) "blockieren" else "entsperren")
        .put("userId", userId).toString(), timeoutMs = 15_000).body
    JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0))).optBoolean("success")
} catch (_: Exception) { false }

private val MELDE_GRUENDE = listOf(
    "belaestigung" to "Belästigung oder Beleidigung", "spam" to "Spam oder Werbung",
    "unangemessen" to "Unangemessener Inhalt", "sonstiges" to "Sonstiges",
)

/** Lädt einen Chat-Anhang; null bei Fehler. */
private suspend fun downloadAttachment(messageId: Int): ByteArray? =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/verein/chat/file?messageId=$messageId")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 30_000; readTimeout = 30_000
                setRequestProperty("Cookie", cookies)
            }
            val bytes = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.readBytes()
            conn.disconnect()
            bytes?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) { null }
    }

// ── Screen ────────────────────────────────────────────────────────────────────

// ── Gruppeninfo-Daten ─────────────────────────────────────────────────────────

private data class GroupMember(val userId: Int, val name: String, val isCreator: Boolean)

private suspend fun loadGroupMembers(chatId: Int, level: ChatLevel = ChatLevel.VEREIN): List<GroupMember> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/${level.urlSegment}/chat/group/members?chatId=$chatId")
            .openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 10_000; readTimeout = 10_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        val arr = json.optJSONArray("members") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            GroupMember(o.optInt("userId"), o.optString("name"), o.optBoolean("isCreator"))
        }
    } catch (_: Exception) { emptyList() }
}

private suspend fun deleteGroupPicture(chatId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = "chatId=$chatId".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/chat/group/picture").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "DELETE"; doOutput = true
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

private suspend fun uploadGroupPicture(chatId: Int, image: PickedImage): Boolean =
    try {
        val ext = when (image.mimeType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
        val response = SmhApi.postMultipart(
            url       = "$BASE_URL/smh-app/verein/chat/group/picture",
            fields    = mapOf("chatId" to chatId.toString()),
            fileField = "picture",
            fileName  = "picture.$ext",
            mimeType  = image.mimeType,
            fileBytes = image.bytes,
        )
        JSONObject(response.body).optBoolean("success", false)
    } catch (_: Exception) { false }

private suspend fun manageGroupMember(chatId: Int, action: String, userId: Int, level: ChatLevel = ChatLevel.VEREIN): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = """{"chatId":$chatId,"action":"$action","userId":$userId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/${level.urlSegment}/chat/group/members").openConnection() as HttpURLConnection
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
        JSONObject(raw).optBoolean("success")
    } catch (_: Exception) { false }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VereinChatScreen(
    chatId: Int,
    chatTitle: String,
    chatType: ChatType = ChatType.GROUP,
    recipientUserId: Int = 0,          // nur für Direktchat
    groupMemberIds: List<Int> = emptyList(),
    isCustomGroup: Boolean = false,
    creatorUserId: Int = 0,
    readOnly: Boolean = false,         // lvb_only-Chats: Mitglieder können nicht schreiben
    chatLevel: ChatLevel = ChatLevel.VEREIN,   // welche Ebene die Gruppenpflege-Endpunkte bedient
    isSystemChat: Boolean = false,             // System-/Broadcast-Chats: keine Gruppenpflege möglich
    loadOrgCandidates: (suspend () -> List<Pair<Int, String>>)? = null, // Kandidaten der eigenen Ebene für "Hinzufügen"
    onBack: () -> Unit,
) {
    val scope      = rememberCoroutineScope()
    // chatUserId = PHP user_id (vom Chat-Server bestätigt, in loadMessages gesetzt).
    // KEIN Fallback auf vereinAntragId (Antrags-ID, nicht user_id!) – wurde bislang für
    // encryptDirect()/putCachedPlaintext() verwendet, wenn direkt nach Öffnen des Chats
    // gesendet wurde, bevor der erste loadMessages()-Aufruf die echte ID gesetzt hatte.
    // Das führte zu Verschlüsselung unter einer falschen, nie registrierten Identität
    // (Cache-Miss beim Sender, "nicht entschlüsselbar" beim Empfänger). Solange die echte
    // ID noch 0 ist, wird das Senden unten blockiert statt mit falscher ID zu verschlüsseln.
    val myUserId   = UserSessionState.chatUserId.takeIf { it > 0 } ?: 0
    var messages        by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var memberIds       by remember { mutableStateOf<List<Int>>(emptyList()) }
    var inputText       by remember { mutableStateOf("") }
    var search          by remember { mutableStateOf("") }
    var sending         by remember { mutableStateOf(false) }
    var uploading       by remember { mutableStateOf(false) }
    var pendingText     by remember { mutableStateOf("") }
    var showNoKeyDialog by remember { mutableStateOf(false) }
    var showBackupNotice by remember { mutableStateOf(false) }
    var showEmojiPicker    by remember { mutableStateOf(false) }
    var fullscreenBitmap   by remember { mutableStateOf<ImageBitmap?>(null) }
    var showGroupInfo      by remember { mutableStateOf(false) }
    // Moderation
    var meldeNachricht     by remember { mutableStateOf<ChatMessage?>(null) }
    var blockierZiel       by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var moderationHinweis  by remember { mutableStateOf<String?>(null) }
    var chatMenueOffen     by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager       = androidx.compose.ui.platform.LocalFocusManager.current
    val listState       = rememberLazyListState()

    // Anhang hochladen und danach neu laden
    fun upload(fileName: String, mimeType: String, bytes: ByteArray) {
        uploading = true
        scope.launch {
            val ok = uploadFile(chatId, fileName, mimeType, bytes)
            if (ok) {
                val result = loadMessages(chatId, chatType)
                messages = mergeOwnMessages(messages, result.messages)
                if (result.memberUserIds.isNotEmpty()) memberIds = result.memberUserIds
                if (result.messages.isNotEmpty()) listState.animateScrollToItem(0)
            }
            uploading = false
        }
    }
    val appActions  = de.sags_mit_honig.shared.ui.LocalAppActions.current
    fun uploadChecked(f: PickedFile) {
        if (f.bytes.size > MAX_UPLOAD_BYTES) appActions.showMessage("Die Datei ist zu groß (höchstens 20 MB).")
        else upload(f.fileName, f.mimeType, f.bytes)
    }
    var photoFromCamera by remember { mutableStateOf(false) }
    val imagePicker   = rememberImagePicker { img: PickedImage ->
        // Eigene Kamerafotos zusätzlich in die Galerie (Galerie-Bilder sind schon dort)
        if (photoFromCamera) scope.launch { saveToGallery(img.bytes, img.fileName, img.mimeType) }
        upload(img.fileName, img.mimeType, img.bytes)
    }
    val filePicker    = rememberFilePicker { f: PickedFile -> uploadChecked(f) }
    val videoRecorder = rememberVideoRecorder { f ->
        scope.launch { saveToGallery(f.bytes, f.fileName, f.mimeType) }
        uploadChecked(f)
    }
    RequestGallerySavePermission()
    val audioRecorder = rememberAudioRecorder()
    var showAttachMenu by remember { mutableStateOf(false) }
    var showCameraMenu by remember { mutableStateOf(false) }
    val openFile    = rememberFileOpener()

    LaunchedEffect(Unit) {
        if (ChatBackup.consumeFirstChatNotice()) showBackupNotice = true
    }

    LaunchedEffect(chatId) {
        var lastSyncedMessageId: Int? = null
        while (true) {
            // Listen-Referenz vor dem (potenziell mehrere Sekunden dauernden) Laden merken.
            // Listen sind unveränderlich – jede lokale Änderung (z.B. durch einen
            // zwischenzeitlichen Sendevorgang) erzeugt eine NEUE Instanz. Weicht die
            // Referenz nach dem Laden ab, war der Poll-Rückgabewert bereits veraltet und
            // würde eine neuere lokale Änderung überschreiben – dann verwerfen statt anwenden.
            val messagesBeforeFetch = messages
            val result = loadMessages(chatId, chatType)
            if (messages === messagesBeforeFetch) {
                val statusChanged = result.messages.any { new ->
                    messages.find { it.id == new.id }?.status != new.status
                }
                if (result.messages.size != messages.size ||
                    result.messages.lastOrNull()?.id != messages.lastOrNull()?.id ||
                    statusChanged
                ) {
                    messages = mergeOwnMessages(messages, result.messages)
                    if (result.messages.isNotEmpty()) listState.animateScrollToItem(0)
                }
            }
            if (result.memberUserIds.isNotEmpty()) memberIds = result.memberUserIds
            // Das Laden markiert den Chat serverseitig als gelesen: beim ersten Laden und bei
            // jeder neu eingetroffenen Nachricht die Push-Benachrichtigung dieses Chats entfernen
            // und die Ungelesen-Zähler nachladen. MainScreen reagiert auf die Zähleränderung und
            // entfernt Statusleisten-Symbol/App-Badge sofort, wenn nichts Offenes mehr übrig ist.
            val latestId = result.messages.lastOrNull()?.id ?: 0
            if (latestId != lastSyncedMessageId) {
                lastSyncedMessageId = latestId
                ChatBridge.onChatSeen(chatId)
                refreshUnreadChats(); refreshLvbUnreadChats(); refreshBvbUnreadChats()
            }
            delay(5_000)
        }
    }

    // Beim Aufklappen der Tastatur zur letzten Nachricht scrollen
    // isImeVisible gibt es nur auf Android; die Höhe der Tastatur-Insets funktioniert überall
    val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    LaunchedEffect(imeVisible) {
        if (imeVisible && messages.isNotEmpty()) {
            delay(100)
            listState.animateScrollToItem(0)
        }
    }

    // Vollbild-Bildanzeige
    fullscreenBitmap?.let { bmp ->
        FullscreenImageDialog(bitmap = bmp, onDismiss = { fullscreenBitmap = null })
    }

    // Einmaliger Hinweis: Chatverlauf wird automatisch für Gerätewechsel gesichert.
    if (showBackupNotice) {
        AlertDialog(
            onDismissRequest = { showBackupNotice = false },
            title = { Text("Chat-Sicherung") },
            text  = { Text("Deine Nachrichten werden automatisch verschlüsselt gesichert, damit du sie bei einem Gerätewechsel nicht verlierst. Die Sicherung kann in \"Mein Konto\" verwaltet werden.") },
            confirmButton = {
                TextButton(onClick = { showBackupNotice = false }) { Text("Verstanden") }
            },
        )
    }

    // Dialog: Empfänger hat keine Keys – unverschlüsselt senden?
    if (showNoKeyDialog) {
        AlertDialog(
            onDismissRequest = { showNoKeyDialog = false },
            title  = { Text("Keine Verschlüsselung möglich") },
            text   = { Text("Der Empfänger hat die App noch nicht geöffnet und verfügt über keine Schlüssel. Dieser wird erst beim erstmaligen Aufruf der Chatübersicht erstellt. Die Nachricht würde daher unverschlüsselt übertragen.\n\nMöchtest du sie trotzdem senden?") },
            confirmButton = {
                TextButton(onClick = {
                    showNoKeyDialog = false
                    val text = pendingText
                    pendingText  = ""
                    inputText    = ""
                    sending      = true
                    messages = messages + ChatMessage(
                        id = -1, senderId = myUserId ?: 0, senderName = "",
                        message = text, createdAt = "", isOwn = true,
                        attachmentName = null, attachmentUrl = null,
                    )
                    scope.launch {
                        if (messages.isNotEmpty()) listState.animateScrollToItem(0)
                        val result = sendMessage(
                            chatId          = chatId,
                            chatType        = chatType,
                            recipientUserId = recipientUserId,
                            myUserId        = myUserId,
                            text            = text,
                            groupMemberIds  = memberIds,
                            allowPlaintext  = true,
                        )
                        if (result.status == SendStatus.SUCCESS) {
                            // Optimistischen Platzhalter direkt mit der echten ID ersetzen –
                            // kein Voll-Reload nötig (das war die Ursache der ~3s-Verzögerung).
                            messages = messages.map { if (it.id == -1) it.copy(id = result.messageId) else it }
                        } else {
                            messages = messages.filter { it.id != -1 }
                        }
                        sending = false
                    }
                }) { Text("Trotzdem senden") }
            },
            dismissButton = {
                TextButton(onClick = { showNoKeyDialog = false }) { Text("Abbrechen") }
            },
        )
    }

    // Gruppeninfo-Sheet - für System-/Broadcast-Chats gesperrt: deren Teilnehmerliste wird
    // ausschließlich automatisch verwaltet (siehe lvb.chat.list.php/bvb.chat.list.php).
    val canManageGroup = isCustomGroup && !isSystemChat
    if (showGroupInfo && canManageGroup) {
        GroupInfoSheet(
            chatId            = chatId,
            myUserId          = myUserId ?: 0,
            creatorUserId     = creatorUserId,
            chatLevel         = chatLevel,
            loadOrgCandidates = loadOrgCandidates,
            onDismiss         = { showGroupInfo = false },
        )
    } else if (showGroupInfo) {
        // Übrige Gruppenchats (Vereinsgruppe, Systemchats): Mitglieder nur ansehen
        GroupMembersSheet(chatId = chatId, chatLevel = chatLevel, onDismiss = { showGroupInfo = false })
    }

    // ── Dialoge: Melden / Blockieren ─────────────────────────────────────────
    meldeNachricht?.let { m ->
        var grund by remember(m.id) { mutableStateOf("belaestigung") }
        var kommentar by remember(m.id) { mutableStateOf("") }
        var sendet by remember(m.id) { mutableStateOf(false) }
        var auchBlockieren by remember(m.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!sendet) meldeNachricht = null },
            title = { Text("Nachricht melden") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("Warum meldest du die Nachricht von ${m.senderName}?", style = MaterialTheme.typography.bodyMedium)
                    MELDE_GRUENDE.forEach { (k, t) ->
                        Row(Modifier.fillMaxWidth().clickable { grund = k }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = grund == k, onClick = { grund = k }); Text(t)
                        }
                    }
                    OutlinedTextField(kommentar, { kommentar = it.take(500) }, label = { Text("Anmerkung (optional)") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Row(Modifier.fillMaxWidth().clickable { auchBlockieren = !auchBlockieren }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(auchBlockieren, { auchBlockieren = it }); Text("${m.senderName} außerdem blockieren")
                    }
                    Text("Der Inhalt der Nachricht wird zur Prüfung an sags-mit-honig.de übermittelt. Wir prüfen Meldungen innerhalb von 24 Stunden.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(enabled = !sendet, onClick = {
                    sendet = true
                    scope.launch {
                        val fehler = chatMelden(m.id, grund, kommentar, m.message, m.attachmentName)
                        if (fehler == null && auchBlockieren) chatBlockieren(m.senderId, true)
                        sendet = false; meldeNachricht = null
                        moderationHinweis = fehler ?: ("Danke, die Nachricht wurde gemeldet" + (if (auchBlockieren) " und ${m.senderName} blockiert." else "."))
                        if (fehler == null) messages = mergeOwnMessages(messages, loadMessages(chatId, chatType).messages)
                    }
                }) { if (sendet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Melden") }
            },
            dismissButton = { TextButton(enabled = !sendet, onClick = { meldeNachricht = null }) { Text("Abbrechen") } },
        )
    }
    blockierZiel?.let { (zielId, zielName) ->
        AlertDialog(
            onDismissRequest = { blockierZiel = null },
            title = { Text("$zielName blockieren?") },
            text = { Text("Du siehst keine Nachrichten mehr von $zielName, und ihr könnt euch keine Direktnachrichten mehr schicken. " +
                "Du kannst die Blockierung jederzeit unter Konto → Einstellungen → Blockierte Nutzer aufheben.") },
            confirmButton = {
                Button(onClick = {
                    blockierZiel = null
                    scope.launch {
                        val ok = chatBlockieren(zielId, true)
                        moderationHinweis = if (ok) "$zielName ist blockiert." else "Blockieren fehlgeschlagen."
                        if (ok) messages = mergeOwnMessages(messages, loadMessages(chatId, chatType).messages)
                    }
                }) { Text("Blockieren") }
            },
            dismissButton = { TextButton(onClick = { blockierZiel = null }) { Text("Abbrechen") } },
        )
    }
    moderationHinweis?.let { h ->
        AlertDialog(onDismissRequest = { moderationHinweis = null }, text = { Text(h) },
            confirmButton = { TextButton(onClick = { moderationHinweis = null }) { Text("OK") } })
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = chatTitle,
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = if (chatType == ChatType.GROUP) {{
                    IconButton(onClick = { showGroupInfo = true }) {
                        Icon(if (canManageGroup) Icons.Default.Info else Icons.Default.Groups,
                            contentDescription = if (canManageGroup) "Gruppeninfo" else "Mitglieder")
                    }
                }} else if (recipientUserId > 0) {{
                    // Direktchat: Nutzer blockieren
                    Box {
                        IconButton(onClick = { chatMenueOffen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Weitere Aktionen")
                        }
                        DropdownMenu(expanded = chatMenueOffen, onDismissRequest = { chatMenueOffen = false }) {
                            DropdownMenuItem(
                                text = { Text("$chatTitle blockieren") },
                                leadingIcon = { Icon(Icons.Default.Block, contentDescription = null) },
                                onClick = { chatMenueOffen = false; blockierZiel = recipientUserId to chatTitle },
                            )
                        }
                    }
                }} else {{}},
            )
        },
        bottomBar = {
            if (readOnly) {
                Surface(shadowElevation = 4.dp) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Diese Unterhaltung ist schreibgeschützt",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else Surface(shadowElevation = 4.dp) {
                Column {
                    // Emoji-Picker Panel
                    AnimatedVisibility(
                        visible = showEmojiPicker,
                        enter   = slideInVertically(initialOffsetY = { it }),
                        exit    = slideOutVertically(targetOffsetY  = { it }),
                    ) {
                        EmojiPickerPanel(onEmojiSelected = { inputText += it })
                    }
                    if (audioRecorder.isRecording) {
                        // Laufende Sprachaufnahme: verwerfen oder senden
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .navigationBarsPadding(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { audioRecorder.cancel() }) {
                                Icon(Icons.Default.Delete, contentDescription = "Aufnahme verwerfen",
                                    tint = MaterialTheme.colorScheme.error)
                            }
                            Icon(Icons.Default.FiberManualRecord, contentDescription = null,
                                tint = Color(0xFFD32F2F), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(8.dp))
                            val sec = audioRecorder.elapsedSeconds
                            Text("Aufnahme ${sec / 60}:${(sec % 60).toString().padStart(2, '0')}",
                                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { audioRecorder.stop()?.let { uploadChecked(it) } }) {
                                Icon(Icons.Default.Send, contentDescription = "Aufnahme senden",
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    } else Row(
                        modifier = Modifier
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .navigationBarsPadding()
                            .then(if (showEmojiPicker) Modifier else Modifier.imePadding()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Tastatur ausblenden (nur sichtbar, solange sie eingeblendet ist)
                        if (imeVisible) {
                            IconButton(onClick = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }) {
                                Icon(Icons.Default.KeyboardHide, contentDescription = "Tastatur ausblenden",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        // Emoji-Toggle
                        IconButton(
                            onClick = {
                                showEmojiPicker = !showEmojiPicker
                                if (showEmojiPicker) keyboardController?.hide()
                            },
                            enabled = !sending && !uploading,
                        ) {
                            Icon(
                                imageVector        = if (showEmojiPicker) Icons.Default.Keyboard
                                                     else Icons.Default.EmojiEmotions,
                                contentDescription = "Emoji",
                                tint               = if (showEmojiPicker) MaterialTheme.colorScheme.primary
                                                     else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // Texteingabe
                        OutlinedTextField(
                            value         = inputText,
                            onValueChange = { inputText = it },
                            placeholder   = { Text("Nachricht…") },
                            singleLine    = false,
                            maxLines      = 4,
                            modifier      = Modifier
                                .weight(1f)
                                .onFocusChanged { if (it.isFocused && showEmojiPicker) showEmojiPicker = false },
                        )
                        // Rechte Buttons
                        if (uploading) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            }
                        } else if (inputText.isBlank() && !sending) {
                            // Anhang: Datei oder Bild aus der Galerie
                            Box {
                                IconButton(onClick = { showAttachMenu = true }) {
                                    Icon(Icons.Default.AttachFile, contentDescription = "Anhang",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Bild aus Galerie") },
                                        leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                        onClick = { showAttachMenu = false; photoFromCamera = false; imagePicker.pickFromGallery() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Datei") },
                                        leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null) },
                                        onClick = { showAttachMenu = false; filePicker.pick() },
                                    )
                                }
                            }
                            // Kamera: Foto oder Video
                            Box {
                                IconButton(onClick = { showCameraMenu = true }) {
                                    Icon(Icons.Default.CameraAlt, contentDescription = "Kamera",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(expanded = showCameraMenu, onDismissRequest = { showCameraMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Foto aufnehmen") },
                                        leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                                        onClick = { showCameraMenu = false; photoFromCamera = true; imagePicker.takePhoto() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Video aufnehmen") },
                                        leadingIcon = { Icon(Icons.Default.Videocam, contentDescription = null) },
                                        onClick = { showCameraMenu = false; videoRecorder.recordVideo() },
                                    )
                                }
                            }
                            // Sprachnachricht
                            IconButton(onClick = { keyboardController?.hide(); audioRecorder.start() }) {
                                Icon(Icons.Default.Mic, contentDescription = "Sprachnachricht",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            // Senden
                            IconButton(
                                onClick = {
                                    val text = inputText.trim()
                                    // myUserId==0 → eigene User-ID vom Server noch nicht bestätigt
                                    // (kurz nach Öffnen des Chats). Erst abwarten statt mit
                                    // falscher/fehlender Identität zu verschlüsseln.
                                    if (text.isBlank() || sending || myUserId <= 0) return@IconButton
                                    sending = true; inputText = ""
                                    // Optimistisch sofort einfügen → keine sichtbare Verzögerung
                                    val optimistic = ChatMessage(
                                        id = -1, senderId = myUserId, senderName = "",
                                        message = text, createdAt = "", isOwn = true,
                                        attachmentName = null, attachmentUrl = null,
                                    )
                                    messages = messages + optimistic
                                    scope.launch {
                                        if (messages.isNotEmpty()) listState.animateScrollToItem(0)
                                        val result = sendMessage(
                                                            chatId          = chatId,
                                            chatType        = chatType,
                                            recipientUserId = recipientUserId,
                                            myUserId        = myUserId,
                                            text            = text,
                                            groupMemberIds  = memberIds,
                                            allowPlaintext  = false,
                                        )
                                        when (result.status) {
                                            SendStatus.SUCCESS -> {
                                                // Optimistischen Platzhalter direkt mit der echten ID
                                                // ersetzen – kein Voll-Reload nötig (das war die
                                                // Ursache der ~3s-Verzögerung).
                                                messages = messages.map { if (it.id == -1) it.copy(id = result.messageId) else it }
                                            }
                                            SendStatus.NEEDS_PLAINTEXT_CONFIRM -> {
                                                messages = messages.filter { it.id != -1 }
                                                pendingText = text
                                                inputText   = text
                                                showNoKeyDialog = true
                                            }
                                            SendStatus.FAILED -> {
                                                messages = messages.filter { it.id != -1 }
                                            }
                                        }
                                        sending = false
                                    }
                                },
                                enabled = inputText.isNotBlank() && !sending && myUserId > 0,
                            ) {
                                if (sending || myUserId <= 0) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Default.Send, contentDescription = "Senden",
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value         = search,
                onValueChange = { search = it },
                placeholder   = { Text("Nachrichten durchsuchen…") },
                leadingIcon   = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon  = if (search.isNotBlank()) ({
                    IconButton(onClick = { search = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Löschen")
                    }
                }) else null,
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )

            val filtered = remember(messages, search) {
                if (search.isBlank()) messages
                else messages.filter {
                    it.message.contains(search, ignoreCase = true) ||
                    it.senderName.contains(search, ignoreCase = true) ||
                    (it.attachmentName?.contains(search, ignoreCase = true) == true)
                }
            }

            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (messages.isEmpty()) "Noch keine Nachrichten."
                        else "Keine Treffer fuer \"$search\".",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                // Von unten aufgebaut: die neueste Nachricht bleibt am unteren Rand verankert, auch wenn
                // sich Eingabezeile, Tastatur oder Emoji-Leiste in der Höhe ändern
                LazyColumn(
                    state               = listState,
                    reverseLayout       = true,
                    contentPadding      = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier            = Modifier.fillMaxSize(),
                ) {
                    items(filtered.asReversed(), key = { it.id }) { msg ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    scope.launch {
                                        hideMessage(msg.id)
                                        messages = mergeOwnMessages(messages, loadMessages(chatId, chatType).messages)
                                    }
                                    true
                                } else false
                            }
                        )
                        SwipeToDismissBox(
                            state                      = dismissState,
                            enableDismissFromStartToEnd = false,
                            backgroundContent          = {
                                val swiping = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                                val color by animateColorAsState(
                                    if (swiping) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.surface,
                                    label = "swipeColor",
                                )
                                Box(
                                    Modifier.fillMaxSize().background(color).padding(end = 20.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    if (swiping) {
                                        Icon(
                                            imageVector        = Icons.Default.Delete,
                                            contentDescription = "Ausblenden",
                                            tint               = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier           = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            },
                        ) {
                            MessageBubble(
                                msg              = msg,
                                highlight        = search,
                                onOpenAttachment = { name ->
                                    scope.launch {
                                        downloadAttachment(msg.id)?.let {
                                            if (!msg.isOwn) ChatGallery.saveReceivedOnce(msg.id, it, name)
                                            openFile(name, guessMimeType(name), it)
                                        }
                                    }
                                },
                                onImageTap       = { fullscreenBitmap = it },
                                onMelden         = if (!msg.isOwn && msg.id > 0) ({ meldeNachricht = msg }) else null,
                                onBlockieren     = if (!msg.isOwn && msg.senderId > 0) ({ blockierZiel = msg.senderId to msg.senderName }) else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Nachrichtenblase ──────────────────────────────────────────────────────────

@Composable
private fun MessageBubble(
    msg: ChatMessage,
    highlight: String = "",
    onOpenAttachment: (fileName: String) -> Unit,
    onImageTap: (ImageBitmap) -> Unit = {},
    onMelden: (() -> Unit)? = null,
    onBlockieren: (() -> Unit)? = null,
) {
    val alignment  = if (msg.isOwn) Alignment.End else Alignment.Start
    val bubbleColor = if (msg.isOwn) MaterialTheme.colorScheme.primaryContainer
                      else            MaterialTheme.colorScheme.surfaceVariant
    val textColor   = if (msg.isOwn) MaterialTheme.colorScheme.onPrimaryContainer
                      else            MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier            = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment,
    ) {
        if (!msg.isOwn) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text       = msg.senderName,
                    fontSize   = 11.sp,
                    color      = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    modifier   = Modifier.padding(start = 4.dp, bottom = 2.dp),
                )
                // Melden / Blockieren
                if (onMelden != null || onBlockieren != null) {
                    var menue by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menue = true }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.MoreHoriz, contentDescription = "Nachricht melden oder Absender blockieren",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = menue, onDismissRequest = { menue = false }) {
                            onMelden?.let { f -> DropdownMenuItem(text = { Text("Nachricht melden") },
                                leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null) }, onClick = { menue = false; f() }) }
                            onBlockieren?.let { f -> DropdownMenuItem(text = { Text("${msg.senderName} blockieren") },
                                leadingIcon = { Icon(Icons.Default.Block, contentDescription = null) }, onClick = { menue = false; f() }) }
                        }
                    }
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(
                topStart    = if (msg.isOwn) 16.dp else 4.dp,
                topEnd      = if (msg.isOwn) 4.dp  else 16.dp,
                bottomStart = 16.dp,
                bottomEnd   = 16.dp,
            ),
            color    = bubbleColor,
            modifier = Modifier.widthIn(max = 280.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {

                // Nachrichtentext
                if (msg.message.isNotBlank()) {
                    val highlightColor = MaterialTheme.colorScheme.tertiary
                    val linkColor = MaterialTheme.colorScheme.primary
                    val annotated = remember(msg.message, highlight, linkColor) {
                        (if (highlight.isBlank()) buildAnnotatedString { append(msg.message) }
                        else buildAnnotatedString {
                            var start = 0
                            val lower = msg.message.lowercase()
                            val term  = highlight.lowercase()
                            while (true) {
                                val idx = lower.indexOf(term, start)
                                if (idx < 0) { append(msg.message.substring(start)); break }
                                append(msg.message.substring(start, idx))
                                withStyle(SpanStyle(
                                    background = highlightColor.copy(alpha = 0.35f),
                                    color      = highlightColor,
                                )) { append(msg.message.substring(idx, idx + term.length)) }
                                start = idx + term.length
                            }
                        }).withLinks(linkColor)
                    }
                    SelectionContainer {
                        Text(text = annotated, style = MaterialTheme.typography.bodyMedium, color = textColor)
                    }
                }

                // Dateianhang
                if (msg.attachmentName != null) {
                    if (isImageFile(msg.attachmentName)) {
                        val bitmap by produceState<ImageBitmap?>(null, msg.id) {
                            value = downloadAttachment(msg.id)?.let { bytes ->
                                if (!msg.isOwn) ChatGallery.saveReceivedOnce(msg.id, bytes, msg.attachmentName)
                                bytes.decodeImageBitmap()
                            }
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap             = bitmap!!,
                                contentDescription = msg.attachmentName,
                                contentScale       = ContentScale.Crop,
                                modifier           = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onImageTap(bitmap!!) },
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(100.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.4f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                    } else {
                        Surface(
                            shape    = RoundedCornerShape(8.dp),
                            color    = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            modifier = Modifier
                                .clickable { onOpenAttachment(msg.attachmentName) }
                                .fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment     = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector        = attachmentIcon(msg.attachmentName),
                                    contentDescription = null,
                                    modifier           = Modifier.size(20.dp),
                                    tint               = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text     = msg.attachmentName,
                                    style    = MaterialTheme.typography.bodySmall,
                                    color    = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector        = Icons.Default.Download,
                                    contentDescription = "Herunterladen",
                                    modifier           = Modifier.size(16.dp),
                                    tint               = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier              = Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    if (msg.isEncrypted && !msg.decryptFailed) {
                        Icon(
                            imageVector        = Icons.Default.Lock,
                            contentDescription = "Ende-zu-Ende verschlüsselt",
                            modifier           = Modifier.size(10.dp),
                            tint               = textColor.copy(alpha = 0.5f),
                        )
                    }
                    Text(
                        text     = deDate(msg.createdAt),
                        fontSize = 10.sp,
                        color    = textColor.copy(alpha = 0.6f),
                    )
                    if (msg.isOwn) {
                        val (statusIcon, statusTint) = if (msg.status >= 2)
                            Icons.Default.DoneAll to Color(0xFF0288D1)
                        else
                            Icons.Default.Done to textColor.copy(alpha = 0.5f)
                        Icon(
                            imageVector        = statusIcon,
                            contentDescription = null,
                            modifier           = Modifier.size(14.dp),
                            tint               = statusTint,
                        )
                    }
                }
            }
        }
    }
}

private fun isImageFile(name: String): Boolean =
    name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")

/** Empfangene Bilder/Videos landen automatisch einmal in der Galerie (wie bei WhatsApp). */
private object ChatGallery {
    private val prefs by lazy { sharedPreferences("chat_gallery") }

    suspend fun saveReceivedOnce(messageId: Int, bytes: ByteArray, fileName: String) {
        if (!isGalleryMedia(fileName) || prefs.getBoolean("m_$messageId", false)) return
        if (saveToGallery(bytes, fileName, guessMimeType(fileName))) prefs.edit().putBoolean("m_$messageId", true).apply()
    }
}

@Composable
private fun FullscreenImageDialog(bitmap: ImageBitmap, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties       = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier         = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap             = bitmap,
                contentDescription = null,
                contentScale       = ContentScale.Fit,
                modifier           = Modifier.fillMaxWidth(),
            )
            IconButton(
                onClick  = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            ) {
                Icon(
                    imageVector        = Icons.Default.Close,
                    contentDescription = "Schließen",
                    tint               = Color.White,
                )
            }
        }
    }
}

private fun attachmentIcon(name: String) = when (name.substringAfterLast('.').lowercase()) {
    "pdf"                       -> Icons.Default.PictureAsPdf
    "jpg", "jpeg", "png", "gif",
    "webp", "bmp", "heic"       -> Icons.Default.Image
    "mp4", "mov", "avi", "mkv"  -> Icons.Default.VideoFile
    "mp3", "m4a", "aac", "wav", "ogg" -> Icons.Default.AudioFile
    "doc", "docx", "odt"        -> Icons.Default.Description
    "xls", "xlsx", "ods"        -> Icons.Default.TableChart
    "zip", "rar", "7z", "tar"   -> Icons.Default.FolderZip
    else                        -> Icons.Default.AttachFile
}

@Composable
private fun EmojiPickerPanel(onEmojiSelected: (String) -> Unit) {
    var selectedCategory by remember { mutableStateOf(0) }
    Column(
        Modifier
            .fillMaxWidth()
            .height(260.dp)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        ScrollableTabRow(
            selectedTabIndex = selectedCategory,
            edgePadding      = 0.dp,
            divider          = {},
            containerColor   = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            EMOJI_CATEGORIES.forEachIndexed { index, cat ->
                Tab(
                    selected = selectedCategory == index,
                    onClick  = { selectedCategory = index },
                    modifier = Modifier.size(44.dp),
                ) {
                    Text(cat.icon, fontSize = 20.sp)
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        LazyVerticalGrid(
            columns        = GridCells.Fixed(8),
            contentPadding = PaddingValues(4.dp),
            modifier       = Modifier.fillMaxSize(),
        ) {
            gridItems(EMOJI_CATEGORIES[selectedCategory].emojis.filter { it.isNotBlank() }) { emoji ->
                Box(
                    modifier         = Modifier.aspectRatio(1f).clickable { onEmojiSelected(emoji) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(emoji, fontSize = 22.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

// ── Gruppeninfo-Sheet ─────────────────────────────────────────────────────────

private suspend fun loadGroupPictureBitmap(chatId: Int): ImageBitmap? =
    try {
        SmhHttp.detached {
            val response = SmhHttp.client.get("$BASE_URL/smh-app/verein/chat/group/picture?chatId=$chatId")
            if (response.status.value == 200) response.readRawBytes() else null
        }?.decodeImageBitmap()
    } catch (_: Exception) { null }

/** Mitglieder eines Gruppenchats ansehen (ohne Bearbeiten). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupMembersSheet(chatId: Int, chatLevel: ChatLevel, onDismiss: () -> Unit) {
    var members by remember { mutableStateOf<List<GroupMember>?>(null) }
    LaunchedEffect(chatId) { members = loadGroupMembers(chatId, chatLevel) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            val list = members
            Text(if (list == null) "Mitglieder" else "Mitglieder (${list.size})", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            when {
                list == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                list.isEmpty() -> Text("Mitgliederliste nicht verfügbar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    items(list, key = { it.userId }) { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(m.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (m.isCreator) Text("Gruppenersteller", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupInfoSheet(
    chatId: Int,
    myUserId: Int,
    creatorUserId: Int,
    chatLevel: ChatLevel = ChatLevel.VEREIN,
    loadOrgCandidates: (suspend () -> List<Pair<Int, String>>)? = null,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var members        by remember { mutableStateOf<List<GroupMember>>(emptyList()) }
    var loadingMembers by remember { mutableStateOf(true) }
    var showAddDialog  by remember { mutableStateOf(false) }
    var mitgliederAll  by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var loadingAll     by remember { mutableStateOf(false) }
    var addDialogTab   by remember { mutableStateOf(0) } // 0 = eigene Ebene, 1 = Adressbuch
    var groupPicture   by remember { mutableStateOf<ImageBitmap?>(null) }
    var uploadingPic   by remember { mutableStateOf(false) }
    val isCreator = myUserId == creatorUserId

    var showPicSourceMenu  by remember { mutableStateOf(false) }

    fun onGroupPicSelected(image: PickedImage) {
        uploadingPic = true
        scope.launch {
            val ok = uploadGroupPicture(chatId, image)
            if (ok) groupPicture = loadGroupPictureBitmap(chatId)
            uploadingPic = false
            chatAvatarCache.keys.filter { it.contains("chatId=$chatId") }.forEach { chatAvatarCache.remove(it) }
        }
    }

    val groupPicPicker = rememberImagePicker { onGroupPicSelected(it) }

    fun reloadMembers() {
        scope.launch {
            loadingMembers = true
            members = loadGroupMembers(chatId, chatLevel)
            loadingMembers = false
        }
    }
    LaunchedEffect(chatId) {
        reloadMembers()
        groupPicture = loadGroupPictureBitmap(chatId)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Gruppenbild oben zentriert
            Box(
                modifier        = Modifier
                    .size(84.dp)
                    .then(if (isCreator) Modifier.clickable { showPicSourceMenu = true } else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                DropdownMenu(
                    expanded        = showPicSourceMenu,
                    onDismissRequest = { showPicSourceMenu = false },
                ) {
                    DropdownMenuItem(
                        text         = { Text("Galerie") },
                        leadingIcon  = { Icon(Icons.Default.Photo, contentDescription = null) },
                        onClick      = { showPicSourceMenu = false; groupPicPicker.pickFromGallery() },
                    )
                    DropdownMenuItem(
                        text         = { Text("Kamera") },
                        leadingIcon  = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                        onClick      = { showPicSourceMenu = false; groupPicPicker.takePhoto() },
                    )
                    if (groupPicture != null) {
                        DropdownMenuItem(
                            text        = { Text("Bild entfernen", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick     = {
                                showPicSourceMenu = false
                                uploadingPic = true
                                scope.launch {
                                    val ok = deleteGroupPicture(chatId)
                                    if (ok) {
                                        groupPicture = null
                                        chatAvatarCache.keys.filter { it.contains("chatId=$chatId") }.forEach { chatAvatarCache.remove(it) }
                                    }
                                    uploadingPic = false
                                }
                            },
                        )
                    }
                }
                if (groupPicture != null) {
                    Image(
                        bitmap             = groupPicture!!,
                        contentDescription = "Gruppenbild",
                        contentScale       = ContentScale.Crop,
                        modifier           = Modifier
                            .size(84.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape),
                    )
                } else {
                    Surface(
                        shape    = androidx.compose.foundation.shape.CircleShape,
                        color    = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(84.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Groups, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(42.dp))
                        }
                    }
                }
                if (uploadingPic) {
                    CircularProgressIndicator(modifier = Modifier.size(84.dp))
                }
                if (isCreator) {
                    Box(
                        modifier         = Modifier
                            .align(Alignment.BottomEnd)
                            .size(28.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Bild ändern",
                            tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically,
            ) {
                Text("Gruppenmitglieder", style = MaterialTheme.typography.titleMedium)
                if (isCreator) {
                    TextButton(onClick = {
                        loadingAll = true
                        addDialogTab = 0
                        showAddDialog = true
                        scope.launch {
                            mitgliederAll = loadOrgCandidates?.invoke() ?: emptyList()
                            loadingAll = false
                        }
                    }) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Hinzufügen")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (loadingMembers) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            } else {
                members.forEach { m ->
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.bodyMedium)
                            if (m.isCreator) Text(
                                "Gruppenersteller",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (isCreator && !m.isCreator) {
                            IconButton(onClick = {
                                scope.launch {
                                    manageGroupMember(chatId, "remove", m.userId, chatLevel)
                                    reloadMembers()
                                }
                            }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    Icons.Default.PersonRemove,
                                    contentDescription = "Entfernen",
                                    tint     = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    if (showAddDialog) {
        val currentMemberIds = members.map { it.userId }.toSet()
        val addableMembers = mitgliederAll.filter { it.first !in currentMemberIds }

        fun addMember(userId: Int) {
            showAddDialog = false
            scope.launch {
                manageGroupMember(chatId, "add", userId, chatLevel)
                reloadMembers()
            }
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title   = { Text("Mitglied hinzufügen") },
            text    = {
                Column(Modifier.heightIn(max = 420.dp)) {
                    TabRow(selectedTabIndex = addDialogTab) {
                        Tab(selected = addDialogTab == 0, onClick = { addDialogTab = 0 },
                            text = { Text("Eigene Ebene") })
                        Tab(selected = addDialogTab == 1, onClick = { addDialogTab = 1 },
                            text = { Text("Adressbuch") })
                    }
                    if (addDialogTab == 0) {
                        if (loadingAll) {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else if (addableMembers.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text("Alle erreichbaren Mitglieder sind bereits in der Gruppe.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            LazyColumn(
                                modifier            = Modifier.heightIn(max = 360.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                items(addableMembers, key = { it.first }) { (userId, name) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { addMember(userId) }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment     = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(Icons.Default.Person, contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(name, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    } else {
                        AdressbuchSearchList(modifier = Modifier.heightIn(max = 360.dp)) { eintrag ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = eintrag.userId !in currentMemberIds) { addMember(eintrag.userId) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment     = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.weight(1f)) {
                                    Text(eintrag.name, style = MaterialTheme.typography.bodyMedium)
                                    if (eintrag.imkerverein.isNotBlank()) Text(
                                        eintrag.imkerverein, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (eintrag.userId in currentMemberIds) Text(
                                    "Bereits Mitglied", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddDialog = false }) { Text("Schließen") } },
        )
    }
}
