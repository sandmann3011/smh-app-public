package de.sags_mit_honig.shared.e2e

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.auth.istGeraeteToken
import de.sags_mit_honig.shared.compat.sharedPreferences
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import de.sags_mit_honig.shared.net.requestDispatcher
import io.ktor.client.request.delete
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64

/**
 * Gerätewechsel-Sicherung des Vereinschat-Verlaufs (Android und iOS).
 *
 * Wegen Forward Secrecy kann ein neues Gerät alte Chiffretexte nicht entschlüsseln. Darum wird
 * der bereits entschlüsselte Klartext-Cache (messageId → Text) clientseitig mit einem aus dem
 * Konto-Passwort abgeleiteten Schlüssel verschlüsselt und auf dem Server hinterlegt – der Server
 * sieht nie Klartext. Anhänge gehören nicht dazu; Signal-Identität und Sitzungen werden nicht
 * übertragen. Format wie bisher auf Android: PBKDF2-HMAC-SHA256 (150.000 Runden), AES-256-GCM.
 */
object ChatBackup {

    private const val TAG                = "ChatBackup"
    private const val PBKDF2_ITERS       = 150_000
    private const val KEY_BYTES          = 32
    private val URL_BACKUP = "${SmhConfig.BASE_URL}/smh-app/chatbackup"

    /** Liefert das gespeicherte Konto-Passwort (Android: SessionManager, iOS: Schlüsselbund). */
    var passwordProvider: () -> String = { "" }

    /** Sicherer Speicher für das Sicherungs-Kennwort (Konten ohne Passwort). Web: nur im Speicher. */
    interface KennwortSpeicher {
        fun lesen(userId: Int): String?
        fun schreiben(userId: Int, kennwort: String)
    }
    var kennwortSpeicher: KennwortSpeicher = object : KennwortSpeicher {
        private val werte = mutableMapOf<Int, String>()
        override fun lesen(userId: Int) = werte[userId]
        override fun schreiben(userId: Int, kennwort: String) { werte[userId] = kennwort }
    }

    /** Face ID/Gerätecode bzw. Fingerabdruck, bevor das Kennwort angezeigt oder geändert wird. */
    var geraetEntsperren: suspend () -> Boolean = { true }

    /** Nutzer hat die Abfrage mit „Später“ geschlossen: bis zum nächsten Start nicht mehr fragen. */
    var spaeterGewaehlt = false

    /** Schlüssel der Sicherung: das Kontopasswort oder – ohne Passwort – das Sicherungs-Kennwort. */
    fun kennwort(userId: Int): String = ohneToken(userId, passwordProvider())

    private fun ohneToken(userId: Int, passwort: String): String =
        if (passwort.isBlank() || istGeraeteToken(passwort)) kennwortSpeicher.lesen(userId).orEmpty() else passwort

    /** Hat dieses Gerät ein eigenes Sicherungs-Kennwort (statt des Kontopassworts)? */
    fun nutztSicherungsKennwort(): Boolean = passwordProvider().let { it.isBlank() || istGeraeteToken(it) }

    fun kennwortFehlt(userId: Int): Boolean =
        userId > 0 && !spaeterGewaehlt && isEnabled(userId) && kennwort(userId).isBlank()

    /** Gibt es auf dem Server schon eine Sicherung? Im Zweifel ja: dann fragt die App nach dem vorhandenen Kennwort. */
    suspend fun sicherungVorhanden(): Boolean = try {
        JSONObject(SmhApi.get(URL_BACKUP, timeoutMs = 15_000).body).optBoolean("exists")
    } catch (e: Exception) { true }

    /** Kennwort übernehmen: vorhandene Sicherung damit öffnen und einspielen, sonst neu anlegen. */
    suspend fun kennwortEinrichten(userId: Int, neu: String): Boolean = withContext(requestDispatcher) {
        try {
            val server = fetchServerBackup(neu)
            if (server != null && server.entries == null) return@withContext false
            kennwortSpeicher.schreiben(userId, neu)
            kennwortVeraltet = false
            if (server != null) restore(userId, neu) else uploadNow(userId, neu)
            true
        } catch (e: Exception) {
            logError(TAG, "Kennwort einrichten fehlgeschlagen", e)
            false
        }
    }

