package de.sags_mit_honig.shared.e2e

import de.sags_mit_honig.shared.compat.sharedPreferences
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Ein Gerät eines Kontos im E2E-Chat. */
data class DeviceAddress(val userId: Int, val deviceId: Int)

/** Chiffretext einer 1:1-Nachricht für genau ein Gerät. */
class DeviceCipher(val userId: Int, val deviceId: Int, val type: Int, val ciphertextB64: String)

/**
 * Ende-zu-Ende-Verschlüsselung für Direkt- und Gruppenchats über mehrere Geräte
 * (gemeinsam für Android/iOS; Kryptografie über [SignalEngine]).
 *
 *  - Direktchat: Jede Nachricht wird für jedes Gerät des Empfängers und für jedes eigene
 *    andere Gerät einzeln verschlüsselt (Signal-Sitzung pro Geräte-Paar).
 *  - Gruppe: Sender-Key pro Gerät; die Verteilnachricht (SKDM) geht 1:1-verschlüsselt an
 *    jedes Mitglieds-Gerät (auch an die eigenen anderen Geräte).
 */
@OptIn(ExperimentalEncodingApi::class)
object E2EChat {
    private const val BASE = "https://www.sags-mit-honig.de/index.php/smh-app"
    private const val TAG = "E2E_CHAT"

    private val prefs by lazy { sharedPreferences("smh_e2e_groups") }

    private fun engine(userId: Int): SignalEngine =
        SignalEngines.forUser(userId) ?: error("Keine Signal-Engine für diese Plattform")

    private val myDeviceId: Int get() = SmhHttp.e2eDeviceId

    // ── Sitzungen pro Gerät ──────────────────────────────────────────────────

    /** Sitzungen, die ein Empfänger-Gerät wegen Entschlüsselungsfehlern neu haben möchte, verwerfen. */
    private suspend fun applyPendingResets(engine: SignalEngine) {
        val raw = SmhApi.getText("$BASE/keys/pending-resets") ?: return
        val resets = JSONObject(raw).optJSONArray("resets") ?: return
        for (i in 0 until resets.length()) {
            val r = resets.getJSONObject(i)
            logDebug(TAG, "Reset der Sitzung zu ${r.optInt("userId")}/${r.optInt("deviceId")}")
            engine.deleteSession(r.optInt("userId"), r.optInt("deviceId"))
        }
    }

    /**
     * Gleicht die Sitzungen zu allen aktiven Geräten von [userId] mit dem Server ab:
     * veraltete Identitäten (Neuinstallation) verwerfen, fehlende Sitzungen aus Bundles
     * aufbauen. Liefert die Geräte mit nutzbarer Sitzung und die neu aufgebauten.
     */
    private suspend fun ensureSessions(engine: SignalEngine, userId: Int): Pair<List<Int>, Set<Int>> {
        val raw = SmhApi.getText("$BASE/keys/identity/$userId") ?: return emptyList<Int>() to emptySet()
        val devices = JSONObject(raw).optJSONArray("devices") ?: return emptyList<Int>() to emptySet()
        val missing = mutableSetOf<Int>()
        val all = mutableListOf<Int>()
        for (i in 0 until devices.length()) {
            val d = devices.getJSONObject(i)
            val deviceId = d.optInt("deviceId")
            val identity = Base64.decode(d.optString("identityKey"))
            all += deviceId
            if (engine.hasSession(userId, deviceId) &&
                engine.remoteIdentity(userId, deviceId)?.contentEquals(identity) == false
            ) {
                logDebug(TAG, "Identität von $userId/$deviceId geändert → Sitzung neu aufbauen")
                engine.deleteSession(userId, deviceId)
            }
            if (!engine.hasSession(userId, deviceId)) missing += deviceId
        }
        if (missing.isNotEmpty()) {
            val bundleRaw = SmhApi.getText("$BASE/keys/bundle/$userId")
            val bundles = bundleRaw?.let { JSONObject(it).optJSONArray("devices") }
            if (bundles != null) for (i in 0 until bundles.length()) {
                val b = bundles.getJSONObject(i)
                val deviceId = b.optInt("deviceId")
                if (deviceId !in missing) continue
                try {
                    engine.processBundle(parseBundle(userId, b))
                } catch (e: Exception) {
                    logError(TAG, "Sitzungsaufbau zu $userId/$deviceId fehlgeschlagen", e)
                }
            }
        }
        return all.filter { engine.hasSession(userId, it) } to missing.filter { engine.hasSession(userId, it) }.toSet()
    }

