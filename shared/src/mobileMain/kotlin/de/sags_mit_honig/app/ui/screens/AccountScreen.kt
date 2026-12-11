package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.ui.components.GuestAccountContent
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.shared.ui.ComingSoonScreen
import de.sags_mit_honig.shared.ui.LocalAppActions
import de.sags_mit_honig.shared.web.LocalPlatformScreens

@Composable
fun AccountScreen(
    isGuest: Boolean = false,
    onLogout: () -> Unit,
    onLoginRequested: () -> Unit = {},
    onRegisterRequested: () -> Unit = {},
    userRole: UserRole = UserRole.GUEST,
) {
    var activeItem by remember { mutableStateOf<MenuItem?>(null) }
    val platformScreens = LocalPlatformScreens.current
    val appActions = LocalAppActions.current

    if (activeItem?.url?.contains("/logout") == true) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val cookies = CookieManager.getInstance()
                        .getCookie("https://www.sags-mit-honig.de")
                    val conn = URL("https://www.sags-mit-honig.de/index.php/logout")
                        .openConnection() as HttpURLConnection
                    conn.apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 5000
                        readTimeout = 5000
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                        if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                    }
                    conn.responseCode
                    conn.disconnect()
                } catch (_: Exception) {}
            }
            onLogout()
        }
        return
    }

    // Passwort und E-Mail werden über „Mein Konto“ geändert: „Zurück“ führt wieder dorthin
    val meinKonto = remember { MenuItem("Mein Konto", "native://myaccount", "Persönliche Daten") }
    val zurueck = { activeItem = meinKonto }
    if (activeItem?.url == "native://myaccount") {
        MyAccountNativeScreen(
            onBack = { activeItem = null },
            onChangeEmail = { activeItem = MenuItem("E-Mail ändern", "native://changeEmail") },
            onChangePassword = { activeItem = MenuItem("Passwort ändern", "native://changePassword") },
            onDeleteAccount = { activeItem = MenuItem("Benutzerkonto löschen", "native://deleteAccount") },
        )
        return
    }
    if (activeItem?.url == "native://changePassword") {
        ChangePasswordNativeScreen(onBack = zurueck, onPasswordChanged = appActions::onPasswordChanged)
        return
    }
    if (activeItem?.url == "native://changeEmail") {
        ChangeEmailNativeScreen(onBack = zurueck, onEmailChanged = appActions::onEmailChanged)
        return
    }
    if (activeItem?.url == "native://profilePicture") { ProfilePictureNativeScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://deliveryAddresses") { MyDeliveryAddressesNativeScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://blockierteNutzer") { BlockierteNutzerScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://pushEinstellungen") { PushEinstellungenScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://newsletter") { NewsletterNativeScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://myDevices") { MyDevicesScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://chatBackup") { ChatBackupScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://appBewerten") { AppBewertenScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://opensource") { OpenSourceScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://datenschutz")  { InfoPageScreen(title = "Datenschutzerklärung", path = "/smh-app/info/datenschutz", onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://datenzugriff")  { DatenzugriffScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://datennutzung")   { DatennutzungScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://haendlerzugang") {
        BusinessAccountNativeScreen(onBack = { activeItem = null }, onLogout = onLogout)
        return
    }
    if (activeItem?.url == "native://vereinsfunktionen") { VereinsFunktionenScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://vereinszugang") { VereinsZugangNativeScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://vereinsnetzwerk") { VereinsNetzwerkNativeScreen(onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://startTab") { StartTabNativeScreen(onBack = { activeItem = null }, userRole = userRole); return }
    if (activeItem?.url == "native://impressum")   { InfoPageScreen(title = "Impressum",   path = "/smh-app/info/impressum",   onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://agb")         { InfoPageScreen(title = "AGB",         path = "/smh-app/info/agb",         onBack = { activeItem = null }); return }
    if (activeItem?.url == "native://deleteAccount") {
        DeleteAccountScreen(
            onBack    = zurueck,
            onDeleted = { onLogout() },
        )
        return
    }

    activeItem?.let { item ->
        when {
            // Plattform-eigene Bildschirme (Android: z. B. Chat-Sicherung)
            platformScreens.hasNativeScreen(item.url) ->
                platformScreens.NativeScreen(item.url, item.label, onBack = { activeItem = null })
            item.url.startsWith("native://") ->
                ComingSoonScreen(item.label, onBack = { activeItem = null })
            else ->
                platformScreens.WebPage(title = item.label, url = item.url, onBack = { activeItem = null })
        }
        return
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Mein Konto", showProfilePicture = true) },
    ) { padding ->
        if (isGuest) {
            GuestAccountContent(
                onLoginRequested    = onLoginRequested,
                onRegisterRequested = onRegisterRequested,
                modifier            = Modifier.padding(padding),
            )
        } else {
            // Händlerzugang mit Status: „aktiviert“ für Händler, sonst „beantragen“
            val haendler = userRole == UserRole.DEALER || userRole == UserRole.ADMIN
            // „App bewerten“ nur, wenn per Portal-Parameter APPBEWERTUNG freigeschaltet
            var bewertungSichtbar by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { bewertungSichtbar = ladeAppBewertung()?.verfuegbar == true }
            val eintraege = remember(userRole, bewertungSichtbar) {
                NavTabs.account.filter { it.url != "native://appBewerten" || bewertungSichtbar }.map {
                    if (it.url != "native://haendlerzugang") it
                    else it.copy(status = if (haendler) "aktiviert" else "beantragen", statusErledigt = haendler)
                }
            }
            MenuList(
                items       = eintraege,
                onItemClick = { activeItem = it },
                modifier    = Modifier.padding(padding),
            )
        }
    }
}
