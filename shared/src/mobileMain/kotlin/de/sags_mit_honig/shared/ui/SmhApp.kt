package de.sags_mit_honig.shared.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.ui.components.GuestAccountContent
import de.sags_mit_honig.app.ui.components.LocationFilterSheet
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.ui.screens.*
import kotlinx.coroutines.delay
import de.sags_mit_honig.app.ui.screens.LvbScreen
import de.sags_mit_honig.app.ui.screens.OvbScreen
import de.sags_mit_honig.app.ui.screens.VerbandScreen
import de.sags_mit_honig.app.ui.screens.BusinessScreen
import de.sags_mit_honig.app.ui.screens.RegisterScreen
import de.sags_mit_honig.app.ui.screens.ShopScreen
import de.sags_mit_honig.app.ui.screens.AccountScreen
import de.sags_mit_honig.app.ui.screens.CartScreen
import de.sags_mit_honig.app.ui.screens.CustomerScreen
import de.sags_mit_honig.app.ui.screens.DashboardScreen
import de.sags_mit_honig.app.ui.screens.MyOrdersScreen
import de.sags_mit_honig.app.ui.screens.MyPatenschaftScreen
import de.sags_mit_honig.app.ui.screens.MyVouchersScreen
import de.sags_mit_honig.app.ui.screens.ProductDetailScreen
import de.sags_mit_honig.app.ui.screens.PagedNavigationBar
import de.sags_mit_honig.app.ui.screens.ProductListContent
import de.sags_mit_honig.app.ui.screens.tabsForRole
import de.sags_mit_honig.app.ui.theme.SagsMitHonigTheme
import de.sags_mit_honig.app.utils.AutoLogin
import de.sags_mit_honig.app.utils.LoginResult
import de.sags_mit_honig.app.utils.SessionChecker
import de.sags_mit_honig.app.utils.SessionState
import de.sags_mit_honig.app.utils.ShopFilterState
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserRoleLoader
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.auth.Credentials
import de.sags_mit_honig.shared.auth.DeviceAuth
import de.sags_mit_honig.shared.auth.NoDeviceAuth
import de.sags_mit_honig.shared.net.SessionCookieJar
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Einstieg der gemeinsamen Oberfläche (aktuell von iOS genutzt).
// Stand: Anmeldung (gespeicherte Zugangsdaten + Face ID), Tabs je nach Rolle
// (gleiche Logik wie Android) und der Einkaufsbereich (Produkte, Warenkorb,
// Kasse, Bestellungen, Gutscheine, Patenschaft). Weitere Bereiche werden nach
// und nach aus der Android-App übernommen; bis dahin zeigt ein Klick einen
// Platzhalter.
// ---------------------------------------------------------------------------

private const val URL_LOGIN    = "native://login"
private const val URL_REGISTER = "native://register"
private const val URL_SHOP     = "native://shop"
private const val URL_CART     = "native://cart"

private const val AUTH_REASON = "Anmeldung bei Sags mit Honig"

