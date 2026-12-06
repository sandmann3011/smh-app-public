package de.sags_mit_honig.web

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.ui.graphics.Color
import de.sags_mit_honig.app.ui.screens.refreshVereinStatus
import de.sags_mit_honig.app.ui.theme.SagsMitHonigTheme
import de.sags_mit_honig.app.utils.SessionChecker
import de.sags_mit_honig.app.utils.SessionState
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserRoleLoader
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.auth.SocialAnbieter
import de.sags_mit_honig.shared.auth.SocialAuth
import de.sags_mit_honig.shared.auth.SocialPlattform
import de.sags_mit_honig.shared.e2e.ChatBackup
import de.sags_mit_honig.shared.e2e.ChatTransport
import de.sags_mit_honig.shared.e2e.WebSignalEngine
import de.sags_mit_honig.shared.net.SmhHttp
import de.sags_mit_honig.shared.ui.LoginForm
import io.ktor.client.request.get
import kotlinx.coroutines.launch

private enum class WebTab(val label: String) { VEREIN("Verein"), LANDESVERBAND("Landesverband") }

/**
 * Web-Modul für Vereine und Landesverband: Anmeldung, dann die Bereiche als Tabs.
 * Stufe 1 (Grundgerüst): Inhalte der Bereiche folgen.
 */
@Composable
fun WebApp() {
    SagsMitHonigTheme(darkTheme = false) { WebFarben {
        val scope = rememberCoroutineScope()
        var starting by remember { mutableStateOf(true) }
        var role by remember { mutableStateOf(UserRole.GUEST) }
        var statusLoaded by remember { mutableStateOf(false) }
        // Passwort nur für diese Sitzung im Speicher (Schlüssel der Chat-Sicherung); nie gespeichert
        var sessionPassword by remember { mutableStateOf("") }

        remember {
            WebSignalEngine.install()
            SocialAuth.plattform = object : SocialPlattform {
                // Weiterleitung zum Anbieter; danach kommt der Browser angemeldet zurück nach /web/
                override fun browserAnmeldung(anbieter: SocialAnbieter) {
                    kotlinx.browser.window.location.href = "/index.php/auth/${anbieter.key}/start?target=web"
                }
            }
            ChatBackup.passwordProvider = { sessionPassword }
            ChatBackup.rememberSessionPassword = { sessionPassword = it }
            ChatTransport.onPlaintextCached = { userId -> ChatBackup.scheduleBackupUpload(userId) }
            // Im Browser zügig sichern; beim Verlassen sofort, beim Schließen ggf. nachfragen
            ChatBackup.uploadDebounceMs = 1_500L
            onPageLeave(onHidden = { ChatBackup.flushPending() }, isBusy = { ChatBackup.isUploadPending })
        }

        LaunchedEffect(Unit) {
            role = if (SessionChecker.checkSession() == SessionState.VALID) UserRoleLoader.getRole() else UserRole.GUEST
            starting = false
        }
        // Nach dem Anmelden: Verein, Mitgliedschaft und Vorstandsstatus laden
        LaunchedEffect(role) {
            statusLoaded = false
            if (role != UserRole.GUEST) {
                refreshVereinStatus()
                // Neuer Browser: Chatverlauf aus der Sicherung holen (braucht das Passwort der Anmeldung)
                if (sessionPassword.isNotEmpty()) ChatBackup.tryRestoreIfNeeded(UserSessionState.chatUserId, sessionPassword)
            }
            statusLoaded = true
        }

        fun logout() {
            scope.launch {
                try { SmhHttp.detached { SmhHttp.client.get("https://www.sags-mit-honig.de/index.php/logout") } } catch (_: Exception) {}
                UserSessionState.reset()
                sessionPassword = ""
                role = UserRole.GUEST
            }
        }

        Column(Modifier.fillMaxSize()) {
            // Kopfzeile wie auf der Hauptseite (templates/header.php + navbar.php)
            SeitenKopf()
            Surface(Modifier.fillMaxWidth().weight(1f), color = MaterialTheme.colorScheme.background) {
                when {
                    role == UserRole.GUEST && !starting -> LoginPage(onLoggedIn = { r, password -> sessionPassword = password; role = r })
                    starting || !statusLoaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else -> Portal(role = role, onLogout = ::logout)
                }
            }
        }
    } }
}

// Farben der Hauptseite (sags-mit-honig.de): Grün #82ae46, helles Grau der Navigationsleiste
private val SeitenGruen = Color(0xFF82AE46)

@Composable
private fun WebFarben(content: @Composable () -> Unit) {
    val basis = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = basis.copy(
            primary = SeitenGruen, onPrimary = Color.White,
            primaryContainer = Color(0xFFE5F0D6), onPrimaryContainer = Color(0xFF253A0B),
            secondary = Color(0xFF5E7F33), onSecondary = Color.White,
            secondaryContainer = Color(0xFFE5F0D6), onSecondaryContainer = Color(0xFF253A0B),
            background = Color.White, surface = Color.White,
            surfaceVariant = Color(0xFFF1F0EA), surfaceContainer = Color(0xFFF7F6F2),
            surfaceContainerLow = Color(0xFFFAF9F6), surfaceContainerHigh = Color(0xFFF1F0EA),
            outlineVariant = Color(0xFFE2E0D8),
        ),
        typography = MaterialTheme.typography,
        content = content,
    )
}

/** Titelzeile des Portals unter der Kopfzeile der Hauptseite: Name, Untertitel, Aktionen. */
@Composable
private fun PortalKopf(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().widthIn(max = 1440.dp).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title.uppercase(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold,
                    color = Color(0xE6000000), maxLines = 1)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
            }
            actions()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun LoginPage(onLoggedIn: (UserRole, String) -> Unit) {
    // Das Anmeldeformular scrollt selbst
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        PortalKopf(title = "Vereinsportal", subtitle = "Anmeldung für Mitglieder und Vereine")
        Box(Modifier.widthIn(max = 480.dp).fillMaxHeight().padding(16.dp)) {
            LoginForm(onLoggedIn = { r, credentials -> onLoggedIn(r, credentials.password) })
        }
    }
}

@Composable
private fun Portal(role: UserRole, onLogout: () -> Unit) {
    val tabs = buildList {
        if (UserSessionState.isVereinsMitglied || UserSessionState.hasVereinsZugang) add(WebTab.VEREIN)
        if (role == UserRole.LVB || role == UserRole.ADMIN) add(WebTab.LANDESVERBAND)
    }
    var selected by remember(tabs) { mutableStateOf(tabs.firstOrNull()) }

    Column(Modifier.fillMaxSize()) {
        PortalKopf(
            title = UserSessionState.vereinName.ifBlank { "Vereinsportal" },
            subtitle = "${UserSessionState.firstName} ${UserSessionState.lastName}".trim().ifBlank { null },
            actions = {
                OutlinedButton(onClick = onLogout) {
                    Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Abmelden")
                }
            },
        )
        if (tabs.size > 1) {
            TabRow(selectedTabIndex = tabs.indexOf(selected).coerceAtLeast(0)) {
                tabs.forEach { tab ->
                    Tab(selected = tab == selected, onClick = { selected = tab }, text = { Text(tab.label) })
                }
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when (selected) {
                null -> Hinweis(
                    "Kein Vereinszugang",
                    "Das Vereinsportal steht Mitgliedern eines Vereins und dem Landesverband offen.",
                )
                WebTab.VEREIN -> VereinDashboard()
                WebTab.LANDESVERBAND -> LvbDashboard(role)
            }
        }
    }
}

@Composable
private fun Hinweis(titel: String, text: String) {
    Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titel, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
