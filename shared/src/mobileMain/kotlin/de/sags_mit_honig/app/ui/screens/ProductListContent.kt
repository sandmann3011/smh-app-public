package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.utils.LocationFilter
import de.sags_mit_honig.app.utils.ShopProduct
import de.sags_mit_honig.app.utils.ShopRepository
import de.sags_mit_honig.app.utils.ShopResult
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.launch
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Produktübersicht – gemeinsam für Android und iOS.
//
// Plattformspezifisches wird hineingereicht:
//  - topBar:        Kopfzeile (Android: SmhTopBar mit Profilbild)
//  - onFilterClick: Umkreisfilter-Dialog (Android: mit GPS-Abfrage)
//  - productDetail / cart: noch nicht portierte Folgebildschirme
// ---------------------------------------------------------------------------

/** AUSSERHALB_LIEFERGEBIET: Händler versendet nicht und die PLZ liegt außerhalb seines Liefergebiets. */
enum class AddToCartResult { SUCCESS, NOT_LOGGED_IN, ERROR, AUSSERHALB_LIEFERGEBIET }

/** Wertet die Weiterleitung von /cart/add aus. */
internal fun addToCartErgebnis(code: Int, location: String): AddToCartResult = when {
    location.contains("login") -> AddToCartResult.NOT_LOGGED_IN
    location.contains("lieferhinweis") -> AddToCartResult.AUSSERHALB_LIEFERGEBIET
    code in 200..399 -> AddToCartResult.SUCCESS
    else -> AddToCartResult.ERROR
}

/** Hinweis wie auf der Website: Produkt nicht hinzugefügt, auf Wunsch trotzdem (z. B. zur Abholung). */
@Composable
internal fun LieferhinweisDialog(onTrotzdem: () -> Unit, onAbbrechen: () -> Unit) {
    AlertDialog(
        onDismissRequest = onAbbrechen,
        title = { Text("Hinweis zur Lieferung") },
        text = {
            Text("Dieser Imker bietet keinen Versand an, und deine Postleitzahl liegt außerhalb seines Liefergebiets. " +
                "Das Produkt wurde deshalb nicht in den Warenkorb gelegt.\n\n" +
                "Möchtest du es trotzdem auswählen, zum Beispiel um es selbst beim Imker abzuholen?")
        },
        confirmButton = { TextButton(onClick = onTrotzdem) { Text("Trotzdem in den Warenkorb") } },
        dismissButton = { TextButton(onClick = onAbbrechen) { Text("Abbrechen") } },
    )
}

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "$euro,${cent.toString().padStart(2, '0')} €"
}

private fun imageUrl(slug: String, mainImage: String): String =
    "https://www.sags-mit-honig.de/index.php/product/image/$slug/$mainImage"

private suspend fun quickAddToCart(productId: Int, size: String, customerId: Int? = null, trotzdem: Boolean = false): AddToCartResult =
    try {
        val cartUrl = if (customerId != null)
            "https://www.sags-mit-honig.de/index.php/cart/customeradd/${productId}_${size}/$customerId"
        else
            "https://www.sags-mit-honig.de/index.php/cart/add/${productId}_$size" + (if (trotzdem) "/1" else "")
        val response = SmhHttp.detached { SmhHttp.client.get(cartUrl) }
        addToCartErgebnis(response.status.value, response.headers[HttpHeaders.Location] ?: "")
    } catch (e: Exception) { AddToCartResult.ERROR }