    private fun parseBundle(userId: Int, b: JSONObject): PreKeyBundleData {
        val otpk = b.optJSONObject("oneTimePreKey")
        return PreKeyBundleData(
            userId                = userId,
            deviceId              = b.optInt("deviceId"),
            registrationId        = b.optInt("registrationId"),
            identityKey           = Base64.decode(b.optString("identityKey")),
            signedPreKeyId        = b.optInt("signedPreKeyId"),
            signedPreKey          = Base64.decode(b.optString("signedPreKey")),
            signedPreKeySignature = Base64.decode(b.optString("signedPreKeySig")),
            kyberPreKeyId         = b.optInt("kyberPreKeyId"),
            kyberPreKey           = Base64.decode(b.optString("kyberPreKey")),
            kyberPreKeySignature  = Base64.decode(b.optString("kyberPreKeySig")),
            oneTimePreKeyId       = otpk?.optInt("id"),
            oneTimePreKey         = otpk?.let { Base64.decode(it.optString("key")) },
        )
    }

    // ── Direktchat ───────────────────────────────────────────────────────────

    /**
     * Verschlüsselt [plaintext] für alle Geräte von [recipientUserId] und alle eigenen
     * anderen Geräte. null = der Empfänger hat kein Gerät mit Schlüsseln (Klartext-Fallback
     * nach Rückfrage).
     */
    suspend fun encryptDirect(myUserId: Int, recipientUserId: Int, plaintext: String): List<DeviceCipher>? = try {
        val engine = engine(myUserId)
        applyPendingResets(engine)
        val recipientDevices = ensureSessions(engine, recipientUserId).first
        if (recipientDevices.isEmpty()) {
            logDebug(TAG, "Empfänger $recipientUserId hat keine Geräte mit Schlüsseln")
            null
        } else {
            val ownDevices = ensureSessions(engine, myUserId).first
            val bytes = plaintext.encodeToByteArray()
            (recipientDevices.map { recipientUserId to it } + ownDevices.map { myUserId to it }).map { (u, d) ->
                val msg = engine.encrypt(u, d, bytes)
                DeviceCipher(u, d, msg.type, Base64.encode(msg.body))
            }
        }
    } catch (e: Exception) {
        logError(TAG, "encryptDirect fehlgeschlagen", e)
        null
    }

    /** Entschlüsselt eine 1:1-Nachricht vom Gerät [senderUserId]/[senderDeviceId]. */
    fun decryptDirect(myUserId: Int, senderUserId: Int, senderDeviceId: Int, type: Int, ciphertextB64: String): String? = try {
        engine(myUserId).decrypt(senderUserId, senderDeviceId, type, Base64.decode(ciphertextB64)).decodeToString()
    } catch (e: Exception) {
        logError(TAG, "decryptDirect fehlgeschlagen (von $senderUserId/$senderDeviceId, Typ $type)", e)
        null
    }

    /** Meldet dem Absender-Gerät, dass seine Nachricht hier nicht lesbar war (Sitzung neu aufbauen). */
    suspend fun reportDecryptFailure(senderUserId: Int, senderDeviceId: Int) {
        try {
            SmhApi.postJson("$BASE/keys/report-decrypt-failure",
                JSONObject().put("senderUserId", senderUserId).put("senderDeviceId", senderDeviceId).toString())
        } catch (_: Exception) {}
    }

    // ── Gruppen ──────────────────────────────────────────────────────────────

    @OptIn(ExperimentalUuidApi::class)
    private fun distributionId(myUserId: Int, chatId: Int): String {
        val key = "dist_${myUserId}_${myDeviceId}_$chatId"
        return prefs.getString(key, null) ?: Uuid.random().toString().also { prefs.edit().putString(key, it).apply() }
    }

    private fun sentKey(myUserId: Int, chatId: Int) = "sent_${myUserId}_${myDeviceId}_$chatId"

    private fun sentSet(myUserId: Int, chatId: Int): MutableSet<String> =
        prefs.getString(sentKey(myUserId, chatId), "").orEmpty().split(',').filter { it.isNotBlank() }.toMutableSet()

    private fun saveSentSet(myUserId: Int, chatId: Int, set: Set<String>) =
        prefs.edit().putString(sentKey(myUserId, chatId), set.joinToString(",")).apply()

