package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.auth.SocialAuth
import de.sags_mit_honig.shared.auth.istGeraeteToken
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.parameters

enum class LoginResult { SUCCESS, TWO_FACTOR_REQUIRED, WRONG_CREDENTIALS, NETWORK_ERROR }

/** Ergebnis von [AutoLogin.loginDetailed]; [serverMessages] = Fehlertexte der Login-Seite (z. B. "Account ist gesperrt …"). */
data class LoginResponse(val result: LoginResult, val serverMessages: List<String> = emptyList())

object AutoLogin {

    /**
     * Login per Formular-POST. Erfolgreich, wenn der Server per Redirect
     * NICHT zurück auf die Login-Seite schickt. Das Session-Cookie landet
     * automatisch im Cookie-Speicher der Plattform (siehe SmhHttp).
     */
    suspend fun login(email: String, password: String): Boolean =
        loginDetailed(email, password).result.let {
            // Wie bisher zählt auch die Weiterleitung zur 2FA-Seite als "erfolgreich"
            it == LoginResult.SUCCESS || it == LoginResult.TWO_FACTOR_REQUIRED
        }

    /** Wie [login], unterscheidet aber die Fehlerursachen (für Fehlermeldungen). */
    suspend fun loginDetailed(email: String, password: String): LoginResponse =
        if (istGeraeteToken(password)) when (SocialAuth.tokenAnmeldung(password)) {
            true  -> LoginResponse(LoginResult.SUCCESS)
            false -> LoginResponse(LoginResult.WRONG_CREDENTIALS)
            null  -> LoginResponse(LoginResult.NETWORK_ERROR)
        } else try {
            val response = SmhHttp.detached { SmhHttp.client.submitForm(
                url = "https://www.sags-mit-honig.de/index.php/login",
                formParameters = parameters {
                    append("email", email)
                    append("password", password)
                },
            ) }
            val responseCode = response.status.value
            val location = response.headers[HttpHeaders.Location] ?: ""

            when {
                // Browser (fetch, redirect "manual"): Weiterleitung ist undurchsichtig (Status 0, kein
                // Location-Header) – Erfolg dann über die Sitzung prüfen
                responseCode == 0 ->
                    if (SessionChecker.checkSession() == SessionState.VALID) LoginResponse(LoginResult.SUCCESS)
                    else LoginResponse(LoginResult.WRONG_CREDENTIALS)
                (responseCode == 302 || responseCode == 301) && location.contains("/otp") ->
                    LoginResponse(LoginResult.TWO_FACTOR_REQUIRED)
                (responseCode == 302 || responseCode == 301) && !location.contains("login") ->
                    LoginResponse(LoginResult.SUCCESS)
                responseCode == 200 ->
                    LoginResponse(LoginResult.WRONG_CREDENTIALS, parseLoginErrors(response.bodyAsText()))
                responseCode in 300..499 -> LoginResponse(LoginResult.WRONG_CREDENTIALS)
                else -> LoginResponse(LoginResult.NETWORK_ERROR)
            }
        } catch (e: Exception) {
            LoginResponse(LoginResult.NETWORK_ERROR)
        }

    /** Liest die Fehlertexte aus dem Block <div class="alert alert-danger"><p>…</p></div> der Login-Seite. */
    internal fun parseLoginErrors(html: String): List<String> {
        val start = html.indexOf("alert-danger")
        if (start < 0) return emptyList()
        val end = html.indexOf("</div>", start).takeIf { it > 0 } ?: html.length
        return Regex("<p>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
            .findAll(html.substring(start, end))
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }
}
