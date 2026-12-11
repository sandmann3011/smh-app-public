package de.sags_mit_honig.app.utils

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.sags_mit_honig.shared.net.SmhHttp
import de.sags_mit_honig.shared.net.optBoolean
import de.sags_mit_honig.shared.net.optInt
import de.sags_mit_honig.shared.net.optString
import de.sags_mit_honig.shared.net.parseJsonObject
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.launch

enum class UserRole {
    GUEST, USER, DEALER, ADMIN,
    DIB, LVB, BVB, KVB, OVB,
}

data class VereinInfo(val id: Int, val name: String, val kommunikation: Boolean)

object UserSessionState {
    var hasVereinsZugang      by mutableStateOf(false)
    var hasDealerAccess       by mutableStateOf(false)   // IBAN + erteiltes Lastschriftmandat vorhanden
    var isVereinsMitglied     by mutableStateOf(false)
    var firstName             by mutableStateOf("")
    var lastName              by mutableStateOf("")
    var vereinName            by mutableStateOf("")
    var vereinAntragId        by mutableStateOf(0)
    var chatUserId            by mutableStateOf(0)   // PHP user_id für E2E-Verschlüsselung
    var vereinKommunikation   by mutableStateOf(false)
    var pendingChatId         by mutableStateOf<Int?>(null)
    var pendingDateiId        by mutableStateOf<Int?>(null)
    var pendingKalenderEventId by mutableStateOf<Int?>(null)
    var pendingSupportTicketId by mutableStateOf<Int?>(null)
    var pendingBusinessOrderId by mutableStateOf<Int?>(null)
    var pendingScreen         by mutableStateOf<String?>(null)
    /** Gutschein-Code aus dem QR-Code der Geschenkkarte (Link /gutschein/einloesen/{code}), wartet aufs Einlösen. */
    var pendingGutscheinCode  by mutableStateOf<String?>(null)
    var alleVereine           by mutableStateOf<List<VereinInfo>>(emptyList())
    var isVorstand            by mutableStateOf(false)
    var activeLvbAntragId     by mutableStateOf(0)
    var activeLvbName         by mutableStateOf("")

    /**
     * Setzt sämtliche accountgebundenen Felder zurück. MUSS beim Logout aufgerufen werden:
     * dieses Objekt ist ein prozessweites Singleton und überlebt Logout/Login ohne
     * App-Neustart. Insbesondere chatUserId (die für E2E-Verschlüsselung genutzte echte
     * user_id) blieb bislang nach einem Kontowechsel auf demselben Gerät stehen – dadurch
     * wurde ggf. mit der Identität des VORHERIGEN Accounts weiterverschlüsselt/-gecacht,
     * bis der erste loadMessages()-Aufruf des neuen Accounts sie überschrieben hat.
     */
    /** Aufräumaktionen beim Kontowechsel, die sich hier selbst eintragen. */
    val onReset = mutableListOf<() -> Unit>()

    fun reset() {
        hasVereinsZugang       = false
        hasDealerAccess        = false
        isVereinsMitglied      = false
        firstName              = ""
        lastName               = ""
        vereinName             = ""
        vereinAntragId         = 0
        chatUserId             = 0
        // E2E-Gerätenummer gehört zum Konto – beim Kontowechsel neu ermitteln
        de.sags_mit_honig.shared.net.SmhHttp.e2eDeviceId = 0
        // Bilder gehören zum Konto: eigenes Profilbild neu laden
        de.sags_mit_honig.app.ui.components.clearProfilePictureCache()
        // Weitere kontobezogene Zwischenspeicher (E2E-Prüfung, Chat-Avatare) melden sich selbst an
        onReset.forEach { it() }
        vereinKommunikation    = false
        pendingChatId          = null
        pendingDateiId         = null
        pendingKalenderEventId = null
        pendingSupportTicketId = null
        pendingBusinessOrderId = null
        pendingScreen          = null
        pendingGutscheinCode   = null
        alleVereine            = emptyList()
        isVorstand             = false
        activeLvbAntragId      = 0
        activeLvbName          = ""
    }
}

object UserRoleLoader {

    suspend fun getRole(): UserRole =
        try {
            val response = SmhHttp.detached { SmhHttp.client.get("https://www.sags-mit-honig.de/index.php/user/me") {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            } }
            if (response.status.value != 200) return UserRole.GUEST

            val body = response.bodyAsText()

            val json = parseJsonObject(body)
            json.optInt("id", 0).takeIf { it > 0 }?.let { id ->
                UserSessionState.chatUserId = id
                // Chat-Schlüssel dieses Geräts gleich nach dem Anmelden einrichten bzw. prüfen – nicht erst
                // beim Öffnen eines Chats. Sonst kennen sendende Geräte dieses Gerät noch nicht, und
                // inzwischen eintreffende Nachrichten sind hier nicht lesbar („vor Einrichtung gesendet“).
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
                    try { de.sags_mit_honig.shared.e2e.E2EKeys.ensureInitialized(id) } catch (_: Exception) {}
                }
            }
            UserSessionState.hasVereinsZugang  = json.optBoolean("hasVereinsZugang",  false)
            UserSessionState.hasDealerAccess   = json.optBoolean("hasDealerAccess",   false)
            UserSessionState.isVereinsMitglied = json.optBoolean("isVereinsMitglied", false)
            UserSessionState.firstName         = json.optString("firstname", "")
            UserSessionState.lastName          = json.optString("lastname",  "")
            // Feldname case-insensitiv suchen (Server liefert z.B. "userrights" oder "userRights")
            val roleStr = json.keys
                .firstOrNull { key ->
                    key.equals("userRights", ignoreCase = true) ||
                        key.equals("role", ignoreCase = true)
                }
                ?.let { json.optString(it, "") }
                ?: ""
            when (roleStr.uppercase()) {
                "ADMIN"  -> UserRole.ADMIN
                "DEALER" -> UserRole.DEALER
                "USER"   -> UserRole.USER
                "DIB"    -> UserRole.DIB
                "LVB"    -> UserRole.LVB
                "BVB"    -> UserRole.BVB
                "KVB"    -> UserRole.KVB
                "OVB"    -> UserRole.OVB
                else     -> UserRole.GUEST
            }
        } catch (e: Exception) {
            UserRole.GUEST
        }
}


/**
 * Gutschein-Code aus einem Link: https://www.sags-mit-honig.de/gutschein/einloesen/{code}
 * oder smhapp://gutschein/{code}. Liefert null, wenn der Link kein Gutschein-Link ist.
 */
fun gutscheinCodeAusLink(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val ohneQuery = url.substringBefore('?').substringBefore('#')
    val code = when {
        ohneQuery.contains("/gutschein/einloesen/") -> ohneQuery.substringAfter("/gutschein/einloesen/")
        ohneQuery.startsWith("smhapp://gutschein/") -> ohneQuery.substringAfter("smhapp://gutschein/")
        else -> return null
    }.substringBefore('/')
    val sauber = code.uppercase().filter { it.isLetterOrDigit() || it == '-' }
    return sauber.ifEmpty { null }
}
