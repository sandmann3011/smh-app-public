package de.sags_mit_honig.shared.e2e

import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Eine geladene Chat-Nachricht (bereits entschlüsselt bzw. mit Platzhalter). */
class LoadedChatMessage(
    val id: Int,
    val senderId: Int,
    val senderDeviceId: Int,
    val senderName: String,
    val text: String,
    val createdAt: String,
    val isOwn: Boolean,
    val attachmentName: String?,
    val attachmentUrl: String?,
    val isEncrypted: Boolean,
    val decryptFailed: Boolean,
    val readStatus: Int,
)

class LoadedChat(
    val messages: List<LoadedChatMessage>,
    val myUserId: Int,
    /** Gruppenchat mit E2E (es gibt Mitglieder mit Schlüsseln). */
    val groupE2E: Boolean,
    /** Aktive Geräte der Gruppenmitglieder ohne dieses Gerät (Ziel der Sender-Keys). */
    val memberDevices: List<DeviceAddress>,
)

enum class ChatSendStatus { SUCCESS, FAILED, NEEDS_PLAINTEXT_CONFIRM }
class ChatSendResult(val status: ChatSendStatus, val messageId: Int = 0)

/**
 * Laden und Senden von Vereins-/Verbandschat-Nachrichten mit Ende-zu-Ende-Verschlüsselung
 * über mehrere Geräte (gemeinsam für Android/iOS).
 */
object ChatTransport {
    private const val BASE = "https://www.sags-mit-honig.de/index.php/smh-app"
    private const val TAG = "E2E_TRANSPORT"

    const val TEXT_ENCRYPTED_PLACEHOLDER = "[Verschlüsselt]"
    const val TEXT_NOT_DECRYPTABLE       = "🔒 [nicht entschlüsselbar]"
    const val TEXT_OTHER_DEVICE          = "🔒 [vor Einrichtung dieses Geräts gesendet]"

    /** Wird aufgerufen, wenn neue Klartexte im lokalen Cache landen (Android: Chat-Sicherung). */
    var onPlaintextCached: (myUserId: Int) -> Unit = {}

    /** Lädt die Rohdaten; null bei Fehler (Fehlerantwort des Servers wird protokolliert). */
    private suspend fun fetch(chatId: Int): JSONObject? {
        val resp = SmhApi.get("$BASE/verein/chat/messages?chatId=$chatId", timeoutMs = 15_000)
        val json = try { JSONObject(resp.body) } catch (_: Exception) { null }
        if (resp.code != 200 || json == null || json.has("error") || !json.has("messages")) {
            logError(TAG, "Chat $chatId laden: HTTP ${resp.code}, Antwort: ${resp.body.take(500)}")
            return null
        }
        return json
    }

    /**
     * Lädt die Nachrichten eines Chats und entschlüsselt sie für dieses Gerät.
     * [direct] = Direktchat (1:1), sonst Gruppe/Broadcast.
     */
    suspend fun load(chatId: Int, direct: Boolean): LoadedChat? = try {
        // Gerät vor dem Laden kennen – der Server liefert die Chiffretexte pro Gerät
        val knownUser = UserSessionState.chatUserId
        if (knownUser > 0 && SmhHttp.e2eDeviceId == 0) E2EKeys.ensureInitialized(knownUser)
        var json = fetch(chatId)
        val myUserId = json?.optInt("myUserId") ?: 0
        if (json != null && myUserId > 0) {
            UserSessionState.chatUserId = myUserId
            val before = SmhHttp.e2eDeviceId
            val device = E2EKeys.ensureInitialized(myUserId)
            // Erstmals registriert bzw. andere Gerätenummer → mit richtiger Nummer neu laden
            if (device > 0 && device != json.optInt("myDeviceId", before)) json = fetch(chatId)
        }
        json?.let { parse(it, chatId, direct) }
    } catch (e: Exception) {
        logError(TAG, "Laden von Chat $chatId fehlgeschlagen", e)
        null
    }

    // Gescheiterte Entschlüsselungen (Nachricht → Zeitpunkt): erst nach einer Minute erneut versuchen,
    // z. B. falls der Gruppenschlüssel inzwischen eingetroffen ist
    private const val RETRY_MS = 60_000L
    private val failedAt = mutableMapOf<Int, Long>()

    @OptIn(kotlin.time.ExperimentalTime::class)
    private fun nowMs() = kotlin.time.Clock.System.now().toEpochMilliseconds()
    private fun recentlyFailed(id: Int) = failedAt[id]?.let { nowMs() - it < RETRY_MS } == true
    /** Merkt den Fehlschlag; liefert immer true (für die Verkettung im when-Zweig). */
    private fun markFailed(id: Int): Boolean { failedAt[id] = nowMs(); return true }

