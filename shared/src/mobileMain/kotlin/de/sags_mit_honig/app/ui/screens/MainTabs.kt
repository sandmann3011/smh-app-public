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
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.utils.UserRole

// ---------------------------------------------------------------------------
// Untere Navigationsleiste – gemeinsam für Android und iOS:
// welche Tabs eine Rolle sieht (tabsForRole) und die ab 6 Tabs seitlich
// scrollbare Leiste (PagedNavigationBar).
// ---------------------------------------------------------------------------

/** Einstellungsdatei/-schlüssel für den Start-Tab (Konto → Start-Tab). */
const val STARTTAB_PREFS_NAME = "app_settings"
const val STARTTAB_PREFS_KEY  = "start_tab"

data class BottomTab(
    val key: String,
    val label: String,
    val icon: ImageVector,
)

fun tabsForRole(
    role: UserRole,
    hasVereinsZugang: Boolean,
    isVereinsMitglied: Boolean,
    hasDealerAccess: Boolean,
): List<BottomTab> = buildList {
    add(BottomTab("shop", "Shop", Icons.Filled.ShoppingCart))
    if (role == UserRole.ADMIN) {
        add(BottomTab("dashboard", "Dashboard", Icons.Filled.Dashboard))
        add(BottomTab("customer", "Kunde", Icons.Filled.People))
    }
    val isVerband = role == UserRole.OVB || role == UserRole.KVB ||
                    role == UserRole.BVB || role == UserRole.LVB
    // Verbandsrollen bekommen den Business-Tab erst nach eigenem Händlerantrag
    // (IBAN + erteiltes Lastschriftmandat), nicht schon automatisch mit dem
    // Vereinszugang – sonst schlägt der Lastschrifteinzug mangels IBAN/Mandat fehl.
    if (role == UserRole.DEALER || role == UserRole.ADMIN ||
        (isVerband && hasVereinsZugang && hasDealerAccess)) {
        add(BottomTab("business", "Business", Icons.Filled.Storefront))
    }
    add(BottomTab("account", "Konto", Icons.Filled.AccountCircle))
    if (role == UserRole.DIB || role == UserRole.ADMIN) {
        add(BottomTab("dib", "DIB", Icons.Filled.AccountBalance))
    }
    if (role == UserRole.LVB || role == UserRole.ADMIN) {
        add(BottomTab("lvb", "Landesverband", Icons.Filled.LocationCity))
    }
    if (role == UserRole.BVB || role == UserRole.ADMIN) {
        add(BottomTab("bvb", "Bezirksverband", Icons.Filled.Map))
    }
    if (role == UserRole.KVB || role == UserRole.ADMIN) {
        add(BottomTab("kvb", "Kreisverband", Icons.Filled.Business))
    }
    if (role == UserRole.OVB || role == UserRole.ADMIN || isVereinsMitglied) {
        add(BottomTab("ovb", "Ortsgruppe", Icons.Filled.Groups))
    }
}

@Composable
fun PagedNavigationBar(
    tabs: List<BottomTab>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    badgeFor: (String) -> Int,
) {
    val scrollState = rememberScrollState()
    val selectedIndex = tabs.indexOfFirst { it.key == selectedKey }

    LaunchedEffect(selectedKey) {
        if (tabs.size >= 6 && selectedIndex >= 0) {
            val targetPx = (scrollState.maxValue * selectedIndex / (tabs.size - 1).coerceAtLeast(1))
            scrollState.animateScrollTo(targetPx)
        }
    }

    Surface(
        color         = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = NavigationBarDefaults.Elevation,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(NavigationBarDefaults.windowInsets),
        ) {
            val scrollable = tabs.size >= 6
            val itemWidth  = if (scrollable) maxWidth / 5 else maxWidth / tabs.size

            Row(
                modifier = Modifier
                    .then(if (scrollable) Modifier.horizontalScroll(scrollState) else Modifier.fillMaxWidth())
                    .selectableGroup()
                    .height(80.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected   = selectedKey == tab.key
                    val badgeCount = badgeFor(tab.key)
                    val iconColor  = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                     else          MaterialTheme.colorScheme.onSurfaceVariant
                    val indicatorColor = MaterialTheme.colorScheme.secondaryContainer

                    Column(
                        modifier = Modifier
                            .width(itemWidth)
                            .fillMaxHeight()
                            .clickable { onSelect(tab.key) }
                            .padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val iconContent: @Composable () -> Unit = {
                            if (selected) {
                                Surface(
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color = indicatorColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector        = tab.icon,
                                        contentDescription = tab.label,
                                        tint               = iconColor,
                                        modifier           = Modifier
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .size(22.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector        = tab.icon,
                                    contentDescription = tab.label,
                                    tint               = iconColor,
                                    modifier           = Modifier
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                        .size(22.dp),
                                )
                            }
                        }

                        if (badgeCount > 0) {
                            BadgedBox(badge = {
                                Badge { Text(if (badgeCount > 99) "99+" else badgeCount.toString()) }
                            }) { iconContent() }
                        } else {
                            iconContent()
                        }

                        Text(
                            text     = tab.label,
                            style    = MaterialTheme.typography.labelSmall,
                            color    = iconColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