    /** Sicherungs-Kennwort auf diesem Gerät ändern; die Sicherung wird umgeschlüsselt. */
    suspend fun sicherungsKennwortAendern(userId: Int, neu: String): Boolean {
        val ok = kennwortWechseln(userId, kennwort(userId), neu)
        if (ok) kennwortSpeicher.schreiben(userId, neu)
        return ok
    }

    /** Merkbares Kennwort: fünf zufällige Wörter und vier Ziffern (rund 48 Bit, je Wort 7 Bit). */
    fun kennwortVorschlag(): String {
        val zufall = BackupCrypto.randomBytes(7)
        val teile = (0 until 5).map { VORSCHLAG_WOERTER[zufall[it].toInt() and 0x7F] }
        val zahl = (((zufall[5].toInt() and 0xFF) shl 8) or (zufall[6].toInt() and 0xFF)) % 10_000
        return teile.joinToString("-") + "-" + zahl.toString().padStart(4, '0')
    }

    private val VORSCHLAG_WOERTER = (
        "honig wabe biene imker linde akazie raps wiese garten blume " +
        "kerze propolis pollen nektar tracht schwarm koenigin drohne beute rahmen " +
        "smoker schleier wald tanne fichte eiche buche birke ahorn weide " +
        "klee salbei thymian lavendel minze apfel birne kirsche pflaume sonne " +
        "regen wolke wind nebel fruehling sommer herbst winter morgen abend " +
        "stern mond bach fluss quelle teich see berg tal huegel " +
        "feld acker scheune hof zaun brunnen laterne fenster tuer dach " +
        "ofen tisch stuhl korb krug glas loeffel messer gabel teller " +
        "kanne seil leiter hammer nagel feder stift buch blatt zweig " +
        "wurzel rinde moos farn pilz beere nuss korn mehl brot " +
        "butter milch fuchs hase igel reh dachs eule specht amsel " +
        "meise schwalbe storch reiher forelle frosch libelle falter grille kaefer " +
        "hummel mohn kamille distel efeu erle ulme flieder "
    ).trim().split(' ')

    /** Web: Passwort für die laufende Sitzung übernehmen (z. B. nach manueller Wiederherstellung). */
    var rememberSessionPassword: (String) -> Unit = {}

    /** Wartezeit, bis mehrere schnelle Änderungen gesammelt hochgeladen werden (Web: kürzer). */
    var uploadDebounceMs = 8_000L

