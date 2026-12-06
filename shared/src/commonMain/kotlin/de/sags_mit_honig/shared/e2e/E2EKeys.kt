package de.sags_mit_honig.shared.e2e

import de.sags_mit_honig.shared.compat.sharedPreferences
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Schlüssel- und Geräteverwaltung für den Ende-zu-Ende-Chat (gemeinsam für Android/iOS).
 *
 * Jede App-Installation ist im Konto ein eigenes Gerät mit eigener Signal-Identität.
 * Die device_id vergibt der Server bei der Registrierung; sie wird lokal pro Konto
 * gespeichert und mit jeder Anfrage im Header X-SMH-Device-Id mitgeschickt.
 *
 * Bestandsgeräte aus der Zeit vor dem Mehrgeräte-Umbau haben bereits eine Identität,
 * aber noch keine gespeicherte device_id: Sie liefen immer als Gerät 1 und melden sich
 * damit an – der Server bestätigt Gerät 1, wenn die Identität dort passt, sonst vergibt
 * er eine neue Nummer. Bestehende Sitzungen bleiben dabei erhalten.
 */
@OptIn(ExperimentalEncodingApi::class)
object E2EKeys {
    init {
        // Beim Kontowechsel neu prüfen
        de.sags_mit_honig.app.utils.UserSessionState.onReset += { forgetCheck() }
    }

    private const val BASE = "https://www.sags-mit-honig.de/index.php/smh-app"
    private const val TAG = "E2E_KEYS"
    private const val OTPK_BATCH = 100
    private const val OTPK_REFILL_BELOW = 20
    private const val SIGNED_PREKEY_MAX_AGE_MS = 7L * 24 * 3600 * 1000

    private val prefs by lazy { sharedPreferences("smh_e2e_device") }
    private val mutex = Mutex()

    // Letzte vollständige Prüfung (Konto → Zeitpunkt): Der Selbstcheck beim Server läuft
    // höchstens alle 30 Minuten, nicht bei jedem Abruf des Chats.
    private const val RECHECK_MS = 30L * 60 * 1000
    private val lastCheck = mutableMapOf<Int, Long>()

    /** Vergisst die letzte Prüfung (z. B. beim Abmelden), damit neu geprüft wird. */
    fun forgetCheck() = lastCheck.clear()

    @OptIn(ExperimentalTime::class)
    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    /** Stabile Kennung dieser App-Installation. */
    @OptIn(ExperimentalUuidApi::class)
    val installationId: String
        get() = prefs.getString("installation_id", null) ?: Uuid.random().toString().also {
            prefs.edit().putString("installation_id", it).apply()
        }

    /** Gespeicherte device_id dieses Geräts für [userId] (0 = noch keine). */
    fun deviceId(userId: Int): Int = prefs.getInt("device_$userId", 0)

    private fun saveDeviceId(userId: Int, deviceId: Int) {
        prefs.edit().putInt("device_$userId", deviceId).apply()
        SmhHttp.e2eDeviceId = deviceId
    }

    /**
     * Stellt sicher, dass dieses Gerät für [userId] registriert ist, und setzt die
     * device_id für alle weiteren Anfragen. Mehrfach aufrufbar; liefert die device_id
     * oder 0, wenn die Plattform keine Engine hat bzw. der Server nicht erreichbar ist.
     */
    suspend fun ensureInitialized(userId: Int): Int = mutex.withLock {
        val engine = SignalEngines.forUser(userId) ?: return@withLock 0
        // Kürzlich geprüft → nur die gespeicherte Nummer setzen
        val recent = lastCheck[userId]?.let { nowMs() - it < RECHECK_MS } == true
        if (recent && engine.hasIdentity() && deviceId(userId) > 0) {
            SmhHttp.e2eDeviceId = deviceId(userId)
            return@withLock deviceId(userId)
        }
        try {
            if (!engine.hasIdentity()) {
                engine.createIdentity()
                register(userId, engine, requestedDevice = 0, newOneTimePreKeys = OTPK_BATCH)
            } else {
                // Bestandsgerät ohne gespeicherte device_id lief bisher als Gerät 1
                val known = deviceId(userId).takeIf { it > 0 } ?: 1
                SmhHttp.e2eDeviceId = known
                val statusRaw = SmhApi.getText("$BASE/keys/status")
                if (statusRaw == null) {
                    logError(TAG, "keys/status ohne Antwort (userId=$userId, Gerät $known)")
                    return@withLock known
                }
                val status = JSONObject(statusRaw)
                val serverIdentity = status.optString("identityKey")
                val myIdentity = Base64.encode(engine.identityPublicKey())
                when {
                    !status.optBoolean("hasKeys") || serverIdentity != myIdentity -> {
                        logDebug(TAG, "Gerät $known ohne passende Schlüssel auf dem Server → neu registrieren")
                        register(userId, engine, requestedDevice = known, newOneTimePreKeys = OTPK_BATCH)
                    }
                    signedPreKeyTooOld(engine) -> {
                        engine.rotateSignedPreKey()
                        register(userId, engine, requestedDevice = known,
                            newOneTimePreKeys = if (status.optInt("remainingOtpk") < OTPK_REFILL_BELOW) OTPK_BATCH else 0)
                    }
                    status.optInt("remainingOtpk") < OTPK_REFILL_BELOW ->
                        register(userId, engine, requestedDevice = known, newOneTimePreKeys = OTPK_BATCH)
                    else -> saveDeviceId(userId, known)
                }
            }
            lastCheck[userId] = nowMs()
            loadRegisteredAt(userId)
        } catch (e: Exception) {
            logError(TAG, "ensureInitialized fehlgeschlagen (userId=$userId)", e)
        }
        deviceId(userId)
    }

