package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.tracking.AppTracker
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.launch

@Composable
fun BusinessScreen(onLogout: () -> Unit, userRole: UserRole = UserRole.DEALER) {
    var activeItem          by remember { mutableStateOf<MenuItem?>(null) }
    val offeneAufgaben         = AufgabenState.offeneCount
    val dealerSupportUnread    = SupportState.dealerUnreadCount
    val respondedProposals     = BusinessProposalState.respondedCount
    val scope                  = rememberCoroutineScope()
    var navToStandId        by remember { mutableStateOf(0) }
    var navToStockId        by remember { mutableStateOf(0) }
    val pendingBusinessOrderId = UserSessionState.pendingBusinessOrderId

    LaunchedEffect(Unit) { refreshBusinessProposalCount() }

    // Deep-Link aus Push-Erinnerung (offene/unbezahlte Bestellung): direkt zur
    // Bestellübersicht springen, dort wird initialOrderId ausgewertet.
    LaunchedEffect(pendingBusinessOrderId) {
        if (pendingBusinessOrderId != null) {
            activeItem = MenuItem("Bestellungen bei mir", "native://businessorders")
        }
    }

    if (activeItem?.url == "native://bienenstaende") {
        BienenstaendeScreen(
            onBack         = { activeItem = null; navToStandId = 0; navToStockId = 0 },
            initialStandId = navToStandId,
            initialStockId = navToStockId,
        )
        return
    }

    if (activeItem?.url == "native://mystatistics") {
        MyStatisticsScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://preisvergleich") {
        PriceComparisonScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://myproducts") {
        ProduktVerwaltungScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://myrechnungen") {
        MeineRechnungenScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://businessorders") {
        BusinessOrdersScreen(
            onBack = {
                activeItem = null
                scope.launch { refreshBusinessProposalCount() }
            },
            initialOrderId = pendingBusinessOrderId?.also { UserSessionState.pendingBusinessOrderId = null } ?: 0,
        )
        return
    }

    if (activeItem?.url == "native://barverkauf") {
        BarverkaufScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://businesspayments") {
        BusinessPaymentsScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://businessmaterialorder") {
        // Anlegen bewusst deaktiviert (canCreate=false): Businessshop-Produkte
        // entstehen automatisch über "Meine Produkte" in den Kategorien
        // Bienenkönigin/Bienenvölker, nicht über einen eigenen Anlage-Dialog hier.
        MaterialListScreen(onBack = { activeItem = null }, canCreate = false)
        return
    }

    if (activeItem?.url == "native://cart") {
        CartScreen(onBack = { activeItem = null }, onLogout = onLogout)
        return
    }

    if (activeItem?.url == "native://honigbuch") {
        HonigbuchScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://dealerSupport") {
        DealerSupportScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://shareApp") {
        WerbematerialScreen(
            onBack = { activeItem = null },
            onAppEmpfehlen = { activeItem = MenuItem("App weiterempfehlen", "native://appEmpfehlen") },
        )
        return
    }

    if (activeItem?.url == "native://appEmpfehlen") {
        ShareAppScreen(onBack = { activeItem = MenuItem("Honigvermarktung", "native://shareApp") })
        return
    }

    if (activeItem?.url == "native://businessFaq") {
        BusinessFaqScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://aufgaben") {
        AufgabenScreen(
            onBack = { activeItem = null },
            onNavigateToStand = { sid, stid ->
                navToStandId = sid
                navToStockId = stid
                activeItem = MenuItem("Bienenstände", "native://bienenstaende")
            },
        )
        return
    }

    if (activeItem != null) {
        PlatformWebViewScreen(
            title    = activeItem!!.label,
            url      = activeItem!!.url,
            onBack   = { activeItem = null },
            onLogout = onLogout,
        )
    } else {
        val menuItems = NavTabs.business
            .map { item ->
                when (item.url) {
                    "native://aufgaben"        -> item.copy(badge = offeneAufgaben)
                    "native://dealerSupport"   -> item.copy(badge = dealerSupportUnread)
                    "native://businessorders"  -> item.copy(badge = respondedProposals)
                    else                       -> item
                }
            }
        Scaffold(
            topBar = { SmhTopBar(title = "Business-Account", showProfilePicture = true) },
        ) { padding ->
            MenuList(
                items       = menuItems,
                onItemClick = { activeItem = it.copy(badge = 0) },
                modifier    = Modifier.padding(padding),
            )
        }
    }
}

