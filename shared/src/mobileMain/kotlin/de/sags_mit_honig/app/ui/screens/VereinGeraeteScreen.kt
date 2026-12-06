package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.ui.rememberMapsNavigator
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ── Datenmodelle ──────────────────────────────────────────────────────────────

private data class Geraet(
    val id: Int,
    val name: String,
    val beschreibung: String,
    val standortName: String,
    val standortAdresse: String,
    val standortLat: Double?,
    val standortLng: Double?,
    val status: String,
    val createdAt: String,
    val canDelete: Boolean,
)

private data class Reservierung(
    val id: Int,
    val userId: Int,
    val userName: String,
    val von: LocalDate,
    val bis: LocalDate,
    val notiz: String,
    val isOwn: Boolean,
)

// ── Netzwerk ──────────────────────────────────────────────────────────────────

private fun cookies() = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")

// Triple: (Liste, isOvb, Fehlermeldung)
private suspend fun loadGeraete(): Triple<List<Geraet>, Boolean, String?> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/geraete").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        if (raw.isBlank()) return@withContext Triple(emptyList(), false, "Leere Serverantwort")
        val j = JSONObject(raw)
        val serverError = if (!j.isNull("error")) j.optString("error") else null
        if (serverError != null) return@withContext Triple(emptyList(), false, serverError)
        val isOvb = j.optBoolean("isOvb", false)
        val arr = j.optJSONArray("geraete") ?: return@withContext Triple(emptyList(), isOvb, null)
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Geraet(
                id              = o.optInt("id"),
                name            = o.optString("name"),
                beschreibung    = o.optString("beschreibung"),
                standortName    = o.optString("standortName"),
                standortAdresse = o.optString("standortAdresse"),
                standortLat     = if (o.isNull("standortLat")) null else o.optDouble("standortLat"),
                standortLng     = if (o.isNull("standortLng")) null else o.optDouble("standortLng"),
                status          = o.optString("status"),
                createdAt       = o.optString("createdAt"),
                canDelete       = o.optBoolean("canDelete"),
            )
        }
        Triple(list, isOvb, null)
    } catch (e: Exception) { Triple(emptyList(), false, e.message ?: "Unbekannter Fehler") }
}

private suspend fun deleteGeraet(geraetId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = """{"geraetId":$geraetId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/geraete/delete").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

private suspend fun createGeraet(
    name: String, beschreibung: String,
    standortName: String, standortAdresse: String,
    lat: Double?, lng: Double?, status: String,
): Boolean = withContext(Dispatchers.IO) {
    try {
        val j = JSONObject().put("name", name).put("beschreibung", beschreibung)
            .put("standortName", standortName).put("standortAdresse", standortAdresse)
            .put("status", status)
        if (lat != null) j.put("standortLat", lat)
        if (lng != null) j.put("standortLng", lng)
        val body = j.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/geraete").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

private suspend fun loadReservierungen(geraetId: Int): List<Reservierung> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/geraete/reservierungen?geraetId=$geraetId")
            .openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val arr = JSONObject(raw).optJSONArray("reservierungen") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Reservierung(
                id       = o.optInt("id"),
                userId   = o.optInt("userId"),
                userName = o.optString("userName"),
                von      = LocalDate.parse(o.optString("von"), dateFmt),
                bis      = LocalDate.parse(o.optString("bis"), dateFmt),
                notiz    = o.optString("notiz"),
                isOwn    = o.optBoolean("isOwn"),
            )
        }
    } catch (e: Exception) { emptyList() }
}

private suspend fun createReservierung(
    geraetId: Int, von: LocalDate, bis: LocalDate, notiz: String,
): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject()
            .put("geraetId", geraetId)
            .put("vonDatum", von.format(dateFmt))
            .put("bisDatum", bis.format(dateFmt))
            .put("notiz", notiz)
            .toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/geraete/reservierungen").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val j = JSONObject(raw)
        val ok  = j.optBoolean("success", false)
        val err = if (!j.isNull("error")) j.optString("error") else null
        Pair(ok, err)
    } catch (e: Exception) { Pair(false, e.message) }
}

private suspend fun deleteReservierung(reservierungId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = """{"reservierungId":$reservierungId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/geraete/reservierung/delete").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", cookies()) }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

