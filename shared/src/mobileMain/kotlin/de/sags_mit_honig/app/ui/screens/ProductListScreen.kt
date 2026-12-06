package de.sags_mit_honig.app.ui.screens

import androidx.compose.runtime.*
import de.sags_mit_honig.app.ui.components.LocationFilterSheet
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.ShopFilterState

// ---------------------------------------------------------------------------
// Android-Hülle um die gemeinsame Produktübersicht (shared: ProductListContent).
// Hier bleibt nur, was Android-spezifisch ist: Umkreisfilter mit GPS,
// Kopfzeile mit Profilbild und die (noch) Android-eigenen Folgebildschirme.
// ---------------------------------------------------------------------------
@Composable
fun ProductListScreen(onBack: () -> Unit, onLogout: () -> Unit = {}, onLoginRequired: (() -> Unit)? = null, customerId: Int? = null) {
    val locationFilter = ShopFilterState.locationFilter
    var showFilterSheet by remember { mutableStateOf(false) }

    if (showFilterSheet) {
        LocationFilterSheet(
            current        = locationFilter,
            userDefaultPlz = "",
            onApply        = { filter ->
                ShopFilterState.locationFilter = filter
                showFilterSheet = false
            },
            onDismiss = { showFilterSheet = false },
        )
    }

    ProductListContent(
        locationFilter  = locationFilter,
        onFilterClick   = { showFilterSheet = true },
        onBack          = onBack,
        onLoginRequired = onLoginRequired,
        customerId      = customerId,
        topBar = { title, actions ->
            SmhTopBar(
                title           = title,
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = actions,
            )
        },
        productDetail = { slug, onClose ->
            ProductDetailScreen(
                slug            = slug,
                onBack          = onClose,
                onLogout        = onLogout,
                onLoginRequired = onLoginRequired,
                customerId      = customerId,
            )
        },
        cart = { onClose ->
            CartScreen(onBack = onClose, onLogout = onLogout, forCustomer = customerId != null)
        },
    )
}
