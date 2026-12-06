package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.media.rememberFileDownloader
import de.sags_mit_honig.shared.web.PlatformWebViewScreen
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Description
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
import kotlin.math.abs

// ── Datenmodell ───────────────────────────────────────────────────────────────

private data class SepaRun(
    val id: String,
    val createdAt: String,
    val xmlFile: String,
    val htmlFile: String,
    val xmlSizeBytes: Long,
    val periodLabel: String,
    val nbOfTxs: Int,
    val totalCents: Int,
    val collectionDate: String,
    val status: String,           // "new" | "eingereicht"
)

// ── API-Helfer ────────────────────────────────────────────────────────────────

private fun fmtCentsB(cents: Int): String {
    val e = cents / 100; val c = abs(cents % 100)
    return "%d,%02d €".format(e, c)
}

private fun fmtDateTimeB(iso: String): String {
    val parts = iso.split(" ")
    val d = parts.getOrNull(0)?.split("-") ?: return iso
    val t = parts.getOrNull(1)?.substring(0, 5) ?: ""
    return if (d.size == 3) "${d[2]}.${d[1]}.${d[0]}, $t Uhr" else iso
}

private fun smhCookies() = CookieManager.getInstance()
    .getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun loadSepaRuns(endpoint: String): List<SepaRun> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/banking/sepa/$endpoint").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            val c = smhCookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
        }
        if (conn.responseCode != 200) { conn.disconnect(); return@withContext emptyList() }
        val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
        parseSepaRunList(body)
    } catch (_: Exception) { emptyList() }
}

private fun parseSepaRunList(body: String): List<SepaRun> {
    val root = JSONObject(body)
    val arr  = root.optJSONArray("runs") ?: return emptyList()
    return (0 until arr.length()).map { i ->
        val r = arr.getJSONObject(i)
        SepaRun(
            id             = r.optString("id"),
            createdAt      = r.optString("createdAt"),
            xmlFile        = r.optString("xmlFile"),
            htmlFile       = r.optString("htmlFile"),
            xmlSizeBytes   = r.optLong("xmlSizeBytes"),
            periodLabel    = r.optString("periodLabel"),
            nbOfTxs        = r.optInt("nbOfTxs"),
            totalCents     = r.optInt("totalCents"),
            collectionDate = r.optString("collectionDate"),
            status         = r.optString("status", "new"),
        )
    }
}

private suspend fun createSepaRun(endpoint: String): JSONObject = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/banking/sepa/$endpoint").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 30_000; readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            val c = smhCookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
            outputStream.write("{}".toByteArray())
        }
        val code = conn.responseCode
        val body = (if (code == 200) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.readText() ?: "{}"
        conn.disconnect()
        JSONObject(body)
    } catch (e: Exception) {
        JSONObject().put("success", false).put("error", e.message)
    }
}

private suspend fun setSepaStatus(id: String, type: String, status: String): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("id", id); put("type", type); put("status", status)
            }.toString().toByteArray()
            val conn = URL("$BASE_URL/smh-app/banking/sepa/status").openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
                val c = smhCookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
                outputStream.write(body)
            }
            val raw = (try { conn.inputStream } catch (_: Exception) { conn.errorStream })
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            JSONObject(raw).optBoolean("success", false)
        } catch (_: Exception) { false }
    }

// ── Screen ────────────────────────────────────────────────────────────────────