@Composable
fun ProductListContent(
    locationFilter: LocationFilter?,
    onFilterClick: () -> Unit,
    onBack: () -> Unit,
    onLoginRequired: (() -> Unit)?,
    customerId: Int?,
    topBar: @Composable (title: String, actions: @Composable RowScope.() -> Unit) -> Unit,
    productDetail: @Composable (slug: String, onClose: () -> Unit) -> Unit,
    cart: @Composable (onClose: () -> Unit) -> Unit,
) {
    var lieferhinweis by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val scope = rememberCoroutineScope()

    var result        by remember { mutableStateOf<ShopResult.Success?>(null) }
    var errorMsg      by remember { mutableStateOf<String?>(null) }
    var isLoading     by remember { mutableStateOf(true) }
    var query         by remember { mutableStateOf("") }
    var favoriteIds   by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var favoritesOnly by remember { mutableStateOf(false) }

    var selectedSlug   by remember { mutableStateOf<String?>(null) }
    var showCart       by remember { mutableStateOf(false) }
    var addBusy        by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }

    if (showCart) {
        cart { showCart = false }
        return
    }

    if (selectedSlug != null) {
        productDetail(selectedSlug!!) {
            selectedSlug = null
            // Favoriten neu laden, falls im Detailscreen geändert
            scope.launch { favoriteIds = ShopRepository.loadFavoriteIds().toSet() }
        }
        return
    }

    LaunchedEffect(locationFilter) {
        isLoading = true
        errorMsg  = null
        when (val r = ShopRepository.loadProducts(locationFilter)) {
            is ShopResult.Success -> result = r
            is ShopResult.Failure -> errorMsg = r.reason
        }
        if (favoriteIds.isEmpty()) favoriteIds = ShopRepository.loadFavoriteIds().toSet()
        isLoading = false
    }

    val filtered = remember(result, query, favoritesOnly, favoriteIds) {
        val all = result?.products ?: return@remember emptyList()
        val sorted = all.sortedWith(compareByDescending<ShopProduct> { it.status == "LIVE" }.thenBy { it.ranking })
        val byFav = if (favoritesOnly && favoriteIds.isNotEmpty())
            sorted.filter { it.dealerId in favoriteIds }
        else sorted
        if (query.isBlank()) byFav
        else {
            // Suche nach Produkt oder Imker (Name, Ort, PLZ); mehrere Wörter müssen alle passen
            val woerter = query.trim().lowercase().split(Regex("\\s+"))
            byFav.filter { p ->
                val text = listOf(p.title, p.description, p.dealerName, p.dealerCity, p.dealerZipcode).joinToString(" ").lowercase()
                woerter.all { text.contains(it) }
            }
        }
    }

    val hasFavorites = favoriteIds.isNotEmpty()

    Scaffold(
        topBar = {
            topBar("Produktübersicht") {
                IconButton(onClick = { showCart = true }) {
                    Icon(Icons.Outlined.ShoppingCart, contentDescription = "Warenkorb", tint = MaterialTheme.colorScheme.onPrimary)
                }
                IconButton(onClick = onFilterClick) {
                    Icon(
                        imageVector = if (locationFilter?.isActive == true)
                            Icons.Filled.FilterAlt else Icons.Outlined.FilterAlt,
                        contentDescription = "Umkreisfilter",
                        tint = if (locationFilter?.isActive == true)
                            MaterialTheme.colorScheme.inversePrimary
                        else
                            MaterialTheme.colorScheme.onPrimary,
                    )
                }
                if (hasFavorites) {
                    IconButton(onClick = { favoritesOnly = !favoritesOnly }) {
                        Icon(
                            imageVector = if (favoritesOnly) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (favoritesOnly) "Alle anzeigen" else "Nur Favoriten",
                            tint = if (favoritesOnly) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                errorMsg != null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Produkte konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value         = query,
                            onValueChange = { query = it },
                            placeholder   = { Text("Produkt oder Imker suchen …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }

                    if (favoritesOnly && filtered.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center) {
                                Text("Keine Produkte von Imker-Favoriten gefunden.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    items(filtered, key = { it.id }) { product ->
                        ProductCard(
                            product  = product,
                            addBusy  = addBusy,
                            onDetail = { selectedSlug = product.slug },
                            onAddToCart = { size ->
                                scope.launch {
                                    addBusy = true
                                    val r = quickAddToCart(product.id, size, customerId)
                                    addBusy = false
                                    when (r) {
                                        AddToCartResult.SUCCESS -> showCart = true
                                        AddToCartResult.NOT_LOGGED_IN -> showLoginDialog = true
                                        AddToCartResult.AUSSERHALB_LIEFERGEBIET ->
                                            if (customerId == null) lieferhinweis = product.id to size
                                        AddToCartResult.ERROR -> {}
                                    }
                                }
                            },
                        )
                    }
                }
            }

            lieferhinweis?.let { (pid, size) ->
                LieferhinweisDialog(
                    onTrotzdem = {
                        lieferhinweis = null
                        scope.launch {
                            addBusy = true
                            val r = quickAddToCart(pid, size, trotzdem = true)
                            addBusy = false
                            if (r == AddToCartResult.SUCCESS) showCart = true
                        }
                    },
                    onAbbrechen = { lieferhinweis = null },
                )
            }

            if (showLoginDialog) {
                AlertDialog(
                    onDismissRequest = { showLoginDialog = false },
                    title = { Text("Anmeldung erforderlich") },
                    text  = {
                        Text("Um Produkte in den Warenkorb zu legen, musst du dich anmelden oder ein neues Konto erstellen.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showLoginDialog = false
                            onLoginRequired?.invoke() ?: onBack()
                        }) { Text("Anmelden") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showLoginDialog = false }) { Text("Abbrechen") }
                    },
                )
            }
        }
    }
}

@Composable
private fun ProductCard(
    product: ShopProduct,
    addBusy: Boolean,
    onDetail: () -> Unit,
    onAddToCart: (String) -> Unit,
) {
    val isLive = product.status == "LIVE"

    Card(
        onClick  = onDetail,
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = if (isLive) MaterialTheme.colorScheme.surface
                             else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column {
            if (product.mainImage.isNotBlank()) {
                Box {
                    NetworkImage(
                        url                = imageUrl(product.slug, product.mainImage),
                        contentDescription = product.title,
                        modifier           = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                    )
                    if (!isLive) {
                        Surface(
                            shape    = MaterialTheme.shapes.small,
                            color    = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                        ) {
                            Text(product.status,
                                style    = MaterialTheme.typography.labelSmall,
                                color    = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(14.dp)) {
                Text(product.title,
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium)

                if (product.description.isNotBlank()) {
                    Text(product.description,
                        style    = MaterialTheme.typography.bodySmall,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp))
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.Bottom,
                ) {
                    Column {
                        Text(formatCents(product.price),
                            style      = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color      = MaterialTheme.colorScheme.primary)
                        product.grundpreisGross?.let {
                            Text("($it)", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (product.priceSmall > 0) {
                            Spacer(Modifier.height(2.dp))
                            Text("ab ${formatCents(product.priceSmall)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (product.preisHinweis.isNotBlank()) Text(product.preisHinweis,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    if (isLive) {
                        if (product.slug == "wunschmotiv") {
                            FilledTonalButton(
                                onClick        = onDetail,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Outlined.ShoppingCart, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Bild erforderlich")
                            }
                        } else {
                            FilledTonalButton(
                                onClick  = { onAddToCart("3") },
                                enabled  = !addBusy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                if (addBusy) {
                                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.ShoppingCart, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("In den Korb")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
