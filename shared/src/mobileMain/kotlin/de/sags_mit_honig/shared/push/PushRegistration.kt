package de.sags_mit_honig.shared.push

import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.delete
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

/**
 * Push-Token der iOS-App beim Server an- und abmelden (Android meldet sein FCM-Token
 * weiterhin selbst über SmhFirebaseMessagingService). Das Token kommt beim App-Start von
 * APNs; angemeldet wird es, sobald eine Sitzung besteht.
 */
object PushRegistration {
    private const val URL = "https://www.sags-mit-honig.de/index.php/smh-app/verein/push/register"

    private var token: String? = null
    private var platform = "ios"
    private var environment = "production"
    private var registeredFor: String? = null

    /** Von der Plattform: neues Gerätetoken (iOS: [environment] "sandbox" für Entwicklungsbuilds). */
    fun onToken(token: String, platform: String, environment: String) {
        if (token != this.token) registeredFor = null
        this.token = token
        this.platform = platform
        this.environment = environment
    }

    private fun body(t: String) = JSONObject()
        .put("token", t).put("platform", platform).put("environment", environment).toString()

    /** Meldet das Token für die aktuelle Sitzung an (einmal je Token und Konto). */
    suspend fun registerIfNeeded() {
        val t = token ?: return
        val key = "$t/${UserSessionState.chatUserId}"
        if (registeredFor == key) return
        try {
            val resp = SmhApi.postJson(URL, body(t), timeoutMs = 10_000)
            logDebug("Push", "Token-Anmeldung ($platform/$environment): HTTP ${resp.code} ${resp.body.take(200)}")
            if (resp.isOk) registeredFor = key
        } catch (e: Exception) {
            logError("Push", "Token-Anmeldung fehlgeschlagen", e)
        }
    }

    /** Vor dem Abmelden: Token vom Konto lösen, damit keine Pushes für das alte Konto mehr kommen. */
    suspend fun unregister() {
        val t = token ?: return
        registeredFor = null
        try {
            SmhHttp.detached {
                SmhHttp.client.delete(URL) { contentType(ContentType.Application.Json); setBody(body(t)) }
            }
        } catch (_: Exception) {}
    }

    /** Tippen auf eine Benachrichtigung: Chat merken, die Oberfläche öffnet ihn. */
    fun onNotificationOpened(chatId: Int) {
        if (chatId > 0) UserSessionState.pendingChatId = chatId
    }
}