    @OptIn(ExperimentalTime::class)
    private fun signedPreKeyTooOld(engine: SignalEngine): Boolean {
        val spk = engine.currentSignedPreKey() ?: return true
        return Clock.System.now().toEpochMilliseconds() - spk.timestamp > SIGNED_PREKEY_MAX_AGE_MS
    }

    /** Sendet den Schlüsselsatz dieses Geräts; übernimmt die vom Server bestätigte device_id. */
    private suspend fun register(userId: Int, engine: SignalEngine, requestedDevice: Int, newOneTimePreKeys: Int) {
        val spk   = engine.currentSignedPreKey() ?: engine.rotateSignedPreKey()
        val kyber = engine.kyberPreKey()
        val otpks = if (newOneTimePreKeys > 0) engine.generateOneTimePreKeys(newOneTimePreKeys) else emptyList()
        val body = JSONObject()
            .put("deviceId",        requestedDevice)
            .put("installationId",  installationId)
            .put("deviceName",      e2eDeviceName())
            .put("platform",        e2ePlatform)
            .put("registrationId",  engine.registrationId())
            .put("identityKey",     Base64.encode(engine.identityPublicKey()))
            .put("signedPreKeyId",  spk.id)
            .put("signedPreKey",    Base64.encode(spk.publicKey))
            .put("signedPreKeySig", Base64.encode(spk.signature))
            .put("kyberPreKeyId",   kyber.id)
            .put("kyberPreKey",     Base64.encode(kyber.publicKey))
            .put("kyberPreKeySig",  Base64.encode(kyber.signature))
            .put("oneTimePreKeys",  JSONArray().also { arr ->
                otpks.forEach { arr.put(JSONObject().put("id", it.id).put("key", Base64.encode(it.publicKey))) }
            })
        val resp = SmhApi.postJson("$BASE/keys/register", body.toString(), timeoutMs = 20_000)
        val json = JSONObject(resp.body)
        val assigned = json.optInt("deviceId", 0)
        if (!json.optBoolean("success") || assigned <= 0) {
            error("Registrierung abgelehnt (HTTP ${resp.code}): ${json.optString("error")}")
        }
        if (assigned != requestedDevice) logDebug(TAG, "Server vergibt device_id $assigned (angefragt: $requestedDevice)")
        saveDeviceId(userId, assigned)
    }

    /**
     * Zeitpunkt, seit dem dieses Gerät im Konto angemeldet ist (Serverzeit, „JJJJ-MM-TT HH:MM:SS“),
     * oder null, solange unbekannt. Gruppennachrichten davor kann das Gerät nicht entschlüsseln.
     */
    fun registeredAt(userId: Int): String? =
        prefs.getString("registered_${userId}_${deviceId(userId)}", null)

    /** Holt den Anmeldezeitpunkt einmalig aus der Geräteliste des Servers. */
    private suspend fun loadRegisteredAt(userId: Int) {
        val device = deviceId(userId)
        if (device <= 0 || registeredAt(userId) != null) return
        try {
            val arr = JSONObject(SmhApi.getText("$BASE/keys/devices") ?: return).optJSONArray("devices") ?: return
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val at = o.optString("registeredAt")
                if (o.optBoolean("isCurrent") && at.isNotBlank() && at != "null") {
                    prefs.edit().putString("registered_${userId}_$device", at).apply()
                }
            }
        } catch (e: Exception) {
            logError(TAG, "Anmeldezeitpunkt nicht ermittelbar", e)
        }
    }
}
