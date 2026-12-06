package de.sags_mit_honig.app.ui.screens

import androidx.compose.runtime.Composable
import de.sags_mit_honig.shared.web.LocalPlatformScreens

// ---------------------------------------------------------------------------
// Grenze zum Ende-zu-Ende-verschlüsselten Chat (Signal-Protokoll). Der Chat
// (VereinChatScreen) ist gemeinsam; PlatformScreens.Chat bleibt als Einstieg.
// ---------------------------------------------------------------------------

enum class ChatType { DIRECT, GROUP }

enum class ChatLevel(val urlSegment: String) { VEREIN("verein"), LVB("lvb"), BVB("bvb") }

/** Alles, was zum Öffnen eines Chats nötig ist (wie die Parameter von VereinChatScreen). */
data class ChatParams(
    val chatId: Int,
    val chatTitle: String,
    val chatType: ChatType = ChatType.GROUP,
    val recipientUserId: Int = 0,
    val groupMemberIds: List<Int> = emptyList(),
    val isCustomGroup: Boolean = false,
    val creatorUserId: Int = 0,
    val readOnly: Boolean = false,
    val chatLevel: ChatLevel = ChatLevel.VEREIN,
    val isSystemChat: Boolean = false,
    val loadOrgCandidates: (suspend () -> List<Pair<Int, String>>)? = null,
)

/** Öffnet einen Chat über die Plattform (gleiche Parameter wie Androids VereinChatScreen). */
@Composable
fun PlatformChatScreen(
    chatId: Int,
    chatTitle: String,
    chatType: ChatType = ChatType.GROUP,
    recipientUserId: Int = 0,
    groupMemberIds: List<Int> = emptyList(),
    isCustomGroup: Boolean = false,
    creatorUserId: Int = 0,
    readOnly: Boolean = false,
    chatLevel: ChatLevel = ChatLevel.VEREIN,
    isSystemChat: Boolean = false,
    loadOrgCandidates: (suspend () -> List<Pair<Int, String>>)? = null,
    onBack: () -> Unit,
) = LocalPlatformScreens.current.Chat(
    ChatParams(chatId, chatTitle, chatType, recipientUserId, groupMemberIds, isCustomGroup,
        creatorUserId, readOnly, chatLevel, isSystemChat, loadOrgCandidates),
    onBack,
)

/** Chat-Hooks für Listen und Plattform-Benachrichtigungen. */
object ChatBridge {
    /** Entschlüsselte Vorschau einer Nachricht aus dem lokalen Cache, sonst null. */
    var cachedPlaintext: (myUserId: Int, messageId: Int) -> String? = { userId, messageId ->
        de.sags_mit_honig.shared.e2e.SignalEngines.forUser(userId)?.cachedPlaintext(messageId)
    }

    /** Chat geladen/gelesen: Plattform entfernt die Push-Benachrichtigung dieses Chats (Android). */
    var onChatSeen: (chatId: Int) -> Unit = {}
}
