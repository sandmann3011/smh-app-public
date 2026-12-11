package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.sags_mit_honig.app.tracking.AppTracker
import de.sags_mit_honig.app.utils.AppNotice
import de.sags_mit_honig.app.utils.NoticesRepository
import de.sags_mit_honig.app.utils.PatenschaftRepository
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


// BottomTab, tabsForRole und PagedNavigationBar liegen im shared-Modul (MainTabs.kt).

@Composable
fun MainScreen(
    userRole: UserRole,
    onLogout: () -> Unit,
) {
    val context     = LocalContext.current
    val scope       = rememberCoroutineScope()
    val hasVereinsZugang  = UserSessionState.hasVereinsZugang
    val isVereinsMitglied = UserSessionState.isVereinsMitglied
    val hasDealerAccess   = UserSessionState.hasDealerAccess
    val tabs        = remember(userRole, hasVereinsZugang, isVereinsMitglied, hasDealerAccess) {
        tabsForRole(userRole, hasVereinsZugang, isVereinsMitglied, hasDealerAccess)
    }
    var selectedKey by remember(userRole) {
        val prefs        = context.getSharedPreferences(STARTTAB_PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val savedStartTab = prefs.getString(STARTTAB_PREFS_KEY, null)
        // Nur verwenden, wenn der User für diesen Tab (noch) berechtigt ist - sonst
        // Standard: erster Tab in der Liste, das ist immer "shop".
        mutableStateOf(tabs.firstOrNull { it.key == savedStartTab }?.key ?: tabs.first().key)
    }
    val pendingChatId = UserSessionState.pendingChatId

    LaunchedEffect(pendingChatId) {
        if (pendingChatId != null && tabs.any { it.key == "ovb" }) {
            selectedKey = "ovb"
        }
    }
    val offeneAufgaben          = AufgabenState.offeneCount
    val ueberfaelligeAufgaben   = AufgabenState.ueberfaelligCount
    val supportUnread           = SupportState.unreadCount
    val dealerSupportUnread     = SupportState.dealerUnreadCount
    val benachrichtigungenCount = BenachrichtigungenState.pendingCount
    val vereinAntraege          = VereinAntraegeState.pendingCount
    val unreadChats             = VereinAntraegeState.unreadChatCount
    val lvbUnreadChats          = VereinAntraegeState.lvbUnreadChatCount
    val bvbUnreadChats          = VereinAntraegeState.bvbUnreadChatCount
    val respondedProposals      = BusinessProposalState.respondedCount
    var notices by remember { mutableStateOf<List<AppNotice>>(emptyList()) }
    var neustartZaehler by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) { AppTracker.sessionStart() }

    // E2E-Keys werden in loadMessages initialisiert (nur dort ist die userId vom Server bestätigt)
    LaunchedEffect(selectedKey) { AppTracker.screenView(selectedKey) }

    LaunchedEffect(Unit) { notices = NoticesRepository.getActiveNotices() }

    // Offene Aufgaben + Support-Badge initial + periodisch laden
    var lastVereinantragCount by remember { mutableStateOf(-1) }
    LaunchedEffect(Unit) {
        while (true) {
            refreshVereinStatus() // setzt isVereinsMitglied für alle User
            refreshAufgabenCount()
            if (userRole == UserRole.ADMIN) refreshSupportUnread()
            if (userRole == UserRole.ADMIN) {
                val prevCount = lastVereinantragCount
                refreshBenachrichtigungenCount()
                val newCount = BenachrichtigungenState.pendingCount
                // Systembenachrichtigung bei neuen Vereinsanträgen
                if (prevCount >= 0 && newCount > prevCount) {
                    try {
                        val nm = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE)
                            as android.app.NotificationManager
                        val channel = android.app.NotificationChannel(
                            "vereinsantrag", "Vereinsanträge",
                            android.app.NotificationManager.IMPORTANCE_DEFAULT
                        ).apply { setShowBadge(true) }
                        nm.createNotificationChannel(channel)
                        val neu = newCount - prevCount
                        val notif = androidx.core.app.NotificationCompat.Builder(context, "vereinsantrag")
                            .setSmallIcon(android.R.drawable.ic_menu_info_details)
                            .setContentTitle(if (neu == 1) "Neuer Vereinsantrag" else "$neu neue Vereinsanträge")
                            .setContentText(if (newCount == 1) "1 Antrag wartet auf Freigabe"
                                            else "$newCount Anträge warten auf Freigabe")
                            .setNumber(newCount)
                            .setAutoCancel(true)
                            .build()
                        nm.notify(43, notif)
                    } catch (_: Exception) {}
                }
                lastVereinantragCount = newCount
            }
            if (userRole == UserRole.DEALER || userRole == UserRole.ADMIN ||
                userRole == UserRole.OVB   || userRole == UserRole.KVB   ||
                userRole == UserRole.BVB   || userRole == UserRole.LVB) refreshDealerSupportUnread()
            if (userRole == UserRole.DEALER || userRole == UserRole.ADMIN) refreshBusinessProposalCount()
            if (UserSessionState.hasVereinsZugang) refreshVereinSupportUnread()
            if (userRole == UserRole.OVB || UserSessionState.hasVereinsZugang) refreshVereinAntraege()
            if (UserSessionState.isVereinsMitglied || UserSessionState.hasVereinsZugang) refreshUnreadChats()
            if (userRole == UserRole.LVB) refreshLvbUnreadChats()
            if (userRole == UserRole.BVB) refreshBvbUnreadChats()
            if (userRole == UserRole.ADMIN) PatenschaftRepository.triggerScheduledMails()
            // Überfällige Aufgaben: eigen gedrosselt auf 1x/Tag (siehe refreshUeberfaelligeAufgaben) -
            // täglicher Check reicht, da sich der Fälligkeitsstatus nicht minütlich ändert.
            refreshUeberfaelligeAufgaben()

            updatePendingSummaryNotification(context)
            delay(5 * 60 * 1000L) // alle 5 Minuten
        }
    }

    // Statusleisten-Symbol + App-Icon-Badge sofort neu berechnen, sobald sich ein Zähler ändert
    // (z.B. nach dem Lesen der letzten ungelesenen Chat-Nachricht) - nicht erst im 5-Minuten-Takt.
    LaunchedEffect(Unit) {
        snapshotFlow {
            listOf(
                AufgabenState.ueberfaelligCount,
                VereinAntraegeState.pendingCount,
                VereinAntraegeState.unreadChatCount,
                VereinAntraegeState.lvbUnreadChatCount,
                VereinAntraegeState.bvbUnreadChatCount,
                BusinessProposalState.respondedCount,
            )
        }.collect { updatePendingSummaryNotification(context) }
    }

    Scaffold(
        bottomBar = {
            PagedNavigationBar(
                tabs       = tabs,
                selectedKey = selectedKey,
                // Erneuter Klick auf den aktiven Menüpunkt: zurück zu dessen Hauptseite
                onSelect   = { if (it == selectedKey) neustartZaehler++ else selectedKey = it },
                badgeFor   = { key ->
                    when (key) {
                        "business"  -> offeneAufgaben + dealerSupportUnread + respondedProposals
                        "dashboard" -> supportUnread + benachrichtigungenCount
                        "ovb"       -> vereinAntraege + unreadChats
                        "lvb"       -> lvbUnreadChats
                        "bvb"       -> bvbUnreadChats
                        else        -> 0
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            key(selectedKey, neustartZaehler) {
            when (selectedKey) {
                "shop"      -> ShopScreen(onLogout = onLogout)
                "dashboard" -> DashboardScreen(
                    onLogout             = onLogout,
                    onNavigateToCustomer = { selectedKey = "customer" },
                )
                "customer"  -> CustomerScreen(onLogout = onLogout)
                "business"  -> BusinessScreen(onLogout = onLogout, userRole = userRole)
                "dib"       -> VerbandScreen(role = UserRole.DIB, onLogout = onLogout)
                "lvb"       -> LvbScreen(userRole = userRole, onLogout = onLogout)
                "bvb"       -> VerbandScreen(role = UserRole.BVB, onLogout = onLogout)
                "kvb"       -> VerbandScreen(role = UserRole.KVB, onLogout = onLogout)
                "ovb"       -> OvbScreen(onLogout = onLogout)
                "account"   -> AccountScreen(onLogout = onLogout, userRole = userRole)
            }
            }
            // Gutschein aus dem QR-Code der Geschenkkarte einlösen (Warenkorb öffnet sich darüber)
            de.sags_mit_honig.app.ui.screens.GutscheinLinkHost(angemeldet = true)
            // Notice banners as overlay below the TopBar (64 dp = standard M3 TopAppBar height)
            if (notices.isNotEmpty()) {
                Column(modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp).zIndex(10f)) {
                    notices.forEach { notice ->
                        NoticeBanner(notice = notice, onDismiss = {
                            scope.launch {
                                NoticesRepository.dismissNotice(notice.id)
                                notices = notices.filter { it.id != notice.id }
                            }
                        })
                    }
                }
            }
        }
    }
}


@Composable
private fun NoticeBanner(notice: AppNotice, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = notice.text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            TextButton(onClick = onDismiss) {
                Text("OK", color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
