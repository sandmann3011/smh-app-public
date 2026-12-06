package de.sags_mit_honig.app.crypto

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.InvalidKeyIdException
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.groups.state.SenderKeyRecord
import org.signal.libsignal.protocol.groups.state.SenderKeyStore
import org.signal.libsignal.protocol.state.*
import java.util.UUID

/**
 * Implementiert alle Signal-Protocol-Store-Interfaces über
 * – EncryptedSharedPreferences (Identity-KeyPair, RegistrationId)
 * – SQLite via E2EDatabase (PreKeys, Sessions, SenderKeys, bekannte Identitäten)
 *
 * KyberPreKeyStore wird als Stub implementiert (keine PQ-Keys genutzt).
 */
class SmhSignalProtocolStore(context: Context, userId: Int) :
    IdentityKeyStore,
    PreKeyStore,
    SignedPreKeyStore,
    SessionStore,
    KyberPreKeyStore,
    SenderKeyStore {

    companion object {
        private const val PREFS_BASE        = "smh_e2e_identity"
        private const val KEY_IDENTITY     = "identity_key_pair"
        private const val KEY_REG_ID       = "registration_id"
        private const val KEY_KYBER_PREFIX = "kyber_prekey_"
        private const val TRUST_ON_FIRST   = true
    }

    private val db: E2EDatabase = E2EDatabase(context, userId)

    private val encPrefs: SharedPreferences by lazy {
        val prefName = "${PREFS_BASE}_$userId"
        fun build(): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                prefName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
        try { build() } catch (_: Exception) {
            // Keystore-Verifikation fehlgeschlagen (z.B. anderes Signierzertifikat nach
            // Neuinstallation) → korrupte Datei löschen, Keys werden neu generiert.
            context.deleteSharedPreferences(prefName)
            build()
        }
    }

    // ── IdentityKeyStore ──────────────────────────────────────────────────────

    override fun getIdentityKeyPair(): IdentityKeyPair {
        val b64 = encPrefs.getString(KEY_IDENTITY, null)
            ?: error("Identity-KeyPair noch nicht initialisiert – E2EKeyManager.init() aufrufen")
        return IdentityKeyPair(Base64.decode(b64, Base64.NO_WRAP))
    }

    override fun getLocalRegistrationId(): Int =
        encPrefs.getInt(KEY_REG_ID, 0)

    fun saveIdentityKeyPair(pair: IdentityKeyPair) {
        encPrefs.edit()
            .putString(KEY_IDENTITY, Base64.encodeToString(pair.serialize(), Base64.NO_WRAP))
            .apply()
    }

    fun saveLocalRegistrationId(id: Int) {
        encPrefs.edit().putInt(KEY_REG_ID, id).apply()
    }

    fun hasIdentityKeyPair(): Boolean = encPrefs.contains(KEY_IDENTITY)

    override fun saveIdentity(address: SignalProtocolAddress, identityKey: IdentityKey): IdentityKeyStore.IdentityChange {
        val existing = getIdentity(address)
        db.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO identities (address, device_id, key_data) VALUES (?,?,?)",
            arrayOf(address.name, address.deviceId, identityKey.serialize()),
        )
        val changed = existing != null && existing != identityKey
        if (changed) deleteSession(address)
        return if (changed) IdentityKeyStore.IdentityChange.REPLACED_EXISTING
               else IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
    }

    override fun isTrustedIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey,
        direction: IdentityKeyStore.Direction,
    ): Boolean {
        // Trust-on-first-use: unbekannte Identitäten vertrauen, bekannte akzeptieren auch bei
        // Änderung (Schlüsselrotation). saveIdentity() löscht bei Änderung die alte Session.
        return true
    }

    override fun getIdentity(address: SignalProtocolAddress): IdentityKey? {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT key_data FROM identities WHERE address=? AND device_id=?",
            arrayOf(address.name, address.deviceId.toString()),
        )
        return cursor.use {
            if (!it.moveToFirst()) null
            else IdentityKey(it.getBlob(0), 0)
        }
    }

    // ── PreKeyStore ───────────────────────────────────────────────────────────

    override fun loadPreKey(preKeyId: Int): PreKeyRecord {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT record FROM prekeys WHERE prekey_id=?",
            arrayOf(preKeyId.toString()),
        )
        return cursor.use {
            if (!it.moveToFirst()) throw InvalidKeyIdException("Kein PreKey mit ID $preKeyId")
            PreKeyRecord(it.getBlob(0))
        }
    }

    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) {
        db.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO prekeys (prekey_id, record) VALUES (?,?)",
            arrayOf(preKeyId, record.serialize()),
        )
    }

    override fun containsPreKey(preKeyId: Int): Boolean {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT 1 FROM prekeys WHERE prekey_id=?",
            arrayOf(preKeyId.toString()),
        )
        return cursor.use { it.moveToFirst() }
    }

    override fun removePreKey(preKeyId: Int) {
        db.writableDatabase.execSQL(
            "DELETE FROM prekeys WHERE prekey_id=?",
            arrayOf(preKeyId),
        )
    }

    fun getAllPreKeyIds(): List<Int> {
        val cursor = db.readableDatabase.rawQuery("SELECT prekey_id FROM prekeys", null)
        return cursor.use { c ->
            buildList { while (c.moveToNext()) add(c.getInt(0)) }
        }
    }

    // ── SignedPreKeyStore ─────────────────────────────────────────────────────

    override fun loadSignedPreKey(signedPreKeyId: Int): SignedPreKeyRecord {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT record FROM signed_prekeys WHERE prekey_id=?",
            arrayOf(signedPreKeyId.toString()),
        )
        return cursor.use {
            if (!it.moveToFirst()) throw InvalidKeyIdException("Kein SignedPreKey mit ID $signedPreKeyId")
            SignedPreKeyRecord(it.getBlob(0))
        }
    }

    override fun loadSignedPreKeys(): MutableList<SignedPreKeyRecord> {
        val cursor = db.readableDatabase.rawQuery("SELECT record FROM signed_prekeys", null)
        return cursor.use { c ->
            buildList { while (c.moveToNext()) add(SignedPreKeyRecord(c.getBlob(0))) }.toMutableList()
        }
    }

    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord) {
        db.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO signed_prekeys (prekey_id, record) VALUES (?,?)",
            arrayOf(signedPreKeyId, record.serialize()),
        )
    }

    override fun containsSignedPreKey(signedPreKeyId: Int): Boolean {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT 1 FROM signed_prekeys WHERE prekey_id=?",
            arrayOf(signedPreKeyId.toString()),
        )
        return cursor.use { it.moveToFirst() }
    }

    override fun removeSignedPreKey(signedPreKeyId: Int) {
        db.writableDatabase.execSQL(
            "DELETE FROM signed_prekeys WHERE prekey_id=?",
            arrayOf(signedPreKeyId),
        )
    }

    // ── SessionStore ──────────────────────────────────────────────────────────

    override fun loadSession(address: SignalProtocolAddress): SessionRecord {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT record FROM sessions WHERE address=? AND device_id=?",
            arrayOf(address.name, address.deviceId.toString()),
        )
        return cursor.use {
            if (!it.moveToFirst()) SessionRecord()
            else SessionRecord(it.getBlob(0))
        }
    }

    override fun loadExistingSessions(
        addresses: MutableList<SignalProtocolAddress>
    ): MutableList<SessionRecord> {
        return addresses.mapNotNull { addr ->
            val c = db.readableDatabase.rawQuery(
                "SELECT record FROM sessions WHERE address=? AND device_id=?",
                arrayOf(addr.name, addr.deviceId.toString()),
            )
            c.use { if (it.moveToFirst()) SessionRecord(it.getBlob(0)) else null }
        }.toMutableList()
    }

    override fun getSubDeviceSessions(name: String): MutableList<Int> {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT device_id FROM sessions WHERE address=?",
            arrayOf(name),
        )
        return cursor.use { c ->
            buildList { while (c.moveToNext()) add(c.getInt(0)) }.toMutableList()
        }
    }

    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) {
        db.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO sessions (address, device_id, record) VALUES (?,?,?)",
            arrayOf(address.name, address.deviceId, record.serialize()),
        )
    }

    override fun containsSession(address: SignalProtocolAddress): Boolean {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT 1 FROM sessions WHERE address=? AND device_id=?",
            arrayOf(address.name, address.deviceId.toString()),
        )
        return cursor.use { it.moveToFirst() }
    }

    override fun deleteSession(address: SignalProtocolAddress) {
        db.writableDatabase.execSQL(
            "DELETE FROM sessions WHERE address=? AND device_id=?",
            arrayOf<Any>(address.name, address.deviceId),
        )
    }

    override fun deleteAllSessions(name: String) {
        db.writableDatabase.execSQL(
            "DELETE FROM sessions WHERE address=?",
            arrayOf(name),
        )
    }

    fun deleteAllLocalSessions() {
        db.writableDatabase.execSQL("DELETE FROM sessions")
        db.writableDatabase.execSQL("DELETE FROM identities")
        android.util.Log.d("E2E_INIT", "Alle lokalen Sessions und Identitäten gelöscht")
    }

    // ── SenderKeyStore ────────────────────────────────────────────────────────

    override fun storeSenderKey(
        sender: SignalProtocolAddress,
        distributionId: UUID,
        record: SenderKeyRecord,
    ) {
        db.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO sender_keys (address, device_id, distribution_id, record) VALUES (?,?,?,?)",
            arrayOf(sender.name, sender.deviceId, distributionId.toString(), record.serialize()),
        )
    }

    override fun loadSenderKey(
        sender: SignalProtocolAddress,
        distributionId: UUID,
    ): SenderKeyRecord? {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT record FROM sender_keys WHERE address=? AND device_id=? AND distribution_id=?",
            arrayOf(sender.name, sender.deviceId.toString(), distributionId.toString()),
        )
        return cursor.use {
            if (!it.moveToFirst()) null
            else SenderKeyRecord(it.getBlob(0))
        }
    }

    // ── Plaintext-Cache ───────────────────────────────────────────────────────
    // Einmal entschlüsselter Klartext wird lokal gespeichert, damit der Ratchet
    // nicht erneut für dieselbe Nachricht aufgerufen werden muss.

    fun getCachedPlaintext(messageId: Int): String? {
        return try {
            val cursor = db.readableDatabase.rawQuery(
                "SELECT plaintext FROM plaintext_cache WHERE message_id=?",
                arrayOf(messageId.toString()),
            )
            val result = cursor.use { if (it.moveToFirst()) it.getString(0) else null }
            android.util.Log.d("E2E_CACHE", "GET messageId=$messageId → ${if (result != null) "HIT" else "MISS"}")
            result
        } catch (e: Exception) {
            android.util.Log.e("E2E_CACHE", "GET failed messageId=$messageId", e)
            null
        }
    }

    fun putCachedPlaintext(messageId: Int, plaintext: String) {
        try {
            db.writableDatabase.execSQL(
                "INSERT OR REPLACE INTO plaintext_cache (message_id, plaintext) VALUES (?,?)",
                arrayOf<Any>(messageId, plaintext),
            )
            android.util.Log.d("E2E_CACHE", "PUT messageId=$messageId ok")
        } catch (e: Exception) {
            android.util.Log.e("E2E_CACHE", "PUT failed messageId=$messageId", e)
        }
    }

    // ── Für Gerätewechsel-Backup (ChatBackupManager) ───────────────────────────

    /** Alle bisher entschlüsselten Nachrichten dieses Users, für das Backup. */
    fun getAllCachedPlaintexts(): List<Pair<Int, String>> {
        return try {
            db.readableDatabase.rawQuery("SELECT message_id, plaintext FROM plaintext_cache", null).use { c ->
                val out = mutableListOf<Pair<Int, String>>()
                while (c.moveToNext()) out.add(c.getInt(0) to c.getString(1))
                out
            }
        } catch (e: Exception) {
            android.util.Log.e("E2E_CACHE", "getAllCachedPlaintexts failed", e)
            emptyList()
        }
    }

    /** true, wenn auf diesem Gerät noch nie eine Nachricht entschlüsselt/gecacht wurde. */
    fun isPlaintextCacheEmpty(): Boolean {
        return try {
            db.readableDatabase.rawQuery("SELECT 1 FROM plaintext_cache LIMIT 1", null).use { !it.moveToFirst() }
        } catch (e: Exception) {
            true
        }
    }

    /** Setzt beim Wiederherstellen auf einem neuen Gerät alle Einträge in einer Transaktion. */
    fun putCachedPlaintextBulk(entries: List<Pair<Int, String>>) {
        val wdb = db.writableDatabase
        wdb.beginTransaction()
        try {
            for ((messageId, plaintext) in entries) {
                wdb.execSQL(
                    "INSERT OR REPLACE INTO plaintext_cache (message_id, plaintext) VALUES (?,?)",
                    arrayOf<Any>(messageId, plaintext),
                )
            }
            wdb.setTransactionSuccessful()
            android.util.Log.d("E2E_CACHE", "putCachedPlaintextBulk ok, ${entries.size} Einträge")
        } catch (e: Exception) {
            android.util.Log.e("E2E_CACHE", "putCachedPlaintextBulk failed", e)
        } finally {
            wdb.endTransaction()
        }
    }

    // ── KyberPreKeyStore (persistiert in EncryptedSharedPreferences) ──────────

    override fun loadKyberPreKey(kyberPreKeyId: Int): KyberPreKeyRecord {
        val b64 = encPrefs.getString("$KEY_KYBER_PREFIX$kyberPreKeyId", null)
            ?: throw InvalidKeyIdException("Kein KyberPreKey mit ID $kyberPreKeyId")
        return KyberPreKeyRecord(Base64.decode(b64, Base64.NO_WRAP))
    }

    override fun loadKyberPreKeys(): MutableList<KyberPreKeyRecord> {
        return encPrefs.all.entries
            .filter { it.key.startsWith(KEY_KYBER_PREFIX) }
            .mapNotNull { e ->
                try { KyberPreKeyRecord(Base64.decode(e.value as String, Base64.NO_WRAP)) }
                catch (_: Exception) { null }
            }.toMutableList()
    }

    override fun storeKyberPreKey(kyberPreKeyId: Int, record: KyberPreKeyRecord) {
        encPrefs.edit()
            .putString("$KEY_KYBER_PREFIX$kyberPreKeyId",
                Base64.encodeToString(record.serialize(), Base64.NO_WRAP))
            .apply()
    }

    override fun containsKyberPreKey(kyberPreKeyId: Int): Boolean =
        encPrefs.contains("$KEY_KYBER_PREFIX$kyberPreKeyId")

    override fun markKyberPreKeyUsed(kyberPreKeyId: Int) { /* Last-resort key — never consumed */ }
}
