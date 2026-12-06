package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.DeliveryAddress
import de.sags_mit_honig.app.utils.DeliveryAddressRepository
import kotlinx.coroutines.launch

@Composable
fun DeliveryAddressScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var addresses     by remember { mutableStateOf<List<DeliveryAddress>>(emptyList()) }
    var selectedId    by remember { mutableStateOf<Int?>(null) }
    var isLoading     by remember { mutableStateOf(true) }
    var actionBusy    by remember { mutableStateOf(false) }
    var errorMsg      by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            isLoading = true
            val r = DeliveryAddressRepository.loadAddresses()
            if (r != null) {
                addresses  = r.addresses
                selectedId = r.selectedId
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    if (showAddDialog) {
        AddDeliveryAddressDialog(
            onDismiss = { showAddDialog = false },
            onSaved   = { reload() },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Lieferadresse",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        floatingActionButton = {
            if (!isLoading) {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Adresse hinzufügen")
                }
            }
        },
    ) { padding ->
        Box(
            modifier         = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                addresses.isEmpty() -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Icon(
                        Icons.Outlined.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Noch keine Lieferadresse vorhanden.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { showAddDialog = true }) {
                        Text("Adresse hinzufügen")
                    }
                }

                else -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            "Tippe zum Auswählen · nach links wischen zum Ausblenden",
                            style    = MaterialTheme.typography.bodySmall,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }

                    items(addresses, key = { it.id }) { addr ->
                        val isSelected = addr.id == selectedId
                        SwipeableAddressCard(
                            address    = addr,
                            isSelected = isSelected,
                            busy       = actionBusy,
                            onSelect   = {
                                scope.launch {
                                    actionBusy = true
                                    errorMsg   = null
                                    val upd = DeliveryAddressRepository.selectAddress(addr.id)
                                    actionBusy = false
                                    if (upd != null) selectedId = addr.id
                                    else errorMsg = "Adresse konnte nicht ausgewählt werden"
                                }
                            },
                            onHide = {
                                scope.launch {
                                    actionBusy = true
                                    val ok = DeliveryAddressRepository.deleteAddress(addr.id)
                                    actionBusy = false
                                    if (ok) reload()
                                    else errorMsg = "Adresse konnte nicht ausgeblendet werden"
                                }
                            },
                        )
                    }
                }
            }

            // Fehler-Snackbar
            errorMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    dismissAction = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableAddressCard(
    address:    DeliveryAddress,
    isSelected: Boolean,
    busy:       Boolean,
    onSelect:   () -> Unit,
    onHide:     () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { it == SwipeToDismissBoxValue.EndToStart },
    )

    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onHide()
        }
    }

    SwipeToDismissBox(
        state                    = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = !busy,
        backgroundContent = {
            Box(
                modifier          = Modifier
                    .fillMaxSize()
                    .background(
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.shapes.medium,
                    )
                    .padding(end = 20.dp),
                contentAlignment  = Alignment.CenterEnd,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.VisibilityOff,
                        contentDescription = "Ausblenden",
                        tint     = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        "Ausblenden",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        },
    ) {
        AddressCard(address = address, isSelected = isSelected, busy = busy, onSelect = onSelect)
    }
}

@Composable
private fun AddressCard(
    address:    DeliveryAddress,
    isSelected: Boolean,
    busy:       Boolean,
    onSelect:   () -> Unit,
) {
    val colors = if (isSelected)
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    else
        CardDefaults.cardColors()

    Card(
        onClick   = { if (!busy && !isSelected) onSelect() },
        modifier  = Modifier.fillMaxWidth(),
        colors    = colors,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 2.dp else 1.dp),
    ) {
        Row(
            modifier              = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector        = if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.LocationOn,
                contentDescription = null,
                tint               = if (isSelected) MaterialTheme.colorScheme.primary
                                     else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier           = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = address.recipient,
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color      = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                 else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text  = "${address.street} ${address.streetNumber}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text  = "${address.zipCode} ${address.city}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isSelected) {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primary) {
                    Text(
                        "Aktiv",
                        style    = MaterialTheme.typography.labelSmall,
                        color    = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

// ─── Dialog: Neue Adresse ────────────────────────────────────────────────────

@Composable
private fun AddDeliveryAddressDialog(onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()

    var recipient    by remember { mutableStateOf("") }
    var street       by remember { mutableStateOf("") }
    var streetNumber by remember { mutableStateOf("") }
    var zipcode      by remember { mutableStateOf("") }
    var city         by remember { mutableStateOf("") }
    var isSaving     by remember { mutableStateOf(false) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Neue Lieferadresse") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value         = recipient,
                    onValueChange = { recipient = it; errorMsg = null },
                    label         = { Text("Empfänger *") },
                    singleLine    = true,
                    enabled       = !isSaving,
                    modifier      = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value         = street,
                        onValueChange = { street = it; errorMsg = null },
                        label         = { Text("Straße *") },
                        singleLine    = true,
                        enabled       = !isSaving,
                        modifier      = Modifier.weight(3f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        value         = streetNumber,
                        onValueChange = { streetNumber = it; errorMsg = null },
                        label         = { Text("Nr. *") },
                        singleLine    = true,
                        enabled       = !isSaving,
                        modifier      = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value         = zipcode,
                        onValueChange = { zipcode = it; errorMsg = null },
                        label         = { Text("PLZ *") },
                        singleLine    = true,
                        enabled       = !isSaving,
                        modifier      = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        value         = city,
                        onValueChange = { city = it; errorMsg = null },
                        label         = { Text("Ort *") },
                        singleLine    = true,
                        enabled       = !isSaving,
                        modifier      = Modifier.weight(2f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                }
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving && recipient.isNotBlank() && street.isNotBlank()
                        && streetNumber.isNotBlank() && zipcode.isNotBlank() && city.isNotBlank(),
                onClick = {
                    scope.launch {
                        isSaving = true
                        errorMsg = null
                        val result = DeliveryAddressRepository.addAddress(
                            recipient    = recipient.trim(),
                            street       = street.trim(),
                            streetNumber = streetNumber.trim(),
                            zipcode      = zipcode.trim(),
                            city         = city.trim(),
                        )
                        isSaving = false
                        if (result != null) {
                            onSaved()
                            onDismiss()
                        } else {
                            errorMsg = "Adresse konnte nicht gespeichert werden"
                        }
                    }
                },
            ) {
                if (isSaving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!isSaving) onDismiss() }) { Text("Abbrechen") }
        },
    )
}
