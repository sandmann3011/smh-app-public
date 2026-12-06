package de.sags_mit_honig.shared.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

// Anmeldung mit Google/Apple. Der Server prüft die Anmeldung beim Anbieter und gibt ein
// Geräte-Token aus. Es wird wie ein Passwort gespeichert (DEVICE_TOKEN_PREFIX + Token), damit
// automatische Neuanmeldung und Face ID/Fingerabdruck unverändert weiterlaufen.

const val DEVICE_TOKEN_PREFIX = "smhtoken:"

fun istGeraeteToken(passwort: String) = passwort.startsWith(DEVICE_TOKEN_PREFIX)

enum class SocialAnbieter(val key: String) { APPLE("apple"), GOOGLE("google") }

data class SocialVerfuegbar(val apple: Boolean, val google: Boolean, val googleWebClientId: String)

/** Ergebnis der nativen Anmeldung auf dem Gerät; [abgebrochen]: Nutzer hat die Abfrage geschlossen. */
data class NativeAnmeldung(
    val idToken: String? = null,
    val authCode: String? = null,
    val vorname: String = "",
    val nachname: String = "",
    val abgebrochen: Boolean = false,
    val fehler: String? = null,
)

/** Was die jeweilige Plattform beisteuert; ohne native Anmeldung läuft es über den Browser. */
interface SocialPlattform {
    val appleNativ: Boolean get() = false
    val googleNativ: Boolean get() = false
    suspend fun apple(nonce: String): NativeAnmeldung = NativeAnmeldung(abgebrochen = true)
    suspend fun google(webClientId: String, nonce: String): NativeAnmeldung = NativeAnmeldung(abgebrochen = true)
    /** Öffnet /auth/{anbieter}/start im Browser; zurück kommt smhapp://auth?code=… (SocialAuth.browserRueckkehr). */
    fun browserAnmeldung(anbieter: SocialAnbieter)
}

data class SocialErgebnis(
    val fehler: String? = null,
    val geraeteToken: String = "",
    val email: String = "",
    val profilVollstaendig: Boolean = true,
    val hatPasswort: Boolean = true,
    val vorname: String = "",
    val nachname: String = "",
)

object SocialAuth {
    private val BASE = "${SmhConfig.BASE_URL}/smh-app/auth"

    var plattform: SocialPlattform? = null

    /** Ergebnis der Anmeldung über den Browser; der Anmeldebildschirm übernimmt es. */
    var browserErgebnis by mutableStateOf<SocialErgebnis?>(null)
    /** Ein Browser-Rücksprung wird gerade eingelöst. */
    var browserLaeuft by mutableStateOf(false)
        private set

    suspend fun verfuegbar(): SocialVerfuegbar = try {
        val j = JSONObject(SmhApi.get("$BASE/verfuegbar", timeoutMs = 8_000).body)
        SocialVerfuegbar(j.optBoolean("apple"), j.optBoolean("google"), j.optString("googleWebClientId"))
    } catch (e: Exception) { SocialVerfuegbar(false, false, "") }

    private suspend fun nonce(): String? = try {
        JSONObject(SmhApi.get("$BASE/nonce", timeoutMs = 8_000).body).optString("nonce").ifBlank { null }
    } catch (e: Exception) { null }

    private fun ergebnis(body: String): SocialErgebnis {
        val j = JSONObject(body)
        if (!j.optBoolean("success")) return SocialErgebnis(fehler = j.optString("error").ifBlank { "Anmeldung fehlgeschlagen." })
        return SocialErgebnis(
            geraeteToken = j.optString("deviceToken"),
            email = j.optString("email"),
            profilVollstaendig = j.optBoolean("profileComplete", true),
            hatPasswort = j.optBoolean("hasPassword", true),
            vorname = j.optString("firstname"),
            nachname = j.optString("lastname"),
        )
    }

    /** Native Anmeldung auf dem Gerät; null = abgebrochen. */
    suspend fun nativAnmelden(anbieter: SocialAnbieter, webClientId: String): SocialErgebnis? {
        val p = plattform ?: return SocialErgebnis(fehler = "Auf diesem Gerät nicht verfügbar.")
        val n = nonce() ?: return SocialErgebnis(fehler = "Keine Verbindung zum Server.")
        val a = if (anbieter == SocialAnbieter.APPLE) p.apple(n) else p.google(webClientId, n)
        if (a.abgebrochen) return null
        val token = a.idToken ?: return SocialErgebnis(fehler = a.fehler ?: "Die Anmeldung ist fehlgeschlagen.")
        return try {
            val body = JSONObject().put("provider", anbieter.key).put("idToken", token)
                .put("firstname", a.vorname).put("lastname", a.nachname)
            a.authCode?.let { body.put("authorizationCode", it) }
            ergebnis(SmhApi.postJson("$BASE/social", body.toString(), timeoutMs = 20_000).body)
        } catch (e: Exception) {
            logError("SocialAuth", "Anmeldung fehlgeschlagen", e)
            SocialErgebnis(fehler = "Keine Verbindung zum Server.")
        }
    }

    /** smhapp://auth?code=… bzw. ?error=… aus dem Browser. */
    fun browserRueckkehr(url: String) {
        // Der Browser trägt das „#“ aus Googles Weiterleitung mit bis in unseren Rücksprung
        val query = url.substringAfter('?', "").substringBefore('#')
        fun wert(name: String) = query.split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
        val fehler = wert("error")
        if (fehler != null) {
            if (fehler != "abgebrochen") browserErgebnis = SocialErgebnis(fehler = fehler.replace('+', ' ').replace("%20", " "))
            return
        }
        val code = wert("code") ?: return
        browserLaeuft = true
        MainScope().launch {
            browserErgebnis = try {
                ergebnis(SmhApi.postJson("$BASE/exchange", JSONObject().put("code", code).toString(), timeoutMs = 20_000).body)
            } catch (e: Exception) { SocialErgebnis(fehler = "Keine Verbindung zum Server.") }
            browserLaeuft = false
        }
    }

    /** Neuanmeldung mit dem gespeicherten Geräte-Token: true/false, null = keine Verbindung. */
    suspend fun tokenAnmeldung(gespeichert: String): Boolean? = try {
        val body = JSONObject().put("token", gespeichert.removePrefix(DEVICE_TOKEN_PREFIX))
        JSONObject(SmhApi.postJson("$BASE/token", body.toString(), timeoutMs = 15_000).body).optBoolean("success")
    } catch (e: Exception) { null }

    /** Hat das angemeldete Konto ein eigenes Passwort? Im Zweifel ja. */
    suspend fun kontoHatPasswort(): Boolean = try {
        JSONObject(SmhApi.get("$BASE/verfuegbar", timeoutMs = 8_000).body).optBoolean("kontoHatPasswort", true)
    } catch (e: Exception) { true }

    suspend fun passwortPruefen(passwort: String): Boolean = try {
        val body = JSONObject().put("password", passwort).toString()
        JSONObject(SmhApi.postJson("$BASE/pruefe", body, timeoutMs = 12_000).body).optBoolean("success")
    } catch (e: Exception) { false }

    /** Abschluss der Erstanmeldung; liefert null bei Erfolg, sonst den Fehlertext. */
    suspend fun profilSpeichern(vorname: String, nachname: String, plz: String): String? = try {
        val body = JSONObject().put("firstname", vorname).put("lastname", nachname).put("zipcode", plz)
        val j = JSONObject(SmhApi.postJson("$BASE/profil", body.toString(), timeoutMs = 12_000).body)
        if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Speichern fehlgeschlagen." }
    } catch (e: Exception) { "Keine Verbindung zum Server." }
}