    /** true, wenn die Nachricht vor der Anmeldung dieses Geräts geschickt wurde (beides Serverzeit). */
    private fun sentBeforeThisDevice(myUserId: Int, createdAt: String): Boolean {
        val since = E2EKeys.registeredAt(myUserId) ?: return false
        return createdAt.isNotBlank() && createdAt.replace("T", " ") < since
    }

    /**
     * Ver- und Entschlüsselung laufen nacheinander: Ein Chiffretext lässt sich nur einmal
     * entschlüsseln. Laden zwei Vorgänge gleichzeitig (z. B. Öffnen über eine Push-Mitteilung),
     * scheitert sonst der zweite und zeigt „nicht entschlüsselbar“, obwohl der erste es geschafft hat.
     */
    private val cryptoLock = Mutex()

    private suspend fun parse(json: JSONObject, chatId: Int, direct: Boolean): LoadedChat =
        cryptoLock.withLock { parseLocked(json, chatId, direct) }

    private suspend fun parseLocked(json: JSONObject, chatId: Int, direct: Boolean): LoadedChat {
        val myUserId = json.optInt("myUserId")
        val myDeviceId = json.optInt("myDeviceId", SmhHttp.e2eDeviceId)
        val memberUserIds = json.optJSONArray("memberUserIds")
        val memberDevicesArr = json.optJSONArray("memberDevices")
        val memberDevices = (0 until (memberDevicesArr?.length() ?: 0)).map {
            val o = memberDevicesArr!!.getJSONObject(it)
            DeviceAddress(o.optInt("userId"), o.optInt("deviceId"))
        }
        if (!direct && myUserId > 0) E2EChat.processPendingSenderKeys(chatId, myUserId)

        var newPlaintexts = false
        val arr = json.optJSONArray("messages")
        val messages = (0 until (arr?.length() ?: 0)).map { i ->
            val o = arr!!.getJSONObject(i)
            val id = o.optInt("id")
            val senderId = o.optInt("senderId")
            val senderDeviceId = o.optInt("senderDeviceId", 1)
            val raw = o.optString("message")
            val ciphertext = if (o.isNull("ciphertext")) null else o.optString("ciphertext").ifBlank { null }
            val type = if (o.isNull("messageType")) null else o.optInt("messageType")
            val ownThisDevice = senderId == myUserId && senderDeviceId == myDeviceId

            var text = raw
            var encrypted = false
            var failed = false
            val cached = if (myUserId > 0) E2EChat.cachedPlaintext(myUserId, id) else null
            when {
                cached != null -> { text = cached; encrypted = raw == TEXT_ENCRYPTED_PLACEHOLDER }
                ciphertext != null && type != null && !ownThisDevice && recentlyFailed(id) -> {
                    // Kürzlich gescheitert: nicht bei jedem Neuladen erneut versuchen
                    encrypted = true
                    if (!direct && sentBeforeThisDevice(myUserId, o.optString("createdAt"))) text = TEXT_OTHER_DEVICE
                    else { failed = true; text = TEXT_NOT_DECRYPTABLE }
                }
                ciphertext != null && type != null && !ownThisDevice -> {
                    encrypted = true
                    // Jeder Chiffretext darf nur EINMAL entschlüsselt werden (Ratchet) –
                    // deshalb wird das Ergebnis sofort gecacht.
                    // Gruppe/Direkt am Chattyp unterscheiden – die Typ-Nummern überschneiden sich
                    // (libsignal: 2 = Whisper, 3 = PreKey; Gruppen-Sender-Key wird als 3 abgelegt)
                    val decrypted = if (!direct) {
                        E2EChat.decryptGroup(myUserId, senderId, senderDeviceId, ciphertext)
                    } else {
                        E2EChat.decryptDirect(myUserId, senderId, senderDeviceId, type, ciphertext)
                    }
                    if (decrypted != null) {
                        E2EChat.putCachedPlaintext(myUserId, id, decrypted)
                        newPlaintexts = true
                        text = decrypted
                    } else if (markFailed(id) && !direct && sentBeforeThisDevice(myUserId, o.optString("createdAt"))) {
                        // Gruppen-Schlüssel gab es für dieses Gerät damals noch nicht
                        text = TEXT_OTHER_DEVICE
                    } else {
                        failed = true
                        text = TEXT_NOT_DECRYPTABLE
                        if (direct) E2EChat.reportDecryptFailure(senderId, senderDeviceId)
                    }
                }
                raw == TEXT_ENCRYPTED_PLACEHOLDER -> {
                    encrypted = true
                    // Verschlüsselt, aber nicht für dieses Gerät (vor seiner Einrichtung gesendet)
                    if (o.optBoolean("notForThisDevice")) text = TEXT_OTHER_DEVICE
                }
            }
            LoadedChatMessage(
                id             = id,
                senderId       = senderId,
                senderDeviceId = senderDeviceId,
                senderName     = o.optString("senderName"),
                text           = text,
                createdAt      = o.optString("createdAt").take(16).replace("T", " "),
                isOwn          = o.optBoolean("isOwn"),
                attachmentName = if (o.isNull("attachmentName")) null else o.optString("attachmentName").ifBlank { null },
                attachmentUrl  = if (o.isNull("attachmentUrl")) null else o.optString("attachmentUrl").ifBlank { null },
                isEncrypted    = encrypted,
                decryptFailed  = failed,
                readStatus     = o.optInt("readStatus", 0),
            )
        }
        if (newPlaintexts) onPlaintextCached(myUserId)
        return LoadedChat(messages, myUserId, (memberUserIds?.length() ?: 0) > 0, memberDevices)
    }

