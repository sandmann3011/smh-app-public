package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.ui.components.CustomerBanner
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.CustomerLoader
import de.sags_mit_honig.app.utils.CustomerUnloader
import de.sags_mit_honig.app.utils.LoadedCustomer
import kotlinx.coroutines.launch

@Composable
fun CustomerScreen(onLogout: () -> Unit) {
    var activeItem by remember { mutableStateOf<MenuItem?>(null) }
    var activeShopItem by remember { mutableStateOf<MenuItem?>(null) }
    var loadedCustomer by remember { mutableStateOf<LoadedCustomer?>(null) }
    var showShop by remember { mutableStateOf(false) }
    var showCustomerOrders  by remember { mutableStateOf(false) }
    var showCustomerDetails by remember { mutableStateOf(false) }
    var showProductList     by remember { mutableStateOf(false) }
    var showCart            by remember { mutableStateOf(false) }
    var showCustomerSearch            by remember { mutableStateOf(false) }
    var showCustomerCreate            by remember { mutableStateOf(false) }
    var showCustomerDeliveryAddresses by remember { mutableStateOf(false) }
    var showCustomerVouchers          by remember { mutableStateOf(false) }
    var showCustomerPatenschaften     by remember { mutableStateOf(false) }
    var showHaendlerProdukte          by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(activeItem, activeShopItem, showCustomerOrders, showCustomerDetails, showProductList, showCart, showCustomerSearch, showCustomerCreate, showCustomerDeliveryAddresses, showCustomerVouchers, showCustomerPatenschaften, showHaendlerProdukte) {
        if (activeItem == null && activeShopItem == null && !showCustomerOrders && !showCustomerDetails && !showProductList && !showCart && !showCustomerSearch && !showCustomerCreate && !showCustomerDeliveryAddresses && !showCustomerVouchers && !showCustomerPatenschaften && !showHaendlerProdukte) {
            val customer = CustomerLoader.getLoadedCustomer()
            loadedCustomer = customer
            showShop = customer != null
        }
    }

    when {
        showCustomerSearch -> {
            CustomerSearchNativeScreen(
                onBack           = { showCustomerSearch = false },
                onCustomerLoaded = { showCustomerSearch = false },
            )
        }

        showCustomerCreate -> {
            CustomerCreateNativeScreen(
                onBack            = { showCustomerCreate = false },
                onCustomerCreated = { showCustomerCreate = false },
            )
        }

        showCustomerDeliveryAddresses -> {
            CustomerDeliveryAddressesNativeScreen(
                onBack = { showCustomerDeliveryAddresses = false },
            )
        }

        showCart -> {
            CartScreen(
                onBack      = { showCart = false },
                onLogout    = onLogout,
                forCustomer = true,
            )
        }

        showProductList -> {
            ProductListScreen(
                onBack     = { showProductList = false },
                onLogout   = onLogout,
                customerId = loadedCustomer?.id,
            )
        }

        showCustomerDetails -> {
            UserDetailScreen(
                userId    = loadedCustomer?.id ?: 0,
                onBack    = { showCustomerDetails = false },
                onDeleted = {
                    showCustomerDetails = false
                    scope.launch {
                        CustomerUnloader.unload()
                        loadedCustomer = null
                        showShop = false
                    }
                },
            )
        }

        showCustomerOrders -> {
            CustomerOrdersScreen(
                customerId = loadedCustomer?.id ?: 0,
                onBack     = { showCustomerOrders = false },
                onLogout   = onLogout,
            )
        }

        showCustomerVouchers -> {
            CustomerVouchersScreen(
                customerId   = loadedCustomer?.id ?: 0,
                customerName = "${loadedCustomer?.firstName ?: ""} ${loadedCustomer?.lastName ?: ""}".trim(),
                onBack       = { showCustomerVouchers = false },
                onBuyVoucher = { showCustomerVouchers = false; showProductList = true },
            )
        }

        showCustomerPatenschaften -> {
            CustomerPatenschaftenScreen(
                customerId       = loadedCustomer?.id ?: 0,
                customerName     = "${loadedCustomer?.firstName ?: ""} ${loadedCustomer?.lastName ?: ""}".trim(),
                onBack           = { showCustomerPatenschaften = false },
                onBuyPatenschaft = { showCustomerPatenschaften = false; showProductList = true },
            )
        }

        showHaendlerProdukte -> {
            HaendlerProdukteScreen(
                haendlerName = "${loadedCustomer?.firstName ?: ""} ${loadedCustomer?.lastName ?: ""}".trim(),
                onBack       = { showHaendlerProdukte = false },
            )
        }

        activeItem != null -> {
            PlatformWebViewScreen(
                title          = activeItem!!.label,
                url            = activeItem!!.url,
                onBack         = { activeItem = null },
                onLogout       = onLogout,
                onBackDetected = { activeItem = null },
            )
        }

        activeShopItem != null -> {
            PlatformWebViewScreen(
                title    = activeShopItem!!.label,
                url      = activeShopItem!!.url,
                onBack   = { activeShopItem = null },
                onLogout = onLogout,
            )
        }

        else -> {
            Scaffold(
                topBar = { SmhTopBar(title = "Kundenverwaltung", showProfilePicture = true) },
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    CustomerBanner(
                        customer = loadedCustomer,
                        onUnload = {
                            scope.launch {
                                CustomerUnloader.unload()
                                loadedCustomer = null
                                showShop = false
                            }
                        },
                    )

                    val menuItems = buildList {
                        addAll(NavTabs.customer)
                        if (showShop) {
                            add(MenuItem(
                                label       = "── Shop ──",
                                url         = "",
                                description = "Shop im Namen des Kunden",
                            ))
                            addAll(NavTabs.customerShop)
                            if (loadedCustomer?.istHaendler == true) add(NavTabs.customerDealer)
                        }
                    }

                    MenuList(
                        items = menuItems,
                        onItemClick = { item ->
                            when {
                                item.url.isEmpty() -> { /* Trennzeile */ }
                                item.url == "native://customerSearch" -> {
                                    showCustomerSearch = true
                                }
                                item.url == "native://customerCreate" -> {
                                    showCustomerCreate = true
                                }
                                item.url == "native://shop" -> {
                                    showProductList = true
                                }
                                item.url == "native://cart" -> {
                                    showCart = true
                                }
                                item.url == "native://customerOrders" -> {
                                    showCustomerOrders = true
                                }
                                item.url == "native://customerDetails" -> {
                                    showCustomerDetails = true
                                }
                                item.url == "native://customerDeliveryAddresses" -> {
                                    showCustomerDeliveryAddresses = true
                                }
                                item.url == "native://customerVouchers" -> {
                                    showCustomerVouchers = true
                                }
                                item.url == "native://customerPatenschaften" -> {
                                    showCustomerPatenschaften = true
                                }
                                item.url == "native://customerDealerProducts" -> {
                                    showHaendlerProdukte = true
                                }
                                NavTabs.customerShop.contains(item) -> {
                                    val cid = loadedCustomer?.id ?: 0
                                    activeShopItem = item.copy(
                                        url = "${item.url}/$cid"
                                    )
                                }
                                else -> activeItem = item
                            }
                        },
                    )
                }
            }
        }
    }
}