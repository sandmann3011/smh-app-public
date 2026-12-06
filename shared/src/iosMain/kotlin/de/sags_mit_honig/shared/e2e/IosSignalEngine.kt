package de.sags_mit_honig.shared.e2e

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

// ---------------------------------------------------------------------------
// iOS-Anbindung der SignalEngine: Die Kryptografie liegt in Swift (LibSignalClient,
// iosApp/iosApp/SignalBridge.swift) und wird beim App-Start über [installIosSignalEngine]
// übergeben. Die Brücke tauscht nur NSData und einfache Typen aus; Fehler meldet sie
// über null bzw. einen Fehlertext, damit keine Swift-Fehler über die Sprachgrenze laufen.
// ---------------------------------------------------------------------------

class IosSignedPreKey(val id: Int, val publicKey: NSData, val signature: NSData, val timestamp: Long)
class IosKyberPreKey(val id: Int, val publicKey: NSData, val signature: NSData)
class IosOneTimePreKey(val id: Int, val publicKey: NSData)
class IosCipherMessage(val type: Int, val body: NSData)
class IosPlaintext(val messageId: Int, val text: String)

/** Von Swift umgesetzt; ein Objekt pro Konto. Unit-Operationen liefern null oder einen Fehlertext. */
interface IosSignalBridge {
    fun hasIdentity(): Boolean
    fun createIdentity(): String?
    /** -1 bei Fehler. */
    fun registrationId(): Int
    fun identityPublicKey(): NSData?
    fun currentSignedPreKey(): IosSignedPreKey?
    fun rotateSignedPreKey(): IosSignedPreKey?
    fun kyberPreKey(): IosKyberPreKey?
    fun generateOneTimePreKeys(count: Int): List<IosOneTimePreKey>?

    fun hasSession(userId: Int, deviceId: Int): Boolean
    fun remoteIdentity(userId: Int, deviceId: Int): NSData?
    fun deleteSession(userId: Int, deviceId: Int)
    /** [oneTimePreKeyId] < 0 = Bundle ohne One-Time-PreKey. */
    fun processBundle(
        userId: Int, deviceId: Int, registrationId: Int, identityKey: NSData,
        signedPreKeyId: Int, signedPreKey: NSData, signedPreKeySignature: NSData,
        kyberPreKeyId: Int, kyberPreKey: NSData, kyberPreKeySignature: NSData,
        oneTimePreKeyId: Int, oneTimePreKey: NSData?,
    ): String?
    fun encrypt(userId: Int, deviceId: Int, plaintext: NSData): IosCipherMessage?
    fun decrypt(userId: Int, deviceId: Int, type: Int, body: NSData): NSData?

    fun createSenderKeyDistribution(myUserId: Int, myDeviceId: Int, distributionId: String): NSData?
    fun processSenderKeyDistribution(senderUserId: Int, senderDeviceId: Int, skdm: NSData): String?
    fun groupEncrypt(myUserId: Int, myDeviceId: Int, distributionId: String, plaintext: NSData): NSData?
    fun groupDecrypt(senderUserId: Int, senderDeviceId: Int, body: NSData): NSData?

    fun cachedPlaintext(messageId: Int): String?
    fun putCachedPlaintext(messageId: Int, plaintext: String)
    fun allCachedPlaintexts(): List<IosPlaintext>
    fun putCachedPlaintexts(entries: List<IosPlaintext>)
    fun hasCachedPlaintexts(): Boolean

    /** Text des zuletzt aufgetretenen Fehlers (für Rückgaben null). */
    fun lastError(): String?
}

/** AES-256-GCM aus CryptoKit (für die Chat-Sicherung); Ergebnis bzw. Eingabe = Chiffretext + 16-Byte-Tag. */
interface IosAesGcm {
    fun seal(key: NSData, iv: NSData, plaintext: NSData): NSData?
    fun open(key: NSData, iv: NSData, ciphertext: NSData): NSData?
}

internal var iosAesGcm: IosAesGcm? = null

/** Wird aus Swift beim App-Start aufgerufen: liefert pro Konto eine Brücke und die AES-GCM-Umsetzung. */
fun installIosSignalEngine(factory: (Int) -> IosSignalBridge, aesGcm: IosAesGcm) {
    SignalEngines.factory = { userId -> IosSignalEngine(factory(userId)) }
    iosAesGcm = aesGcm
}

private class IosSignalEngine(private val b: IosSignalBridge) : SignalEngine {

    private fun fail(what: String): Nothing = error("$what fehlgeschlagen: ${b.lastError() ?: "unbekannter Fehler"}")
    private fun check(what: String, result: String?) { if (result != null) error("$what fehlgeschlagen: $result") }