    /**
     * Verteilt den Sender-Key dieses Geräts für [chatId] an alle Mitglieds-Geräte, die ihn
     * noch nicht haben – 1:1-verschlüsselt. Geräte ohne Schlüssel werden übersprungen
     * (sie können die Nachricht dann nicht lesen). false = Engine/Server nicht verfügbar.
     */
    suspend fun ensureSenderKeyDistributed(chatId: Int, myUserId: Int, memberDevices: List<DeviceAddress>): Boolean = try {
        val engine = engine(myUserId)
        val distId = distributionId(myUserId, chatId)
        val skdm = engine.createSenderKeyDistribution(myUserId, myDeviceId, distId)
        val sent = sentSet(myUserId, chatId)
        applyPendingResets(engine)
        for ((userId, devices) in memberDevices.groupBy { it.userId }) {
            val (withSession, rebuilt) = ensureSessions(engine, userId)
            rebuilt.forEach { sent.remove("$userId:$it") }          // neue Sitzung → Schlüssel erneut schicken
            for (d in devices.map { it.deviceId }) {
                if ("$userId:$d" in sent || d !in withSession) continue
                val msg = engine.encrypt(userId, d, skdm)
                val resp = SmhApi.postJson("$BASE/verein/chat/sender-key", JSONObject()
                    .put("groupId", chatId)
                    .put("recipientUserId", userId)
                    .put("recipientDeviceId", d)
                    .put("distributionId", distId)
                    .put("encryptedPayload", Base64.encode(msg.body))
                    .put("payloadType", msg.type)
                    .put("keyVersion", 1)
                    .toString())
                if (JSONObject(resp.body).optBoolean("success")) sent += "$userId:$d"
            }
        }
        saveSentSet(myUserId, chatId, sent)
        true
    } catch (e: Exception) {
        logError(TAG, "ensureSenderKeyDistributed fehlgeschlagen (Chat $chatId)", e)
        false
    }

    /** Holt die für dieses Gerät bestimmten Sender-Keys der Gruppe ab und übernimmt sie. */
    suspend fun processPendingSenderKeys(chatId: Int, myUserId: Int) {
        try {
            val engine = engine(myUserId)
            val raw = SmhApi.getText("$BASE/verein/chat/sender-keys/$chatId") ?: return
            val list = JSONObject(raw).optJSONArray("distributions") ?: return
            for (i in 0 until list.length()) {
                val d = list.getJSONObject(i)
                val senderUserId = d.optInt("senderUserId")
                val senderDeviceId = d.optInt("senderDeviceId", 1)
                try {
                    val skdm = engine.decrypt(senderUserId, senderDeviceId, d.optInt("payloadType"),
                        Base64.decode(d.optString("encryptedPayload")))
                    engine.processSenderKeyDistribution(senderUserId, senderDeviceId, skdm)
                } catch (e: Exception) {
                    logError(TAG, "Sender-Key von $senderUserId/$senderDeviceId nicht verarbeitbar", e)
                    reportDecryptFailure(senderUserId, senderDeviceId)
                }
            }
        } catch (e: Exception) {
            logError(TAG, "processPendingSenderKeys fehlgeschlagen (Chat $chatId)", e)
        }
    }

    fun encryptGroup(chatId: Int, myUserId: Int, plaintext: String): String? = try {
        Base64.encode(engine(myUserId).groupEncrypt(myUserId, myDeviceId, distributionId(myUserId, chatId), plaintext.encodeToByteArray()))
    } catch (e: Exception) {
        logError(TAG, "encryptGroup fehlgeschlagen (Chat $chatId)", e)
        null
    }

    fun decryptGroup(myUserId: Int, senderUserId: Int, senderDeviceId: Int, ciphertextB64: String): String? = try {
        engine(myUserId).groupDecrypt(senderUserId, senderDeviceId, Base64.decode(ciphertextB64)).decodeToString()
    } catch (e: Exception) {
        logError(TAG, "decryptGroup fehlgeschlagen (von $senderUserId/$senderDeviceId)", e)
        null
    }

    /** Neuer Sender-Key für [chatId] (z. B. nach Austritt eines Mitglieds); wird beim nächsten Senden verteilt. */
    fun rotateSenderKey(chatId: Int, myUserId: Int) {
        prefs.edit()
            .remove("dist_${myUserId}_${myDeviceId}_$chatId")
            .remove(sentKey(myUserId, chatId))
            .apply()
    }

    // ── Klartext-Cache ───────────────────────────────────────────────────────

    fun cachedPlaintext(myUserId: Int, messageId: Int): String? =
        SignalEngines.forUser(myUserId)?.cachedPlaintext(messageId)

    fun putCachedPlaintext(myUserId: Int, messageId: Int, text: String) {
        SignalEngines.forUser(myUserId)?.putCachedPlaintext(messageId, text)
    }
}
