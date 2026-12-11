package de.sags_mit_honig.shared.push

import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

// Einstieg für den Swift-AppDelegate (iosApp/iosApp/PushDelegate.swift).

/** APNs hat ein Gerätetoken geliefert ([sandbox] = Entwicklungsbuild). */
fun onApnsToken(token: String, sandbox: Boolean) {
    PushRegistration.onToken(token, "ios", if (sandbox) "sandbox" else "production")
    // Schon angemeldet (z. B. Token erneuert): gleich beim Server anmelden
    if (UserSessionState.chatUserId > 0) MainScope().launch { PushRegistration.registerIfNeeded() }
}

/** Benachrichtigung angetippt; [chatId] aus den Push-Daten (0 = kein Chat). */
fun onPushOpened(chatId: Int) = PushRegistration.onNotificationOpened(chatId)

/**
 * App über einen Link smhapp://… geöffnet. activate: Das Konto hat die Webseite bereits
 * aktiviert, die App führt zur Anmeldung. chat: smhapp://chat?chatId=X oder smhapp://chat/X.
 */
fun onDeepLink(url: String) {
    // QR-Code der Geschenkkarte (Universal Link oder smhapp://gutschein/…): SmhApp löst ihn ein
    de.sags_mit_honig.app.utils.gutscheinCodeAusLink(url)?.let {
        de.sags_mit_honig.app.utils.UserSessionState.pendingGutscheinCode = it
        return
    }
    val rest = url.substringAfter("://", "")
    val host = rest.substringBefore('/').substringBefore('?')
    when (host) {
        "activate" -> UserSessionState.pendingScreen = "login"
        // Rückkehr aus dem Browser nach der Anmeldung mit Google
        "auth" -> {
            UserSessionState.pendingScreen = "login"
            de.sags_mit_honig.shared.auth.SocialAuth.browserRueckkehr(url)
        }
        "chat" -> {
            val id = rest.substringAfter("chatId=", "").substringBefore('&').toIntOrNull()
                ?: rest.substringAfter('/', "").substringBefore('?').toIntOrNull()
            if (id != null) PushRegistration.onNotificationOpened(id)
        }
    }
}
