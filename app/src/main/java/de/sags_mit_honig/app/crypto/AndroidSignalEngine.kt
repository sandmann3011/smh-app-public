package de.sags_mit_honig.app.crypto

import android.content.Context
import de.sags_mit_honig.shared.e2e.CipherMessage
import de.sags_mit_honig.shared.e2e.KyberPreKeyPublic
import de.sags_mit_honig.shared.e2e.OneTimePreKeyPublic
import de.sags_mit_honig.shared.e2e.PreKeyBundleData
import de.sags_mit_honig.shared.e2e.SignalEngine
import de.sags_mit_honig.shared.e2e.SignedPreKeyPublic
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.UsePqRatchet
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.groups.GroupCipher
import org.signal.libsignal.protocol.groups.GroupSessionBuilder
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import java.security.SecureRandom
import java.util.UUID

/**
 * Android-Umsetzung der gemeinsamen [SignalEngine] mit libsignal-android und dem
 * bestehenden Schlüsselspeicher (SmhSignalProtocolStore) – vorhandene Identitäten,
 * Sitzungen und Klartext-Caches bleiben dadurch erhalten.
 */
class AndroidSignalEngine(context: Context, userId: Int) : SignalEngine {

    private val store = E2EKeyManager.getStore(context, userId)

    private fun address(userId: Int, deviceId: Int) = SignalProtocolAddress(userId.toString(), deviceId)

    // ── Eigene Schlüssel ─────────────────────────────────────────────────────

    override fun hasIdentity(): Boolean = store.hasIdentityKeyPair()

    override fun createIdentity() {
        val identity = IdentityKeyPair.generate()
        store.saveIdentityKeyPair(identity)
        store.saveLocalRegistrationId(SecureRandom().nextInt(16380) + 1)
        rotateSignedPreKey()
        val kyberPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val kyberSig  = identity.privateKey.calculateSignature(kyberPair.publicKey.serialize())
        store.storeKyberPreKey(KYBER_ID, KyberPreKeyRecord(KYBER_ID, System.currentTimeMillis(), kyberPair, kyberSig))
    }

    override fun registrationId(): Int = store.localRegistrationId

    override fun identityPublicKey(): ByteArray = store.identityKeyPair.publicKey.serialize()

    override fun currentSignedPreKey(): SignedPreKeyPublic? =
        store.loadSignedPreKeys().maxByOrNull { it.timestamp }?.let {
            SignedPreKeyPublic(it.id, it.keyPair.publicKey.serialize(), it.signature, it.timestamp)
        }

    override fun rotateSignedPreKey(): SignedPreKeyPublic {
        val identity = store.identityKeyPair
        val id       = (store.loadSignedPreKeys().maxOfOrNull { it.id } ?: 0) + 1
        val pair     = ECKeyPair.generate()
        val sig      = identity.privateKey.calculateSignature(pair.publicKey.serialize())
        val now      = System.currentTimeMillis()
        store.storeSignedPreKey(id, SignedPreKeyRecord(id, now, pair, sig))
        return SignedPreKeyPublic(id, pair.publicKey.serialize(), sig, now)
    }

    override fun kyberPreKey(): KyberPreKeyPublic {
        val record = store.loadKyberPreKey(KYBER_ID)
        return KyberPreKeyPublic(record.id, record.keyPair.publicKey.serialize(), record.signature)
    }

    override fun generateOneTimePreKeys(count: Int): List<OneTimePreKeyPublic> {
        val start = (store.getAllPreKeyIds().maxOrNull() ?: 0) + 1
        return (start until start + count).map { id ->
            val pair = ECKeyPair.generate()
            store.storePreKey(id, PreKeyRecord(id, pair))
            OneTimePreKeyPublic(id, pair.publicKey.serialize())
        }
    }

    // ── 1:1-Sitzungen ────────────────────────────────────────────────────────

    override fun hasSession(userId: Int, deviceId: Int): Boolean = store.containsSession(address(userId, deviceId))

    override fun remoteIdentity(userId: Int, deviceId: Int): ByteArray? =
        store.getIdentity(address(userId, deviceId))?.serialize()

    override fun deleteSession(userId: Int, deviceId: Int) = store.deleteSession(address(userId, deviceId))

    override fun processBundle(bundle: PreKeyBundleData) {
        val preKeyBundle = PreKeyBundle(
            bundle.registrationId,
            bundle.deviceId,
            bundle.oneTimePreKeyId ?: PreKeyBundle.NULL_PRE_KEY_ID,
            bundle.oneTimePreKey?.let { ECPublicKey(it, 0) },
            bundle.signedPreKeyId,
            ECPublicKey(bundle.signedPreKey, 0),
            bundle.signedPreKeySignature,
            IdentityKey(bundle.identityKey, 0),
            bundle.kyberPreKeyId,
            KEMPublicKey(bundle.kyberPreKey),
            bundle.kyberPreKeySignature,
        )
        SessionBuilder(store, store, store, store, address(bundle.userId, bundle.deviceId))
            .process(preKeyBundle, UsePqRatchet.YES)
    }

    override fun encrypt(userId: Int, deviceId: Int, plaintext: ByteArray): CipherMessage {
        val msg = SessionCipher(store, store, store, store, store, address(userId, deviceId)).encrypt(plaintext)
        return CipherMessage(msg.type, msg.serialize())
    }

    override fun decrypt(userId: Int, deviceId: Int, type: Int, body: ByteArray): ByteArray {
        val cipher = SessionCipher(store, store, store, store, store, address(userId, deviceId))
        return when (type) {
            CiphertextMessage.PREKEY_TYPE  -> cipher.decrypt(PreKeySignalMessage(body), UsePqRatchet.YES)
            CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(body))
            else -> error("Unbekannter Nachrichtentyp $type")
        }
    }

    // ── Gruppen ──────────────────────────────────────────────────────────────

    override fun createSenderKeyDistribution(myUserId: Int, myDeviceId: Int, distributionId: String): ByteArray =
        GroupSessionBuilder(store).create(address(myUserId, myDeviceId), UUID.fromString(distributionId)).serialize()

    override fun processSenderKeyDistribution(senderUserId: Int, senderDeviceId: Int, skdm: ByteArray) =
        GroupSessionBuilder(store).process(address(senderUserId, senderDeviceId), SenderKeyDistributionMessage(skdm))

    override fun groupEncrypt(myUserId: Int, myDeviceId: Int, distributionId: String, plaintext: ByteArray): ByteArray =
        GroupCipher(store, address(myUserId, myDeviceId)).encrypt(UUID.fromString(distributionId), plaintext).serialize()

    override fun groupDecrypt(senderUserId: Int, senderDeviceId: Int, body: ByteArray): ByteArray =
        GroupCipher(store, address(senderUserId, senderDeviceId)).decrypt(body)

    // ── Klartext-Cache ───────────────────────────────────────────────────────

    override fun cachedPlaintext(messageId: Int): String? = store.getCachedPlaintext(messageId)

    override fun putCachedPlaintext(messageId: Int, plaintext: String) = store.putCachedPlaintext(messageId, plaintext)

    override fun allCachedPlaintexts(): List<Pair<Int, String>> = store.getAllCachedPlaintexts()

    override fun putCachedPlaintexts(entries: List<Pair<Int, String>>) = store.putCachedPlaintextBulk(entries)

    override fun hasCachedPlaintexts(): Boolean = !store.isPlaintextCacheEmpty()

    private companion object {
        const val KYBER_ID = 1   // Last-Resort-Kyber-Key (wird nie verbraucht)
    }
}
