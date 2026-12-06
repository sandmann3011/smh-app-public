package de.sags_mit_honig.app.ui

import android.content.Context
import android.widget.Toast
import de.sags_mit_honig.shared.e2e.ChatBackup
import de.sags_mit_honig.app.utils.SessionManager
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.ui.AppActions

/** Android-Umsetzung der App-Aktionen für gemeinsame (shared) Bildschirme. */
class AndroidAppActions(
    private val context: Context,
    private val viewModel: AppViewModel,
) : AppActions {
    override fun logout() = viewModel.logout()

    override fun showMessage(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    override fun onPasswordChanged(oldPassword: String, newPassword: String) {
        // Für Biometrie-Login lokal gespeichertes Passwort synchron halten UND die
        // Chat-Sicherung vom alten auf das neue Passwort umschlüsseln. Ein Geräte-Token
        // (Anmeldung mit Google/Apple) bleibt, es gilt unabhängig vom Passwort.
        val sm = SessionManager(context)
        val gespeichert = sm.savedPassword
        if (!de.sags_mit_honig.shared.auth.istGeraeteToken(gespeichert)) {
            sm.savedPassword = newPassword
            if (sm.savedEmail.isNotEmpty()) sm.saveAccountCredentials(sm.savedEmail, newPassword)
        }
        ChatBackup.kontoPasswortGeaendert(UserSessionState.chatUserId, gespeichert, oldPassword, newPassword)
    }

    override fun onEmailChanged(newEmail: String) {
        // Gespeichertes Konto (Biometrie-Login, Kontoauswahl) auf die neue Adresse umstellen
        val sm = SessionManager(context)
        val alt = sm.savedEmail
        val passwort = if (alt.isNotEmpty()) sm.getAccountPassword(alt).ifEmpty { sm.savedPassword } else sm.savedPassword
        if (alt.isNotEmpty()) sm.removeAccount(alt)
        sm.savedEmail = newEmail
        if (passwort.isNotEmpty()) sm.saveAccountCredentials(newEmail, passwort)
    }

    override fun saveCredentials(email: String, password: String) {
        val sm = SessionManager(context)
        sm.savedEmail    = email
        sm.savedPassword = password
    }
}
