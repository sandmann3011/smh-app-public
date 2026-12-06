package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ── Datenmodelle ───────────────────────────────────────────────────────────────

private data class VereinEintrag(
    val id: Int,
    val name: String,
    val typ: String,
    val status: String,
    val vereinEmail: String,
    val kontaktEmail: String,
    val lvMitglied: Boolean,
    val lvName: String,
    val kommunikation: Boolean,
    val antragstellerName: String,
    val antragstellerEmail: String,
    val createdAt: String,
    val updatedAt: String,
    val gekuendigtAm: String?,
    val vertragsende: String?,
    val lizenzBezahltBis: String?,
)

private data class AdminRechnung(
    val id: Int,
    val rechnungsnummer: String,
    val betragCent: Int,
    val zeitraumVon: String,
    val zeitraumBis: String,
    val erstelltAm: String,
    val hasPdf: Boolean,
    val pdfSent: Boolean,
    val sepaStatus: String,
)

private data class GruppenmitgliedAdmin(
    val id: Int,
    val userId: Int,
    val name: String,
    val email: String,
    val status: String,
    val beitretenAt: String,
    val genehmigtAt: String,
)

private val VereinEintrag.statusLabel get() = when (status) {
    "pending"    -> "Beantragt"
    "active"     -> "Aktiv"
    "rejected"   -> "Abgelehnt"
    "kuendigung" -> "Gekündigt"
    "deleted"    -> "Historisch"
    else         -> status
}

private val GruppenmitgliedAdmin.statusLabel get() = when (status) {
    "active"  -> "Aktiv"
    "pending" -> "Beantragt"
    "left"    -> "Ausgetreten"
    else      -> status
}

private val typLabels = mapOf(
    "OVB" to "Ortsverein",
    "KVB" to "Kreisverband",
    "BVB" to "Bezirksverband",
    "LVB" to "Landesverband",
    "DIB" to "Deutscher Imkerbund",
)

// ── Netzwerk ───────────────────────────────────────────────────────────────────

private suspend fun loadVereine(): List<VereinEintrag> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/verein/antrag/list").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies)
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val arr = JSONObject(raw).optJSONArray("items") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            VereinEintrag(
                id                 = o.optInt("id"),
                name               = o.optString("vereinsbezeichnung"),
                typ                = o.optString("vereinstyp"),
                status             = o.optString("status"),
                vereinEmail        = o.optString("vereinEmail"),
                kontaktEmail       = o.optString("kontaktEmail"),
                lvMitglied         = o.optBoolean("lvMitglied"),
                lvName             = o.optString("lvName"),
                kommunikation      = o.optBoolean("kommunikation"),
                antragstellerName  = o.optString("antragstellerName"),
                antragstellerEmail = o.optString("antragstellerEmail"),
                createdAt          = o.optString("createdAt").take(10),
                updatedAt          = o.optString("updatedAt").take(10),
                gekuendigtAm       = o.optString("gekuendigtAm").takeIf { it.isNotBlank() && it != "null" },
                vertragsende       = o.optString("vertragsende").takeIf { it.isNotBlank() && it != "null" },
                lizenzBezahltBis   = o.optString("lizenzBezahltBis").takeIf { it.isNotBlank() && it != "null" },
            )
        }
    } catch (e: Exception) { emptyList() }
}

/** Antwort einer Admin-Aktion: Erfolg, Fehlertext bzw. bei Passwort-Reset Empfänger und Versandstatus. */
private data class ActionResult(val ok: Boolean, val error: String? = null, val empfaenger: String = "", val mailGesendet: Boolean = false)

private suspend fun sendAction(id: Int, action: String): Boolean = sendActionDetail(id, action).ok

