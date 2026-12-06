package de.sags_mit_honig.shared.e2e

import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import kotlinx.browser.localStorage
import kotlin.io.encoding.Base64

/**
 * SignalEngine im Browser: Kryptografie in der Rust-Engine (libsignal 0.82.0 als WebAssembly),
 * Zustand nach jeder Änderung im localStorage („smh_e2e_state_<userId>“), Klartext-Cache
 * je Nachricht („smh_e2e_plain_<userId>_<messageId>“).
 */
class WebSignalEngine(private val userId: Int) : SignalEngine {
    private val stateKey = "smh_e2e_state_$userId"
    private val plainPrefix = "smh_e2e_plain_${userId}_"
    private val e: JsAny = guarded { jsNewEngine(localStorage.getItem(stateKey) ?: "") }

    private fun save() = localStorage.setItem(stateKey, guarded { jsExportState(e) })
    private fun <T> changing(block: () -> T): T = guarded(block).also { save() }
    private fun b64(bytes: ByteArray) = Base64.encode(bytes)
    private fun bytes(b64: String) = Base64.decode(b64)

    override fun hasIdentity(): Boolean = guarded { jsHasIdentity(e) }
    override fun createIdentity() = changing { jsCreateIdentity(e) }
    override fun registrationId(): Int = guarded { jsRegistrationId(e) }
    override fun identityPublicKey(): ByteArray = guarded { bytes(jsIdentityPublicKey(e)) }

    private fun signed(json: String) = JSONObject(json).let {
        SignedPreKeyPublic(it.optInt("id"), bytes(it.optString("publicKey")), bytes(it.optString("signature")), it.optLong("timestamp"))
    }
    override fun currentSignedPreKey(): SignedPreKeyPublic? = guarded { jsCurrentSignedPreKey(e) }.ifBlank { null }?.let(::signed)
    override fun rotateSignedPreKey(): SignedPreKeyPublic = changing { signed(jsRotateSignedPreKey(e)) }
    override fun kyberPreKey(): KyberPreKeyPublic = guarded { JSONObject(jsKyberPreKey(e)) }.let {
        KyberPreKeyPublic(it.optInt("id"), bytes(it.optString("publicKey")), bytes(it.optString("signature")))
    }
    override fun generateOneTimePreKeys(count: Int): List<OneTimePreKeyPublic> = changing {
        val arr = JSONArray(jsGenerateOneTimePreKeys(e, count))
        (0 until arr.length()).map { i -> arr.getJSONObject(i).let { OneTimePreKeyPublic(it.optInt("id"), bytes(it.optString("publicKey"))) } }
    }

    override fun hasSession(userId: Int, deviceId: Int): Boolean = guarded { jsHasSession(e, userId, deviceId) }
    override fun remoteIdentity(userId: Int, deviceId: Int): ByteArray? = guarded { jsRemoteIdentity(e, userId, deviceId) }.ifBlank { null }?.let(::bytes)
    override fun deleteSession(userId: Int, deviceId: Int) = changing { jsDeleteSession(e, userId, deviceId) }

    override fun processBundle(bundle: PreKeyBundleData) = changing {
        val json = JSONObject()
            .put("userId", bundle.userId).put("deviceId", bundle.deviceId).put("registrationId", bundle.registrationId)
            .put("identityKey", b64(bundle.identityKey))
            .put("signedPreKeyId", bundle.signedPreKeyId).put("signedPreKey", b64(bundle.signedPreKey))
            .put("signedPreKeySignature", b64(bundle.signedPreKeySignature))
            .put("kyberPreKeyId", bundle.kyberPreKeyId).put("kyberPreKey", b64(bundle.kyberPreKey))
            .put("kyberPreKeySignature", b64(bundle.kyberPreKeySignature))
        bundle.oneTimePreKeyId?.let { json.put("oneTimePreKeyId", it) }
        bundle.oneTimePreKey?.let { json.put("oneTimePreKey", b64(it)) }
        jsProcessBundle(e, json.toString())
    }

    override fun encrypt(userId: Int, deviceId: Int, plaintext: ByteArray): CipherMessage = changing {
        JSONObject(jsEncrypt(e, userId, deviceId, b64(plaintext))).let { CipherMessage(it.optInt("type"), bytes(it.optString("body"))) }
    }
    override fun decrypt(userId: Int, deviceId: Int, type: Int, body: ByteArray): ByteArray = changing {
        bytes(jsDecrypt(e, userId, deviceId, type, b64(body)))
    }

    override fun createSenderKeyDistribution(myUserId: Int, myDeviceId: Int, distributionId: String): ByteArray = changing {
        bytes(jsCreateSkdm(e, myUserId, myDeviceId, distributionId))
    }
    override fun processSenderKeyDistribution(senderUserId: Int, senderDeviceId: Int, skdm: ByteArray) = changing {
        jsProcessSkdm(e, senderUserId, senderDeviceId, b64(skdm))
    }
    override fun groupEncrypt(myUserId: Int, myDeviceId: Int, distributionId: String, plaintext: ByteArray): ByteArray = changing {
        bytes(jsGroupEncrypt(e, myUserId, myDeviceId, distributionId, b64(plaintext)))
    }
    override fun groupDecrypt(senderUserId: Int, senderDeviceId: Int, body: ByteArray): ByteArray = changing {
        bytes(jsGroupDecrypt(e, senderUserId, senderDeviceId, b64(body)))
    }

    // ── Klartext-Cache ──
    override fun cachedPlaintext(messageId: Int): String? = localStorage.getItem(plainPrefix + messageId)
    override fun putCachedPlaintext(messageId: Int, plaintext: String) = localStorage.setItem(plainPrefix + messageId, plaintext)
    override fun allCachedPlaintexts(): List<Pair<Int, String>> =
        (0 until localStorage.length).mapNotNull { localStorage.key(it) }
            .filter { it.startsWith(plainPrefix) }
            .mapNotNull { k -> k.removePrefix(plainPrefix).toIntOrNull()?.let { id -> id to (localStorage.getItem(k) ?: "") } }
    override fun putCachedPlaintexts(entries: List<Pair<Int, String>>) = entries.forEach { (id, t) -> putCachedPlaintext(id, t) }
    override fun hasCachedPlaintexts(): Boolean =
        (0 until localStorage.length).any { localStorage.key(it)?.startsWith(plainPrefix) == true }

    companion object {
        /** Beim Start des Web-Moduls aufrufen (sobald die Engine geladen ist, siehe index.html). */
        fun install() {
            SignalEngines.factory = { userId -> if (signalReady()) WebSignalEngine(userId) else null }
        }
    }
}

/** Fehler der Rust-Engine kommen als JsException (kein kotlin.Exception) – in normale Ausnahmen umwandeln. */
@OptIn(ExperimentalWasmJsInterop::class)
internal fun <T> guarded(block: () -> T): T = try {
    block()
} catch (e: JsException) {
    throw IllegalStateException("Signal: " + (e.thrownValue?.toString() ?: e.message ?: "unbekannter Fehler"))
}