    /**
     * Sendet [text] verschlüsselt. Direktchat: pro Gerät von Empfänger und eigenen anderen
     * Geräten; Gruppe: Sender-Key (vorher an fehlende Mitglieds-Geräte verteilt).
     * Ohne Schlüssel beim Empfänger nur mit [allowPlaintext] als Klartext.
     */
    suspend fun send(
        chatId: Int,
        direct: Boolean,
        recipientUserId: Int,
        myUserId: Int,
        text: String,
        groupE2E: Boolean,
        memberDevices: List<DeviceAddress>,
        allowPlaintext: Boolean,
    ): ChatSendResult = try {
        // Vom Server bestätigte user_id hat Vorrang vor dem Wert beim Öffnen des Bildschirms
        val myUserId = UserSessionState.chatUserId.takeIf { it > 0 } ?: myUserId
        if (myUserId > 0) E2EKeys.ensureInitialized(myUserId)
        val body = JSONObject().put("chatId", chatId)
        var encrypted = false
        if (direct) {
            val ciphers = if (myUserId > 0) cryptoLock.withLock { E2EChat.encryptDirect(myUserId, recipientUserId, text) } else null
            if (ciphers != null) {
                encrypted = true
                body.put("ciphers", ciphers.map {
                    mapOf("userId" to it.userId, "deviceId" to it.deviceId,
                          "ciphertext" to it.ciphertextB64, "messageType" to it.type)
                })
            } else {
                if (!allowPlaintext) return ChatSendResult(ChatSendStatus.NEEDS_PLAINTEXT_CONFIRM)
                body.put("message", text)
            }
        } else {
            val cipher = if (groupE2E && myUserId > 0) cryptoLock.withLock {
                if (E2EChat.ensureSenderKeyDistributed(chatId, myUserId, memberDevices)) E2EChat.encryptGroup(chatId, myUserId, text) else null
            } else null
            if (cipher != null) {
                encrypted = true
                body.put("ciphertext", cipher).put("messageType", 3)
            } else {
                body.put("message", text)
            }
        }
        val resp = SmhApi.postJson("$BASE/verein/chat/messages", body.toString(), timeoutMs = 20_000)
        val json = JSONObject(resp.body)
        val messageId = json.optInt("messageId")
        logDebug(TAG, "Senden Chat $chatId: verschlüsselt=$encrypted, Antwort ${resp.code}, id=$messageId")
        if (json.optBoolean("success")) {
            // Eigenen Klartext lokal merken – der Server bekommt ihn nie zu sehen
            if (encrypted && messageId > 0) {
                E2EChat.putCachedPlaintext(myUserId, messageId, text)
                onPlaintextCached(myUserId)
            }
            ChatSendResult(ChatSendStatus.SUCCESS, messageId)
        } else {
            logError(TAG, "Senden in Chat $chatId abgelehnt: HTTP ${resp.code}, Antwort: ${resp.body.take(500)}")
            ChatSendResult(ChatSendStatus.FAILED)
        }
    } catch (e: Exception) {
        logError(TAG, "Senden in Chat $chatId fehlgeschlagen", e)
        ChatSendResult(ChatSendStatus.FAILED)
    }
}
