package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserDetail
import de.sags_mit_honig.app.utils.DeliveryAddress
import de.sags_mit_honig.app.utils.UserDetailRepository
import de.sags_mit_honig.app.utils.UserDetailResult
import de.sags_mit_honig.app.utils.UserVoucher
import de.sags_mit_honig.app.utils.UserOrder
import de.sags_mit_honig.app.utils.UserPatenschaft
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun statusLabel(s: String) = when (s.lowercase()) {
    "active"  -> "Aktiv"
    "locked"  -> "Gesperrt"
    "new"     -> "Neu"
    else      -> s
}

private fun roleLabel(r: String) = when (r.uppercase()) {
    "ADMIN"  -> "Admin"
    "DEALER" -> "Händler"
    "USER"   -> "Nutzer"
    "GUEST"  -> "Gast"
    else     -> r
}

private val STATUS_OPTIONS = listOf(
    "active" to "Aktiv",
    "locked" to "Gesperrt",
    "new"    to "Neu",
)

@Composable
fun UserDetailScreen(
    userId: Int,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    onNavigateToCustomer: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()

    var result       by remember { mutableStateOf<UserDetailResult.Success?>(null) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }
    var isLoading    by remember { mutableStateOf(true) }
    var reloadTrigger by remember { mutableStateOf(0) }

    var actionBusy       by remember { mutableStateOf(false) }
    var speicherFehler   by remember { mutableStateOf<String?>(null) }
    var adresseBearbeiten by remember { mutableStateOf<DeliveryAddress?>(null) }   // id 0 = neue Adresse
    var adresseLoeschen  by remember { mutableStateOf<DeliveryAddress?>(null) }
    var showStatusDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showResetFailuresDialog by remember { mutableStateOf(false) }
    var editMode         by remember { mutableStateOf(false) }

    var editFirstname     by remember { mutableStateOf("") }
    var editLastname      by remember { mutableStateOf("") }
    var editEmail         by remember { mutableStateOf("") }
    var editUsername       by remember { mutableStateOf("") }
    var editTelefon        by remember { mutableStateOf("") }
    var editContactEmail   by remember { mutableStateOf("") }
    var editStreet         by remember { mutableStateOf("") }
    var editStreetnumber    by remember { mutableStateOf("") }
    var editZipcode        by remember { mutableStateOf("") }
    var editCity           by remember { mutableStateOf("") }

    fun populateEditFields(u: UserDetail) {
        editFirstname    = u.firstname
        editLastname     = u.lastname
        editEmail        = u.email
        editUsername      = u.username
        editTelefon       = u.telefon
        editContactEmail  = u.contactEmail
        editStreet        = u.street
        editStreetnumber   = u.streetnumber
        editZipcode       = u.zipcode
        editCity          = u.city
    }

    LaunchedEffect(userId, reloadTrigger) {
        isLoading = true
        result    = null
        errorMsg  = null
        editMode  = false
        when (val r = UserDetailRepository.load(userId)) {
            is UserDetailResult.Success -> {
                result = r
                populateEditFields(r.user)
            }
            is UserDetailResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    adresseBearbeiten?.let { a ->
        LieferadresseDialog(a, onDismiss = { adresseBearbeiten = null }) { r, st, nr, plz, ort ->
            UserDetailRepository.lieferadresse(userId, if (a.id == 0) "anlegen" else "aendern", a.id, r, st, nr, plz, ort)
                .also { if (it == null) { adresseBearbeiten = null; reloadTrigger++ } }
        }
    }
    adresseLoeschen?.let { a ->
        AlertDialog(onDismissRequest = { adresseLoeschen = null },
            title = { Text("Lieferadresse löschen?") },
            text = { Text("${a.recipient}, ${a.street} ${a.streetNumber}, ${a.zipCode} ${a.city}") },
            confirmButton = { Button(onClick = {
                adresseLoeschen = null
                scope.launch { UserDetailRepository.lieferadresse(userId, "loeschen", a.id); reloadTrigger++ }
            }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Löschen") } },
            dismissButton = { TextButton(onClick = { adresseLoeschen = null }) { Text("Abbrechen") } })
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = if (editMode) "Bearbeiten" else "Nutzerdetails",
                canNavigateBack = true,
                onNavigateBack  = {
                    if (editMode) { editMode = false; result?.let { populateEditFields(it.user) } }
                    else onBack()
                },
                actions = {
                    if (result != null && !editMode) {
                        IconButton(onClick = { editMode = true }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Bearbeiten")
                        }
                    }
                    if (editMode) {
                        IconButton(onClick = { editMode = false; result?.let { populateEditFields(it.user) } }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Abbrechen")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier         = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                errorMsg != null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text("Details konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null -> {
                    val u = result!!.user
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (editMode) {
                            // ── Bearbeitungsmodus ────────────────────────
                            Section("Persönliche Daten") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = editFirstname, onValueChange = { editFirstname = it },
                                        label = { Text("Vorname") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = editLastname, onValueChange = { editLastname = it },
                                        label = { Text("Nachname") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                OutlinedTextField(value = editUsername, onValueChange = {},
                                    label = { Text("Username") }, singleLine = true, enabled = false, modifier = Modifier.fillMaxWidth())
                                InfoRow("Kundennr.", u.customerNumber)
                                InfoRow("Rolle", roleLabel(u.userRights))
                                InfoRow("Status", statusLabel(u.status))
                                InfoRow("App-Version", u.appInfo?.version ?: "noch nicht erfasst")
                                u.appInfo?.let { InfoRow("System", it.systemText); InfoRow("Zuletzt in der App", it.zuletzt) }
                                LoginFailuresRow(
                                    failures = u.loginFailures,
                                    enabled  = !actionBusy,
                                    onReset  = { showResetFailuresDialog = true },
                                )
                            }

                            Section("Kontakt") {
                                OutlinedTextField(value = editEmail, onValueChange = { editEmail = it },
                                    label = { Text("E-Mail") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = editContactEmail, onValueChange = { editContactEmail = it },
                                    label = { Text("Kontakt-E-Mail") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = editTelefon, onValueChange = { editTelefon = it },
                                    label = { Text("Telefon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            }

                            Section("Adresse") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = editStreet, onValueChange = { editStreet = it },
                                        label = { Text("Straße") }, singleLine = true, modifier = Modifier.weight(3f))
                                    OutlinedTextField(value = editStreetnumber, onValueChange = { editStreetnumber = it },
                                        label = { Text("Nr.") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = editZipcode, onValueChange = { editZipcode = it },
                                        label = { Text("PLZ") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = editCity, onValueChange = { editCity = it },
                                        label = { Text("Ort") }, singleLine = true, modifier = Modifier.weight(3f))
                                }
                            }

                            Button(
                                onClick = {
                                    scope.launch {
                                        actionBusy = true
                                        val fields = mapOf(
                                            "firstname"     to editFirstname,
                                            "lastname"      to editLastname,
                                            "email"         to editEmail,
                                            "contact_email" to editContactEmail,
                                            "telefon"       to editTelefon,
                                            "street"        to editStreet,
                                            "streetnumber"  to editStreetnumber,
                                            "zipcode"       to editZipcode,
                                            "city"          to editCity,
                                        )
                                        val fehler = UserDetailRepository.updateUser(userId, fields)
                                        actionBusy = false
                                        speicherFehler = fehler
                                        if (fehler == null) {
                                            editMode = false
                                            reloadTrigger++
                                        }
                                    }
                                },
                                enabled  = !actionBusy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (actionBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Text("Speichern")
                            }
                            speicherFehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                            OutlinedButton(
                                onClick  = { editMode = false; populateEditFields(u) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Abbrechen") }

                        } else {
                            // ── Anzeigemodus ─────────────────────────────
                            Section("Persönliche Daten") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape    = MaterialTheme.shapes.extraLarge,
                                        color    = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            val ini = "${u.firstname.firstOrNull()?.uppercaseChar() ?: ""}${u.lastname.firstOrNull()?.uppercaseChar() ?: ""}"
                                            Text(ini, style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer)
                                        }
                                    }
                                    Column {
                                        Text("${u.firstname} ${u.lastname}",
                                            style = MaterialTheme.typography.titleSmall)
                                        Text("@${u.username}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                InfoRow("Kundennr.", u.customerNumber)
                                InfoRow("Rolle", roleLabel(u.userRights))
                                InfoRow("Status", statusLabel(u.status))
                                InfoRow("App-Version", u.appInfo?.version ?: "noch nicht erfasst")
                                u.appInfo?.let { InfoRow("System", it.systemText); InfoRow("Zuletzt in der App", it.zuletzt) }
                                LoginFailuresRow(
                                    failures = u.loginFailures,
                                    enabled  = !actionBusy,
                                    onReset  = { showResetFailuresDialog = true },
                                )
                            }

                            Section("Kontakt") {
                                if (u.email.isNotBlank()) ContactRow(Icons.Outlined.Email, u.email)
                                if (u.contactEmail.isNotBlank() && u.contactEmail != u.email)
                                    ContactRow(Icons.Outlined.Email, "${u.contactEmail} (Kontakt)")
                                if (u.telefon.isNotBlank()) ContactRow(Icons.Outlined.Phone, u.telefon)
                                if (u.street.isNotBlank())
                                    ContactRow(Icons.Outlined.LocationOn,
                                        "${u.street} ${u.streetnumber}, ${u.zipcode} ${u.city}")
                            }
                        }

                        // ── Lieferadressen ────────────────────────────────
                        Section("Lieferadressen (${u.deliveryAddresses.size})") {
                            u.deliveryAddresses.forEachIndexed { i, a ->
                                if (i > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(a.recipient, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                        Text("${a.street} ${a.streetNumber}, ${a.zipCode} ${a.city}",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { adresseBearbeiten = a }) { Icon(Icons.Default.Edit, contentDescription = "Adresse ändern") }
                                    IconButton(onClick = { adresseLoeschen = a }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Adresse löschen", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            TextButton(onClick = { adresseBearbeiten = DeliveryAddress(0, "${u.firstname} ${u.lastname}".trim(), "", "", "", "") }) {
                                Icon(Icons.Default.Add, contentDescription = null); Spacer(Modifier.width(4.dp)); Text("Adresse hinzufügen")
                            }
                        }

                        // ── Bestellungen ─────────────────────────────────
                        if (u.orders.isNotEmpty()) {
                            Section("Bestellungen (${u.orders.size})") {
                                u.orders.forEachIndexed { i, o ->
                                    if (i > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("#${o.id} · ${formatDate(o.orderDate)}",
                                            style = MaterialTheme.typography.bodySmall)
                                        Surface(shape = MaterialTheme.shapes.small,
                                            color = statusBadgeColor(o.status).first) {
                                            Text(orderStatusLabel(o.status),
                                                color = statusBadgeColor(o.status).second,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                            }
                        }

                        // ── Gutscheine ────────────────────────────────────
                        if (u.vouchers.isNotEmpty()) {
                            Section("Gutscheine (${u.vouchers.size})") {
                                u.vouchers.forEachIndexed { i, v ->
                                    if (i > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column {
                                            Text(v.voucherCode,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium)
                                            Text("Bestellung #${v.orderId}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text(formatCents(v.amount),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }

                        // ── Patenschaften ─────────────────────────────────
                        if (u.patenschaften.isNotEmpty()) {
                            Section("Patenschaften (${u.patenschaften.size})") {
                                u.patenschaften.forEachIndexed { i, p ->
                                    if (i > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Column {
                                            Text(p.title.ifBlank { "Patenschaft #${p.patenschaftsId}" },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium)
                                            Text("${formatDate(p.startDatum)} – ${formatDate(p.endeDatum)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(p.status, style = MaterialTheme.typography.labelSmall,
                                                color = if (p.status == "aktiv") MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(formatCents(p.amount),
                                                style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }

                        // ── Aktionen ──────────────────────────────────────
                        Section("Aktionen") {
                            if (onNavigateToCustomer != null) {
                                FilledTonalButton(
                                    onClick  = {
                                        scope.launch {
                                            actionBusy = true
                                            val ok = de.sags_mit_honig.app.utils.CustomerLoader.loadById(userId)
                                            actionBusy = false
                                            if (ok) onNavigateToCustomer()
                                        }
                                    },
                                    enabled  = !actionBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (actionBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    else {
                                        Icon(Icons.Outlined.Person, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Kunde laden & öffnen")
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                            }

                            FilledTonalButton(
                                onClick  = { showStatusDialog = true },
                                enabled  = !actionBusy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (actionBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Text("Status ändern …")
                            }

                            Button(
                                onClick  = { showDeleteDialog = true },
                                enabled  = !actionBusy,
                                colors   = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor   = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Nutzer löschen") }
                        }

                        Spacer(Modifier.height(88.dp))
                    }

                    // ── Status-Dialog ─────────────────────────────────
                    if (showStatusDialog) {
                        AlertDialog(
                            onDismissRequest = { showStatusDialog = false },
                            title = { Text("Status ändern") },
                            text  = {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    STATUS_OPTIONS.forEach { (key, label) ->
                                        val isCurrent = key == u.status
                                        OutlinedButton(
                                            onClick  = {
                                                showStatusDialog = false
                                                scope.launch {
                                                    actionBusy = true
                                                    val ok = UserDetailRepository.changeStatus(userId, key)
                                                    actionBusy = false
                                                    if (ok) reloadTrigger++
                                                }
                                            },
                                            enabled  = !isCurrent,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(if (isCurrent) "$label (aktuell)" else label)
                                        }
                                    }
                                }
                            },
                            confirmButton = {},
                            dismissButton = {
                                TextButton(onClick = { showStatusDialog = false }) { Text("Abbrechen") }
                            },
                        )
                    }

                    // ── Fehlversuche zurücksetzen ─────────────────────
                    if (showResetFailuresDialog) {
                        AlertDialog(
                            onDismissRequest = { showResetFailuresDialog = false },
                            title = { Text("Fehlversuche zurücksetzen?") },
                            text  = {
                                Text(
                                    "Der Zähler fehlgeschlagener Anmeldungen (${u.loginFailures}) wird auf 0 gesetzt. " +
                                    "Die Aktion wird protokolliert." +
                                    if (u.status == "locked") "\n\nDas Konto ist gesperrt und bleibt es – zum Entsperren den Status ändern." else ""
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    showResetFailuresDialog = false
                                    scope.launch {
                                        actionBusy = true
                                        val ok = UserDetailRepository.resetLoginFailures(userId)
                                        actionBusy = false
                                        if (ok) reloadTrigger++
                                    }
                                }) { Text("Zurücksetzen") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showResetFailuresDialog = false }) { Text("Abbrechen") }
                            },
                        )
                    }

                    // ── Lösch-Dialog ──────────────────────────────────
                    if (showDeleteDialog) {
                        AlertDialog(
                            onDismissRequest = { showDeleteDialog = false },
                            title = { Text("Nutzer löschen?") },
                            text  = {
                                Text("${u.firstname} ${u.lastname} (${u.customerNumber}) wird unwiderruflich gelöscht.")
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showDeleteDialog = false
                                        scope.launch {
                                            actionBusy = true
                                            val ok = UserDetailRepository.deleteUser(userId)
                                            actionBusy = false
                                            if (ok) onDeleted()
                                        }
                                    },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                ) { Text("Löschen") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDeleteDialog = false }) { Text("Abbrechen") }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 8.dp))
            HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

/** Fehlgeschlagene Logins (Sperre ab 5) mit Knopf zum Zurücksetzen. */
@Composable
private fun LoginFailuresRow(failures: Int, enabled: Boolean, onReset: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Fehlversuche Login", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$failures / 5", style = MaterialTheme.typography.bodySmall,
                color = if (failures > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (failures > 0) {
                TextButton(onClick = onReset, enabled = enabled) { Text("Zurücksetzen") }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ContactRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(vertical = 3.dp),
    ) {
        Icon(icon, null, modifier = Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

private fun orderStatusLabel(s: String) = when (s.lowercase()) {
    "canceled"  -> "Storniert"
    "delivered" -> "Geliefert"
    "open"      -> "Offen"
    "payed"     -> "Bezahlt"
    "sent"      -> "Versendet"
    "new"       -> "Neu"
    else        -> s
}

@Composable
private fun statusBadgeColor(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "canceled"  -> cs.errorContainer to cs.onErrorContainer
        "delivered" -> cs.tertiaryContainer to cs.onTertiaryContainer
        "payed", "sent" -> cs.primaryContainer to cs.onPrimaryContainer
        else        -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

/** Lieferadresse anlegen oder ändern; [speichern] liefert null bei Erfolg, sonst Fehlertext. */
@Composable
private fun LieferadresseDialog(a: DeliveryAddress, onDismiss: () -> Unit,
                                speichern: suspend (String, String, String, String, String) -> String?) {
    val scope = rememberCoroutineScope()
    var r by remember { mutableStateOf(a.recipient) }
    var st by remember { mutableStateOf(a.street) }
    var nr by remember { mutableStateOf(a.streetNumber) }
    var plz by remember { mutableStateOf(a.zipCode) }
    var ort by remember { mutableStateOf(a.city) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var sendet by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!sendet) onDismiss() },
        title = { Text(if (a.id == 0) "Lieferadresse hinzufügen" else "Lieferadresse ändern") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(r, { r = it }, label = { Text("Empfänger") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(st, { st = it }, label = { Text("Straße") }, singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(nr, { nr = it }, label = { Text("Nr.") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(plz, { plz = it.filter(Char::isDigit).take(5) }, label = { Text("PLZ") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(ort, { ort = it }, label = { Text("Ort") }, singleLine = true, modifier = Modifier.weight(2f))
                }
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = !sendet, onClick = {
                sendet = true; fehler = null
                scope.launch { fehler = speichern(r, st, nr, plz, ort); sendet = false }
            }) { if (sendet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Speichern") }
        },
        dismissButton = { TextButton(enabled = !sendet, onClick = onDismiss) { Text("Abbrechen") } },
    )
}

