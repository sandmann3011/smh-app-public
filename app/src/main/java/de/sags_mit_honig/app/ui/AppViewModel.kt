package de.sags_mit_honig.app.ui

import android.app.Application
import android.util.Log
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.sags_mit_honig.shared.e2e.ChatBackup
import de.sags_mit_honig.app.utils.AutoLogin
import de.sags_mit_honig.app.utils.LocationFilter
import de.sags_mit_honig.app.utils.SessionChecker
import de.sags_mit_honig.app.utils.SessionManager
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserRoleLoader
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.app.SmhFirebaseMessagingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

private const val TAG = "AppViewModel"
private const val SESSION_CHECK_INTERVAL = 10L * 60 * 1000 // 10 Minuten

sealed class AppState {
    object Guest : AppState()
    object PendingBiometric : AppState()
    data class Authenticated(val role: UserRole) : AppState()
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val sessionManager = SessionManager(application)

    private val _state = MutableStateFlow<AppState>(
        if (sessionManager.isLoggedIn) AppState.PendingBiometric else AppState.Guest
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    // Umkreisfilter: siehe ShopFilterState (shared), gemeinsam mit iOS


    val savedEmail: String get() = sessionManager.savedEmail
    val savedPassword: String get() = sessionManager.savedPassword
    val cachedRole: UserRole get() = sessionManager.savedRole.toUserRole()

    private var keepAliveJob: Job? = null

    fun onLoginSuccess(email: String, password: String, role: UserRole) {
        sessionManager.savedEmail    = email
        sessionManager.savedPassword = password
        sessionManager.isLoggedIn    = true
        sessionManager.savedRole     = role.name
        _state.value = AppState.Authenticated(role)
        startSessionKeepAlive()
        tryRestoreChatBackup(password)
    }

    fun onBiometricSuccess(role: UserRole) {
        sessionManager.savedRole = role.name
        _state.value = AppState.Authenticated(role)
        startSessionKeepAlive()
        tryRestoreChatBackup(sessionManager.savedPassword)
    }

    // Gerätewechsel-Wiederherstellung: läuft im Hintergrund, blockiert den Login nicht.
    // UserSessionState.chatUserId ist zu diesem Zeitpunkt bereits durch UserRoleLoader.getRole()
    // (aus /user/me) gesetzt, da role dort vorher geladen wurde.
    private fun tryRestoreChatBackup(password: String) {
        val userId = UserSessionState.chatUserId
        if (userId <= 0 || password.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            ChatBackup.tryRestoreIfNeeded(userId, password)
        }
    }

    fun onBiometricCancelled() {
        _state.value = AppState.Guest
        stopSessionKeepAlive()
    }

    fun logout() {
        stopSessionKeepAlive()
        sessionManager.clearSession()   // Credentials & biometricEnabled bleiben für Fingerprint-Login

        // FCM-Token vor dem Löschen der Sitzung vom Server entfernen, damit keine Pushes
        // mehr für diesen Nutzer an dieses Gerät gehen (gleiche Sitzung wie die App).
        runBlocking(Dispatchers.IO) {
            try { kotlinx.coroutines.withTimeout(5_000) { SmhFirebaseMessagingService.unregister() } } catch (_: Exception) {}
        }

        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        getApplication<Application>().getSharedPreferences("datennutzung", android.content.Context.MODE_PRIVATE)
            .edit().clear().apply()
        de.sags_mit_honig.app.ui.components.clearProfilePictureCache()
        de.sags_mit_honig.app.utils.UserSessionState.reset()
        _state.value = AppState.Guest
    }

    private fun startSessionKeepAlive() {
        keepAliveJob?.cancel()
        keepAliveJob = viewModelScope.launch {
            var consecutiveFailures = 0
            while (true) {
                delay(SESSION_CHECK_INTERVAL)
                if (_state.value !is AppState.Authenticated) break

                val sessionState = SessionChecker.checkSession()
                Log.d(TAG, "Session check: $sessionState")

                when (sessionState) {
                    de.sags_mit_honig.app.utils.SessionState.VALID -> {
                        consecutiveFailures = 0
                    }
                    de.sags_mit_honig.app.utils.SessionState.NETWORK_ERROR -> {
                        // Netzwerkproblem → eingeloggt bleiben, nicht ausloggen
                        Log.d(TAG, "Session check: Netzwerkfehler, kein Logout")
                        consecutiveFailures++
                    }
                    de.sags_mit_honig.app.utils.SessionState.EXPIRED -> {
                        if (!sessionManager.hasCredentials()) { logout(); break }
                        Log.d(TAG, "Session abgelaufen, Re-Login …")
                        val ok = AutoLogin.login(sessionManager.savedEmail, sessionManager.savedPassword)
                        if (ok) {
                            consecutiveFailures = 0
                            CookieManager.getInstance().flush()
                            val freshRole = UserRoleLoader.getRole()
                            sessionManager.savedRole = freshRole.name
                            _state.value = AppState.Authenticated(freshRole)
                            Log.d(TAG, "Re-Login erfolgreich, role=$freshRole")
                        } else {
                            consecutiveFailures++
                            Log.w(TAG, "Re-Login fehlgeschlagen ($consecutiveFailures)")
                            // Erst nach 3 aufeinanderfolgenden Fehlern ausloggen
                            if (consecutiveFailures >= 3) { logout(); break }
                        }
                    }
                }
            }
        }
    }

    private fun stopSessionKeepAlive() {
        keepAliveJob?.cancel()
        keepAliveJob = null
    }

    private fun String.toUserRole(): UserRole = when (this.uppercase()) {
        "ADMIN"  -> UserRole.ADMIN
        "DEALER" -> UserRole.DEALER
        "USER"   -> UserRole.USER
        else     -> UserRole.GUEST
    }
}