private suspend fun sendActionDetail(id: Int, action: String): ActionResult = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = """{"id":$id,"action":"$action"}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/admin/action").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12_000
            // Passwort-Reset: Der Server versendet die Mail und archiviert sie als PDF – das dauert
            readTimeout = if (action == "reset_password") 60_000 else 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val j = JSONObject(raw.substring(raw.indexOf('{').coerceAtLeast(0)))
        ActionResult(
            ok           = j.optBoolean("success", false),
            error        = j.optString("error").ifBlank { null },
            empfaenger   = j.optString("empfaenger"),
            mailGesendet = j.optBoolean("mailGesendet", true),   // ältere Server melden das nicht
        )
    } catch (e: Exception) {
        // Keine verwertbare Antwort heißt nicht, dass die Aktion gescheitert ist
        ActionResult(false, "Keine Antwort vom Server. Die Aktion wurde möglicherweise trotzdem ausgeführt – bitte prüfen.")
    }
}

private suspend fun loadGruppenmitglieder(antragId: Int): List<GruppenmitgliedAdmin> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE_URL/smh-app/verein/admin/mitglieder?antragId=$antragId")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val arr = JSONObject(raw).optJSONArray("items") ?: return@withContext emptyList()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                GruppenmitgliedAdmin(
                    id          = o.optInt("id"),
                    userId      = o.optInt("userId"),
                    name        = o.optString("name"),
                    email       = o.optString("email"),
                    status      = o.optString("status"),
                    beitretenAt = o.optString("beitretenAt"),
                    genehmigtAt = o.optString("genehmigtAt"),
                )
            }
        } catch (e: Exception) { emptyList() }
    }

private suspend fun loadAdminRechnungen(antragId: Int): List<AdminRechnung> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/verein/admin/rechnungen?antragId=$antragId")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies)
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val arr = JSONObject(raw).optJSONArray("rechnungen") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            AdminRechnung(
                id             = o.optInt("id"),
                rechnungsnummer= o.optString("rechnungsnummer"),
                betragCent     = o.optInt("betragCent"),
                zeitraumVon    = o.optString("zeitraumVon"),
                zeitraumBis    = o.optString("zeitraumBis"),
                erstelltAm     = o.optString("erstelltAm"),
                hasPdf         = o.optBoolean("hasPdf"),
                pdfSent        = o.optBoolean("pdfSent"),
                sepaStatus     = o.optString("sepaStatus"),
            )
        }
    } catch (e: Exception) { emptyList() }
}

private suspend fun sendRechnungAction(rechnungId: Int, action: String): Pair<Boolean, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val body = """{"rechnungId":$rechnungId,"action":"$action"}""".toByteArray()
            val conn = URL("$BASE_URL/smh-app/verein/admin/rechnung/action")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(body) }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val json = JSONObject(raw)
            Pair(json.optBoolean("success", false), json.optString("error").takeIf { it.isNotBlank() && it != "null" })
        } catch (e: Exception) { Pair(false, e.message) }
    }

private suspend fun removeGruppenmitglied(beitrittsId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = """{"beitrittsId":$beitrittsId,"action":"remove"}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/admin/mitglieder").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

// ── Hilfs-Composables ─────────────────────────────────────────────────────────

@Composable
private fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment     = Alignment.Top,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.6f))
    }
}

