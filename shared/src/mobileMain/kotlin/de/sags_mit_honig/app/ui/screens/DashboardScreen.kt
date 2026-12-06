package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.tracking.AppTracker
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(onLogout: () -> Unit, onNavigateToCustomer: () -> Unit = {}) {
    var activeItem by remember { mutableStateOf<MenuItem?>(null) }
    val scope = rememberCoroutineScope()
    val supportUnread = SupportState.unreadCount

    LaunchedEffect(Unit) {
        refreshSupportUnread()
        refreshBenachrichtigungenCount()
    }

    val benachrichtigungenCount = BenachrichtigungenState.pendingCount
    val screenKey = activeItem?.url?.removePrefix("native://") ?: "dashboard"
    LaunchedEffect(screenKey) { AppTracker.screenView(screenKey) }

    if (activeItem?.url == "native://benachrichtigungen") {
        BenachrichtigungenScreen(onBack = { activeItem = null; scope.launch { refreshBenachrichtigungenCount() } })
        return
    }

    if (activeItem?.url == "native://vereineAdmin") {
        VereineAdminScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://orders") {
        AdminOrdersScreen(
            onBack               = { activeItem = null },
            onLogout             = onLogout,
            onNavigateToCustomer = {
                activeItem = null
                onNavigateToCustomer()
            },
        )
        return
    }

    if (activeItem?.url == "native://dealerBills") {
        DealerBillsScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://mandatLog") {
        MandatLogScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://banking") {
        BankingScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://logfiles") {
        LogfilesNativeScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://emailarchiv") {
        EmailArchivNativeScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://allePaten") {
        AllePatenScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://allUsers") {
        AllUsersScreen(
            onBack               = { activeItem = null },
            onNavigateToCustomer = {
                activeItem = null
                onNavigateToCustomer()
            },
        )
        return
    }

    if (activeItem?.url == "native://allPayments") {
        AllPaymentsScreen(onBack = { activeItem = null }, onLogout = onLogout)
        return
    }

    if (activeItem?.url == "native://statistics") {
        StatisticsScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://allVouchers") {
        AllVouchersScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://newsletterAdmin") {
        NewsletterAdminScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://etikettDesigns") {
        EtikettDesignsScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://businessmaterial") {
        MaterialListScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://categories") {
        CategoriesScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://fileTransferLog") {
        FileTransferLogScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://adminFaq") {
        AdminFaqScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://chatMeldungen") {
        ChatMeldungenScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://pushMitteilung") {
        PushMitteilungScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://adminNotices") {
        AdminNoticesScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://adminSupport") {
        AdminSupportScreen(onBack = { activeItem = null; scope.launch { refreshSupportUnread() } })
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
        val menuItems = NavTabs.dashboard.map { item ->
            when (item.url) {
                "native://adminSupport"       -> item.copy(badge = supportUnread)
                "native://benachrichtigungen" -> item.copy(badge = benachrichtigungenCount)
                else                          -> item
            }
        }
        Scaffold(
            topBar = { SmhTopBar(title = "Dashboard", showProfilePicture = true) },
        ) { padding ->
            MenuList(
                items       = menuItems,
                onItemClick = { activeItem = it.copy(badge = 0) },
                modifier    = Modifier.padding(padding),
            )
        }
    }
}