@Composable
fun BankingScreen(onBack: () -> Unit) {
    val scope   = rememberCoroutineScope()
    val download = rememberFileDownloader()

    var dealerRuns  by remember { mutableStateOf<List<SepaRun>>(emptyList()) }
    var orderRuns   by remember { mutableStateOf<List<SepaRun>>(emptyList()) }
    var vereinRuns  by remember { mutableStateOf<List<SepaRun>>(emptyList()) }
    var isLoading   by remember { mutableStateOf(true) }
    var dealerBusy  by remember { mutableStateOf(false) }
    var orderBusy   by remember { mutableStateOf(false) }
    var vereinBusy  by remember { mutableStateOf(false) }
    var snackMsg    by remember { mutableStateOf<String?>(null) }
    val snackState  = remember { SnackbarHostState() }
    var begleitzettelUrl       by remember { mutableStateOf<String?>(null) }
    var showDealerConfirm      by remember { mutableStateOf(false) }
    var showOrderConfirm       by remember { mutableStateOf(false) }
    var showVereinConfirm      by remember { mutableStateOf(false) }

    LaunchedEffect(snackMsg) {
        snackMsg?.let { snackState.showSnackbar(it); snackMsg = null }
    }

    fun reload() {
        scope.launch {
            isLoading  = true
            dealerRuns = loadSepaRuns("list")
            orderRuns  = loadSepaRuns("orders/list")
            vereinRuns = loadSepaRuns("verein/list")
            isLoading  = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    if (begleitzettelUrl != null) {
        PlatformWebViewScreen(
            title      = "Begleitzettel",
            url        = begleitzettelUrl!!,
            onBack     = { begleitzettelUrl = null },
            enableZoom = true,
            shareUrl   = begleitzettelUrl,
        )
        return
    }

    fun downloadXml(run: SepaRun, label: String) {
        val fileName    = run.id + "_sepa.xml"
        val downloadUrl = "https://www.sags-mit-honig.de/index.php/smh-app/banking/sepa/download/$fileName"
        download(downloadUrl, fileName, "application/xml", "SEPA XML – ${run.periodLabel.ifBlank { run.id }}")
        snackMsg = "Download gestartet · Downloads/$fileName"
    }

    fun markEingereicht(run: SepaRun, type: String, onDone: (SepaRun) -> Unit) {
        scope.launch {
            val ok = setSepaStatus(run.id, type, "eingereicht")
            if (ok) onDone(run.copy(status = "eingereicht"))
            snackMsg = if (ok) "Als eingereicht markiert" else "Fehler beim Speichern"
        }
    }

    // ── Bestätigungsdialoge ─────────────────────────────────────────────────
    if (showDealerConfirm) {
        AlertDialog(
            onDismissRequest = { showDealerConfirm = false },
            title = { Text("Neue Sammellastschrift erstellen?") },
            text  = { Text("Alle Händler-Rechnungen mit Status \"neu\" werden in eine SEPA-Datei (pain.008) überführt. Einzugstermin: 15. des Folgemonats. Fortfahren?") },
            confirmButton = {
                Button(onClick = {
                    showDealerConfirm = false
                    scope.launch {
                        dealerBusy = true
                        val result = createSepaRun("create")
                        dealerBusy = false
                        if (result.optBoolean("success")) {
                            snackMsg = "${result.optInt("nbOfTxs")} Lastschriften erstellt · Einzug ${fmtDate(result.optString("collectionDate"))}"
                            reload()
                        } else snackMsg = result.optString("error", "Fehler beim Erstellen")
                    }
                }) { Text("Erstellen") }
            },
            dismissButton = { TextButton(onClick = { showDealerConfirm = false }) { Text("Abbrechen") } },
        )
    }

    if (showOrderConfirm) {
        AlertDialog(
            onDismissRequest = { showOrderConfirm = false },
            title = { Text("Kundenlastschriften einziehen?") },
            text  = { Text("Alle offenen Bestellungen mit Zahlungsart \"Lastschrift\" werden in eine SEPA-Datei (pain.008) überführt. Einzugstermin: +2 Bankarbeitstage. Fortfahren?") },
            confirmButton = {
                Button(onClick = {
                    showOrderConfirm = false
                    scope.launch {
                        orderBusy = true
                        val result = createSepaRun("orders/create")
                        orderBusy = false
                        if (result.optBoolean("success")) {
                            snackMsg = "${result.optInt("nbOfTxs")} Bestellungen eingezogen · Einzug ${fmtDate(result.optString("collectionDate"))}"
                            reload()
                        } else snackMsg = result.optString("error", "Fehler beim Erstellen")
                    }
                }) { Text("Einziehen") }
            },
            dismissButton = { TextButton(onClick = { showOrderConfirm = false }) { Text("Abbrechen") } },
        )
    }

    if (showVereinConfirm) {
        AlertDialog(
            onDismissRequest = { showVereinConfirm = false },
            title = { Text("Vereinsrechnungen einziehen?") },
            text  = { Text("Alle offenen Vereins-App-Rechnungen mit hinterlegter IBAN/BIC/Mandatsreferenz werden in eine SEPA-Datei (pain.008) überführt. Einzugstermin: +2 Bankarbeitstage. Fortfahren?") },
            confirmButton = {
                Button(onClick = {
                    showVereinConfirm = false
                    scope.launch {
                        vereinBusy = true
                        val result = createSepaRun("verein/create")
                        vereinBusy = false
                        if (result.optBoolean("success")) {
                            snackMsg = "${result.optInt("nbOfTxs")} Vereinsrechnungen eingezogen · Einzug ${fmtDate(result.optString("collectionDate"))}"
                            reload()
                        } else snackMsg = result.optString("error", "Fehler beim Erstellen")
                    }
                }) { Text("Einziehen") }
            },
            dismissButton = { TextButton(onClick = { showVereinConfirm = false }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Banking / PSD2",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    IconButton(
                        onClick = { if (!dealerBusy) showDealerConfirm = true },
                        enabled = !dealerBusy,
                    ) {
                        if (dealerBusy) CircularProgressIndicator(
                            Modifier.size(20.dp), strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        else Icon(Icons.Default.Add, "Neue Händler-Sammellastschrift",
                            tint = MaterialTheme.colorScheme.onPrimary)
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackState) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (isLoading) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    contentPadding      = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // ── Abschnitt 1: Händler-Nutzungsgebühren ──────────────
                    item {
                        SectionHeader(title = "Händler-Nutzungsgebühren", count = dealerRuns.size)
                    }
                    if (dealerRuns.isEmpty()) {
                        item {
                            EmptyHint("Noch keine Händler-SEPA-Dateien. Tippe auf + oben rechts.")
                        }
                    } else {
                        items(dealerRuns, key = { "d_${it.id}" }) { run ->
                            var currentRun by remember { mutableStateOf(run) }
                            SepaRunCard(
                                run         = currentRun,
                                periodLabel = "Nutzungsgebühr ${run.periodLabel}",
                                onOpenBegleitzettel = { url ->
                                    begleitzettelUrl = "https://www.sags-mit-honig.de/storage$url"
                                },
                                onDownloadXml = { downloadXml(currentRun, "Nutzungsgebühr ${run.periodLabel}") },
                                onEingereicht = {
                                    markEingereicht(currentRun, "dealer") { updated -> currentRun = updated }
                                },
                            )
                        }
                    }

                    // ── Abschnitt 2: Kundenlastschriften ──────────────────
                    item {
                        Spacer(Modifier.height(8.dp))
                        SectionHeader(
                            title   = "Kundenlastschriften",
                            count   = orderRuns.size,
                            trailing = {
                                IconButton(
                                    onClick  = { if (!orderBusy) showOrderConfirm = true },
                                    enabled  = !orderBusy,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    if (orderBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    else Icon(Icons.Default.Add, "Neue Kundenlastschrift", Modifier.size(18.dp))
                                }
                            },
                        )
                    }
                    if (orderRuns.isEmpty()) {
                        item { EmptyHint("Keine Kundenlastschriften. Tippe auf + um offene Bestellungen einzuziehen.") }
                    } else {
                        items(orderRuns, key = { "o_${it.id}" }) { run ->
                            var currentRun by remember { mutableStateOf(run) }
                            SepaRunCard(
                                run         = currentRun,
                                periodLabel = run.periodLabel,
                                onOpenBegleitzettel = { url ->
                                    begleitzettelUrl = "https://www.sags-mit-honig.de/storage$url"
                                },
                                onDownloadXml = { downloadXml(currentRun, run.periodLabel) },
                                onEingereicht = {
                                    markEingereicht(currentRun, "orders") { updated -> currentRun = updated }
                                },
                            )
                        }
                    }

                    // ── Abschnitt 3: Vereinsrechnungen ────────────────────
                    item {
                        Spacer(Modifier.height(8.dp))
                        SectionHeader(
                            title   = "Vereinsrechnungen",
                            count   = vereinRuns.size,
                            trailing = {
                                IconButton(
                                    onClick  = { if (!vereinBusy) showVereinConfirm = true },
                                    enabled  = !vereinBusy,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    if (vereinBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    else Icon(Icons.Default.Add, "Vereinsrechnungen einziehen", Modifier.size(18.dp))
                                }
                            },
                        )
                    }
                    if (vereinRuns.isEmpty()) {
                        item { EmptyHint("Keine Vereins-SEPA-Dateien. Tippe auf + um offene Vereinsrechnungen einzuziehen.") }
                    } else {
                        items(vereinRuns, key = { "v_${it.id}" }) { run ->
                            var currentRun by remember { mutableStateOf(run) }
                            SepaRunCard(
                                run         = currentRun,
                                periodLabel = run.periodLabel,
                                onOpenBegleitzettel = { url ->
                                    begleitzettelUrl = "https://www.sags-mit-honig.de/storage$url"
                                },
                                onDownloadXml = { downloadXml(currentRun, run.periodLabel) },
                                onEingereicht = {
                                    markEingereicht(currentRun, "verein") { updated -> currentRun = updated }
                                },
                            )
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

// ── Hilfs-Composables ─────────────────────────────────────────────────────────

private fun fmtDate(iso: String): String = deDate(iso, withTime = false)

@Composable
private fun EmptyHint(text: String) {
    Text(
        text     = text,
        style    = MaterialTheme.typography.bodySmall,
        color    = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text  = "$count Datei${if (count != 1) "en" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing?.invoke()
    }
    HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 2.dp))
}

@Composable
private fun SepaRunCard(
    run: SepaRun,
    periodLabel: String,
    onOpenBegleitzettel: (String) -> Unit,
    onDownloadXml: () -> Unit,
    onEingereicht: () -> Unit,
) {
    val isEingereicht = run.status == "eingereicht"

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text       = fmtDateTimeB(run.createdAt),
                        style      = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (periodLabel.isNotBlank()) {
                        Text(
                            text       = periodLabel,
                            style      = MaterialTheme.typography.bodySmall,
                            color      = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        text  = run.id,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Status-Chip
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isEingereicht)
                        MaterialTheme.colorScheme.primaryContainer
                    else
                        MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isEingereicht) Icon(
                            Icons.Default.CheckCircle, null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text  = if (isEingereicht) "Eingereicht" else "Neu",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isEingereicht)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            if (run.nbOfTxs > 0 || run.totalCents > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (run.nbOfTxs > 0) Text(
                        "${run.nbOfTxs} Lastschriften",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (run.totalCents > 0) Text(
                        fmtCentsB(run.totalCents),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (run.collectionDate.isNotBlank()) Text(
                        "Einzug ${fmtDate(run.collectionDate)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider()

            // Aktionsbuttons
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDownloadXml, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SEPA XML", style = MaterialTheme.typography.labelSmall)
                }

                if (run.htmlFile.isNotBlank()) {
                    OutlinedButton(
                        onClick  = { onOpenBegleitzettel(run.htmlFile) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Description, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Begleitzettel", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (!isEingereicht) {
                Button(
                    onClick  = onEingereicht,
                    modifier = Modifier.fillMaxWidth(),
                    colors   = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor   = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Als eingereicht markieren", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
