package de.sags_mit_honig.shared.e2e

// ---------------------------------------------------------------------------
// Plattform-Schnittstelle für das Signal-Protokoll (libsignal).
//
// Enthält NUR Kryptografie und den lokalen Schlüsselspeicher eines Kontos auf
// diesem Gerät. Netzwerk, Geräteverwaltung, Fan-out pro Gerät und Gruppen-Logik
// liegen gemeinsam in E2EKeys/E2EChat. Android setzt die Schnittstelle mit
// libsignal-android um, iOS mit LibSignalClient (Swift).
//
// Adressen: Konto = userId (als Name), Gerät = deviceId (1..127).
// ---------------------------------------------------------------------------

/** Öffentlicher Teil des Signed-PreKeys. */
class SignedPreKeyPublic(val id: Int, val publicKey: ByteArray, val signature: ByteArray, val timestamp: Long)

/** Öffentlicher Teil des Kyber-PreKeys (PQXDH, Last-Resort-Key). */
class KyberPreKeyPublic(val id: Int, val publicKey: ByteArray, val signature: ByteArray)

/** Öffentlicher Teil eines One-Time-PreKeys. */
class OneTimePreKeyPublic(val id: Int, val publicKey: ByteArray)

/** PreKey-Bundle eines fremden Geräts (vom Server) für den Sitzungsaufbau. */
class PreKeyBundleData(
    val userId: Int,
    val deviceId: Int,
    val registrationId: Int,
    val identityKey: ByteArray,
    val signedPreKeyId: Int,
    val signedPreKey: ByteArray,
    val signedPreKeySignature: ByteArray,
    val kyberPreKeyId: Int,
    val kyberPreKey: ByteArray,
    val kyberPreKeySignature: ByteArray,
    val oneTimePreKeyId: Int?,
    val oneTimePreKey: ByteArray?,
)

/** Ergebnis einer 1:1-Verschlüsselung; Typ wie libsignal: 2 = Whisper (Folgenachricht), 3 = PreKey (neue Sitzung). */
class CipherMessage(val type: Int, val body: ByteArray)

interface SignalEngine {
    // ── Eigene Schlüssel ─────────────────────────────────────────────────────
    fun hasIdentity(): Boolean
    /** Erzeugt Identität, Registrierungs-ID, Signed-PreKey und Kyber-PreKey. */
    fun createIdentity()
    fun registrationId(): Int
    fun identityPublicKey(): ByteArray
    /** Neuester Signed-PreKey (null nur ohne Identität). */
    fun currentSignedPreKey(): SignedPreKeyPublic?
    fun rotateSignedPreKey(): SignedPreKeyPublic
    fun kyberPreKey(): KyberPreKeyPublic
    /** Erzeugt [count] neue One-Time-PreKeys mit fortlaufenden IDs und speichert sie. */
    fun generateOneTimePreKeys(count: Int): List<OneTimePreKeyPublic>

    // ── 1:1-Sitzungen ────────────────────────────────────────────────────────
    fun hasSession(userId: Int, deviceId: Int): Boolean
    /** Gespeicherte Identität des Gegenübers (null = unbekannt). */
    fun remoteIdentity(userId: Int, deviceId: Int): ByteArray?
    fun deleteSession(userId: Int, deviceId: Int)
    /** Baut eine Sitzung aus einem Bundle auf (X3DH/PQXDH). */
    fun processBundle(bundle: PreKeyBundleData)
    fun encrypt(userId: Int, deviceId: Int, plaintext: ByteArray): CipherMessage
    fun decrypt(userId: Int, deviceId: Int, type: Int, body: ByteArray): ByteArray

    // ── Gruppen (Sender-Keys) ────────────────────────────────────────────────
    /** Erzeugt bzw. liefert die Sender-Key-Verteilnachricht (SKDM) dieses Geräts. */
    fun createSenderKeyDistribution(myUserId: Int, myDeviceId: Int, distributionId: String): ByteArray
    fun processSenderKeyDistribution(senderUserId: Int, senderDeviceId: Int, skdm: ByteArray)
    fun groupEncrypt(myUserId: Int, myDeviceId: Int, distributionId: String, plaintext: ByteArray): ByteArray
    fun groupDecrypt(senderUserId: Int, senderDeviceId: Int, body: ByteArray): ByteArray

    // ── Lokaler Klartext-Cache (entschlüsselte bzw. eigene Nachrichten) ──────
    fun cachedPlaintext(messageId: Int): String?
    fun putCachedPlaintext(messageId: Int, plaintext: String)
    /** Alle gecachten Klartexte (messageId → Text), für die Chat-Sicherung. */
    fun allCachedPlaintexts(): List<Pair<Int, String>>
    fun putCachedPlaintexts(entries: List<Pair<Int, String>>)
    fun hasCachedPlaintexts(): Boolean
}

/** Liefert die Engine eines Kontos; wird von der Plattform beim App-Start gesetzt. */
object SignalEngines {
    /** Liefert die Engine eines Kontos; null = (noch) keine verfügbar (z. B. Browser-Engine lädt). */
    var factory: ((userId: Int) -> SignalEngine?)? = null
    private val engines = mutableMapOf<Int, SignalEngine>()

    /** Engine für [userId] oder null, wenn die Plattform (noch) keine anbietet. */
    fun forUser(userId: Int): SignalEngine? {
        if (userId <= 0) return null
        engines[userId]?.let { return it }
        val created = factory?.invoke(userId) ?: return null
        engines[userId] = created
        return created
    }
}
