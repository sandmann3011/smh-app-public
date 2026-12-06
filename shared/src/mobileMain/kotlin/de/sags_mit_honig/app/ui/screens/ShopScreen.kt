package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

@Composable
fun ShopScreen(onLogout: () -> Unit, onLoginRequired: (() -> Unit)? = null) {
    var activeItem by remember { mutableStateOf<MenuItem?>(null) }
    var activeSlug by remember { mutableStateOf<String?>(null) }
    var activeSlugInitialSize by remember { mutableStateOf<String?>(null) }
    var showPatenschaftKauf by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pendingProposals = ProposalState.pendingCount

    LaunchedEffect(Unit) { refreshProposalCount() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { refreshProposalCount() } }

    if (activeSlug != null) {
        ProductDetailScreen(
            slug            = activeSlug!!,
            initialSize     = activeSlugInitialSize,
            onBack          = { activeSlug = null; activeSlugInitialSize = null },
            onLogout        = onLogout,
            onLoginRequired = onLoginRequired,
        )
        return
    }

    if (showPatenschaftKauf) {
        PatenschaftKaufScreen(
            onBack             = { showPatenschaftKauf = false },
            onKaufFuerMich     = { showPatenschaftKauf = false; activeSlugInitialSize = "1"; activeSlug = "Bienenpatenschaft" },
            onKaufAlsGeschenk  = { showPatenschaftKauf = false; activeSlugInitialSize = "2"; activeSlug = "Bienenpatenschaft" },
            onMietbienen       = { showPatenschaftKauf = false; activeItem = MenuItem("Mietbienen für Firmen", "native://mietbienen") },
        )
        return
    }

    if (activeItem?.url == "native://mietbienenAnfrage") {
        MietbienenAnfrageScreen(onBack = { activeItem = MenuItem("Mietbienen für Firmen", "native://mietbienen") })
        return
    }

    if (activeItem?.url == "native://mietbienen") {
        MietbienenScreen(
            onBack    = { activeItem = null },
            onAnfrage = { activeItem = MenuItem("Mietbienen – Anfrage", "native://mietbienenAnfrage") },
        )
        return
    }

    if (activeItem?.url == "native://widerruf") {
        WiderrufScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://myorders") {
        MyOrdersScreen(
            onBack          = {
                activeItem = null
                scope.launch { refreshProposalCount() }
            },
            onLogout        = onLogout,
            onLoginRequired = onLoginRequired,
        )
        return
    }

    if (activeItem?.url == "native://cart") {
        CartScreen(onBack = { activeItem = null }, onLogout = onLogout)
        return
    }

    if (activeItem?.url == "native://shop") {
        ProductListScreen(
            onBack          = { activeItem = null },
            onLogout        = onLogout,
            onLoginRequired = onLoginRequired,
        )
        return
    }

    if (activeItem?.url == "native://myvouchers") {
        MyVouchersScreen(
            onBack          = { activeItem = null },
            onLoginRequired = onLoginRequired,
            onBuyVoucher    = { activeItem = null; activeSlug = "gutschein" },
        )
        return
    }

    if (activeItem?.url == "native://meinePatenschaft") {
        MyPatenschaftScreen(
            onBack             = { activeItem = null },
            onLoginRequired    = onLoginRequired,
            onBuyPatenschaft   = { activeItem = null; showPatenschaftKauf = true },
        )
        return
    }

    if (activeItem?.url == "native://blog") {
        BlogScreen(onBack = { activeItem = null })
        return
    }

    if (activeItem?.url == "native://veranstaltungen") {
        VeranstaltungskalenderScreen(
            onBack           = { activeItem = null },
            onLoginRequired  = onLoginRequired,
            onNavigateToCart = { activeItem = MenuItem("Warenkorb", "native://cart") },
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
        val shopItems = NavTabs.shop.map { item ->
            if (item.url == "native://myorders" && pendingProposals > 0)
                item.copy(badge = pendingProposals)
            else
                item
        }
        Scaffold(
            topBar = { SmhTopBar(title = "Shop", showProfilePicture = true) },
        ) { padding ->
            MenuList(
                items       = shopItems,
                onItemClick = { activeItem = it },
                modifier    = Modifier.padding(padding),
            )
        }
    }
}