    /**
     * Die Sicherung auf dem Server lässt sich mit dem Kennwort dieses Geräts nicht öffnen, z. B. weil
     * es auf einem anderen Gerät geändert wurde. Dann wird nichts hochgeladen – das würde die
     * Sicherung durch den Verlauf dieses Geräts ersetzen –, bis das Kennwort geklärt ist.
     */
    var kennwortVeraltet by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + requestDispatcher)
    private var uploadJob: Job? = null
    private var pendingUserId = 0
    private var waiting = false   // Sicherung wartet noch auf das Ende der Sammelzeit

    /** Eine Sicherung wartet oder läuft gerade (Web: vor dem Schließen des Tabs warnen). */
    val isUploadPending: Boolean get() = uploadJob?.isActive == true
    private val prefs by lazy { sharedPreferences("chat_backup") }

    private fun cachedSalt(userId: Int): ByteArray? =
        prefs.getString("salt_$userId", null)?.let { Base64.decode(it) }

    private fun cacheSalt(userId: Int, salt: ByteArray) {
        prefs.edit().putString("salt_$userId", Base64.encode(salt)).apply()
    }

    /** Standardmäßig an, bis der Nutzer es unter „Chat-Sicherung“ abschaltet. */
    fun isEnabled(userId: Int): Boolean = prefs.getBoolean("enabled_$userId", true)

    /** Einmaliger Hinweis beim ersten Öffnen eines Chats; true = jetzt anzeigen. */
    fun consumeFirstChatNotice(): Boolean {
        if (prefs.getBoolean("notice_shown", false)) return false
        prefs.edit().putBoolean("notice_shown", true).apply()
        return true
    }

    fun setEnabled(userId: Int, enabled: Boolean) {
        prefs.edit().putBoolean("enabled_$userId", enabled).apply()
        if (enabled) {
            uploadImmediately(userId)
        } else {
            uploadJob?.cancel()
            scope.launch { deleteServerBackup() }   // „aus“ heißt: keine Sicherung vorhalten
        }
    }

    /** Nach jeder neu gecachten Nachricht; mehrere schnelle Aufrufe lösen nur einen Upload aus. */
    fun scheduleBackupUpload(userId: Int) {
        val password = kennwort(userId)
        if (userId <= 0 || password.isBlank() || !isEnabled(userId)) return
        uploadJob?.cancel()
        pendingUserId = userId
        uploadJob = scope.launch {
            waiting = true
            try { delay(uploadDebounceMs) } finally { waiting = false }
            uploadNow(userId, password)
        }
    }

    /** Wartende Sicherung sofort starten, z. B. wenn der Browser-Tab verlassen wird. */
    fun flushPending() {
        if (!waiting || pendingUserId <= 0) return
        uploadImmediately(pendingUserId)
    }

    /** Sofort hochladen, z. B. nach einer Passwortänderung ([password] = neues Passwort). */
    fun uploadImmediately(userId: Int, password: String = kennwort(userId)) {
        if (userId <= 0 || password.isBlank() || !isEnabled(userId)) return
        uploadJob?.cancel()
        uploadJob = scope.launch { uploadNow(userId, password) }
    }

    /** Für „Jetzt sichern“: wartet auf das Ergebnis. */
    suspend fun backupNowAwait(userId: Int): Boolean {
        val password = kennwort(userId)
        if (userId <= 0 || password.isBlank()) return false
        uploadJob?.cancel()
        return uploadNow(userId, password)
    }

    /** Sicherung auf dem Server: Salt und – wenn mit [password] entschlüsselbar – der Inhalt. */
    private class ServerBackup(val salt: ByteArray, val entries: List<Pair<Int, String>>?)

    /** null = keine Sicherung vorhanden; Netzwerkfehler werden geworfen. */
    private suspend fun fetchServerBackup(password: String): ServerBackup? {
        val json = JSONObject(SmhApi.get(URL_BACKUP, timeoutMs = 15_000).body)
        if (!json.optBoolean("success") || !json.optBoolean("exists")) return null
        val salt = Base64.decode(json.getString("salt"))
        val entries = try {
            val key = BackupCrypto.pbkdf2Sha256(password, salt, PBKDF2_ITERS, KEY_BYTES)
            val plain = BackupCrypto.aesGcmDecrypt(key, Base64.decode(json.getString("iv")), Base64.decode(json.getString("blob")))
            val arr = JSONArray(plain.decodeToString())
            (0 until arr.length()).map { i -> arr.getJSONObject(i).let { it.getInt("id") to it.getString("text") } }
        } catch (e: Exception) {
            null   // anderes Passwort (geändert) – Inhalt nicht lesbar
        }
        return ServerBackup(salt, entries)
    }

    /**
     * Lädt den Verlauf hoch und führt ihn dabei mit der vorhandenen Sicherung zusammen –
     * ein Gerät mit wenig Verlauf (z. B. neuer Browser) darf die Sicherung nicht verkürzen.
     * Der Server behält sein Salt, daher wird stets dessen Salt verwendet.
     */
    private suspend fun uploadNow(userId: Int, password: String): Boolean = withContext(requestDispatcher) {
        try {
            val engine = SignalEngines.forUser(userId) ?: return@withContext false
            val local  = engine.allCachedPlaintexts()
            if (local.isEmpty()) return@withContext true

            val server = fetchServerBackup(password)
            if (server != null && server.entries == null) {
                logError(TAG, "Upload abgebrochen: Sicherung mit diesem Kennwort nicht lesbar")
                kennwortVeraltet = true
                return@withContext false
            }
            kennwortVeraltet = false
            val merged = LinkedHashMap<Int, String>()
            server?.entries?.forEach { (id, text) -> merged[id] = text }
            local.forEach { (id, text) -> merged[id] = text }

            val salt = server?.salt?.also { cacheSalt(userId, it) }
                ?: cachedSalt(userId) ?: BackupCrypto.randomBytes(16).also { cacheSalt(userId, it) }
            encryptAndUpload(merged, salt, password).also {
                logDebug(TAG, "Upload: ${merged.size} Nachrichten (davon ${local.size} von diesem Gerät), ok=$it")
            }
        } catch (e: Exception) {
            logError(TAG, "Upload fehlgeschlagen", e)
            false
        }
    }

    private suspend fun encryptAndUpload(entries: Map<Int, String>, salt: ByteArray, password: String): Boolean {
        val json = JSONArray()
        entries.forEach { (id, text) -> json.put(JSONObject().put("id", id).put("text", text)) }
        val key  = BackupCrypto.pbkdf2Sha256(password, salt, PBKDF2_ITERS, KEY_BYTES)
        val iv   = BackupCrypto.randomBytes(12)
        val blob = BackupCrypto.aesGcmEncrypt(key, iv, json.toString().encodeToByteArray())
        val body = JSONObject()
            .put("salt", Base64.encode(salt))
            .put("iv",   Base64.encode(iv))
            .put("blob", Base64.encode(blob))
        return SmhApi.postJson("$URL_BACKUP/upload", body.toString(), timeoutMs = 15_000).isOk
    }

    /**
     * Kennwort wechseln: Sicherung mit [altesKennwort] öffnen, mit dem Verlauf dieses Geräts
     * zusammenführen und mit [neuesKennwort] neu verschlüsseln. Lässt sie sich nicht öffnen,
     * bleibt sie unangetastet (false) – außer bei [ueberschreiben]: Dann ersetzt der Verlauf
     * dieses Geräts die Sicherung (Kennwort vergessen).
     */
    suspend fun kennwortWechseln(
        userId: Int, altesKennwort: String, neuesKennwort: String, ueberschreiben: Boolean = false,
    ): Boolean = withContext(requestDispatcher) {
        if (userId <= 0 || neuesKennwort.isBlank()) return@withContext false
        try {
            uploadJob?.cancel()
            val engine = SignalEngines.forUser(userId) ?: return@withContext false
            val server = fetchServerBackup(altesKennwort)
            if (server != null && server.entries == null && !ueberschreiben) {
                kennwortVeraltet = true
                return@withContext false
            }
            val merged = LinkedHashMap<Int, String>()
            server?.entries?.forEach { (id, text) -> merged[id] = text }
            engine.allCachedPlaintexts().forEach { (id, text) -> merged[id] = text }
            val salt = BackupCrypto.randomBytes(16)
            val ok = encryptAndUpload(merged, salt, neuesKennwort)
            if (ok) { cacheSalt(userId, salt); kennwortVeraltet = false }
            logDebug(TAG, "Kennwortwechsel: ${merged.size} Nachrichten, ok=$ok")
            ok
        } catch (e: Exception) {
            logError(TAG, "Kennwortwechsel fehlgeschlagen", e)
            false
        }
    }

    /** Kontopasswort geändert: Sicherung im Hintergrund neu verschlüsseln. */
    /**
     * Kontopasswort in der App geändert. Ist das Gerät mit Geräte-Token angemeldet und war das
     * Kontopasswort der Sicherungsschlüssel, wird es dort umgeschlüsselt und neu abgelegt.
     */
    fun kontoPasswortGeaendert(userId: Int, gespeichert: String, altesPasswort: String, neuesPasswort: String) {
        if (!istGeraeteToken(gespeichert)) { kennwortGeaendert(userId, gespeichert, neuesPasswort); return }
        if (userId <= 0 || altesPasswort.isEmpty() || kennwortSpeicher.lesen(userId) != altesPasswort) return
        scope.launch {
            if (kennwortWechseln(userId, altesPasswort, neuesPasswort)) kennwortSpeicher.schreiben(userId, neuesPasswort)
        }
    }

    fun kennwortGeaendert(userId: Int, altesKennwort: String, neuesKennwort: String) {
        // Konten mit Geräte-Token nutzen ein eigenes Sicherungs-Kennwort, das bleibt unverändert
        if (userId <= 0 || !isEnabled(userId) || istGeraeteToken(altesKennwort)) return
        scope.launch { kennwortWechseln(userId, altesKennwort, neuesKennwort) }
    }

    /**
     * Nach dem Login: Einmal je Gerät und Konto die vorhandene Sicherung wiederherstellen –
     * fehlende Nachrichten werden ergänzt, vorhandene bleiben unverändert. Der Schlüssel
     * kommt aus dem Passwort der Anmeldung.
     */
    suspend fun tryRestoreIfNeeded(userId: Int, password: String = passwordProvider()) {
        val kennwort = ohneToken(userId, password)
        if (userId <= 0 || kennwort.isBlank()) return
        if (prefs.getBoolean("restored_$userId", false)) return
        restore(userId, kennwort)
    }

    /** Ergebnis einer Wiederherstellung (für die Anzeige). */
    class RestoreResult(val ok: Boolean, val message: String)

    /**
     * Stellt die Sicherung wieder her (auch erneut): ergänzt fehlende Nachrichten, vorhandene
     * bleiben unverändert. Liefert eine verständliche Meldung, z. B. für den Knopf im Web.
     */
    suspend fun restore(userId: Int, password: String): RestoreResult = withContext(requestDispatcher) {
        if (userId <= 0 || password.isBlank()) return@withContext RestoreResult(false, "Nicht angemeldet.")
        try {
            val engine = SignalEngines.forUser(userId)
                ?: return@withContext RestoreResult(false, "Verschlüsselung noch nicht bereit.")
            val server = fetchServerBackup(password)
            if (server == null) {
                logDebug(TAG, "Wiederherstellung: keine Sicherung vorhanden")
                prefs.edit().putBoolean("restored_$userId", true).apply()
                return@withContext RestoreResult(false, "Für dieses Konto gibt es keine Chat-Sicherung.")
            }
            cacheSalt(userId, server.salt)   // für künftige Uploads dieses Geräts
            val entries = server.entries ?: run {
                logError(TAG, "Wiederherstellung: Sicherung mit diesem Passwort nicht lesbar")
                kennwortVeraltet = true
                return@withContext RestoreResult(false, "Die Sicherung lässt sich mit diesem Passwort nicht öffnen.")
            }
            val missing = entries.filter { (id, _) -> engine.cachedPlaintext(id) == null }
            engine.putCachedPlaintexts(missing)
            prefs.edit().putBoolean("restored_$userId", true).apply()
            logDebug(TAG, "Wiederherstellung: ${missing.size} von ${entries.size} Nachrichten ergänzt")
            RestoreResult(true, "Sicherung enthält ${entries.size} Nachrichten, ${missing.size} davon ergänzt.")
        } catch (e: Exception) {
            logError(TAG, "Wiederherstellung fehlgeschlagen", e)
            RestoreResult(false, "Wiederherstellung fehlgeschlagen: ${e.message ?: "Verbindungsfehler"}")
        }
    }

    /** Sicherung auf dem Server löschen (Chat-Sicherung ausgeschaltet). */
    suspend fun deleteServerBackup(): Boolean = withContext(requestDispatcher) {
        try {
            SmhHttp.detached { SmhHttp.client.delete(URL_BACKUP) }.status.value in 200..299
        } catch (e: Exception) {
            logError(TAG, "Löschen fehlgeschlagen", e)
            false
        }
    }
}
