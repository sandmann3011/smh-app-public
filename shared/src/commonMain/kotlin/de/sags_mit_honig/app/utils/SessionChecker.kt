package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import de.sags_mit_honig.shared.net.parseJsonObject
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders

enum class SessionState { VALID, EXPIRED, NETWORK_ERROR }

object SessionChecker {

    /**
     * Prüft ob die App-Session noch gültig ist (JSON-Endpunkt, kein Redirect nötig).
     * Gibt NETWORK_ERROR zurück bei Verbindungsproblemen — damit wird kein Logout ausgelöst.
     */
    suspend fun checkSession(): SessionState =
        try {
            val response = SmhHttp.detached { SmhHttp.client.get("https://www.sags-mit-honig.de/index.php/smh-app/user/me") {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            } }
            val code = response.status.value
            when {
                // Achtung: Ohne Anmeldung antwortet der Server ebenfalls mit 200,
                // aber mit {"error":"nicht eingeloggt"} statt Nutzerdaten.
                code == 200  -> sessionStateForBody(response.bodyAsText())
                code == 401 || code == 403 -> SessionState.EXPIRED
                // Redirect auf Login-Seite
                (code == 301 || code == 302) -> SessionState.EXPIRED
                else -> SessionState.NETWORK_ERROR  // 5xx, Timeout o.ä. → kein Logout
            }
        } catch (e: Exception) {
            SessionState.NETWORK_ERROR  // Netzwerkfehler → kein Logout
        }

    /** Wertet die 200-Antwort von /smh-app/user/me aus: Nutzerdaten = gültig, "error" = abgelaufen. */
    internal fun sessionStateForBody(body: String): SessionState =
        try {
            val json = parseJsonObject(body)
            when {
                json.containsKey("error") -> SessionState.EXPIRED
                json.containsKey("id")    -> SessionState.VALID
                else                      -> SessionState.NETWORK_ERROR
            }
        } catch (e: Exception) {
            SessionState.NETWORK_ERROR  // keine JSON-Antwort (z. B. Wartungsseite) → kein Logout
        }

    // Abwärtskompatibel für bestehende Aufrufe
    suspend fun isSessionValid(): Boolean = checkSession() == SessionState.VALID
}
