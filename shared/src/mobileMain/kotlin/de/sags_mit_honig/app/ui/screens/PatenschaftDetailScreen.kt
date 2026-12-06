package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.pickerMillisFromIsoDate
import de.sags_mit_honig.shared.isoDateFromPickerMillis
import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.media.PickedFile
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.*
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

// DatePicker liefert/erwartet Millisekunden (UTC-Mitternacht)
private fun millisToIso(millis: Long): String = isoDateFromPickerMillis(millis)

private fun isoToMillis(iso: String): Long? = pickerMillisFromIsoDate(iso)

@Composable
private fun statusColors(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "aktiv"      -> cs.tertiaryContainer to cs.onTertiaryContainer
        "gekündigt"  -> cs.errorContainer to cs.onErrorContainer
        "canceled"   -> cs.errorContainer to cs.onErrorContainer
        "abgelaufen" -> cs.secondaryContainer to cs.onSecondaryContainer
        else         -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

private val KONTAKT_TYPEN = listOf(
    "urkunde"    to "Urkunde",
    "newsletter" to "Newsletter",
    "bild"       to "Bild",
    "video"      to "Video",
    "notiz"      to "Notiz",
)

private fun typIcon(typ: String) = when (typ) {
    "urkunde"    -> Icons.Outlined.Description
    "newsletter" -> Icons.Outlined.Email
    "bild"       -> Icons.Outlined.Image
    "video"      -> Icons.Outlined.PlayCircle
    else         -> Icons.AutoMirrored.Outlined.Notes
}

@Composable
fun PatenschaftDetailScreen(
    patenschaftId: Int,
    onBack: () -> Unit,
    onNavigateToUser: ((Int) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()

    var result        by remember { mutableStateOf<PatenschaftDetailResult.Success?>(null) }
    var errorMsg      by remember { mutableStateOf<String?>(null) }
    var isLoading     by remember { mutableStateOf(true) }
    var reloadTrigger by remember { mutableStateOf(0) }
    var actionBusy    by remember { mutableStateOf(false) }
    var snackMsg      by remember { mutableStateOf<String?>(null) }

    var showAddKontakt      by remember { mutableStateOf(false) }
    var editKontakt         by remember { mutableStateOf<PatenschaftKontakt?>(null) }
    var showConfirmDialog   by remember { mutableStateOf<Pair<String, String>?>(null) }
    var einladungAn         by remember { mutableStateOf<String?>(null) }   // offener Dialog: Empfänger der Einladung
    var urkundeName         by remember { mutableStateOf<String?>(null) }   // offener Dialog: Name auf der Urkunde
    var urkundeLaedt        by remember { mutableStateOf(false) }
    val dateiOeffnen        = de.sags_mit_honig.shared.media.rememberFileOpener()
    var showPatenvolkDialog by remember { mutableStateOf(false) }

    var showUserDetail by remember { mutableStateOf<Int?>(null) }
    var viewKontakt    by remember { mutableStateOf<PatenschaftKontakt?>(null) }

    if (viewKontakt != null) {
        PatenschaftBerichtScreen(
            bericht = PatenschaftBericht(
                id           = viewKontakt!!.id,
                typ          = viewKontakt!!.typ,
                titel        = viewKontakt!!.titel,
                beschreibung = viewKontakt!!.beschreibung,
                dateipfad    = viewKontakt!!.dateipfad,
                dateipfade   = viewKontakt!!.dateipfade,
                erstelltAm   = viewKontakt!!.erstelltAm,
            ),
            onBack = { viewKontakt = null },
        )
        return
    }

    if (showUserDetail != null) {
        UserDetailScreen(
            userId    = showUserDetail!!,
            onBack    = { showUserDetail = null },
            onDeleted = { showUserDetail = null },
        )
        return
    }

    LaunchedEffect(patenschaftId, reloadTrigger) {
        isLoading = true; result = null; errorMsg = null
        when (val r = PatenschaftRepository.loadDetail(patenschaftId)) {
            is PatenschaftDetailResult.Success -> result   = r
            is PatenschaftDetailResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    fun doAction(action: String, extras: Map<String, Any> = emptyMap()) {
        scope.launch {
            actionBusy = true
            val err = PatenschaftRepository.performAction(action, patenschaftId, extras)
            actionBusy = false
            if (err != null) snackMsg = err
            // Auch nach einem Fehler neu laden: Der Server kann die Aktion bereits ausgeführt
            // haben und erst danach abbrechen (z.B. Kontakt gespeichert, Mailversand gescheitert) -
            // ohne Reload sähe es so aus, als fehle der Kontakt, und er würde doppelt angelegt.
            reloadTrigger++
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Patenschaft #$patenschaftId",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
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
                    val d = result!!.data
                    val p = d.patenschaft
                    val (badgeBg, badgeFg) = statusColors(p.status)

                    LazyColumn(
                        contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // ── Status-Header ────────────────────────────
                        item(key = "header") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column {
                                            Text(p.title.ifBlank { "Patenschaft #${p.id}" },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Medium)
                                            Text("Key: ${p.patenschaftsKey}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
                                            Text(p.status, color = badgeFg,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }

                        // ── Details ──────────────────────────────────
                        item(key = "details") {
                            Section("Details") {
                                InfoRow("Laufzeit", "${formatDate(p.startDatum)} – ${formatDate(p.endeDatum)}")
                                InfoRow("Abschluss", formatDate(p.abschlussdatum))
                                InfoRow("Preis", formatCents(p.amount))
                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("Patenvolk", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(p.patenvolk?.toString() ?: "–",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium)
                                        IconButton(onClick = { showPatenvolkDialog = true },
                                            modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                if (p.orderId != null) InfoRow("Bestell-Nr.", "#${p.orderId}")
                            }
                        }

                        // ── Pate ─────────────────────────────────────
                        item(key = "pate") {
                            PersonCard("Pate", d.pate,
                                onClick = { showUserDetail = d.pate.id })
                        }

                        // ── Käufer ───────────────────────────────────
                        d.buyer?.let { buyer ->
                            item(key = "buyer") {
                                PersonCard("Käufer", buyer,
                                    onClick = { showUserDetail = buyer.id })
                            }
                        }

                        // ── Kontaktprotokoll ─────────────────────────
                        item(key = "kontakte-header") {
                            Section("Kontaktprotokoll (${d.kontakte.size})") {
                                if (d.kontakte.isEmpty()) {
                                    Text("Noch keine Kontakte vorhanden.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        items(d.kontakte, key = { it.id }) { k ->
                            KontaktCard(
                                kontakt    = k,
                                onEdit     = { editKontakt = k },
                                onDelete   = { doAction("deleteKontakt", mapOf("kontaktId" to k.id)) },
                                onFreigabe = { doAction("freigabeKontakt", mapOf("kontaktId" to k.id)) },
                                busy       = actionBusy,
                            )
                        }

                        item(key = "add-kontakt") {
                            OutlinedButton(
                                onClick  = { showAddKontakt = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Kontakt hinzufügen")
                            }
                        }

                        // ── Einladung zur App ─────────────────────────
                        item(key = "einladung") {
                            Section("Einladung zur App") {
                                Text(p.einladungAm?.let { "Zuletzt gesendet: " + it.take(16).replace('T', ' ') }
                                    ?: "Noch keine Einladungsmail gesendet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick  = { einladungAn = d.pate.email },
                                    enabled  = !actionBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Einladungsmail senden") }
                            }
                        }

                        // ── Urkunde ──────────────────────────────────
                        item(key = "urkunde") {
                            Section("Urkunde") {
                                Text(p.urkunde ?: "Noch keine Urkunde erstellt. Bei Patenschaften „Für mich“ entsteht sie automatisch mit der Bestellung.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                if (p.urkunde != null) {
                                    FilledTonalButton(
                                        onClick = {
                                            urkundeLaedt = true
                                            scope.launch {
                                                val bytes = PatenschaftRepository.ladeUrkunde(patenschaftId)
                                                urkundeLaedt = false
                                                if (bytes != null) dateiOeffnen(p.urkunde, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", bytes)
                                                else snackMsg = "Urkunde konnte nicht geladen werden."
                                            }
                                        },
                                        enabled  = !urkundeLaedt && !actionBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { if (urkundeLaedt) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Urkunde öffnen – drucken oder teilen") }
                                    Spacer(Modifier.height(6.dp))
                                }
                                OutlinedButton(
                                    onClick  = { urkundeName = listOf(d.pate.firstname, d.pate.lastname).filter { it.isNotBlank() }.joinToString(" ") },
                                    enabled  = !actionBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(if (p.urkunde != null) "Urkunde neu erstellen" else "Urkunde erstellen") }
                            }
                        }

                        // ── Aktionen ─────────────────────────────────
                        item(key = "actions") {
                            Section("Aktionen") {
                                if (p.status == "aktiv") {
                                    FilledTonalButton(
                                        onClick  = { showConfirmDialog = "extend" to "Patenschaft um 1 Jahr verlängern?" },
                                        enabled  = !actionBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Verlängern") }
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick  = { showConfirmDialog = "cancel" to "Patenschaft kündigen?" },
                                        enabled  = !actionBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Kündigen") }
                                }
                                if (p.status == "gekündigt" || p.status == "canceled" || p.status == "abgelaufen") {
                                    FilledTonalButton(
                                        onClick  = { showConfirmDialog = "activate" to "Patenschaft reaktivieren?" },
                                        enabled  = !actionBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Reaktivieren") }
                                }
                                if (p.status != "canceled") {
                                    Spacer(Modifier.height(6.dp))
                                    Button(
                                        onClick  = { showConfirmDialog = "storno" to "Patenschaft stornieren? Dies kann nicht rückgängig gemacht werden." },
                                        enabled  = !actionBusy,
                                        colors   = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor   = MaterialTheme.colorScheme.onErrorContainer),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Stornieren") }
                                }
                            }
                        }
                    }

                    // ── Dialoge ──────────────────────────────────
                    if (showConfirmDialog != null) {
                        val (action, msg) = showConfirmDialog!!
                        AlertDialog(
                            onDismissRequest = { showConfirmDialog = null },
                            title   = { Text("Bestätigung") },
                            text    = { Text(msg) },
                            confirmButton = {
                                TextButton(onClick = {
                                    showConfirmDialog = null
                                    doAction(action)
                                }) { Text("Ja") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showConfirmDialog = null }) { Text("Abbrechen") }
                            },
                        )
                    }

                    if (showPatenvolkDialog) {
                        PatenvolkDialog(
                            current   = p.patenvolk,
                            onConfirm = { nr ->
                                showPatenvolkDialog = false
                                doAction("setPatenvolk", mapOf("patenvolk" to (nr ?: 0)))
                            },
                            onDismiss = { showPatenvolkDialog = false },
                        )
                    }

                    if (showAddKontakt) {
                        AddKontaktDialog(
                            patenschaftId = patenschaftId,
                            onConfirm = { typ, titel, beschreibung, dateipfade, mailVersand, mailVersandDatum ->
                                showAddKontakt = false
                                doAction("addKontakt", mapOf(
                                    "typ"              to typ,
                                    "titel"            to titel,
                                    "beschreibung"     to beschreibung,
                                    "dateipfade"       to dateipfade,
                                    "mailVersand"      to mailVersand,
                                    "mailVersandDatum" to mailVersandDatum,
                                ))
                            },
                            onDismiss = { showAddKontakt = false },
                        )
                    }

                    if (editKontakt != null) {
                        EditKontaktDialog(
                            kontakt       = editKontakt!!,
                            patenschaftId = patenschaftId,
                            onView        = { viewKontakt = editKontakt; editKontakt = null },
                            onResend      = { mailVersand, mailVersandDatum ->
                                val kid = editKontakt!!.id
                                editKontakt = null
                                doAction("resendKontakt", mapOf(
                                    "kontaktId"        to kid,
                                    "mailVersand"      to mailVersand,
                                    "mailVersandDatum" to mailVersandDatum,
                                ))
                            },
                            onFreigabe    = {
                                val kid = editKontakt!!.id
                                editKontakt = null
                                doAction("freigabeKontakt", mapOf("kontaktId" to kid))
                            },
                            onSave        = { typ, titel, beschreibung, dateipfade ->
                                val kid = editKontakt!!.id
                                editKontakt = null
                                doAction("updateKontakt", mapOf(
                                    "kontaktId"    to kid,
                                    "typ"          to typ,
                                    "titel"        to titel,
                                    "beschreibung" to beschreibung,
                                    "dateipfade"   to dateipfade,
                                ))
                            },
                            onDismiss = { editKontakt = null },
                        )
                    }
                }
            }

            urkundeName?.let { name ->
                AlertDialog(
                    onDismissRequest = { if (!actionBusy) urkundeName = null },
                    title = { Text("Urkunde erstellen") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Name auf der Urkunde – bei verschenkten Patenschaften den Namen der beschenkten Person eintragen.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(value = name, onValueChange = { urkundeName = it.take(80) },
                                label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = !actionBusy && name.isNotBlank(), onClick = {
                            scope.launch {
                                actionBusy = true
                                val err = PatenschaftRepository.performAction("urkunde", patenschaftId, mapOf("name" to name.trim()))
                                actionBusy = false
                                snackMsg = err ?: "Urkunde wurde erstellt."
                                if (err == null) { urkundeName = null; reloadTrigger++ }
                            }
                        }) { if (actionBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Erstellen") }
                    },
                    dismissButton = { TextButton(enabled = !actionBusy, onClick = { urkundeName = null }) { Text("Abbrechen") } },
                )
            }

            einladungAn?.let { an ->
                AlertDialog(
                    onDismissRequest = { if (!actionBusy) einladungAn = null },
                    title = { Text("Einladungsmail senden") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Willkommen zur Patenschaft mit QR-Codes zum App-Download und einem kurzen Hinweis auf den Shop. " +
                                "Bei verschenkten Patenschaften bitte nur senden, wenn die beschenkte Person das möchte.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(value = an, onValueChange = { einladungAn = it.trim() },
                                label = { Text("E-Mail-Adresse") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = !actionBusy && an.contains('@'), onClick = {
                            scope.launch {
                                actionBusy = true
                                val err = PatenschaftRepository.performAction("einladung", patenschaftId, mapOf("email" to an))
                                actionBusy = false
                                snackMsg = err ?: "Einladungsmail wurde an $an gesendet."
                                if (err == null) { einladungAn = null; reloadTrigger++ }
                            }
                        }) { if (actionBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Senden") }
                    },
                    dismissButton = { TextButton(enabled = !actionBusy, onClick = { einladungAn = null }) { Text("Abbrechen") } },
                )
            }

            if (snackMsg != null) {
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    dismissAction = { TextButton(onClick = { snackMsg = null }) { Text("OK") } },
                ) { Text(snackMsg ?: "") }
            }
        }
    }
}

// ── Composables ──────────────────────────────────────────────────────────────

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 8.dp))
            HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PersonCard(role: String, person: PatenschaftPerson, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(role, style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                Text("Details →", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        val ini = "${person.firstname.firstOrNull()?.uppercaseChar() ?: ""}${person.lastname.firstOrNull()?.uppercaseChar() ?: ""}"
                        Text(ini, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Column {
                    Text("${person.firstname} ${person.lastname}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium)
                    Text("${person.customerNumber} · ${person.email.ifBlank { "–" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (person.telefon.isNotBlank()) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Phone, null, Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(person.telefon, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (person.street.isNotBlank()) {
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocationOn, null, Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${person.street} ${person.streetnumber}, ${person.zipcode} ${person.city}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun KontaktCard(
    kontakt: PatenschaftKontakt,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onFreigabe: () -> Unit,
    busy: Boolean,
) {
    val isLive = kontakt.freigabeStatus == "live"
    val cs = MaterialTheme.colorScheme
    val badgeBg = if (isLive) cs.tertiaryContainer else cs.secondaryContainer
    val badgeFg = if (isLive) cs.onTertiaryContainer else cs.onSecondaryContainer

    Card(modifier = Modifier.fillMaxWidth(), onClick = onEdit) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment     = Alignment.Top,
            ) {
                Icon(typIcon(kontakt.typ), null,
                    modifier = Modifier.size(20.dp).padding(top = 2.dp),
                    tint     = cs.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            kontakt.titel.ifBlank { KONTAKT_TYPEN.firstOrNull { it.first == kontakt.typ }?.second ?: kontakt.typ },
                            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
                            Text(
                                if (isLive) "Live" else "Entwurf",
                                color  = badgeFg,
                                style  = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    // Zeitstempel-Zeile
                    val statusLine = when {
                        isLive && kontakt.mailVersendet && kontakt.mailVersendetAm.isNotBlank() ->
                            "📧 Versendet am ${formatDate(kontakt.mailVersendetAm.take(10))}"
                        isLive && kontakt.freigegebenAm.isNotBlank() ->
                            "✓ Freigegeben am ${formatDate(kontakt.freigegebenAm.take(10))}"
                        !isLive && kontakt.mailVersand == "terminiert" && kontakt.mailVersandDatum.isNotBlank() ->
                            "⏰ Geplant: ${formatDate(kontakt.mailVersandDatum.take(10))}"
                        else -> "Erstellt: ${formatDate(kontakt.erstelltAm)}"
                    }
                    Text(statusLine, style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))

                    if (kontakt.beschreibung.isNotBlank()) {
                        Text(kontakt.beschreibung, style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp), maxLines = 2)
                    }
                    val files = kontakt.dateipfade.ifEmpty {
                        if (kontakt.dateipfad.isNotBlank()) listOf(kontakt.dateipfad) else emptyList()
                    }
                    files.forEach { pfad ->
                        Text("📎 ${pfad.substringAfterLast('/')}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
                IconButton(onClick = onDelete, enabled = !busy, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Outlined.Delete, null, modifier = Modifier.size(14.dp),
                        tint = cs.error)
                }
            }

            // Freigabe-Button nur wenn noch im Entwurf
            if (!isLive) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick  = onFreigabe,
                    enabled  = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.CheckCircle, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Freigeben")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddKontaktDialog(
    patenschaftId: Int,
    onConfirm: (typ: String, titel: String, beschreibung: String, dateipfade: List<String>, mailVersand: String, mailVersandDatum: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()

    var typ          by remember { mutableStateOf("notiz") }
    var titel        by remember { mutableStateOf("") }
    var beschreibung by remember { mutableStateOf("") }
    val selectedUris = remember { mutableStateListOf<Pair<PickedFile, String>>() }
    var uploading    by remember { mutableStateOf(false) }
    var uploadError  by remember { mutableStateOf<String?>(null) }

    // Mail-Versand
    var mailSenden          by remember { mutableStateOf(false) }
    var mailTyp             by remember { mutableStateOf("direkt") } // "direkt" | "terminiert"
    var mailDatum           by remember { mutableStateOf("") }
    var mailUhrzeit         by remember { mutableStateOf("08:00") }
    var showMailDatumPicker by remember { mutableStateOf(false) }
    val mailDatumPickerState = rememberDatePickerState(
        initialSelectedDateMillis = isoToMillis(mailDatum)
    )

    if (showMailDatumPicker) {
        DatePickerDialog(
            onDismissRequest = { showMailDatumPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    mailDatumPickerState.selectedDateMillis?.let { mailDatum = millisToIso(it) }
                    showMailDatumPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showMailDatumPicker = false }) { Text("Abbrechen") }
            },
        ) {
            DatePicker(state = mailDatumPickerState, showModeToggle = false)
        }
    }

    val filePicker = rememberFilePicker { file -> selectedUris.add(Pair(file, file.fileName)) }

    AlertDialog(
        onDismissRequest = { if (!uploading) onDismiss() },
        title = { Text("Kontakt hinzufügen") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Typ", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    KONTAKT_TYPEN.forEach { (key, label) ->
                        FilterChip(
                            selected = typ == key,
                            onClick  = { typ = key },
                            label    = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                OutlinedTextField(
                    value         = titel,
                    onValueChange = { titel = it },
                    label         = { Text("Titel") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = beschreibung,
                    onValueChange = { beschreibung = it },
                    label         = { Text("Beschreibung") },
                    minLines      = 3,
                    maxLines      = 5,
                    modifier      = Modifier.fillMaxWidth(),
                )

                HorizontalDivider()
                Text("Dateien (optional)", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)

                selectedUris.forEachIndexed { idx, (_, name) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.AttachFile, null, modifier = Modifier.size(16.dp))
                        Text(name, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f))
                        IconButton(
                            onClick  = { selectedUris.removeAt(idx) },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(Icons.Outlined.Close, null, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                OutlinedButton(
                    onClick  = { filePicker.pick(listOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Upload, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Datei hinzufügen")
                }

                if (uploading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (uploadError != null) {
                    Text(uploadError ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                // ── E-Mail-Versand ────────────────────────────────────────
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { mailSenden = !mailSenden },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = mailSenden, onCheckedChange = { mailSenden = it })
                    Text("E-Mail an Paten senden", style = MaterialTheme.typography.bodyMedium)
                }

                if (mailSenden) {
                    Column(
                        modifier = Modifier.padding(start = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { mailTyp = "direkt" },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mailTyp == "direkt", onClick = { mailTyp = "direkt" })
                            Text("Jetzt senden", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { mailTyp = "terminiert" },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mailTyp == "terminiert", onClick = { mailTyp = "terminiert" })
                            Text("Terminiert senden", style = MaterialTheme.typography.bodySmall)
                        }

                        if (mailTyp == "terminiert") {
                            Column(
                                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value         = if (mailDatum.isBlank()) "" else formatDate(mailDatum),
                                    onValueChange = {},
                                    readOnly      = true,
                                    label         = { Text("Sendedatum") },
                                    placeholder   = { Text("Datum wählen", style = MaterialTheme.typography.bodySmall) },
                                    trailingIcon  = {
                                        IconButton(onClick = { showMailDatumPicker = true }) {
                                            Icon(Icons.Default.DateRange, "Datum wählen")
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().clickable { showMailDatumPicker = true },
                                )
                                OutlinedTextField(
                                    value           = mailUhrzeit,
                                    onValueChange   = { if (it.length <= 5) mailUhrzeit = it },
                                    label           = { Text("Uhrzeit (HH:MM)") },
                                    placeholder     = { Text("08:00", style = MaterialTheme.typography.bodySmall) },
                                    singleLine      = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier        = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val mailVersand = when {
                        !mailSenden          -> "nein"
                        mailTyp == "direkt"  -> "direkt"
                        else                 -> "terminiert"
                    }
                    val mailVersandDatum = if (mailVersand == "terminiert" && mailDatum.isNotBlank())
                        "$mailDatum ${mailUhrzeit.ifBlank { "08:00" }}:00"
                    else ""

                    if (selectedUris.isNotEmpty()) {
                        scope.launch {
                            uploading = true
                            uploadError = null
                            try {
                                val paths = mutableListOf<String>()
                                for ((uri, name) in selectedUris) {
                                    val bytes = uri.bytes
                                    val mime  = uri.mimeType
                                    val path  = PatenschaftRepository.uploadFile(patenschaftId, bytes, name, mime)
                                    if (path != null) paths.add(path)
                                    else { uploadError = "Upload fehlgeschlagen: $name"; uploading = false; return@launch }
                                }
                                uploading = false
                                onConfirm(typ, titel, beschreibung, paths, mailVersand, mailVersandDatum)
                            } catch (e: Exception) {
                                uploading = false
                                uploadError = "Fehler: ${e.message}"
                            }
                        }
                    } else {
                        onConfirm(typ, titel, beschreibung, emptyList(), mailVersand, mailVersandDatum)
                    }
                },
                enabled = titel.isNotBlank() && !uploading,
            ) {
                if (uploading) Text("Lädt hoch…") else Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !uploading) { Text("Abbrechen") }
        },
    )
}

@Composable
private fun PatenvolkDialog(current: Int?, onConfirm: (Int?) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(current?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Patenvolk zuweisen") },
        text  = {
            OutlinedTextField(
                value           = value,
                onValueChange   = { value = it },
                label           = { Text("Volk-Nr.") },
                singleLine      = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier        = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.toIntOrNull()) }) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditKontaktDialog(
    kontakt: PatenschaftKontakt,
    patenschaftId: Int,
    onView: () -> Unit,
    onResend: (mailVersand: String, mailVersandDatum: String) -> Unit,
    onFreigabe: () -> Unit,
    onSave: (typ: String, titel: String, beschreibung: String, dateipfade: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()

    var typ          by remember { mutableStateOf(kontakt.typ) }
    var titel        by remember { mutableStateOf(kontakt.titel) }
    var beschreibung by remember { mutableStateOf(kontakt.beschreibung) }
    val existingFiles = remember {
        mutableStateListOf(*kontakt.dateipfade.ifEmpty {
            if (kontakt.dateipfad.isNotBlank()) listOf(kontakt.dateipfad) else emptyList()
        }.toTypedArray())
    }
    val pendingUris  = remember { mutableStateListOf<Pair<PickedFile, String>>() }
    var uploading    by remember { mutableStateOf(false) }
    var uploadError  by remember { mutableStateOf<String?>(null) }

    // Erneuter Versand
    var resendTyp             by remember { mutableStateOf("direkt") }
    var resendDatum           by remember { mutableStateOf("") }
    var resendUhrzeit         by remember { mutableStateOf("08:00") }
    var showResendDatumPicker by remember { mutableStateOf(false) }
    val resendDatumPickerState = rememberDatePickerState(
        initialSelectedDateMillis = isoToMillis(resendDatum)
    )

    if (showResendDatumPicker) {
        DatePickerDialog(
            onDismissRequest = { showResendDatumPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    resendDatumPickerState.selectedDateMillis?.let { resendDatum = millisToIso(it) }
                    showResendDatumPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showResendDatumPicker = false }) { Text("Abbrechen") }
            },
        ) { DatePicker(state = resendDatumPickerState, showModeToggle = false) }
    }

    val filePicker = rememberFilePicker { file -> pendingUris.add(Pair(file, file.fileName)) }

    AlertDialog(
        onDismissRequest = { if (!uploading) onDismiss() },
        title = { Text("Kontakt bearbeiten") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Typ", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    KONTAKT_TYPEN.forEach { (key, label) ->
                        FilterChip(
                            selected = typ == key,
                            onClick  = { typ = key },
                            label    = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                OutlinedTextField(
                    value         = titel,
                    onValueChange = { titel = it },
                    label         = { Text("Titel") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = beschreibung,
                    onValueChange = { beschreibung = it },
                    label         = { Text("Beschreibung") },
                    minLines      = 3,
                    maxLines      = 5,
                    modifier      = Modifier.fillMaxWidth(),
                )

                HorizontalDivider()

                existingFiles.forEachIndexed { idx, pfad ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.AttachFile, null, modifier = Modifier.size(16.dp))
                        Text(pfad.substringAfterLast('/'),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = onView) { Text("Ansehen") }
                        IconButton(
                            onClick  = { existingFiles.removeAt(idx) },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(Icons.Outlined.Close, null, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                pendingUris.forEachIndexed { idx, (_, name) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.AttachFile, null, modifier = Modifier.size(16.dp))
                        Text("Neu: $name", style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f))
                        IconButton(
                            onClick  = { pendingUris.removeAt(idx) },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(Icons.Outlined.Close, null, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                OutlinedButton(
                    onClick  = { filePicker.pick(listOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Upload, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Datei hinzufügen")
                }

                HorizontalDivider()

                if (kontakt.freigabeStatus != "live") {
                    FilledTonalButton(
                        onClick  = onFreigabe,
                        modifier = Modifier.fillMaxWidth(),
                        enabled  = !uploading,
                        colors   = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor   = MaterialTheme.colorScheme.onTertiaryContainer,
                        ),
                    ) {
                        Icon(Icons.Outlined.CheckCircle, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Freigeben (im Shop anzeigen)")
                    }
                    Spacer(Modifier.height(4.dp))
                }

                // Erneuter Versand mit Versandzeitpunkt-Auswahl
                Text("E-Mail erneut senden",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(
                    modifier = Modifier.padding(start = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { resendTyp = "direkt" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = resendTyp == "direkt", onClick = { resendTyp = "direkt" })
                        Text("Jetzt senden", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { resendTyp = "terminiert" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = resendTyp == "terminiert", onClick = { resendTyp = "terminiert" })
                        Text("Terminiert senden", style = MaterialTheme.typography.bodySmall)
                    }
                    if (resendTyp == "terminiert") {
                        Column(
                            modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value         = if (resendDatum.isBlank()) "" else formatDate(resendDatum),
                                onValueChange = {},
                                readOnly      = true,
                                label         = { Text("Sendedatum") },
                                placeholder   = { Text("Datum wählen", style = MaterialTheme.typography.bodySmall) },
                                trailingIcon  = {
                                    IconButton(onClick = { showResendDatumPicker = true }) {
                                        Icon(Icons.Default.DateRange, "Datum wählen")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().clickable { showResendDatumPicker = true },
                            )
                            OutlinedTextField(
                                value           = resendUhrzeit,
                                onValueChange   = { if (it.length <= 5) resendUhrzeit = it },
                                label           = { Text("Uhrzeit (HH:MM)") },
                                placeholder     = { Text("08:00", style = MaterialTheme.typography.bodySmall) },
                                singleLine      = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier        = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                FilledTonalButton(
                    onClick = {
                        val versandDatum = if (resendTyp == "terminiert" && resendDatum.isNotBlank())
                            "$resendDatum ${resendUhrzeit.ifBlank { "08:00" }}:00"
                        else ""
                        onResend(resendTyp, versandDatum)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled  = !uploading && (resendTyp == "direkt" || resendDatum.isNotBlank()),
                ) {
                    Icon(Icons.Outlined.Email, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (resendTyp == "terminiert") "Versand terminieren" else "Jetzt nochmals senden")
                }

                if (uploading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (uploadError != null) Text(uploadError ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (pendingUris.isNotEmpty()) {
                        scope.launch {
                            uploading = true; uploadError = null
                            try {
                                val uploadedPaths = mutableListOf<String>()
                                for ((uri, name) in pendingUris) {
                                    val bytes = uri.bytes
                                    val mime  = uri.mimeType
                                    val path  = PatenschaftRepository.uploadFile(patenschaftId, bytes, name, mime)
                                    if (path != null) uploadedPaths.add(path)
                                    else { uploadError = "Upload fehlgeschlagen: $name"; uploading = false; return@launch }
                                }
                                uploading = false
                                onSave(typ, titel, beschreibung, existingFiles.toList() + uploadedPaths)
                            } catch (e: Exception) {
                                uploading = false; uploadError = "Fehler: ${e.message}"
                            }
                        }
                    } else {
                        onSave(typ, titel, beschreibung, existingFiles.toList())
                    }
                },
                enabled = titel.isNotBlank() && !uploading,
            ) { if (uploading) Text("Lädt hoch…") else Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !uploading) { Text("Abbrechen") }
        },
    )
}
