package de.sags_mit_honig.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import de.sags_mit_honig.app.ui.screens.AndroidPlatformScreens
import de.sags_mit_honig.shared.web.LocalPlatformScreens
import de.sags_mit_honig.shared.ui.LocalAppActions
import de.sags_mit_honig.app.ui.AndroidAppActions
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import de.sags_mit_honig.app.ui.AppState
import de.sags_mit_honig.app.ui.AppViewModel
import de.sags_mit_honig.app.ui.screens.AccountScreen
import de.sags_mit_honig.app.ui.screens.LoginScreen
import de.sags_mit_honig.app.ui.screens.MainScreen
import de.sags_mit_honig.app.ui.screens.RegisterScreen
import de.sags_mit_honig.app.ui.screens.ShopScreen
import de.sags_mit_honig.app.ui.theme.SagsMitHonigTheme
import de.sags_mit_honig.app.utils.ActivationClient
import de.sags_mit_honig.app.utils.AutoLogin
import de.sags_mit_honig.app.utils.BiometricHelper
import de.sags_mit_honig.app.utils.UserRoleLoader
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {

    private val viewModel: AppViewModel by viewModels()

    // Android 13+: POST_NOTIFICATIONS muss zur Laufzeit angefragt werden
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* Ergebnis ignorieren */ }

    // App läuft schon (z. B. QR-Code erneut gescannt): Gutschein-Link auch hier übernehmen
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        de.sags_mit_honig.app.utils.gutscheinCodeAusLink(intent.data?.toString())
            ?.let { de.sags_mit_honig.app.utils.UserSessionState.pendingGutscheinCode = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // shared-Code (Einstellungsspeicher u. a.) braucht den App-Kontext
        de.sags_mit_honig.shared.compat.AndroidPlatform.init(this)
        val appContext = applicationContext
        // Ende-zu-Ende-Chat: Kryptografie über libsignal-android, Logik gemeinsam (shared)
        de.sags_mit_honig.shared.e2e.SignalEngines.factory = { userId ->
            de.sags_mit_honig.app.crypto.AndroidSignalEngine(appContext, userId)
        }
        // Anmeldung mit Google/Apple; Sicherungs-Kennwort verschlüsselt wie die Zugangsdaten
        de.sags_mit_honig.shared.auth.SocialAuth.plattform = de.sags_mit_honig.app.utils.AndroidSocialPlattform(this)
        de.sags_mit_honig.shared.e2e.ChatBackup.kennwortSpeicher = object : de.sags_mit_honig.shared.e2e.ChatBackup.KennwortSpeicher {
            override fun lesen(userId: Int) = de.sags_mit_honig.app.utils.SessionManager(appContext).sicherungsKennwort(userId)
            override fun schreiben(userId: Int, kennwort: String) =
                de.sags_mit_honig.app.utils.SessionManager(appContext).sicherungsKennwort(userId, kennwort)
        }
        de.sags_mit_honig.shared.e2e.ChatBackup.geraetEntsperren = {
            val helper = BiometricHelper(this)
            if (!helper.isAvailable()) true
            else kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                helper.authenticate(
                    onSuccess = { if (cont.isActive) cont.resumeWith(Result.success(true)) },
                    onError   = { if (cont.isActive) cont.resumeWith(Result.success(false)) },
                )
            }
        }
        // Chat-Sicherung (shared) mit dem gespeicherten Passwort; Push des gelesenen Chats entfernen
        de.sags_mit_honig.shared.e2e.ChatBackup.passwordProvider = {
            de.sags_mit_honig.app.utils.SessionManager(appContext).savedPassword
        }
        de.sags_mit_honig.shared.e2e.ChatTransport.onPlaintextCached = { userId ->
            de.sags_mit_honig.shared.e2e.ChatBackup.scheduleBackupUpload(userId)
        }
        de.sags_mit_honig.app.ui.screens.ChatBridge.onChatSeen = { chatId ->
            de.sags_mit_honig.app.ui.screens.cancelChatPushNotification(appContext, chatId)
        }
        enableEdgeToEdge()

        // Benachrichtigungs-Erlaubnis anfragen (einmalig, Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val biometricHelper = BiometricHelper(this)

        val activationUri = intent?.data
        // QR-Code der Geschenkkarte: Gutschein-Code merken, MainScreen löst ihn ein
        if (savedInstanceState == null) de.sags_mit_honig.app.utils.gutscheinCodeAusLink(activationUri?.toString())
            ?.let { de.sags_mit_honig.app.utils.UserSessionState.pendingGutscheinCode = it }
        // Rückkehr aus dem Browser nach der Anmeldung mit Apple
        val isSocialRueckkehr = activationUri?.scheme == "smhapp" && activationUri?.host == "auth"
        // Der Code gilt nur einmal: beim Neuaufbau der Activity (Drehen) nicht erneut einlösen
        if (isSocialRueckkehr && savedInstanceState == null) de.sags_mit_honig.shared.auth.SocialAuth.browserRueckkehr(activationUri.toString())
        val isActivationLink = activationUri?.scheme == "smhapp" && activationUri?.host == "activate"
        val isChatLink = activationUri?.scheme == "smhapp" && activationUri?.host == "chat"
        if (isChatLink) {
            // Deep-Link: smhapp://chat?chatId=X — chatId ist Query-Parameter, kein Pfadsegment
            val chatId = activationUri?.getQueryParameter("chatId")?.toIntOrNull()
            if (chatId != null) de.sags_mit_honig.app.utils.UserSessionState.pendingChatId = chatId
        }
        val isDateiLink = activationUri?.scheme == "smhapp" && activationUri?.host == "datei"
        if (isDateiLink) {
            val dateiId = activationUri?.pathSegments?.getOrNull(0)?.toIntOrNull()
            if (dateiId != null) de.sags_mit_honig.app.utils.UserSessionState.pendingDateiId = dateiId
        }
        val isKalenderLink = activationUri?.scheme == "smhapp" && activationUri?.host == "kalender"
        if (isKalenderLink) {
            val eventId = activationUri?.getQueryParameter("eventId")?.toIntOrNull()
            if (eventId != null) de.sags_mit_honig.app.utils.UserSessionState.pendingKalenderEventId = eventId
        }
        val isBusinessOrderLink = activationUri?.scheme == "smhapp" && activationUri?.host == "businessorders"
        if (isBusinessOrderLink) {
            val orderId = activationUri?.getQueryParameter("orderId")?.toIntOrNull()
            de.sags_mit_honig.app.utils.UserSessionState.pendingBusinessOrderId = orderId ?: 0
        }
        val host = activationUri?.takeIf { it.scheme == "smhapp" }?.host
        when (host) {
            "support" -> {
                de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "support"
                activationUri?.getQueryParameter("ticketId")?.toIntOrNull()?.let {
                    de.sags_mit_honig.app.utils.UserSessionState.pendingSupportTicketId = it
                }
            }
            "bestellungen"  -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "bestellungen"
            "patenschaften" -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "patenschaften"
            "aufgaben"      -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "aufgaben"
            "hinweise"      -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "hinweise"
            "umfragen"      -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "umfragen"
            "mitglieder"    -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "mitglieder"
            "vereine"       -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "vereine"
            "vereinsstatus" -> de.sags_mit_honig.app.utils.UserSessionState.pendingScreen = "vereinsstatus"
        }

        setContent {
            // Gemeinsame Bildschirme (shared) zeigen Webseiten/PDFs über die bewährten Android-Bildschirme
            val appActions = remember { AndroidAppActions(this@MainActivity, viewModel) }
            CompositionLocalProvider(
                LocalPlatformScreens provides AndroidPlatformScreens,
                LocalAppActions provides appActions,
            ) {
            SagsMitHonigTheme {
                // Dialoge aus gemeinsamem Code (z. B. Datumsauswahl)
                de.sags_mit_honig.shared.compat.CompatDialogHost()
                val state by viewModel.state.collectAsState()

                var guestScreen by remember { mutableStateOf(if (isSocialRueckkehr) "login" else "home") }
                var activationHandled by remember { mutableStateOf(false) }

                if (isActivationLink && !activationHandled) {
                    activationHandled = true
                    val pathSegments = activationUri?.pathSegments ?: emptyList()
                    val username = pathSegments.getOrNull(0) ?: ""
                    val activationKey = pathSegments.getOrNull(1) ?: ""

                    if (username.isNotBlank() && activationKey.isNotBlank()) {
                        LaunchedEffect(Unit) {
                            val activated = ActivationClient.activate(username, activationKey)
                            if (activated) {
                                val sm = de.sags_mit_honig.app.utils.SessionManager(this@MainActivity)
                                if (sm.hasCredentials()) {
                                    val ok = AutoLogin.login(sm.savedEmail, sm.savedPassword)
                                    if (ok) {
                                        android.webkit.CookieManager.getInstance().flush()
                                        val role = UserRoleLoader.getRole()
                                        viewModel.onLoginSuccess(sm.savedEmail, sm.savedPassword, role)
                                    } else {
                                        guestScreen = "login"
                                    }
                                } else {
                                    guestScreen = "login"
                                }
                            } else {
                                guestScreen = "login"
                            }
                        }
                    }
                }

                when (val s = state) {
                    // ── Nicht angemeldet ────────────────────────────────────────────
                    is AppState.Guest -> {
                        when (guestScreen) {
                            "login" -> LoginScreen(
                                prefillEmail = viewModel.savedEmail,
                                onLoginSuccess = { email, password ->
                                    lifecycleScope.launch {
                                        android.webkit.CookieManager.getInstance().flush()
                                        val role = UserRoleLoader.getRole()
                                        viewModel.onLoginSuccess(email, password, role)
                                        guestScreen = "home"
                                    }
                                },
                                onRegisterRequested = { guestScreen = "register" },
                            )
                            "register" -> RegisterScreen(
                                onBack = { guestScreen = "home" },
                                onNavigateToLogin = { guestScreen = "login" },
                                onRegisterSuccess = { email, password ->
                                    lifecycleScope.launch {
                                        android.webkit.CookieManager.getInstance().flush()
                                        val role = UserRoleLoader.getRole()
                                        viewModel.onLoginSuccess(email, password, role)
                                        guestScreen = "home"
                                    }
                                },
                            )
                            else -> GuestMainScreen(
                                onLoginRequested    = { guestScreen = "login" },
                                onRegisterRequested = { guestScreen = "register" },
                                // Konto-Tab für Gäste: gleich das Anmeldeformular (Registrieren ist dort verlinkt)
                                anmeldung = {
                                    LoginScreen(
                                        prefillEmail = viewModel.savedEmail,
                                        onLoginSuccess = { email, password ->
                                            lifecycleScope.launch {
                                                android.webkit.CookieManager.getInstance().flush()
                                                val role = UserRoleLoader.getRole()
                                                viewModel.onLoginSuccess(email, password, role)
                                                guestScreen = "home"
                                            }
                                        },
                                        onRegisterRequested = { guestScreen = "register" },
                                    )
                                },
                            )
                        }
                    }

                    // ── War angemeldet, App-Neustart → Fingerabdruck ─────────────
                    is AppState.PendingBiometric -> {
                        // Lade-Anzeige während Biometrie / Auto-Login läuft
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }

                        LaunchedEffect(Unit) {
                            // Schon während der Fingerabdruck-Abfrage vorbereiten: Cookie-Speicher (WebView),
                            // DNS und TLS kosten beim Kaltstart sonst mehrere Sekunden in der ersten Anfrage.
                            // Ist die Sitzung noch gültig, entfällt die erneute Anmeldung ganz.
                            val sitzung = lifecycleScope.async(Dispatchers.IO) {
                                android.webkit.CookieManager.getInstance()
                                de.sags_mit_honig.app.utils.SessionChecker.checkSession()
                            }
                            suspend fun doAutoLogin() {
                                // Bis zu 3 Versuche mit kurzer Pause — Netzwerk beim App-Start
                                // ist manchmal noch nicht bereit
                                var ok = sitzung.await() == de.sags_mit_honig.app.utils.SessionState.VALID
                                if (!ok) for (attempt in 1..3) {
                                    ok = AutoLogin.login(viewModel.savedEmail, viewModel.savedPassword)
                                    if (ok) break
                                    if (attempt < 3) delay(1500L * attempt)
                                }
                                if (ok) {
                                    viewModel.onBiometricSuccess(viewModel.cachedRole)
                                    val freshRole = UserRoleLoader.getRole()
                                    viewModel.onBiometricSuccess(freshRole)
                                } else {
                                    viewModel.logout()
                                }
                            }

                            if (biometricHelper.isAvailable()) {
                                biometricHelper.authenticate(
                                    onSuccess = {
                                        lifecycleScope.launch { doAutoLogin() }
                                    },
                                    onError = {
                                        // Fingerabdruck abgebrochen → Login-Formular zeigen
                                        guestScreen = "login"
                                        viewModel.onBiometricCancelled()
                                    },
                                )
                            } else {
                                // Kein Fingerabdrucksensor → direkt per gespeicherten Daten
                                doAutoLogin()
                            }
                        }
                    }

                    // ── Angemeldet mit Rolle ─────────────────────────────────────
                    is AppState.Authenticated -> {
                        LaunchedEffect(Unit) {
                            try {
                                val token = FirebaseMessaging.getInstance().token.await()
                                // Netzwerkzugriff muss auf IO laufen: auf dem Main-Thread wirft
                                // Android NetworkOnMainThreadException, die sendTokenToServer still
                                // verschluckt - der Token kam so nie beim Server an.
                                withContext(Dispatchers.IO) {
                                    SmhFirebaseMessagingService.sendTokenToServer(token)
                                }
                            } catch (_: Exception) {}
                        }
                        MainScreen(
                            userRole = s.role,
                            onLogout = {
                                guestScreen = "home"
                                viewModel.logout()
                            },
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun GuestMainScreen(
    onLoginRequested: () -> Unit,
    onRegisterRequested: () -> Unit,
    anmeldung: @Composable () -> Unit,
) {
    var selectedTab by remember { mutableStateOf("shop") }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == "shop",
                    onClick  = { selectedTab = "shop" },
                    icon     = { Icon(Icons.Filled.ShoppingCart, contentDescription = "Shop") },
                    label    = { Text("Shop") },
                )
                NavigationBarItem(
                    selected = selectedTab == "account",
                    onClick  = { selectedTab = "account" },
                    icon     = { Icon(Icons.Filled.AccountCircle, contentDescription = "Konto") },
                    label    = { Text("Konto") },
                )
            }
        },
    ) { paddingValues ->
        when (selectedTab) {
            "shop"    -> ShopScreen(onLogout = {}, onLoginRequired = onLoginRequested)
            "account" -> Box(Modifier.padding(paddingValues)) { anmeldung() }
        }
        // Gutschein-Link ohne Anmeldung: Hinweis, eingelöst wird nach dem Anmelden
        de.sags_mit_honig.app.ui.screens.GutscheinLinkHost(angemeldet = false)
    }
}