@Composable
private fun DetailCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun ConfirmActionDialog(
    action: String,
    vereinName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val actionLabel = when (action) {
        "cancel"         -> "Kündigen"
        "delete"         -> "Löschen"
        "reactivate"     -> "Reaktivieren"
        "reset_password" -> "Passwort vergeben"
        else             -> action
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title   = { Text("$actionLabel bestätigen") },
        text    = {
            if (action == "reset_password")
                Text("Ein neues Passwort wird generiert und per E-Mail an die Kontaktadresse von \"$vereinName\" gesendet.")
            else
                Text("Soll der Eintrag \"$vereinName\" wirklich ${actionLabel.lowercase()} werden?")
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(action) },
                colors  = ButtonDefaults.buttonColors(
                    containerColor = if (action == "delete") MaterialTheme.colorScheme.error
                                     else MaterialTheme.colorScheme.primary,
                ),
            ) { Text(actionLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun VereinListCard(v: VereinEintrag, onClick: () -> Unit) {
    val statusColor = when (v.status) {
        "active"     -> MaterialTheme.colorScheme.tertiary
        "pending"    -> MaterialTheme.colorScheme.primary
        "deleted"    -> MaterialTheme.colorScheme.onSurfaceVariant
        "kuendigung" -> MaterialTheme.colorScheme.error
        else         -> MaterialTheme.colorScheme.error
    }
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(v.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(typLabels[v.typ] ?: v.typ, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(v.antragstellerName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                SuggestionChip(onClick = {},
                    label = { Text(v.statusLabel, style = MaterialTheme.typography.labelSmall,
                        color = statusColor) })
                Text(deDate(v.createdAt, withTime = false), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── Vereinsabrechnungen Admin-Screen ──────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VereinRechnungenAdminScreen(
    antragId: Int,
    vereinName: String,
    onBack: () -> Unit,
) {
    val scope     = rememberCoroutineScope()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    var items     by remember { mutableStateOf<List<AdminRechnung>>(emptyList()) }
    var loading   by remember { mutableStateOf(true) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var confirmStorno by remember { mutableStateOf<AdminRechnung?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            items = loadAdminRechnungen(antragId)
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    confirmStorno?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmStorno = null },
            title   = { Text("Rechnung stornieren") },
            text    = { Text("Rechnung ${r.rechnungsnummer} wirklich stornieren? Dieser Vorgang kann nicht rückgängig gemacht werden.") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = r; confirmStorno = null
                        scope.launch {
                            val (ok, err) = sendRechnungAction(target.id, "storno")
                            if (ok) { successMsg = "Rechnung storniert."; reload() }
                            else errorMsg = err ?: "Storno fehlgeschlagen."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Stornieren") }
            },
            dismissButton = { TextButton(onClick = { confirmStorno = null }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Abrechnungen", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Noch keine Rechnungen vorhanden.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(
                    contentPadding      = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items, key = { it.id }) { r ->
                        val isStorniert = r.sepaStatus == "storniert"
                        Card(
                            modifier  = Modifier.fillMaxWidth(),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment     = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(r.rechnungsnummer,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold)
                                        Text("Zeitraum: ${formatDateV(r.zeitraumVon)} – ${formatDateV(r.zeitraumBis)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("Erstellt: ${formatDateV(r.erstelltAm)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(formatBetragV(r.betragCent),
                                            style      = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color      = if (isStorniert) MaterialTheme.colorScheme.onSurfaceVariant
                                                         else MaterialTheme.colorScheme.primary)
                                        val chipColor = when (r.sepaStatus) {
                                            "storniert"    -> MaterialTheme.colorScheme.error
                                            "sepa_created" -> MaterialTheme.colorScheme.tertiary
                                            else           -> MaterialTheme.colorScheme.primary
                                        }
                                        val chipLabel = when (r.sepaStatus) {
                                            "new"          -> "Offen"
                                            "sepa_created" -> "SEPA erstellt"
                                            "storniert"    -> "Storniert"
                                            else           -> r.sepaStatus
                                        }
                                        SuggestionChip(onClick = {},
                                            label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall,
                                                color = chipColor) })
                                        if (r.pdfSent) {
                                            Text("E-Mail gesendet", style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary)
                                        }
                                    }
                                }
                                if (!isStorniert) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        // PDF öffnen / teilen
                                        if (r.hasPdf) {
                                            OutlinedButton(
                                                onClick  = {
                                                    val url  = "$BASE_URL/smh-app/verein/rechnungen/pdf?id=${r.id}"
                                                    uriHandler.openUri(url)
                                                },
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                            ) {
                                                Icon(Icons.Default.PictureAsPdf, contentDescription = null,
                                                    modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("PDF", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        // E-Mail erneut senden
                                        OutlinedButton(
                                            onClick  = {
                                                scope.launch {
                                                    val (ok, err) = sendRechnungAction(r.id, "email")
                                                    if (ok) { successMsg = "E-Mail wurde erneut gesendet." }
                                                    else errorMsg = err ?: "E-Mail-Versand fehlgeschlagen."
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                        ) {
                                            Icon(Icons.Default.Email, contentDescription = null,
                                                modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("E-Mail", style = MaterialTheme.typography.labelMedium)
                                        }
                                        // Storno
                                        OutlinedButton(
                                            onClick  = { confirmStorno = r },
                                            modifier = Modifier.weight(1f),
                                            colors   = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error),
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                        ) {
                                            Icon(Icons.Default.Cancel, contentDescription = null,
                                                modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Storno", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
            successMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { successMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
            errorMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

// ── Gruppenmitglieder-Screen ───────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GruppenmitgliederAdminScreen(
    antragId: Int,
    vereinName: String,
    onBack: () -> Unit,
) {
    val scope    = rememberCoroutineScope()
    var items    by remember { mutableStateOf<List<GruppenmitgliedAdmin>>(emptyList()) }
    var loading  by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var detail   by remember { mutableStateOf<GruppenmitgliedAdmin?>(null) }
    var confirmRemove by remember { mutableStateOf<GruppenmitgliedAdmin?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            items = loadGruppenmitglieder(antragId)
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    // Detail-Dialog
    detail?.let { m ->
        val statusColor = when (m.status) {
            "active"  -> MaterialTheme.colorScheme.tertiary
            "left"    -> MaterialTheme.colorScheme.onSurfaceVariant
            else      -> MaterialTheme.colorScheme.primary
        }
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(m.name, fontWeight = FontWeight.Bold) },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(m.email, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SuggestionChip(onClick = {},
                        label = { Text(m.statusLabel, color = statusColor,
                            style = MaterialTheme.typography.labelSmall) })
                    if (m.beitretenAt.isNotBlank())
                        DetailRow("Beigetreten am", deDate(m.beitretenAt))
                    if (m.genehmigtAt.isNotBlank())
                        DetailRow("Genehmigt am", deDate(m.genehmigtAt))
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick  = { detail = null; confirmRemove = m },
                        modifier = Modifier.fillMaxWidth(),
                        colors   = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.PersonRemove, contentDescription = null,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Aus Gruppe entfernen")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("Schließen") } },
        )
    }

    // Entfernen bestätigen
    confirmRemove?.let { m ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title   = { Text("Mitglied entfernen") },
            text    = { Text("\"${m.name}\" wirklich aus der Vereinsgruppe entfernen?") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = m; confirmRemove = null
                        scope.launch {
                            val ok = removeGruppenmitglied(target.id)
                            if (ok) reload() else errorMsg = "Entfernen fehlgeschlagen."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Entfernen") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Gruppenmitglieder", canNavigateBack = true,
            onNavigateBack = onBack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Noch keine Beitritte vorhanden.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(
                    contentPadding      = PaddingValues(vertical = 8.dp),
                    modifier            = Modifier.fillMaxSize(),
                ) {
                    items(items, key = { it.id }) { m ->
                        val statusColor = when (m.status) {
                            "active"  -> MaterialTheme.colorScheme.tertiary
                            "left"    -> MaterialTheme.colorScheme.onSurfaceVariant
                            else      -> MaterialTheme.colorScheme.primary
                        }
                        val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart) {
                                        confirmRemove = m; true
                                    } else false
                                }
                            )
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    val color by animateColorAsState(
                                        if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart)
                                            MaterialTheme.colorScheme.errorContainer
                                        else MaterialTheme.colorScheme.surface,
                                        label = "swipeColor"
                                    )
                                    Box(
                                        Modifier.fillMaxSize().background(color).padding(end = 20.dp),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        Icon(Icons.Default.PersonRemove,
                                            contentDescription = "Entfernen",
                                            tint     = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(24.dp))
                                    }
                                },
                            ) {
                                MitgliedRow(m, statusColor, onClick = { detail = m })
                            }
                        HorizontalDivider(thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
            errorMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

@Composable
private fun MitgliedRow(
    m: GruppenmitgliedAdmin,
    statusColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Default.Person, contentDescription = null,
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(m.name, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium)
            Text(m.email, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (m.beitretenAt.isNotBlank())
                Text("Beigetreten: ${deDate(m.beitretenAt, withTime = false)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SuggestionChip(onClick = {},
            label = { Text(m.statusLabel, style = MaterialTheme.typography.labelSmall,
                color = statusColor) })
    }
}

// ── Verein-Detail-Screen ──────────────────────────────────────────────────────

@Composable
private fun VereinDetailScreen(
    eintrag: VereinEintrag,
    onBack: () -> Unit,
    onAction: (id: Int, action: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showConfirm by remember { mutableStateOf<String?>(null) }
    var showGruppenmitglieder by remember { mutableStateOf(false) }
    var showRechnungen by remember { mutableStateOf(false) }
    var actionLoading by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    if (showGruppenmitglieder) {
        GruppenmitgliederAdminScreen(
            antragId   = eintrag.id,
            vereinName = eintrag.name,
            onBack     = { showGruppenmitglieder = false },
        )
        return
    }

    if (showRechnungen) {
        VereinRechnungenAdminScreen(
            antragId   = eintrag.id,
            vereinName = eintrag.name,
            onBack     = { showRechnungen = false },
        )
        return
    }

    if (showConfirm != null) {
        ConfirmActionDialog(
            action     = showConfirm!!,
            vereinName = eintrag.name,
            onConfirm  = { a ->
                showConfirm = null
                if (a == "reset_password") {
                    scope.launch {
                        actionLoading = true
                        val r = sendActionDetail(eintrag.id, "reset_password")
                        actionLoading = false
                        when {
                            !r.ok -> errorMsg = r.error ?: "Passwort konnte nicht zurückgesetzt werden."
                            r.mailGesendet -> successMsg = if (r.empfaenger.isNotBlank()) "Neues Passwort wurde an ${r.empfaenger} gesendet." else "Neues Passwort wurde per E-Mail versendet."
                            else -> errorMsg = "Passwort wurde geändert, aber die E-Mail an ${r.empfaenger} konnte nicht versendet werden."
                        }
                    }
                } else {
                    onAction(eintrag.id, a)
                }
            },
            onDismiss = { showConfirm = null },
        )
    }

    val detailStatusColor = when (eintrag.status) {
        "active"  -> MaterialTheme.colorScheme.tertiary
        "pending" -> MaterialTheme.colorScheme.primary
        "deleted" -> MaterialTheme.colorScheme.onSurfaceVariant
        else      -> MaterialTheme.colorScheme.error
    }

    Scaffold(
        topBar = { SmhTopBar(title = eintrag.name, canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding      = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier            = Modifier.padding(padding),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SuggestionChip(onClick = {},
                            label = { Text(eintrag.statusLabel, color = detailStatusColor) })
                        Text(typLabels[eintrag.typ] ?: eintrag.typ,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                item {
                    DetailCard(title = "Vereinsdaten") {
                        DetailRow("Bezeichnung", eintrag.name)
                        DetailRow("Vereinstyp", typLabels[eintrag.typ] ?: eintrag.typ)
                        if (eintrag.lvMitglied && eintrag.lvName.isNotBlank())
                            DetailRow("Landesverband", eintrag.lvName)
                        if (eintrag.vereinEmail.isNotBlank())
                            DetailRow("Anmelde-E-Mail", eintrag.vereinEmail)
                        if (eintrag.kontaktEmail.isNotBlank())
                            DetailRow("Kontakt-E-Mail", eintrag.kontaktEmail)
                        DetailRow("Kommunikation", if (eintrag.kommunikation) "Ja" else "Nein")
                        DetailRow("Beantragt am", deDate(eintrag.createdAt))
                        DetailRow("Aktualisiert", deDate(eintrag.updatedAt))
                        if (eintrag.lizenzBezahltBis != null)
                            DetailRow("Lizenz bezahlt bis", formatDateV(eintrag.lizenzBezahltBis))
                        if (eintrag.gekuendigtAm != null)
                            DetailRow("Gekündigt am", deDate(eintrag.gekuendigtAm))
                        if (eintrag.vertragsende != null)
                            DetailRow("Vertragsende", deDate(eintrag.vertragsende))
                    }
                }

                item {
                    DetailCard(title = "Antragsteller") {
                        DetailRow("Name", eintrag.antragstellerName)
                        DetailRow("E-Mail", eintrag.antragstellerEmail)
                    }
                }

                item {
                    Text("Aktionen", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                }

                // Gruppenmitglieder
                item {
                    OutlinedButton(
                        onClick  = { showGruppenmitglieder = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Groups, contentDescription = null,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Gruppenmitglieder anzeigen")
                    }
                }

                // Vereinsabrechnungen
                item {
                    OutlinedButton(
                        onClick  = { showRechnungen = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Receipt, contentDescription = null,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Vereinsabrechnungen anzeigen")
                    }
                }

                // Passwort zurücksetzen (nur wenn aktiv und verein_email vorhanden)
                if (eintrag.status == "active" && eintrag.vereinEmail.isNotBlank()) {
                    item {
                        OutlinedButton(
                            onClick  = { showConfirm = "reset_password" },
                            enabled  = !actionLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (actionLoading) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Lock, contentDescription = null,
                                    modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("Neues Passwort vergeben")
                        }
                    }
                }

                if (eintrag.status == "active") {
                    item {
                        OutlinedButton(
                            onClick  = { showConfirm = "cancel" },
                            modifier = Modifier.fillMaxWidth(),
                            colors   = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.Cancel, contentDescription = null,
                                modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Vereinszugang kündigen")
                        }
                    }
                }

                if (eintrag.status == "deleted") {
                    item {
                        Button(onClick = { showConfirm = "reactivate" },
                            modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Refresh, contentDescription = null,
                                modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Vereinszugang reaktivieren")
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick  = { showConfirm = "delete" },
                        modifier = Modifier.fillMaxWidth(),
                        colors   = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Eintrag endgültig löschen")
                    }
                }

                item { Spacer(Modifier.height(32.dp)) }
            }

            // Feedback Snackbars
            successMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { successMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
            errorMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}

// ── Haupt-Screen ───────────────────────────────────────────────────────────────

@Composable
fun VereineAdminScreen(onBack: () -> Unit) {
    val scope      = rememberCoroutineScope()
    var items      by remember { mutableStateOf<List<VereinEintrag>>(emptyList()) }
    var loading    by remember { mutableStateOf(true) }
    var search     by remember { mutableStateOf("") }
    var detailItem by remember { mutableStateOf<VereinEintrag?>(null) }
    var errorMsg   by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            items = loadVereine()
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    val current = detailItem
    if (current != null) {
        VereinDetailScreen(
            eintrag  = current,
            onBack   = { detailItem = null },
            onAction = { id, action ->
                scope.launch {
                    val ok = sendAction(id, action)
                    if (ok) { detailItem = null; reload() }
                    else errorMsg = "Aktion fehlgeschlagen."
                }
            },
        )
        return
    }

    val filtered = remember(items, search) {
        if (search.isBlank()) items
        else items.filter {
            it.name.contains(search, ignoreCase = true) ||
            it.antragstellerName.contains(search, ignoreCase = true) ||
            it.antragstellerEmail.contains(search, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Vereinszugänge", canNavigateBack = true,
            onNavigateBack = onBack) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else    -> LazyColumn(
                    contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value         = search,
                            onValueChange = { search = it },
                            label         = { Text("Suche") },
                            leadingIcon   = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon  = if (search.isNotBlank()) ({
                                IconButton(onClick = { search = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Löschen")
                                }
                            }) else null,
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("${filtered.size} Einträge",
                            style    = MaterialTheme.typography.labelSmall,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp))
                    }

                    if (filtered.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(32.dp),
                                contentAlignment = Alignment.Center) {
                                Text("Keine Einträge gefunden.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    items(filtered, key = { it.id }) { v ->
                        VereinListCard(v, onClick = { detailItem = v })
                    }
                }
            }
            errorMsg?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action   = { TextButton(onClick = { errorMsg = null }) { Text("OK") } },
                ) { Text(msg) }
            }
        }
    }
}