@Composable
fun SmhApp(auth: DeviceAuth = NoDeviceAuth) {
    SagsMitHonigTheme {
        val scope = rememberCoroutineScope()
        var role        by remember { mutableStateOf(UserRole.GUEST) }
        var starting    by remember { mutableStateOf(true) }
        var selectedKey by remember { mutableStateOf("shop") }
        var neustartZaehler by remember { mutableStateOf(0) }   // erneuter Klick auf aktiven Menüpunkt → Hauptseite
        var openItem    by remember { mutableStateOf<MenuItem?>(null) }
        var productSlug by remember { mutableStateOf<String?>(null) }     // Produktseite direkt (z. B. Gutschein kaufen)
        var showFilterSheet by remember { mutableStateOf(false) }
        var hasSavedLogin by remember { mutableStateOf(auth.savedCredentials() != null) }
        val current = openItem
        val close = { openItem = null }
        val requireLogin = { productSlug = null; openItem = MenuItem("Anmelden", URL_LOGIN) }

        /** Meldet mit gespeicherten Zugangsdaten an (sofern die Sitzung abgelaufen ist). */
        suspend fun loginWithSaved(credentials: Credentials): UserRole {
            if (SessionChecker.checkSession() != SessionState.VALID) {
                when (AutoLogin.loginDetailed(credentials.email, credentials.password).result) {
                    LoginResult.SUCCESS -> {}
                    LoginResult.WRONG_CREDENTIALS -> {
                        // Passwort geändert oder Konto gesperrt: gespeicherte Daten verwerfen
                        auth.clearCredentials()
                        hasSavedLogin = false
                        return UserRole.GUEST
                    }
                    else -> return UserRole.GUEST
                }
            }
            return UserRoleLoader.getRole()
        }

        /** Gespeichertes Konto: erst Face ID / Gerätecode, dann anmelden. */
        suspend fun unlockSavedLogin(): UserRole {
            val credentials = auth.savedCredentials() ?: return UserRole.GUEST
            val unlocked = !auth.canAuthenticate || auth.authenticate(AUTH_REASON)
            return if (unlocked) loginWithSaved(credentials) else UserRole.GUEST
        }

        // Chat-Sicherung: Passwort aus dem Schlüsselbund, Upload nach jeder neu gecachten Nachricht
        remember {
            de.sags_mit_honig.shared.e2e.ChatBackup.geraetEntsperren = {
                !auth.canAuthenticate || auth.authenticate("Sicherungs-Kennwort freigeben")
            }
            de.sags_mit_honig.shared.e2e.ChatBackup.passwordProvider = { auth.savedCredentials()?.password ?: "" }
            de.sags_mit_honig.shared.e2e.ChatTransport.onPlaintextCached = { userId ->
                de.sags_mit_honig.shared.e2e.ChatBackup.scheduleBackupUpload(userId)
            }
        }
        // Nach dem Anmelden: auf einem neuen Gerät die Chat-Sicherung automatisch wiederherstellen
        LaunchedEffect(role) {
            if (role != UserRole.GUEST) {
                de.sags_mit_honig.shared.push.PushRegistration.registerIfNeeded()
                de.sags_mit_honig.shared.e2e.ChatBackup.tryRestoreIfNeeded(UserSessionState.chatUserId)
            }
        }

        // Beim Start: gespeichertes Konto entsperren oder noch gültige Sitzung übernehmen
        LaunchedEffect(Unit) {
            role = if (hasSavedLogin) unlockSavedLogin()
                   else if (SessionChecker.checkSession() == SessionState.VALID) UserRoleLoader.getRole()
                   else UserRole.GUEST
            starting = false
        }

        // Status und Zähler wie Androids MainScreen: beim Anmelden und dann alle 5 Minuten
        // (u. a. Vereinsstatus – „Kommunikation im Verein“ hängt an vereinKommunikation)
        LaunchedEffect(role) {
            if (role == UserRole.GUEST) return@LaunchedEffect
            while (true) {
                refreshVereinStatus()
                refreshAufgabenCount()
                if (role == UserRole.ADMIN) { refreshSupportUnread(); refreshBenachrichtigungenCount() }
                if (role in setOf(UserRole.DEALER, UserRole.ADMIN, UserRole.OVB, UserRole.KVB, UserRole.BVB, UserRole.LVB))
                    refreshDealerSupportUnread()
                if (role == UserRole.DEALER || role == UserRole.ADMIN) refreshBusinessProposalCount()
                if (UserSessionState.hasVereinsZugang) refreshVereinSupportUnread()
                if (role == UserRole.OVB || UserSessionState.hasVereinsZugang) refreshVereinAntraege()
                if (UserSessionState.isVereinsMitglied || UserSessionState.hasVereinsZugang) refreshUnreadChats()
                if (role == UserRole.LVB) refreshLvbUnreadChats()
                if (role == UserRole.BVB) refreshBvbUnreadChats()
                refreshUeberfaelligeAufgaben()
                delay(5 * 60 * 1000L)
            }
        }

        val tabs = remember(role, UserSessionState.hasVereinsZugang, UserSessionState.isVereinsMitglied, UserSessionState.hasDealerAccess) {
            tabsForRole(role, UserSessionState.hasVereinsZugang, UserSessionState.isVereinsMitglied, UserSessionState.hasDealerAccess)
        }
        // Gewählten Tab behalten, solange die Rolle ihn noch hat
        if (tabs.none { it.key == selectedKey }) selectedKey = tabs.first().key

        // Benachrichtigung angetippt: zum Vereins-Tab, der den gemerkten Chat öffnet
        LaunchedEffect(UserSessionState.pendingChatId, tabs) {
            if (UserSessionState.pendingChatId != null && tabs.any { it.key == "ovb" }) {
                openItem = null
                selectedKey = "ovb"
            }
        }

        // Link von der Aktivierungsseite: nach dem Start zur Anmeldung, falls noch niemand angemeldet ist
        LaunchedEffect(UserSessionState.pendingScreen, starting) {
            if (UserSessionState.pendingScreen == "login" && !starting) {
                UserSessionState.pendingScreen = null
                if (role == UserRole.GUEST) openItem = MenuItem("Anmelden", URL_LOGIN)
            }
        }

        fun performLogout() {
            scope.launch {
                de.sags_mit_honig.shared.push.PushRegistration.unregister()
                try { SmhHttp.detached { SmhHttp.client.get("https://www.sags-mit-honig.de/index.php/logout") } } catch (_: Exception) {}
                SessionCookieJar.clear()
                auth.clearCredentials()
                hasSavedLogin = false
                UserSessionState.reset()
                role = UserRole.GUEST
                selectedKey = "account"
            }
        }

        // App-Aktionen für gemeinsame Bildschirme (Abmelden, Hinweise, Passwortwechsel)
        val snackbar = remember { SnackbarHostState() }
        val appActions = remember {
            object : AppActions {
                override fun logout() = performLogout()
                override fun showMessage(text: String) { scope.launch { snackbar.showSnackbar(text) } }
                override fun onPasswordChanged(oldPassword: String, newPassword: String) {
                    val gespeichert = auth.savedCredentials()?.password.orEmpty()
                    // Mit Geräte-Token angemeldet: Token bleibt, es gilt unabhängig vom Passwort
                    if (!de.sags_mit_honig.shared.auth.istGeraeteToken(gespeichert)) {
                        auth.savedCredentials()?.let { auth.saveCredentials(it.copy(password = newPassword)) }
                    }
                    de.sags_mit_honig.shared.e2e.ChatBackup.kontoPasswortGeaendert(UserSessionState.chatUserId, gespeichert, oldPassword, newPassword)
                }
                override fun onEmailChanged(newEmail: String) {
                    auth.savedCredentials()?.let { auth.saveCredentials(it.copy(email = newEmail)) }
                }
                override fun saveCredentials(email: String, password: String) {
                    auth.saveCredentials(Credentials(email, password))
                    hasSavedLogin = true
                }
            }
        }

        CompositionLocalProvider(LocalAppActions provides appActions) {
        Box(Modifier.fillMaxSize()) {
        // Dialoge aus übernommenem Code (z. B. Datumsauswahl)
        de.sags_mit_honig.shared.compat.CompatDialogHost()
        when {
            starting -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            productSlug != null -> ProductDetailScreen(
                slug            = productSlug!!,
                onBack          = { productSlug = null },
                onLoginRequired = requireLogin,
            )

            current?.url == URL_SHOP -> {
                if (showFilterSheet) {
                    LocationFilterSheet(
                        current        = ShopFilterState.locationFilter,
                        userDefaultPlz = "",
                        onApply        = { ShopFilterState.locationFilter = it; showFilterSheet = false },
                        onDismiss      = { showFilterSheet = false },
                    )
                }
                ProductListContent(
                    locationFilter  = ShopFilterState.locationFilter,
                    onFilterClick   = { showFilterSheet = true },
                    onBack          = close,
                    onLoginRequired = requireLogin,
                    customerId      = null,
                    topBar          = { title, actions ->
                        SmhTopBar(title = title, canNavigateBack = true, onNavigateBack = close, actions = actions)
                    },
                    productDetail   = { slug, onClose ->
                        ProductDetailScreen(slug = slug, onBack = onClose, onLoginRequired = requireLogin)
                    },
                    cart            = { onClose -> CartScreen(onBack = onClose) },
                )
            }

            current?.url == URL_CART -> CartScreen(onBack = close)

            current?.url == "native://myorders" -> MyOrdersScreen(onBack = close, onLoginRequired = requireLogin)

            current?.url == "native://myvouchers" -> MyVouchersScreen(
                onBack          = close,
                onLoginRequired = requireLogin,
                onBuyVoucher    = { openItem = null; productSlug = "gutschein" },
            )

            current?.url == "native://meinePatenschaft" -> MyPatenschaftScreen(
                onBack           = close,
                onLoginRequired  = requireLogin,
                onBuyPatenschaft = { openItem = null; productSlug = "Bienenpatenschaft" },
            )

            current?.url == URL_LOGIN -> Scaffold(
                topBar = { SmhTopBar(title = "Anmelden", canNavigateBack = true, onNavigateBack = close) },
            ) { padding ->
                LoginForm(
                    onLoggedIn = { loggedInRole, credentials ->
                        auth.saveCredentials(credentials)
                        hasSavedLogin = true
                        role = loggedInRole
                        openItem = null
                    },
                    modifier            = Modifier.padding(padding),
                    prefillEmail        = auth.savedCredentials()?.email ?: "",
                    onRegisterRequested = { openItem = MenuItem("Registrieren", URL_REGISTER) },
                    quickLoginLabel     = if (hasSavedLogin) "Mit ${auth.biometryName ?: "gespeichertem Konto"} anmelden" else null,
                    onQuickLogin        = {
                        scope.launch {
                            val r = unlockSavedLogin()
                            if (r != UserRole.GUEST) { role = r; openItem = null }
                        }
                    },
                )
            }

            current?.url == URL_REGISTER -> RegisterScreen(
                onBack            = close,
                onNavigateToLogin = { openItem = MenuItem("Anmelden", URL_LOGIN) },
                onRegisterSuccess = { _, _ ->
                    scope.launch { role = UserRoleLoader.getRole(); openItem = null }
                },
            )

            current?.url?.contains("/logout") == true -> {
                LaunchedEffect(Unit) { performLogout(); openItem = null }
            }

            current != null -> ComingSoonScreen(current.label, close)

            else -> {
                val tab = tabs.first { it.key == selectedKey }
                // Gemeinsame Tab-Bildschirme mit eigener Kopfzeile (wie Android-MainScreen)
                val ownScreen = (tab.key == "account" && role != UserRole.GUEST) ||
                    tab.key in setOf("shop", "business", "dashboard", "customer", "dib", "lvb", "bvb", "kvb", "ovb")
                Scaffold(
                    topBar = {
                        // Der gemeinsame Konto-Bildschirm bringt seine eigene Kopfzeile mit
                        if (!ownScreen) {
                            SmhTopBar(
                                title = if (tab.key == "account") "Mein Konto" else tab.label,
                                showProfilePicture = role != UserRole.GUEST,
                            )
                        }
                    },
                    bottomBar = {
                        PagedNavigationBar(
                            tabs        = tabs,
                            selectedKey = selectedKey,
                            // Erneuter Klick auf den aktiven Menüpunkt: zurück zu dessen Hauptseite
                            onSelect    = { if (it == selectedKey) neustartZaehler++ else selectedKey = it },
                            badgeFor    = { key ->
                                when (key) {
                                    "business"  -> AufgabenState.offeneCount + SupportState.dealerUnreadCount + BusinessProposalState.respondedCount
                                    "dashboard" -> SupportState.unreadCount + BenachrichtigungenState.pendingCount
                                    "ovb"       -> VereinAntraegeState.pendingCount + VereinAntraegeState.unreadChatCount
                                    "lvb"       -> VereinAntraegeState.lvbUnreadChatCount
                                    "bvb"       -> VereinAntraegeState.bvbUnreadChatCount
                                    else        -> 0
                                }
                            },
                        )
                    },
                ) { padding ->
                    val contentModifier = Modifier.padding(padding)
                    when {
                        ownScreen -> Box(Modifier.padding(bottom = padding.calculateBottomPadding())) {
                            key(tab.key, neustartZaehler) {
                            when (tab.key) {
                                "dashboard" -> DashboardScreen(
                                    onLogout             = ::performLogout,
                                    onNavigateToCustomer = { selectedKey = "customer" },
                                )
                                "customer"  -> CustomerScreen(onLogout = ::performLogout)
                                "shop"      -> ShopScreen(onLogout = ::performLogout, onLoginRequired = requireLogin)
                                "business"  -> BusinessScreen(onLogout = ::performLogout, userRole = role)
                                "dib"       -> VerbandScreen(role = UserRole.DIB, onLogout = ::performLogout)
                                "lvb"       -> LvbScreen(userRole = role, onLogout = ::performLogout)
                                "bvb"       -> VerbandScreen(role = UserRole.BVB, onLogout = ::performLogout)
                                "kvb"       -> VerbandScreen(role = UserRole.KVB, onLogout = ::performLogout)
                                "ovb"       -> OvbScreen(onLogout = ::performLogout)
                                else        -> AccountScreen(onLogout = ::performLogout, userRole = role)
                            }
                            }
                        }
                        // Gäste: im Konto-Tab gleich das Anmeldeformular (Registrieren ist dort verlinkt)
                        tab.key == "account" -> LoginForm(
                            onLoggedIn = { loggedInRole, credentials ->
                                auth.saveCredentials(credentials)
                                hasSavedLogin = true
                                role = loggedInRole
                            },
                            modifier            = contentModifier,
                            prefillEmail        = auth.savedCredentials()?.email ?: "",
                            onRegisterRequested = { openItem = MenuItem("Registrieren", URL_REGISTER) },
                            quickLoginLabel     = if (hasSavedLogin) "Mit ${auth.biometryName ?: "gespeichertem Konto"} anmelden" else null,
                            onQuickLogin        = { scope.launch { role = unlockSavedLogin() } },
                        )
                        else -> ComingSoonContent(tab.label, contentModifier)
                    }
                }
            }
        }
        // Gutschein aus dem QR-Code der Geschenkkarte (Universal Link) einlösen
        if (!starting) de.sags_mit_honig.app.ui.screens.GutscheinLinkHost(angemeldet = role != UserRole.GUEST)
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
        }
        }
    }
}
