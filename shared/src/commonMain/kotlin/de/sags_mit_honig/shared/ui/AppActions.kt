package de.sags_mit_honig.shared.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * App-weite Aktionen, die gemeinsame Bildschirme auslösen, die aber jede App
 * selbst umsetzt (Android: AppViewModel/Toast, iOS: SmhApp).
 */
interface AppActions {
    /** Sofort abmelden (Sitzung, gespeicherte Zugangsdaten, Zustand). */
    fun logout()

    /** Kurze Hinweismeldung (Android: Toast). */
    fun showMessage(text: String)

    /** Passwort wurde geändert: gespeicherte Zugangsdaten (und ggf. Chat-Sicherung) nachziehen. */
    fun onPasswordChanged(oldPassword: String, newPassword: String) {}

    /** E-Mail-Adresse wurde geändert: gespeicherte Zugangsdaten nachziehen. */
    fun onEmailChanged(newEmail: String) {}

    /** Zugangsdaten für die automatische Anmeldung speichern (z. B. nach der Registrierung). */
    fun saveCredentials(email: String, password: String) {}
}

object NoAppActions : AppActions {
    override fun logout() {}
    override fun showMessage(text: String) {}
}

val LocalAppActions = staticCompositionLocalOf<AppActions> { NoAppActions }
