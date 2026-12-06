package de.sags_mit_honig.app.navigation

// ---------------------------------------------------------------------------
// Top-level navigation destinations
// ---------------------------------------------------------------------------
sealed class Screen(val route: String) {
    data object Login      : Screen("login")
    data object Shop       : Screen("shop")
    data object Dashboard  : Screen("dashboard")
    data object Customer   : Screen("customer")
    data object Business   : Screen("business")
    data object Account    : Screen("account")
    // Generic WebView destination – url passed as argument
    data object WebView    : Screen("webview/{url}") {
        fun createRoute(url: String): String =
            "webview/${java.net.URLEncoder.encode(url, "UTF-8")}"
    }
}

// ---------------------------------------------------------------------------
// Bottom nav items
// ---------------------------------------------------------------------------
data class BottomNavItem(
    val screen: Screen,
    val label: String,
    val iconRes: androidx.compose.ui.graphics.vector.ImageVector,
)

// BASE_URL, MenuItem und NavTabs liegen im shared-Modul (NavMenus.kt),
// damit Android und iOS dieselben Menüs verwenden.