    override fun hasIdentity(): Boolean = b.hasIdentity()
    override fun createIdentity() = check("Identität erzeugen", b.createIdentity())
    override fun registrationId(): Int = b.registrationId().takeIf { it >= 0 } ?: fail("Registrierungs-ID lesen")
    override fun identityPublicKey(): ByteArray = (b.identityPublicKey() ?: fail("Identität lesen")).toByteArray()

    override fun currentSignedPreKey(): SignedPreKeyPublic? = b.currentSignedPreKey()?.toShared()
    override fun rotateSignedPreKey(): SignedPreKeyPublic =
        (b.rotateSignedPreKey() ?: fail("Signed-PreKey erzeugen")).toShared()

    override fun kyberPreKey(): KyberPreKeyPublic {
        val k = b.kyberPreKey() ?: fail("Kyber-PreKey lesen")
        return KyberPreKeyPublic(k.id, k.publicKey.toByteArray(), k.signature.toByteArray())
    }

    override fun generateOneTimePreKeys(count: Int): List<OneTimePreKeyPublic> =
        (b.generateOneTimePreKeys(count) ?: fail("One-Time-PreKeys erzeugen"))
            .map { OneTimePreKeyPublic(it.id, it.publicKey.toByteArray()) }

    override fun hasSession(userId: Int, deviceId: Int): Boolean = b.hasSession(userId, deviceId)
    override fun remoteIdentity(userId: Int, deviceId: Int): ByteArray? = b.remoteIdentity(userId, deviceId)?.toByteArray()
    override fun deleteSession(userId: Int, deviceId: Int) = b.deleteSession(userId, deviceId)

    override fun processBundle(bundle: PreKeyBundleData) = check("Sitzungsaufbau", b.processBundle(
        bundle.userId, bundle.deviceId, bundle.registrationId, bundle.identityKey.toNSData(),
        bundle.signedPreKeyId, bundle.signedPreKey.toNSData(), bundle.signedPreKeySignature.toNSData(),
        bundle.kyberPreKeyId, bundle.kyberPreKey.toNSData(), bundle.kyberPreKeySignature.toNSData(),
        bundle.oneTimePreKeyId ?: -1, bundle.oneTimePreKey?.toNSData(),
    ))

    override fun encrypt(userId: Int, deviceId: Int, plaintext: ByteArray): CipherMessage {
        val m = b.encrypt(userId, deviceId, plaintext.toNSData()) ?: fail("Verschlüsseln")
        return CipherMessage(m.type, m.body.toByteArray())
    }

    override fun decrypt(userId: Int, deviceId: Int, type: Int, body: ByteArray): ByteArray =
        (b.decrypt(userId, deviceId, type, body.toNSData()) ?: fail("Entschlüsseln")).toByteArray()

    override fun createSenderKeyDistribution(myUserId: Int, myDeviceId: Int, distributionId: String): ByteArray =
        (b.createSenderKeyDistribution(myUserId, myDeviceId, distributionId) ?: fail("Sender-Key erzeugen")).toByteArray()

    override fun processSenderKeyDistribution(senderUserId: Int, senderDeviceId: Int, skdm: ByteArray) =
        check("Sender-Key übernehmen", b.processSenderKeyDistribution(senderUserId, senderDeviceId, skdm.toNSData()))

    override fun groupEncrypt(myUserId: Int, myDeviceId: Int, distributionId: String, plaintext: ByteArray): ByteArray =
        (b.groupEncrypt(myUserId, myDeviceId, distributionId, plaintext.toNSData()) ?: fail("Gruppe verschlüsseln")).toByteArray()

    override fun groupDecrypt(senderUserId: Int, senderDeviceId: Int, body: ByteArray): ByteArray =
        (b.groupDecrypt(senderUserId, senderDeviceId, body.toNSData()) ?: fail("Gruppe entschlüsseln")).toByteArray()

    override fun cachedPlaintext(messageId: Int): String? = b.cachedPlaintext(messageId)
    override fun putCachedPlaintext(messageId: Int, plaintext: String) = b.putCachedPlaintext(messageId, plaintext)
    override fun allCachedPlaintexts(): List<Pair<Int, String>> = b.allCachedPlaintexts().map { it.messageId to it.text }
    override fun putCachedPlaintexts(entries: List<Pair<Int, String>>) =
        b.putCachedPlaintexts(entries.map { IosPlaintext(it.first, it.second) })
    override fun hasCachedPlaintexts(): Boolean = b.hasCachedPlaintexts()

    private fun IosSignedPreKey.toShared() =
        SignedPreKeyPublic(id, publicKey.toByteArray(), signature.toByteArray(), timestamp)
}

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