// ── Navigation ────────────────────────────────────────────────────────────────

private sealed interface GeraeteNav {
    object List : GeraeteNav
    object Neu  : GeraeteNav
    data class Detail(val geraet: Geraet) : GeraeteNav
}

@Composable
fun VereinGeraeteScreen(onBack: () -> Unit) {
    var nav by remember { mutableStateOf<GeraeteNav>(GeraeteNav.List) }
    when (val n = nav) {
        is GeraeteNav.List   -> GeraeteListScreen(
            onBack = onBack,
            onNeu  = { nav = GeraeteNav.Neu },
            onOpen = { nav = GeraeteNav.Detail(it) },
        )
        is GeraeteNav.Neu    -> GeraetNeuScreen(
            onBack    = { nav = GeraeteNav.List },
            onCreated = { nav = GeraeteNav.List },
        )
        is GeraeteNav.Detail -> GeraetDetailScreen(
            geraet = n.geraet,
            onBack = { nav = GeraeteNav.List },
        )
    }
}

// ── Übersichtsliste ───────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GeraeteListScreen(
    onBack: () -> Unit,
    onNeu:  () -> Unit,
    onOpen: (Geraet) -> Unit,
) {
    val scope    = rememberCoroutineScope()
    var geraete  by remember { mutableStateOf<List<Geraet>>(emptyList()) }
    var isOvb    by remember { mutableStateOf(false) }
    var loading  by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            val (list, ovb, err) = loadGeraete()
            geraete = list; isOvb = ovb; errorMsg = err; loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    Scaffold(
        topBar = { SmhTopBar(title = "Vereinsgeräte", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            if (isOvb) FloatingActionButton(onClick = onNeu) {
                Icon(Icons.Default.Add, contentDescription = "Gerät hinzufügen")
            }
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (errorMsg != null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.error)
                    Text("Fehler beim Laden", fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error)
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center)
                    TextButton(onClick = { loading = true; errorMsg = null; reload() }) {
                        Text("Erneut versuchen")
                    }
                }
            }
        } else if (geraete.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Build, contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Noch keine Geräte vorhanden.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (isOvb) TextButton(onClick = onNeu) { Text("Erstes Gerät anlegen") }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier       = Modifier.fillMaxSize().padding(padding),
            ) {
                items(geraete, key = { it.id }) { g ->
                    if (g.canDelete) {
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    scope.launch { if (deleteGeraet(g.id)) reload() }
                                    true
                                } else false
                            }
                        )
                        SwipeToDismissBox(
                            state = dismissState, enableDismissFromStartToEnd = false,
                            backgroundContent = {
                                val swiping = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                                val color by animateColorAsState(
                                    if (swiping) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.surface, label = "sc")
                                Box(Modifier.fillMaxSize().background(color).padding(end = 20.dp),
                                    contentAlignment = Alignment.CenterEnd) {
                                    if (swiping) Icon(Icons.Default.Delete, null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(24.dp))
                                }
                            },
                        ) { GeraetListItem(g, onClick = { onOpen(g) }) }
                    } else {
                        GeraetListItem(g, onClick = { onOpen(g) })
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun GeraetListItem(g: Geraet, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Build, null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(g.name, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (g.status == "draft") {
                    Surface(shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text("Entwurf", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                }
            }
            if (g.standortName.isNotBlank()) {
                Text(g.standortName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ── Detailscreen ──────────────────────────────────────────────────────────────

@Composable
private fun GeraetDetailScreen(geraet: Geraet, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    var reservierungen by remember { mutableStateOf<List<Reservierung>>(emptyList()) }
    var loading        by remember { mutableStateOf(true) }
    var vonDatum       by remember { mutableStateOf<LocalDate?>(null) }
    var bisDatum       by remember { mutableStateOf<LocalDate?>(null) }
    var notiz          by remember { mutableStateOf("") }
    var saving         by remember { mutableStateOf(false) }
    var errorMsg       by remember { mutableStateOf<String?>(null) }
    var successMsg     by remember { mutableStateOf<String?>(null) }
    var calMonth       by remember { mutableStateOf(YearMonth.now()) }

    fun reload() { scope.launch { reservierungen = loadReservierungen(geraet.id); loading = false } }
    LaunchedEffect(geraet.id) { reload() }

    val navigateTo = rememberMapsNavigator()
    fun openNavi() {
        val lat = geraet.standortLat; val lng = geraet.standortLng
        navigateTo(if (lat != null && lng != null) "$lat,$lng" else geraet.standortAdresse)
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title = geraet.name, canNavigateBack = true, onNavigateBack = onBack,
                actions = {
                    if (geraet.standortLat != null || geraet.standortAdresse.isNotBlank()) {
                        IconButton(onClick = { openNavi() }) {
                            Icon(Icons.Default.Navigation, "Navigation",
                                tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {

            // ── Block A: Gerätedaten ──────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Geräteinformationen", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                    if (geraet.beschreibung.isNotBlank()) {
                        Text(geraet.beschreibung, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface)
                    }

                    if (geraet.standortName.isNotBlank() || geraet.standortAdresse.isNotBlank()) {
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.LocationOn, null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp).padding(top = 2.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Standort (Abholung & Rückgabe)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (geraet.standortName.isNotBlank())
                                    Text(geraet.standortName, fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium)
                                if (geraet.standortAdresse.isNotBlank())
                                    Text(geraet.standortAdresse,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (geraet.standortLat != null || geraet.standortAdresse.isNotBlank()) {
                            OutlinedButton(
                                onClick  = { openNavi() },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Navigation, null,
                                    modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Navigation starten")
                            }
                        }
                    }
                }
            }

            // ── Block B: Reservierung ─────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Jetzt reservieren", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                    if (loading) {
                        Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    } else {
                        ReservierungsKalender(
                            month          = calMonth,
                            reservierungen = reservierungen,
                            vonDatum       = vonDatum,
                            bisDatum       = bisDatum,
                            onMonthChange  = { calMonth = it },
                            onDayTap       = { day ->
                                val today = LocalDate.now()
                                if (day.isBefore(today)) return@ReservierungsKalender
                                val isBlocked = reservierungen.any { r ->
                                    !r.isOwn && !day.isBefore(r.von) && !day.isAfter(r.bis)
                                }
                                if (isBlocked) return@ReservierungsKalender
                                when {
                                    vonDatum == null -> { vonDatum = day; bisDatum = null }
                                    bisDatum == null && !day.isBefore(vonDatum!!) -> {
                                        // Prüfen ob Bereich frei ist
                                        val rangeBlocked = reservierungen.any { r ->
                                            !r.isOwn && r.von <= day && r.bis >= vonDatum!!
                                        }
                                        if (rangeBlocked) { vonDatum = day; bisDatum = null }
                                        else bisDatum = day
                                    }
                                    else -> { vonDatum = day; bisDatum = null }
                                }
                            },
                        )

                        // Ausgewählter Zeitraum
                        if (vonDatum != null) {
                            Surface(shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.DateRange, null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp))
                                    Text(
                                        if (bisDatum == null) "Von: ${vonDatum!!.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))} — Bis-Datum wählen"
                                        else "${vonDatum!!.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))} – ${bisDatum!!.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }

                        if (vonDatum != null && bisDatum != null) {
                            OutlinedTextField(
                                value         = notiz,
                                onValueChange = { notiz = it },
                                label         = { Text("Notiz (optional)") },
                                singleLine    = true,
                                modifier      = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick  = {
                                    saving = true; errorMsg = null; successMsg = null
                                    scope.launch {
                                        val (ok, err) = createReservierung(geraet.id, vonDatum!!, bisDatum!!, notiz)
                                        if (ok) {
                                            successMsg = "Reservierung gespeichert!"
                                            vonDatum = null; bisDatum = null; notiz = ""
                                            reload()
                                        } else errorMsg = err ?: "Fehler beim Speichern."
                                        saving = false
                                    }
                                },
                                enabled  = !saving,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                if (saving) CircularProgressIndicator(Modifier.size(18.dp),
                                    strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                else Text("Reservierung bestätigen", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        errorMsg?.let   { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        successMsg?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium) }
                    }
                }
            }

            // ── Reservierungsübersicht ────────────────────────────────────
            val today = LocalDate.now()
            val alleAktuell = reservierungen.filter { !it.bis.isBefore(today) }
                .sortedBy { it.von }
            if (!loading && alleAktuell.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Reservierungsübersicht", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        alleAktuell.forEach { r ->
                            Row(Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    Modifier.size(8.dp).clip(CircleShape)
                                        .background(
                                            if (r.isOwn) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                                        )
                                )
                                Column(Modifier.weight(1f)) {
                                    val displayFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
                                    Text(
                                        "${r.von.format(displayFmt)} – ${r.bis.format(displayFmt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        if (r.isOwn) "Ich" else r.userName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (r.notiz.isNotBlank()) Text(r.notiz,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (r.isOwn) {
                                    IconButton(onClick = {
                                        scope.launch { if (deleteReservierung(r.id)) reload() }
                                    }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Delete, "Löschen",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            if (r != alleAktuell.last()) HorizontalDivider(thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}

// ── Kalender-Composable ───────────────────────────────────────────────────────

@Composable
private fun ReservierungsKalender(
    month: YearMonth,
    reservierungen: List<Reservierung>,
    vonDatum: LocalDate?,
    bisDatum: LocalDate?,
    onMonthChange: (YearMonth) -> Unit,
    onDayTap: (LocalDate) -> Unit,
) {
    val today    = LocalDate.now()
    val firstDay = month.atDay(1)
    val daysInMonth = month.lengthOfMonth()
    // Wochentag des ersten Tags (Mo=0 … So=6)
    val startOffset = (firstDay.dayOfWeek.value - 1 + 7) % 7

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Monats-Navigation
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = { onMonthChange(month.minusMonths(1)) },
                enabled = month > YearMonth.now()) {
                Icon(Icons.Default.ChevronLeft, "Vorheriger Monat")
            }
            Text(
                "${month.month.getDisplayName(TextStyle.FULL, Locale.GERMAN)} ${month.year}",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = { onMonthChange(month.plusMonths(1)) }) {
                Icon(Icons.Default.ChevronRight, "Nächster Monat")
            }
        }

        // Wochentage-Header
        Row(Modifier.fillMaxWidth()) {
            listOf("Mo","Di","Mi","Do","Fr","Sa","So").forEach { d ->
                Text(d, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    fontSize = 11.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Tage-Grid
        val totalCells = startOffset + daysInMonth
        val rows = (totalCells + 6) / 7

        val ownColor      = MaterialTheme.colorScheme.primary
        val blockedColor  = MaterialTheme.colorScheme.error
        val selectedColor = MaterialTheme.colorScheme.primary
        val rangeColor    = MaterialTheme.colorScheme.primaryContainer

        for (row in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0..6) {
                    val cellIndex = row * 7 + col
                    val dayNum    = cellIndex - startOffset + 1
                    if (dayNum < 1 || dayNum > daysInMonth) {
                        Box(Modifier.weight(1f).aspectRatio(1f))
                    } else {
                        val date      = month.atDay(dayNum)
                        val isPast    = date.isBefore(today)
                        val isToday   = date == today
                        val isOwn     = reservierungen.any { it.isOwn && !date.isBefore(it.von) && !date.isAfter(it.bis) }
                        val isBlocked = reservierungen.any { !it.isOwn && !date.isBefore(it.von) && !date.isAfter(it.bis) }
                        val isVon     = date == vonDatum
                        val isBis     = date == bisDatum
                        val inRange   = vonDatum != null && bisDatum != null &&
                                        date.isAfter(vonDatum) && date.isBefore(bisDatum)

                        val bgColor = when {
                            isVon || isBis -> selectedColor
                            inRange        -> rangeColor
                            isOwn          -> ownColor.copy(alpha = 0.25f)
                            isBlocked      -> blockedColor.copy(alpha = 0.20f)
                            else           -> Color.Transparent
                        }
                        val textColor = when {
                            isVon || isBis -> MaterialTheme.colorScheme.onPrimary
                            isPast         -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            isBlocked      -> blockedColor
                            isOwn          -> ownColor
                            else           -> MaterialTheme.colorScheme.onSurface
                        }

                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(bgColor)
                                .then(if (isToday) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                .then(if (!isPast && !isBlocked) Modifier.clickable { onDayTap(date) } else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(dayNum.toString(), fontSize = 13.sp,
                                color = textColor, fontWeight = if (isVon || isBis) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }

        // Legende
        Row(Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LegendItem(color = ownColor.copy(0.25f), label = "Eigene")
            LegendItem(color = blockedColor.copy(0.20f), label = "Belegt")
            LegendItem(color = selectedColor, label = "Ausgewählt")
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ── Gerät anlegen (nur OVB) ───────────────────────────────────────────────────

@Composable
private fun GeraetNeuScreen(onBack: () -> Unit, onCreated: () -> Unit) {
    val scope         = rememberCoroutineScope()
    var name          by remember { mutableStateOf("") }
    var beschreibung  by remember { mutableStateOf("") }
    var standortName  by remember { mutableStateOf("") }
    var standortAdr   by remember { mutableStateOf("") }
    var latText       by remember { mutableStateOf("") }
    var lngText       by remember { mutableStateOf("") }
    var statusLive    by remember { mutableStateOf(false) }
    var saving        by remember { mutableStateOf(false) }
    var errorMsg      by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = { SmhTopBar(title = "Gerät anlegen", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(value = name, onValueChange = { name = it },
                label = { Text("Gerätename *") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())

            OutlinedTextField(value = beschreibung, onValueChange = { beschreibung = it },
                label = { Text("Beschreibung") }, minLines = 2, maxLines = 4,
                modifier = Modifier.fillMaxWidth())

            Text("Standort (Abholung & Rückgabe)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(value = standortName, onValueChange = { standortName = it },
                label = { Text("Standortbezeichnung") },
                placeholder = { Text("z.B. Geräteraum Vereinsheim") },
                singleLine = true, modifier = Modifier.fillMaxWidth())

            OutlinedTextField(value = standortAdr, onValueChange = { standortAdr = it },
                label = { Text("Adresse") },
                placeholder = { Text("Straße, PLZ Ort") },
                singleLine = true, modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = latText, onValueChange = { latText = it },
                    label = { Text("Breitengrad") }, placeholder = { Text("48.1234567") },
                    singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = lngText, onValueChange = { lngText = it },
                    label = { Text("Längengrad") }, placeholder = { Text("11.1234567") },
                    singleLine = true, modifier = Modifier.weight(1f))
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Sofort veröffentlichen",
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Mitglieder können das Gerät sofort sehen und reservieren",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = statusLive, onCheckedChange = { statusLive = it })
                }
            }

            Button(
                onClick  = {
                    if (name.isBlank()) { errorMsg = "Name ist erforderlich."; return@Button }
                    saving = true; errorMsg = null
                    scope.launch {
                        val lat = latText.toDoubleOrNull()
                        val lng = lngText.toDoubleOrNull()
                        val ok = createGeraet(name.trim(), beschreibung.trim(),
                            standortName.trim(), standortAdr.trim(), lat, lng,
                            if (statusLive) "live" else "draft")
                        if (ok) onCreated()
                        else { errorMsg = "Gerät konnte nicht gespeichert werden."; saving = false }
                    }
                },
                enabled  = name.isNotBlank() && !saving,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary)
                else Text("Gerät speichern", fontWeight = FontWeight.SemiBold)
            }

            errorMsg?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
