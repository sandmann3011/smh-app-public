package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.format.isoFromDeDate
import de.sags_mit_honig.shared.media.ShareAttachment
import de.sags_mit_honig.shared.media.rememberSharer
import de.sags_mit_honig.shared.ui.PlatformBackHandler
import de.sags_mit_honig.shared.web.SnapshotWebView
import de.sags_mit_honig.shared.web.WebSnapshotController
import de.sags_mit_honig.shared.location.rememberLocationProvider
import de.sags_mit_honig.shared.ui.rememberMapsNavigator
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.media.prepareForUpload
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.media.rotateImageBytes
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlin.math.round
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ─── Models ──────────────────────────────────────────────────────────────────

private data class Stand(
    val standId: Int,
    val bezeichnung: String,
    val street: String,
    val city: String,
    val pictureUrl: String?,
    val stockCount: Int,
    val lat: Double? = null,
    val lng: Double? = null,
)

private data class StockSummary(
    val stockId: Int,
    val rank: Int,
    val color: String,
    val art: String,
    val rasse: String,
    val begattungsart: String,
    val hinweise: String,
    val created: String,
    val lastEntry: String?,
    val pictureUrl: String?,
)

private data class StandDetail(
    val standId: Int,
    val bezeichnung: String,
    val street: String,
    val city: String,
    val pictureUrl: String?,
    val stoecke: List<StockSummary>,
    val lat: Double? = null,
    val lng: Double? = null,
)

private data class BuchEntry(
    val id: Int,
    val taetigkeit: String,
    val datum: String,
    val bemerkung: String,
    val gesehen: String,
    val mittelwaende: Int,
    val brutwaben: Int,
    val futterwaben: Int,
    val ausgebWaben: Int,
    val volksstaerke: String,
    val wabensitz: String,
    val sanftmut: String,
    val brut: String,
    val bienen: String,
    val beutengewicht: String,
    val drohnenbrutgesch: Boolean,
    val futterart: String,
    val menge: String,
    val einheit: String,
    val methode: String,
    val anzahlVarroa: String,
    val anzahlKontrolltage: String,
    val behandlungsmittel: String,
    val behandlungsmethode: String,
    val wassergehalt: String,
    val chargennummer: String = "",
    val pictureUrl: String? = null,
)

private data class StockDetail(
    val stockId: Int,
    val standId: Int,
    val color: String,
    val art: String,
    val rasse: String,
    val begattungsart: String,
    val hinweise: String,
    val created: String,
    val gefangenerSchwarm: Boolean,
    val pictureUrl: String?,
    val buch: List<BuchEntry>,
)

// ─── Netzwerk ─────────────────────────────────────────────────────────────────

private const val BSE_BASE = "https://www.sags-mit-honig.de/index.php"

private fun bseConn(url: String): HttpURLConnection =
    (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12000; readTimeout = 12000
        setRequestProperty("Cookie", CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: "")
        setRequestProperty("Cache-Control", "no-cache")
    }

private suspend fun bseGet(path: String): JSONObject = withContext(Dispatchers.IO) {
    val conn = bseConn("$BSE_BASE$path")
    val body = conn.inputStream.bufferedReader().readText()
    conn.disconnect()
    JSONObject(body)
}

private suspend fun bsePost(path: String, params: Map<String, String> = emptyMap()): JSONObject =
    withContext(Dispatchers.IO) {
        val body = params.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
        }
        val conn = bseConn("$BSE_BASE$path")
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.outputStream.write(body.toByteArray())
        val resp = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        JSONObject(resp)
    }

private suspend fun loadImage(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
    try {
        val conn = bseConn(url)
        val bytes = conn.inputStream.use { it.readBytes() }
        conn.disconnect()
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) { null }
}

private suspend fun deleteBuchEntry(standId: Int, stockId: Int, entryId: Int): Boolean =
    bsePost("/smh-app/bienenstockbuch/delete/$standId/$stockId/$entryId").optBoolean("success")

private suspend fun deleteBuchEntryPicture(standId: Int, stockId: Int, entryId: Int): Boolean =
    bsePost("/smh-app/bienenstockbuch/picture/delete/$standId/$stockId/$entryId").optBoolean("success")

private suspend fun deleteStock(standId: Int, stockId: Int): Boolean =
    bsePost("/smh-app/bienenstock/delete/$standId/$stockId").optBoolean("success")

private suspend fun deleteStand(standId: Int): Boolean =
    bsePost("/smh-app/bienenstand/delete/$standId").optBoolean("success")

private suspend fun reorderStocks(standId: Int, stockIdsInOrder: List<Int>): Boolean {
    val body = JSONObject().apply {
        put("stockIds", de.sags_mit_honig.shared.json.JSONArray(stockIdsInOrder))
    }
    return withContext(Dispatchers.IO) {
        try {
            val conn = bseConn("$BSE_BASE/smh-app/bienenstock/reorder/$standId")
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.write(body.toString().toByteArray())
            val resp = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            JSONObject(resp).optBoolean("success")
        } catch (_: Exception) { false }
    }
}

private suspend fun fetchStaende(): List<Stand> {
    val json = bseGet("/smh-app/bienenstaende")
    val arr  = json.getJSONArray("staende")
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        Stand(o.getInt("standId"), o.optString("bezeichnung"), o.optString("street"),
            o.optString("city"), o.optString("pictureUrl").ifBlank { null }, o.optInt("stockCount"),
            if (o.isNull("lat")) null else o.getDouble("lat"),
            if (o.isNull("lng")) null else o.getDouble("lng"))
    }
}

private suspend fun fetchStandDetail(standId: Int): StandDetail {
    val j = bseGet("/smh-app/standuebersicht/$standId")
    val arr = j.getJSONArray("stoecke")
    val stoecke = (0 until arr.length()).map { i ->
        val s = arr.getJSONObject(i)
        StockSummary(s.getInt("stockId"), s.optInt("rank"), s.optString("color"),
            s.optString("art"), s.optString("Rasse"), s.optString("begattungsart"),
            s.optString("hinweise"), s.optString("created"),
            s.optString("lastEntry").ifBlank { null }, s.optString("pictureUrl").ifBlank { null })
    }
    return StandDetail(j.getInt("standId"), j.optString("bezeichnung"), j.optString("street"),
        j.optString("city"), j.optString("pictureUrl").ifBlank { null }, stoecke,
        if (j.isNull("lat")) null else j.getDouble("lat"),
        if (j.isNull("lng")) null else j.getDouble("lng"))
}

private suspend fun fetchStockDetail(standId: Int, stockId: Int): StockDetail {
    val j   = bseGet("/smh-app/bienenstock/detail/$standId/$stockId")
    val arr = j.getJSONArray("buch")
    val buch = (0 until arr.length()).map { i ->
        val b = arr.getJSONObject(i)
        BuchEntry(b.getInt("id"), b.optString("taetigkeit"), b.optString("datum"),
            b.optString("bemerkung"), b.optString("gesehen"), b.optInt("mittelwaende"),
            b.optInt("brutwaben"), b.optInt("futterwaben"), b.optInt("ausgebWaben"),
            b.optString("volksstaerke"), b.optString("wabensitz"), b.optString("sanftmut"),
            b.optString("brut"), b.optString("bienen"), b.optString("beutengewicht"),
            b.optBoolean("drohnenbrutgesch"), b.optString("futterart"), b.optString("menge"),
            b.optString("einheit"), b.optString("methode"), b.optString("anzahlVarroa"),
            b.optString("anzahlKontrolltage"), b.optString("behandlungsmittel"),
            b.optString("behandlungsmethode"), b.optString("wassergehalt"),
            b.optString("chargennummer"), b.optString("pictureUrl").takeIf { it.isNotBlank() })
    }
    val picUrl = j.optString("pictureUrl").takeIf { it.isNotBlank() }
    return StockDetail(j.getInt("stockId"), j.getInt("standId"), j.optString("color"),
        j.optString("art"), j.optString("Rasse"), j.optString("begattungsart"),
        j.optString("hinweise"), j.optString("created"), j.optBoolean("gefangenerSchwarm", false),
        picUrl, buch)
}

private suspend fun loadWinterfutterConfig() {
    try {
        val j = bseGet("/smh-app/bienenstaende/winterfutter/config")
        WinterfutterState.zielKg      = j.optDouble("menge_kg", 0.0).toFloat()
        WinterfutterState.literFaktor = j.optDouble("liter_faktor", 1.3).toFloat()
    } catch (_: Exception) {}
}

private suspend fun loadWinterfutterSummary() {
    try {
        val j   = bseGet("/smh-app/bienenstaende/winterfutter/summary")
        val arr = j.getJSONArray("summary")
        val map = mutableMapOf<Int, Float>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            map[o.getInt("stockId")] = o.optDouble("gefuettert_kg", 0.0).toFloat()
        }
        WinterfutterState.summaryByStockId = map
    } catch (_: Exception) {}
}

private suspend fun saveWinterfutterConfig(mengeKg: Float, literFaktor: Float) {
    try {
        bsePost("/smh-app/bienenstaende/winterfutter/config", mapOf(
            "menge_kg"     to mengeKg.toString(),
            "liter_faktor" to literFaktor.toString(),
        ))
        WinterfutterState.zielKg      = mengeKg
        WinterfutterState.literFaktor = literFaktor
    } catch (_: Exception) {}
}

// ─── Farbe der Königin ────────────────────────────────────────────────────────

// Farbnamen entsprechen den Werten aus der Datenbank (Webmaske: weiss/gelb/rot/grün/blau)
private fun queenColor(name: String): Color = when (name.lowercase().trim()) {
    "weiss", "weiß", "white" -> Color(0xFFE0E0E0)
    "gelb",  "yellow"        -> Color(0xFFFFD600)
    "rot",   "red"           -> Color(0xFFD32F2F)
    "grün",  "gruen", "green"-> Color(0xFF2E7D32)
    "blau",  "blue"          -> Color(0xFF1565C0)
    "weisellos"              -> Color(0xFF9E9E9E)
    else                     -> Color(0xFFBDBDBD)
}

private fun taetigkeitColor(t: String): Color = when (t) {
    "Durchschau"       -> Color(0xFF1565C0)
    "Fuetterung"       -> Color(0xFF2E7D32)
    "Varroakontrolle"  -> Color(0xFFE65100)
    "Varroabehandlung" -> Color(0xFFB71C1C)
    "Honigernte"       -> Color(0xFFF57F17)
    else               -> Color(0xFF616161)
}

private fun taetigkeitSummary(e: BuchEntry): String = when (e.taetigkeit) {
    "Durchschau"       -> buildString {
        if (e.gesehen.isNotBlank())      append("Königin: ${e.gesehen}  ")
        if (e.volksstaerke.isNotBlank()) append("Stärke: ${e.volksstaerke}")
    }.trim().ifBlank { "Durchschau" }
    "Fuetterung"       -> "${e.futterart} ${e.menge.replace(".", ",")} ${e.einheit}".trim().ifBlank { "Fütterung" }
    "Varroakontrolle"  -> "${e.methode} – ${e.anzahlVarroa} Varroen".trim()
    "Varroabehandlung" -> buildString {
        append(e.behandlungsmittel.ifBlank { "Varroabehandlung" })
        if (e.chargennummer.isNotBlank()) append(" (Charge ${e.chargennummer})")
    }
    "Honigernte"       -> "${e.menge.replace(".", ",")} kg (${e.wassergehalt.replace(".", ",")}% Wasser)".trim()
    else               -> e.taetigkeit
}

// ─── Hilfsfunktionen ─────────────────────────────────────────────────────────

private val QUEEN_COLORS = listOf("weiss", "gelb", "rot", "grün", "blau")
private val QUEEN_COLORS_EDIT = listOf("weiss", "gelb", "rot", "grün", "blau", "weisellos")
private val STOCK_ARTEN = listOf("Wirtschaftsvolk","Ableger","Bagattungsvolk","Brutling","Drohnenvolk",
    "Kunstschwarm","Pflegevolk","Prüfvolk","Schwarm","Vermehrungsvolk","Zuchtvolk")
private val RASSEN     = listOf("Buckfast","Carnica","andere")
private val BEGATTUNG  = listOf("standbegattet","belegstellenbegattet","gekaufte, begattete Königin")

// ─── 1. Bienenstände-Liste ────────────────────────────────────────────────────

@Composable
private fun BienenstaendeMapScreen(url: String, onBack: () -> Unit) {
    val scope      = rememberCoroutineScope()
    val share      = rememberSharer()
    val snapshot   = remember { WebSnapshotController() }
    var isLoading  by remember { mutableStateOf(true) }
    var isSharing  by remember { mutableStateOf(false) }

    // Sichtbaren Kartenausschnitt als Bild teilen
    fun shareMapAsImage() {
        isSharing = true
        scope.launch {
            try {
                val png = snapshot.capturePng()
                if (png != null) share("Meine Bienenstände", "", ShareAttachment("bienenstaende_karte.png", "image/png", png))
            } finally {
                isSharing = false
            }
        }
    }

    PlatformBackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Meine Bienenstände",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    IconButton(onClick = { shareMapAsImage() }, enabled = !isLoading && !isSharing) {
                        if (isSharing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color    = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Default.Share, contentDescription = "Teilen",
                                tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            SnapshotWebView(
                url             = url,
                controller      = snapshot,
                modifier        = Modifier.fillMaxSize(),
                onLoadingChange = { isLoading = it },
            )
            AnimatedVisibility(
                visible  = isLoading,
                enter    = fadeIn(),
                exit     = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color    = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BienenstaendeScreen(
    onBack: () -> Unit,
    initialStandId: Int = 0,
    initialStockId: Int = 0,
) {
    val context     = LocalContext.current
    var staende     by remember { mutableStateOf<List<Stand>?>(null) }
    var loading     by remember { mutableStateOf(true) }
    var error       by remember { mutableStateOf<String?>(null) }
    var activeStand by remember { mutableStateOf<Int?>(initialStandId.takeIf { it > 0 }) }
    var showCreate  by remember { mutableStateOf(false) }
    var showMap     by remember { mutableStateOf(false) }
    var showWinterfutterConfig by remember { mutableStateOf(false) }
    var showWinterfutterMenu   by remember { mutableStateOf(false) }
    val scope       = rememberCoroutineScope()
    val snack       = remember { SnackbarHostState() }
    var snackMsg    by remember { mutableStateOf<String?>(null) }

    fun load() { scope.launch { loading = true; error = null
        try { staende = fetchStaende() } catch (e: Exception) { error = e.message }
        loading = false } }

    LaunchedEffect(Unit) {
        val prefs = sharedPreferences("winterfutter")
        WinterfutterState.showWinterfutter = prefs.getBoolean("show", false)
        loadWinterfutterConfig()
        if (WinterfutterState.showWinterfutter) loadWinterfutterSummary()
        load()
    }
    LaunchedEffect(WinterfutterState.showWinterfutter) {
        if (WinterfutterState.showWinterfutter) loadWinterfutterSummary()
    }
    LaunchedEffect(snackMsg) { snackMsg?.let { snack.showSnackbar(it); snackMsg = null } }

    val mapUrl = "$BSE_BASE/smh-app/bienenstaende/map"

    if (showMap) {
        BienenstaendeMapScreen(url = mapUrl, onBack = { showMap = false })
        return
    }

    when (val sid = activeStand) {
        null -> {
            if (showWinterfutterConfig) {
                WinterfutterConfigDialog(
                    onDismiss = { showWinterfutterConfig = false },
                    onSave    = { kg, faktor ->
                        scope.launch {
                            saveWinterfutterConfig(kg, faktor)
                            if (WinterfutterState.showWinterfutter) loadWinterfutterSummary()
                            showWinterfutterConfig = false
                        }
                    },
                )
            }
            if (showCreate) {
                StandFormDialog(
                    onDismiss = { showCreate = false },
                    onSave    = { bez, str, nr, plz, cty ->
                        scope.launch {
                            try {
                                bsePost("/smh-app/bienenstand/create",
                                    mapOf("bezeichnung" to bez, "street" to str, "streetNumber" to nr, "zipCode" to plz, "city" to cty))
                            } catch (_: Exception) {}
                            showCreate = false; load()
                        }
                    }
                )
            }
            Scaffold(
                topBar = { SmhTopBar(
                    title = "Meine Bienenstände",
                    canNavigateBack = true,
                    onNavigateBack = onBack,
                    actions = {
                        IconButton(onClick = { showMap = true }) {
                            Icon(Icons.Default.Map, "Karte", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                        Box {
                            IconButton(onClick = { showWinterfutterMenu = true }) {
                                Icon(Icons.Default.MoreVert, "Menü", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                            DropdownMenu(
                                expanded = showWinterfutterMenu,
                                onDismissRequest = { showWinterfutterMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Winterfutter konfigurieren") },
                                    onClick = { showWinterfutterMenu = false; showWinterfutterConfig = true },
                                )
                            }
                        }
                    },
                )},
                floatingActionButton = {
                    FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Default.Add, "Neuer Stand") }
                },
                snackbarHost = { SnackbarHost(snack) },
            ) { padding ->
                when {
                    loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
                    error != null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                        Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
                    }
                    staende.isNullOrEmpty() -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                        Text("Noch keine Bienenstände vorhanden.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                        items(staende!!, key = { it.standId }) { stand ->
                            var showDeleteConfirm by remember { mutableStateOf(false) }
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart) {
                                        showDeleteConfirm = true
                                    }
                                    false
                                }
                            )
                            if (showDeleteConfirm) {
                                AlertDialog(
                                    onDismissRequest = { showDeleteConfirm = false },
                                    title = { Text("Eintrag löschen?") },
                                    text = { Text("Dieser Eintrag wird unwiderruflich gelöscht.") },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            showDeleteConfirm = false
                                            scope.launch {
                                                val ok = deleteStand(stand.standId)
                                                if (ok) load() else snackMsg = "Fehler beim Löschen"
                                            }
                                        }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showDeleteConfirm = false }) { Text("Abbrechen") }
                                    },
                                )
                            }
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    Box(
                                        Modifier.fillMaxSize()
                                            .background(MaterialTheme.colorScheme.errorContainer)
                                            .padding(end = 20.dp),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Default.Delete, "Löschen",
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(20.dp))
                                            Text("Löschen", style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer)
                                        }
                                    }
                                },
                            ) {
                                StandListItem(stand, onClick = { activeStand = stand.standId })
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
        else -> StandDetailScreen(standId = sid, onBack = { activeStand = null; load() }, initialStockId = if (sid == initialStandId) initialStockId else 0)
    }
}

@Composable
private fun StandListItem(stand: Stand, onClick: () -> Unit) {
    var bmp by remember(stand.pictureUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(stand.pictureUrl) {
        val url = stand.pictureUrl ?: return@LaunchedEffect
        bmp = loadImage(url)
    }

    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Bild im Originalformat, beschnitten auf 72×72 Container
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (bmp != null)
                Image(bmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else
                Icon(Icons.Default.Place, null, Modifier.align(Alignment.Center).size(36.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stand.bezeichnung.ifBlank { "Stand ${stand.standId}" }, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge)
            if (stand.street.isNotBlank()) Text(stand.street, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (stand.city.isNotBlank())   Text(stand.city,   fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
            Text("${stand.stockCount} 🐝", Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ─── 2. Stand-Detailseite ─────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StandDetailScreen(standId: Int, onBack: () -> Unit, initialStockId: Int = 0) {
    var detail         by remember { mutableStateOf<StandDetail?>(null) }
    var loading        by remember { mutableStateOf(true) }
    var loadError      by remember { mutableStateOf<String?>(null) }
    var activeStock    by remember { mutableStateOf<Int?>(initialStockId.takeIf { it > 0 }) }
    var showEdit       by remember { mutableStateOf(false) }
    var showCreate     by remember { mutableStateOf(false) }
    var showPicUpload  by remember { mutableStateOf(false) }
    var snackMsg       by remember { mutableStateOf<String?>(null) }
    val snack          = remember { SnackbarHostState() }
    var imageRefreshKey by remember { mutableStateOf(0) }
    val scope          = rememberCoroutineScope()
    val context        = LocalContext.current

    // Launcher immer registriert (nicht innerhalb eines if-Blocks)
    var picSelected by remember { mutableStateOf<PickedImage?>(null) }
    val imagePicker = rememberImagePicker { picSelected = it }

    fun load() { scope.launch { loading = true; loadError = null
        try { detail = fetchStandDetail(standId) }
        catch (e: Exception) { loadError = e.message ?: "Fehler" }
        loading = false; imageRefreshKey++ } }

    LaunchedEffect(standId) { load() }
    LaunchedEffect(snackMsg) { snackMsg?.let { snack.showSnackbar(it); snackMsg = null } }

    val locationProvider = rememberLocationProvider()
    val navigateTo       = rememberMapsNavigator()

    // Aktuellen GPS-Standort ermitteln (fragt bei Bedarf nach der Berechtigung) und speichern
    fun requestLocation() {
        scope.launch {
            val loc = locationProvider.currentLocation()
            if (loc == null) { snackMsg = "Standort konnte nicht ermittelt werden (Berechtigung?)"; return@launch }
            val ok = bsePost("/smh-app/bienenstand/location/$standId",
                mapOf("lat" to loc.first.toString(), "lng" to loc.second.toString()))
                .optBoolean("success")
            snackMsg = if (ok) "Standort gespeichert" else "Fehler beim Speichern"
            if (ok) load()
        }
    }

    if (showPicUpload) {
        PictureUploadDialog(
            title            = "Standbild ändern",
            uploadPath       = "/smh-app/bienenstand/picture/upload/$standId",
            selected         = picSelected,
            existingImageUrl = detail?.pictureUrl,
            onPickGallery    = { imagePicker.pickFromGallery() },
            onPickCamera     = { imagePicker.takePhoto() },
            onDismiss  = { showPicUpload = false; picSelected = null },
            onUploaded = { showPicUpload = false; picSelected = null; load() },
        )
    }

    val sid = activeStock
    if (sid != null) {
        StockDetailScreen(standId = standId, stockId = sid, onBack = { activeStock = null; load() })
        return
    }

    val d = detail
    // Lokale, per Drag & Drop änderbare Reihenfolge – wird bei jedem frischen Laden (z.B.
    // nach dem Speichern) aus der server-sortierten (rank, id) Liste neu initialisiert.
    var stoecke by remember(d) { mutableStateOf(d?.stoecke ?: emptyList()) }
    val stockListState = rememberLazyListState()
    var draggedStockIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }

    if (showEdit && d != null) {
        StandFormDialog(
            initial = StandFormData(d.bezeichnung,
                d.street.substringBeforeLast(" ").trim(),
                d.street.substringAfterLast(" ").trim(),
                d.city.substringBefore(" ").trim(),
                d.city.substringAfter(" ").trim()),
            onDismiss = { showEdit = false },
            onSave    = { bez, str, nr, plz, cty ->
                scope.launch {
                    bsePost("/smh-app/bienenstand/update/$standId",
                        mapOf("bezeichnung" to bez, "street" to str, "streetNumber" to nr, "zipCode" to plz, "city" to cty))
                    showEdit = false; load()
                }
            },
            onSaveLocation = { requestLocation() },
        )
    }
    if (showCreate) {
        StockNewDialog(
            onDismiss = { showCreate = false },
            onSave    = { params ->
                scope.launch {
                    bsePost("/smh-app/bienenstock/create/$standId", params)
                    showCreate = false; load()
                }
            }
        )
    }

    Scaffold(
        topBar = { SmhTopBar(
            title = d?.bezeichnung?.ifBlank { "Bienenstand" } ?: "Bienenstand",
            canNavigateBack = true, onNavigateBack = onBack,
            actions = {
                // Navigation zu gespeichertem Standort
                val hasLocation = d?.lat != null && d.lng != null
                IconButton(
                    onClick = { navigateTo("${d!!.lat},${d.lng}") },
                    enabled = hasLocation,
                ) {
                    Icon(Icons.Default.Navigation,
                        "Navigation starten",
                        tint = if (hasLocation) MaterialTheme.colorScheme.onPrimary
                               else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.35f))
                }
                // Winterfutter-Anzeige ein-/ausblenden
                IconButton(onClick = {
                    val newShow = !WinterfutterState.showWinterfutter
                    WinterfutterState.showWinterfutter = newShow
                    sharedPreferences("winterfutter")
                        .edit().putBoolean("show", newShow).apply()
                }) {
                    Icon(
                        Icons.Default.AcUnit,
                        "Winterfutter-Anzeige",
                        tint = if (WinterfutterState.showWinterfutter)
                            MaterialTheme.colorScheme.tertiaryContainer
                        else
                            MaterialTheme.colorScheme.onPrimary,
                    )
                }
                // Bearbeiten
                IconButton(onClick = { showEdit = true }) {
                    Icon(Icons.Default.Edit, "Bearbeiten", tint = MaterialTheme.colorScheme.onPrimary)
                }
            },
        )},
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Default.Add, "Neuer Stock") }
        },
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            loadError != null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Fehler: $loadError", color = MaterialTheme.colorScheme.error)
                    Button(onClick = { load() }) { Text("Nochmal versuchen") }
                }
            }
            d != null -> {
                LazyColumn(Modifier.fillMaxSize().padding(padding), state = stockListState) {
                    // Standbild im Originalformat
                    item {
                        var bmp by remember { mutableStateOf<ImageBitmap?>(null) }
                        LaunchedEffect(d.pictureUrl, imageRefreshKey) {
                            d.pictureUrl?.let { bmp = loadImage(it) }
                        }
                        Box(
                            Modifier.fillMaxWidth().height(200.dp).padding(horizontal = 12.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(12.dp)).clickable { showPicUpload = true }
                        ) {
                            if (bmp != null) {
                                Image(bmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Place, null, Modifier.size(56.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            // Kamera-Icon-Overlay
                            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                .clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                                .padding(6.dp)) {
                                Icon(Icons.Default.PhotoCamera, "Bild ändern", Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    // Adresse
                    item {
                        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Adresse", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                if (d.street.isNotBlank()) Text(d.street, style = MaterialTheme.typography.bodyMedium)
                                if (d.city.isNotBlank())   Text(d.city,   style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    // Stöcke
                    item {
                        Text("Bienenstöcke (${stoecke.size})",
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (stoecke.isEmpty()) {
                        item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                            Text("Noch keine Stöcke angelegt.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }}
                    }
                    itemsIndexed(stoecke, key = { _, s -> s.stockId }) { index, stock ->
                        val isDragging = draggedStockIndex == index
                        var showDeleteConfirm by remember { mutableStateOf(false) }
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    showDeleteConfirm = true
                                }
                                false
                            }
                        )
                        if (showDeleteConfirm) {
                            AlertDialog(
                                onDismissRequest = { showDeleteConfirm = false },
                                title = { Text("Eintrag löschen?") },
                                text = { Text("Dieser Eintrag wird unwiderruflich gelöscht.") },
                                confirmButton = {
                                    TextButton(onClick = {
                                        showDeleteConfirm = false
                                        scope.launch {
                                            val ok = deleteStock(standId, stock.stockId)
                                            if (ok) load() else loadError = "Fehler beim Löschen"
                                        }
                                    }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showDeleteConfirm = false }) { Text("Abbrechen") }
                                },
                            )
                        }
                        Box(
                            Modifier
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer { translationY = if (isDragging) dragOffsetY else 0f }
                        ) {
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    Box(
                                        Modifier.fillMaxSize()
                                            .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.small)
                                            .padding(end = 20.dp),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Default.Delete, "Löschen",
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(20.dp))
                                            Text("Löschen", style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer)
                                        }
                                    }
                                },
                            ) {
                                val restFutter = if (WinterfutterState.showWinterfutter && WinterfutterState.zielKg > 0f) {
                                    val gegeben = WinterfutterState.summaryByStockId[stock.stockId] ?: 0f
                                    val restKg  = WinterfutterState.zielKg - gegeben
                                    if (restKg > 0f) restKg / WinterfutterState.literFaktor else null
                                } else null
                                Row(
                                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // Drag-Handle: per Long-Press + Ziehen umsortieren
                                    Icon(
                                        Icons.Default.DragHandle,
                                        contentDescription = "Reihenfolge ändern",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .pointerInput(stock.stockId) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        draggedStockIndex = index
                                                        dragOffsetY = 0f
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragOffsetY += dragAmount.y
                                                        val fromIndex = draggedStockIndex ?: return@detectDragGesturesAfterLongPress
                                                        val itemHeight = stockListState.layoutInfo.visibleItemsInfo
                                                            .find { it.key == stock.stockId }?.size ?: return@detectDragGesturesAfterLongPress
                                                        if (dragOffsetY > itemHeight / 2 && fromIndex < stoecke.lastIndex) {
                                                            stoecke = stoecke.toMutableList().apply {
                                                                add(fromIndex + 1, removeAt(fromIndex))
                                                            }
                                                            draggedStockIndex = fromIndex + 1
                                                            dragOffsetY -= itemHeight
                                                        } else if (dragOffsetY < -itemHeight / 2 && fromIndex > 0) {
                                                            stoecke = stoecke.toMutableList().apply {
                                                                add(fromIndex - 1, removeAt(fromIndex))
                                                            }
                                                            draggedStockIndex = fromIndex - 1
                                                            dragOffsetY += itemHeight
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        draggedStockIndex = null
                                                        dragOffsetY = 0f
                                                        scope.launch { reorderStocks(standId, stoecke.map { it.stockId }) }
                                                    },
                                                    onDragCancel = {
                                                        draggedStockIndex = null
                                                        dragOffsetY = 0f
                                                    },
                                                )
                                            },
                                    )
                                    Box(Modifier.weight(1f)) {
                                        StockListItem(stock, restFutter_l = restFutter, onClick = { activeStock = stock.stockId })
                                    }
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }
}

@Composable
private fun StockListItem(stock: StockSummary, restFutter_l: Float? = null, onClick: () -> Unit) {
    var bmp by remember(stock.pictureUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(stock.pictureUrl) {
        stock.pictureUrl?.let { bmp = loadImage(it) }
    }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Bild oder Königin-Farbkreis
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (bmp != null) {
                Image(bmp!!, null, Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.size(38.dp).clip(CircleShape).background(queenColor(stock.color)))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Stock ${stock.stockId}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                // Königin-Farbpunkt auch neben dem Namen
                Box(Modifier.size(11.dp).clip(CircleShape).background(queenColor(stock.color)))
            }
            if (stock.rasse.isNotBlank()) Text(stock.rasse, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (stock.art.isNotBlank())   Text(stock.art,   fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val lastEntryStr = stock.lastEntry?.let { "Letzter Eintrag: $it" }
            val winterStr    = restFutter_l?.let { "Noch ${"%.1f".format(it).replace('.', ',')} l zu füttern" }
            val infoLine     = listOfNotNull(lastEntryStr, winterStr).joinToString(" | ")
            if (infoLine.isNotEmpty()) {
                Text(infoLine, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ─── 3. Stock-Detailseite ─────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StockDetailScreen(standId: Int, stockId: Int, onBack: () -> Unit) {
    var detail             by remember { mutableStateOf<StockDetail?>(null) }
    var loading            by remember { mutableStateOf(true) }
    var fabExpanded        by remember { mutableStateOf(false) }
    var activeDialog       by remember { mutableStateOf<String?>(null) }
    var showEdit           by remember { mutableStateOf(false) }
    var showPicUpload      by remember { mutableStateOf(false) }
    var activeBuchEntry    by remember { mutableStateOf<BuchEntry?>(null) }
    var showAufgaben       by remember { mutableStateOf(false) }
    var showAufgabeCreate  by remember { mutableStateOf(false) }
    var showMoveDialog     by remember { mutableStateOf(false) }
    var standCount         by remember { mutableStateOf(0) }
    var showDeleteConfirm  by remember { mutableStateOf(false) }
    var showVerlustDialog  by remember { mutableStateOf(false) }
    var snackMsg           by remember { mutableStateOf<String?>(null) }
    val snack              = remember { SnackbarHostState() }
    var imageRefreshKey    by remember { mutableStateOf(0) }
    val scope              = rememberCoroutineScope()
    val context            = LocalContext.current

    // Launcher immer registriert (nicht innerhalb eines if-Blocks)
    var picSelected by remember { mutableStateOf<PickedImage?>(null) }
    val imagePicker = rememberImagePicker { picSelected = it }

    fun load() { scope.launch { loading = true
        try { detail = fetchStockDetail(standId, stockId) } catch (_: Exception) {}
        loading = false
        imageRefreshKey++ } }

    LaunchedEffect(stockId) { load() }
    LaunchedEffect(snackMsg) { snackMsg?.let { snack.showSnackbar(it); snackMsg = null } }
    // "Stock umziehen" ergibt nur einen Sinn, wenn es einen anderen Bienenstand
    // als Ziel gibt - Icon daher nur ab mindestens 2 Bienenständen anzeigen.
    LaunchedEffect(Unit) {
        try { standCount = fetchStaende().size } catch (_: Exception) {}
    }

    val d = detail

    // Neuer Stockbuch-Eintrag
    if (activeDialog != null) {
        BuchEntryDialog(
            taetigkeit = activeDialog!!,
            standId    = standId,
            stockId    = stockId,
            onDismiss  = { activeDialog = null },
            onSave     = { params ->
                scope.launch {
                    try {
                        val r = bsePost("/smh-app/bienenstockbuch/new/$standId/$stockId", params)
                        snackMsg = if (r.optBoolean("success")) "Eintrag gespeichert" else "Fehler beim Speichern"
                    } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                    activeDialog = null; load()
                }
            }
        )
    }

    // Stock bearbeiten
    if (showEdit && d != null) {
        StockEditDialog(
            initial = StockEditData(d.color, d.art, d.rasse, d.begattungsart, d.hinweise),
            onDismiss = { showEdit = false },
            onSave    = { params ->
                scope.launch {
                    try {
                        bsePost("/smh-app/bienenstock/update/$standId/$stockId", params)
                        snackMsg = "Stockdaten gespeichert"
                    } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                    showEdit = false; load()
                }
            }
        )
    }

    if (showAufgabeCreate) {
        AufgabeCreateDialog(
            standId   = standId,
            stockId   = stockId,
            onDismiss = { showAufgabeCreate = false },
            onSaved   = { showAufgabeCreate = false },
        )
    }

    if (showAufgaben) {
        AufgabenScreen(standId = standId, stockId = stockId, onBack = { showAufgaben = false })
        return
    }

    if (showPicUpload) {
        PictureUploadDialog(
            title            = "Stockbild ändern",
            uploadPath       = "/smh-app/bienenstock/picture/upload/$standId/$stockId",
            selected         = picSelected,
            existingImageUrl = d?.pictureUrl,
            onPickGallery    = { imagePicker.pickFromGallery() },
            onPickCamera     = { imagePicker.takePhoto() },
            onDismiss  = { showPicUpload = false; picSelected = null },
            onUploaded = { showPicUpload = false; picSelected = null; load() },
        )
    }

    // Stockbuch-Eintrag Detail
    if (activeBuchEntry != null) {
        BuchEntryDetailScreen(
            entry     = activeBuchEntry!!,
            standId   = standId,
            stockId   = stockId,
            onDismiss = { activeBuchEntry = null; load() },
        )
        return
    }

    if (showMoveDialog) {
        MoveStockDialog(
            standId  = standId,
            stockId  = stockId,
            onDismiss = { showMoveDialog = false },
            onMoved   = { showMoveDialog = false; onBack() },
            onError   = { showMoveDialog = false; snackMsg = it },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Stock auflösen") },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Möchtest du Stock $stockId wirklich auflösen?")
                    Spacer(Modifier.height(4.dp))
                    Text("War dieses Volk ein Winterverlust?",
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    showVerlustDialog = true
                }) { Text("Ja – Winterverlust erfassen") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showDeleteConfirm = false }) { Text("Abbrechen") }
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = {
                        showDeleteConfirm = false
                        scope.launch {
                            val r = bsePost("/smh-app/bienenstock/delete/$standId/$stockId")
                            if (r.optBoolean("success")) onBack()
                            else snackMsg = "Fehler beim Auflösen"
                        }
                    }) { Text("Nein – direkt löschen", color = MaterialTheme.colorScheme.error) }
                }
            },
        )
    }

    if (showVerlustDialog && d != null) {
        VoelkerverlustDialog(
            stockId   = stockId,
            standId   = standId,
            rasse     = d.rasse,
            art       = d.art,
            onDismiss = { showVerlustDialog = false },
            onConfirm = { saison, grund, bemerkung ->
                showVerlustDialog = false
                scope.launch {
                    try {
                        val body = de.sags_mit_honig.shared.json.JSONObject().apply {
                            put("standId", standId); put("stockId", stockId)
                            put("saison", saison); put("verlustgrund", grund)
                            put("rasse", d.rasse); put("art", d.art); put("bemerkung", bemerkung)
                        }
                        val conn = bseConn("$BSE_BASE/smh-app/voelkerverlust")
                        conn.requestMethod = "POST"; conn.doOutput = true
                        conn.setRequestProperty("Content-Type", "application/json")
                        conn.outputStream.write(body.toString().toByteArray())
                        conn.inputStream.bufferedReader().readText(); conn.disconnect()
                    } catch (_: Exception) {}
                    val r = bsePost("/smh-app/bienenstock/delete/$standId/$stockId")
                    if (r.optBoolean("success")) onBack()
                    else snackMsg = "Fehler beim Auflösen"
                }
            },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(
            title = "Stock $stockId",
            canNavigateBack = true, onNavigateBack = onBack,
            actions = {
                if (standCount >= 2) {
                    IconButton(onClick = { showMoveDialog = true }) {
                        Icon(Icons.Default.DriveFileMove, "Umziehen", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                IconButton(onClick = {
                    scope.launch {
                        val r = bsePost("/smh-app/bienenstock/qrcode/$standId/$stockId")
                        snackMsg = if (r.optBoolean("success")) "QR-Code wurde per Mail gesendet" else "Fehler beim Erstellen"
                    }
                }) {
                    Icon(Icons.Default.QrCode, "QR-Code", tint = MaterialTheme.colorScheme.onPrimary)
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(Icons.Default.Delete, "Auflösen", tint = MaterialTheme.colorScheme.onPrimary)
                }
            },
        )},
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (fabExpanded) {
                    listOf(
                        "Durchschau"       to Icons.Default.Search,
                        "Fuetterung"       to Icons.Default.Fastfood,
                        "Varroakontrolle"  to Icons.Default.BugReport,
                        "Varroabehandlung" to Icons.Default.Healing,
                        "Honigernte"       to Icons.Default.LocalDrink,
                    ).forEach { (label, icon) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface,
                                shadowElevation = 2.dp) {
                                Text(label.replace("Fuetterung","Fütterung"),
                                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 13.sp)
                            }
                            SmallFloatingActionButton(onClick = { fabExpanded = false; activeDialog = label }) {
                                Icon(icon, label)
                            }
                        }
                    }
                    // Aufgabe anlegen
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 2.dp) {
                            Text("Aufgabe", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 13.sp)
                        }
                        SmallFloatingActionButton(onClick = { fabExpanded = false; showAufgabeCreate = true }) {
                            Icon(Icons.Default.Task, "Neue Aufgabe")
                        }
                    }
                }
                FloatingActionButton(onClick = { fabExpanded = !fabExpanded }) {
                    Icon(if (fabExpanded) Icons.Default.Close else Icons.Default.Add, "Neuer Eintrag")
                }
            }
        },
    ) { padding ->
        if (loading && d == null) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
        } else if (d != null) {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                // Stockbild
                item {
                    var stockBmp by remember { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(d.pictureUrl, imageRefreshKey) {
                        d.pictureUrl?.let { stockBmp = loadImage(it) }
                    }
                    Box(
                        Modifier.fillMaxWidth().height(200.dp).padding(horizontal = 12.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(12.dp)).clickable { showPicUpload = true }
                    ) {
                        if (stockBmp != null) {
                            Image(stockBmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Hive, null, Modifier.size(56.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)
                            .clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                            .padding(6.dp)) {
                            Icon(Icons.Default.PhotoCamera, "Bild ändern", Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                // Stockdaten-Karte
                item {
                    Card(Modifier.fillMaxWidth().padding(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Stockdaten", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                IconButton(onClick = { showEdit = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Edit, "Bearbeiten", modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            // Königin-Farbe als farbiger Kreis + Label
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(20.dp).clip(CircleShape).background(queenColor(d.color))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), CircleShape))
                                Text("Königin: ${if (d.color.lowercase() == "grau") "noch nicht gezeichnet" else d.color.replaceFirstChar { it.uppercase() }}",
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                            if (d.rasse.isNotBlank())        StockInfoRow("Rasse",      d.rasse)
                            if (d.art.isNotBlank())          StockInfoRow("Art",        d.art)
                            if (d.begattungsart.isNotBlank()) StockInfoRow("Begattung", d.begattungsart)
                            if (d.created.isNotBlank())      StockInfoRow("Erstellt",   deDate(d.created))
                            if (d.gefangenerSchwarm)         StockInfoRow("Herkunft",   "Gefangener Schwarm")
                            // Hinweise immer anzeigen
                            StockInfoRow("Hinweise", d.hinweise.ifBlank { "–" })
                        }
                    }
                }
                // Aufgaben-Link
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { showAufgaben = true }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Task, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text("Aufgaben", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
                // Stockbuch
                item {
                    Text("Stockbuch (${d.buch.size} Einträge)",
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (d.buch.isEmpty()) {
                    item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                        Text("Noch keine Einträge vorhanden.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }}
                }
                items(d.buch, key = { it.id }) { entry ->
                    var showDeleteConfirm by remember { mutableStateOf(false) }
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                showDeleteConfirm = true
                            }
                            false
                        }
                    )
                    if (showDeleteConfirm) {
                        AlertDialog(
                            onDismissRequest = { showDeleteConfirm = false },
                            title = { Text("Eintrag löschen?") },
                            text = { Text("Dieser Eintrag wird unwiderruflich gelöscht.") },
                            confirmButton = {
                                TextButton(onClick = {
                                    showDeleteConfirm = false
                                    scope.launch {
                                        val ok = deleteBuchEntry(standId, stockId, entry.id)
                                        if (ok) load() else snackMsg = "Fehler beim Löschen"
                                    }
                                }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDeleteConfirm = false }) { Text("Abbrechen") }
                            },
                        )
                    }
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        backgroundContent = {
                            Box(
                                Modifier.fillMaxSize()
                                    .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.small)
                                    .padding(end = 20.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Delete, "Löschen",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(20.dp))
                                    Text("Löschen", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        },
                    ) {
                        BuchListItem(entry, onClick = { activeBuchEntry = entry })
                    }
                    HorizontalDivider()
                }
                item { Spacer(Modifier.height(96.dp)) }
            }
        }
    }
}

@Composable
private fun StockInfoRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(90.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun BuchListItem(entry: BuchEntry, onClick: () -> Unit) {
    val color = taetigkeitColor(entry.taetigkeit)
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(8.dp)) {
            Text(entry.taetigkeit.replace("Fuetterung","Fütterung").take(3),
                Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(entry.taetigkeit.replace("Fuetterung","Fütterung"), fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium)
            val summary = taetigkeitSummary(entry)
            if (summary.isNotBlank()) Text(summary, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (entry.bemerkung.isNotBlank()) Text(entry.bemerkung, fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(deDate(entry.datum), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}

// ─── 4. Stockbuch-Eintrag Detailseite ─────────────────────────────────────────

@Composable
private fun BuchEntryDetailScreen(
    entry: BuchEntry,
    standId: Int,
    stockId: Int,
    onDismiss: () -> Unit,
) {
    var showEdit by remember { mutableStateOf(false) }
    var snackMsg by remember { mutableStateOf<String?>(null) }
    val snack    = remember { SnackbarHostState() }
    val scope    = rememberCoroutineScope()
    val context  = LocalContext.current

    // Foto-Anhang (aktuell nur für Varroabehandlung)
    var hasPicture     by remember(entry.id) { mutableStateOf(entry.pictureUrl != null) }
    var picRefreshKey  by remember { mutableStateOf(0) }
    var showPicUpload  by remember { mutableStateOf(false) }
    var picSelected by remember { mutableStateOf<PickedImage?>(null) }
    val imagePicker = rememberImagePicker { picSelected = it }
    val picPictureUrl  = "$BSE_BASE/smh-app/bienenstockbuch/picture/$standId/$stockId/${entry.id}"

    if (showPicUpload) {
        PictureUploadDialog(
            title            = "Foto zur Behandlung",
            formate          = de.sags_mit_honig.app.ui.components.Bildformate.DOKU,
            uploadPath       = "/smh-app/bienenstockbuch/picture/upload/$standId/$stockId/${entry.id}",
            selected         = picSelected,
            existingImageUrl = if (hasPicture) picPictureUrl else null,
            onPickGallery    = { imagePicker.pickFromGallery() },
            onPickCamera     = { imagePicker.takePhoto() },
            onDismiss        = { showPicUpload = false; picSelected = null },
            onUploaded       = {
                showPicUpload = false; picSelected = null
                hasPicture = true; picRefreshKey++
            },
            onDelete         = if (hasPicture) {
                {
                    val ok = deleteBuchEntryPicture(standId, stockId, entry.id)
                    if (ok) { hasPicture = false; picSelected = null; picRefreshKey++ }
                    ok
                }
            } else null,
        )
    }

    LaunchedEffect(snackMsg) { snackMsg?.let { snack.showSnackbar(it); snackMsg = null } }

    if (showEdit) {
        BuchEntryDialog(
            taetigkeit = entry.taetigkeit,
            standId    = standId,
            stockId    = stockId,
            initial    = entry,
            onDismiss  = { showEdit = false },
            onSave     = { params ->
                scope.launch {
                    try {
                        val r = bsePost("/smh-app/bienenstockbuch/update/$standId/$stockId/${entry.id}", params)
                        snackMsg = if (r.optBoolean("success")) "Gespeichert" else "Fehler beim Speichern"
                    } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                    showEdit = false; onDismiss()
                }
            }
        )
        return
    }

    val taetLabel = entry.taetigkeit.replace("Fuetterung","Fütterung")
    val taetColor = taetigkeitColor(entry.taetigkeit)

    Scaffold(
        topBar = { SmhTopBar(
            title = taetLabel,
            canNavigateBack = true, onNavigateBack = onDismiss,
            actions = { IconButton(onClick = { showEdit = true }) {
                Icon(Icons.Default.Edit, "Bearbeiten", tint = MaterialTheme.colorScheme.onPrimary)
            }},
        )},
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            // Header-Chip
            Surface(Modifier.padding(12.dp), color = taetColor.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(taetLabel, fontWeight = FontWeight.Bold, color = taetColor, fontSize = 15.sp)
                    Spacer(Modifier.weight(1f))
                    Text(deDate(entry.datum), fontSize = 13.sp, color = taetColor.copy(alpha = 0.8f))
                }
            }

            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (entry.taetigkeit) {
                        "Durchschau" -> {
                            DetailRow("Königin gesehen", entry.gesehen)
                            DetailRow("Volksstärke",     entry.volksstaerke)
                            DetailRow("Sanftmut",        entry.sanftmut)
                            DetailRow("Brut",            entry.brut)
                            DetailRow("Bienen",          entry.bienen)
                            if (entry.mittelwaende > 0)  DetailRow("Mittelwände",  "${entry.mittelwaende}")
                            if (entry.brutwaben > 0)     DetailRow("Brutwaben",    "${entry.brutwaben}")
                            if (entry.futterwaben > 0)   DetailRow("Futterwaben",  "${entry.futterwaben}")
                            if (entry.ausgebWaben > 0)   DetailRow("Ausgebaut",    "${entry.ausgebWaben}")
                            if (entry.beutengewicht.isNotBlank()) DetailRow("Gewicht", "${entry.beutengewicht} kg")
                            if (entry.drohnenbrutgesch)  DetailRow("Drohnenbrut",  "geschnitten")
                        }
                        "Fuetterung" -> {
                            if (entry.futterart.isNotBlank()) DetailRow("Futterart", entry.futterart)
                            if (entry.menge.isNotBlank())     DetailRow("Menge", "${entry.menge.replace(".", ",")} ${entry.einheit}".trim())
                        }
                        "Varroakontrolle" -> {
                            DetailRow("Methode",        entry.methode)
                            DetailRow("Anzahl Varroen", entry.anzahlVarroa)
                            DetailRow("Kontrolltage",   entry.anzahlKontrolltage)
                        }
                        "Varroabehandlung" -> {
                            DetailRow("Mittel",  entry.behandlungsmittel)
                            DetailRow("Methode", entry.behandlungsmethode)
                            if (entry.chargennummer.isNotBlank()) DetailRow("Chargennummer", entry.chargennummer)
                        }
                        "Honigernte" -> {
                            DetailRow("Menge",       "${entry.menge.replace(".", ",")} kg")
                            DetailRow("Wassergehalt","${entry.wassergehalt.replace(".", ",")} %")
                        }
                    }
                    if (entry.bemerkung.isNotBlank()) {
                        HorizontalDivider()
                        DetailRow("Bemerkung", entry.bemerkung)
                    }
                }
            }

            if (entry.taetigkeit == "Varroabehandlung") {
                var showFullscreenPic by remember { mutableStateOf(false) }
                var bmp by remember { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(hasPicture, picRefreshKey) {
                    bmp = if (hasPicture) loadImage(picPictureUrl) else null
                }

                if (showFullscreenPic && bmp != null) {
                    ZoomableFullscreenImageDialog(bitmap = bmp!!, onDismiss = { showFullscreenPic = false })
                }

                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Foto", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Box(
                            Modifier.fillMaxWidth().height(160.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { if (bmp != null) showFullscreenPic = true else showPicUpload = true }
                        ) {
                            if (bmp != null) {
                                Image(bmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                // Kamera-Icon-Overlay zum Ersetzen/Löschen – Tap auf das Foto
                                // selbst öffnet stattdessen die zoombare Vollbildansicht.
                                Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                    .clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                                    .clickable { showPicUpload = true }
                                    .padding(6.dp)) {
                                    Icon(Icons.Default.PhotoCamera, "Foto ändern", Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.AddAPhoto, null, Modifier.size(32.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("Foto hinzufügen", style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/**
 * Vollbildansicht mit Pinch-to-Zoom (1x–5x) und Verschieben im gezoomten Zustand.
 * Doppeltipp zoomt rein/raus. Genutzt z.B. um Details wie eine Chargennummer auf
 * einem Foto besser lesbar zu machen.
 */
@Composable
private fun ZoomableFullscreenImageDialog(bitmap: ImageBitmap, onDismiss: () -> Unit) {
    var scale  by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties       = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = newScale
                        offset = if (newScale <= 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero }
                        else scale = 2.5f
                    })
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap             = bitmap,
                contentDescription = null,
                contentScale       = ContentScale.Fit,
                modifier           = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(
                        scaleX       = scale,
                        scaleY       = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
            IconButton(
                onClick  = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            ) {
                Icon(Icons.Default.Close, "Schließen", tint = Color.White)
            }
        }
    }
}

// ─── Formulare ────────────────────────────────────────────────────────────────

private data class StandFormData(
    val bezeichnung: String = "", val street: String = "",
    val streetNumber: String = "", val zipCode: String = "", val city: String = "",
)

@Composable
private fun StandFormDialog(
    initial: StandFormData = StandFormData(),
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit,
    onSaveLocation: (() -> Unit)? = null,
) {
    var bez by remember { mutableStateOf(initial.bezeichnung) }
    var str by remember { mutableStateOf(initial.street) }
    var nr  by remember { mutableStateOf(initial.streetNumber) }
    var plz by remember { mutableStateOf(initial.zipCode) }
    var cty by remember { mutableStateOf(initial.city) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.bezeichnung.isBlank()) "Neuer Stand" else "Stand bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(bez, { bez = it }, label = { Text("Bezeichnung *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(str, { str = it }, label = { Text("Straße") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(nr,  { nr  = it }, label = { Text("Nr.") }, modifier = Modifier.weight(0.35f), singleLine = true)
                    OutlinedTextField(plz, { plz = it }, label = { Text("PLZ") }, modifier = Modifier.weight(0.35f), singleLine = true)
                    OutlinedTextField(cty, { cty = it }, label = { Text("Ort") }, modifier = Modifier.weight(0.65f), singleLine = true)
                }
                if (onSaveLocation != null) {
                    OutlinedButton(
                        onClick = onSaveLocation,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.MyLocation, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Aktuellen Standort speichern")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (bez.isNotBlank()) onSave(bez, str, nr, plz, cty) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// Neuer Stock — Felder aus /index.php/bienenstock/new/{standId}
@Composable
private fun StockNewDialog(
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    var color             by remember { mutableStateOf("gelb") }
    var art               by remember { mutableStateOf(STOCK_ARTEN[0]) }
    var rasse             by remember { mutableStateOf(RASSEN[0]) }
    var begattung         by remember { mutableStateOf(BEGATTUNG[0]) }
    var hinweise          by remember { mutableStateOf("") }
    var gefangenerSchwarm by remember { mutableStateOf(false) }
    var createDate        by remember { mutableStateOf(LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neuer Bienenstock") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Königin-Farbe", style = MaterialTheme.typography.labelMedium)
                QueenColorPicker(QUEEN_COLORS, color) { color = it }
                SimpleDropdown("Art",          STOCK_ARTEN, art)       { art      = it }
                SimpleDropdown("Rasse",        RASSEN,      rasse)     { rasse    = it }
                SimpleDropdown("Begattungsart",BEGATTUNG,   begattung) { begattung= it }
                OutlinedTextField(hinweise,   { hinweise   = it }, label = { Text("Hinweise") },  modifier = Modifier.fillMaxWidth(), maxLines = 3)
                OutlinedTextField(createDate, { createDate = it }, label = { Text("Datum (TT.MM.JJJJ)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                HorizontalDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { gefangenerSchwarm = !gefangenerSchwarm },
                ) {
                    Checkbox(checked = gefangenerSchwarm, onCheckedChange = { gefangenerSchwarm = it })
                    Column {
                        Text("Gefangener Schwarm", style = MaterialTheme.typography.bodyMedium)
                        Text("Es handelt sich um einen gefangenen Schwarm",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            onSave(mapOf("color" to color, "art" to art, "rasse" to rasse,
                "begattungsart" to begattung, "hinweise" to hinweise, "createDate" to createDate,
                "gefangenerSchwarm" to if (gefangenerSchwarm) "1" else "0"))
        }) { Text("Anlegen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

private data class StockEditData(
    val color: String = "gelb", val art: String = "", val rasse: String = "",
    val begattungsart: String = "", val hinweise: String = "",
)

// Stock bearbeiten — zusätzlich "weisellos" Farboption
@Composable
private fun StockEditDialog(
    initial: StockEditData,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    var color     by remember { mutableStateOf(initial.color) }
    var art       by remember { mutableStateOf(initial.art) }
    var rasse     by remember { mutableStateOf(initial.rasse) }
    var begattung by remember { mutableStateOf(initial.begattungsart) }
    var hinweise  by remember { mutableStateOf(initial.hinweise) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stock bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Königin-Farbe", style = MaterialTheme.typography.labelMedium)
                QueenColorPicker(QUEEN_COLORS_EDIT, color) { color = it }
                SimpleDropdown("Art",          STOCK_ARTEN, art)       { art      = it }
                SimpleDropdown("Rasse",        RASSEN,      rasse)     { rasse    = it }
                SimpleDropdown("Begattungsart",BEGATTUNG,   begattung) { begattung= it }
                OutlinedTextField(hinweise, { hinweise = it }, label = { Text("Hinweise") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
            }
        },
        confirmButton = { TextButton(onClick = {
            onSave(mapOf("color" to color, "art" to art, "rasse" to rasse,
                "begattungsart" to begattung, "hinweise" to hinweise))
        }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun QueenColorPicker(colors: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEach { c ->
            val isSelected = c == selected
            Box(
                Modifier.size(32.dp).clip(CircleShape)
                    .background(queenColor(c))
                    .then(if (isSelected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp),
                    tint = if (c == "gelb" || c == "weiss") Color.Black else Color.White)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BuchEntryDialog(
    taetigkeit: String,
    standId: Int = 0,
    stockId: Int = 0,
    initial: BuchEntry? = null,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    val today = LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    var datum     by remember { mutableStateOf(initial?.datum ?: today) }
    var showDatePicker by remember { mutableStateOf(false) }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = run {
            try {
                val fmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
                val ld  = LocalDate.parse(datum, fmt)
                ld.toPickerMillis()
            } catch (_: Exception) { System.currentTimeMillis() }
        }
    )

    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { ms ->
                        val ld = localDateFromPickerMillis(ms)
                        datum = ld.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Abbrechen") } },
        ) { DatePicker(state = datePickerState) }
    }
    var bemerkung by remember { mutableStateOf(initial?.bemerkung ?: "") }

    var gesehen      by remember { mutableStateOf(initial?.gesehen      ?: "") }
    var volksstaerke by remember { mutableStateOf(initial?.volksstaerke ?: "") }
    var wabensitz    by remember { mutableStateOf(initial?.wabensitz    ?: "") }
    var sanftmut     by remember { mutableStateOf(initial?.sanftmut     ?: "") }
    var brut         by remember { mutableStateOf(initial?.brut         ?: "") }
    var bienen       by remember { mutableStateOf(initial?.bienen       ?: "") }
    // Aufgabe
    var aufgabeAktiv by remember { mutableStateOf(false) }
    var aufgabeTodo  by remember { mutableStateOf("") }
    var aufgabePrio  by remember { mutableStateOf("normal") }
    var aufgabeDatum by remember { mutableStateOf(today) }
    val scope        = rememberCoroutineScope()
    var mittelwaende by remember { mutableStateOf(initial?.mittelwaende?.toFloat() ?: 0f) }
    var brutwaben    by remember { mutableStateOf(initial?.brutwaben?.toFloat()    ?: 0f) }
    var futterwaben  by remember { mutableStateOf(initial?.futterwaben?.toFloat()  ?: 0f) }
    var ausgebWaben  by remember { mutableStateOf(initial?.ausgebWaben?.toFloat()  ?: 0f) }
    var gewicht      by remember { mutableStateOf(initial?.beutengewicht ?: "") }
    var drohnen      by remember { mutableStateOf(initial?.drohnenbrutgesch ?: false) }

    var futterart by remember { mutableStateOf(initial?.futterart ?: "Zucker (3:2)") }
    var menge     by remember { mutableStateOf(initial?.menge     ?: "") }
    var einheit   by remember { mutableStateOf(initial?.einheit   ?: "Liter") }

    var methode   by remember { mutableStateOf(initial?.methode          ?: "Windelbrett") }
    var anzahlV   by remember { mutableStateOf(initial?.anzahlVarroa     ?: "0") }
    var kontrollt by remember { mutableStateOf(initial?.anzahlKontrolltage ?: "1") }

    var mittel     by remember { mutableStateOf(initial?.behandlungsmittel  ?: "Oxalsäure") }
    var behandMeth by remember { mutableStateOf(initial?.behandlungsmethode ?: "Träufelverfahren") }
    var charge     by remember { mutableStateOf(initial?.chargennummer     ?: "") }

    var erntemenge   by remember { mutableStateOf(initial?.menge        ?: "") }
    var wassergehalt by remember { mutableStateOf(initial?.wassergehalt ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(taetigkeit.replace("Fuetterung","Fütterung")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().clickable { showDatePicker = true }) {
                    OutlinedTextField(
                        value = datum,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Datum") },
                        trailingIcon = { Icon(Icons.Default.CalendarMonth, "Datum wählen") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = false,
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor = MaterialTheme.colorScheme.outline,
                            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
                when (taetigkeit) {
                    "Durchschau" -> {
                        SimpleDropdown("Königin gesehen", listOf("ja","nein"), gesehen) { gesehen = it }
                        SimpleDropdown("Volksstärke", listOf("sehr schwach","schwach","normal","stark","sehr stark"), volksstaerke) { volksstaerke = it }
                        SimpleDropdown("Wabensitz", listOf(
                            "ruhig, kein Schutz/Rauch notwendig",
                            "sanft, kein Schutz, wenig Rauch notwendig, keine Stiche",
                            "Bienen laufen auf der Wabe, viel Rauch / Schutz notwendig",
                            "Bienen laufen von der Wabe/aus dem offenen Stock, viel Rauch/Schutz notwendig",
                        ), wabensitz) { wabensitz = it }
                        SimpleDropdown("Sanftmut", listOf("sanftmuetig","friedlich","neutral","kontrontativ","aggresiv"), sanftmut) { sanftmut = it }
                        SimpleDropdown("Brut", listOf(
                            "keine Brut","kaum Brut","Brut in allen Stadien","viel Brut, mehrere Waben","sehr viel Brut"
                        ), brut) { brut = it }
                        SimpleDropdown("Bienen", listOf(
                            "wenig Bienen","normale Volksstärke","starkes Volk","sehr starkes Volk"
                        ), bienen) { bienen = it }
                        WabenSlider("Mittelwände",      mittelwaende) { mittelwaende = it }
                        WabenSlider("Brutwaben",        brutwaben)   { brutwaben    = it }
                        WabenSlider("Futterwaben",      futterwaben) { futterwaben  = it }
                        WabenSlider("ausgebaute Waben", ausgebWaben) { ausgebWaben  = it }
                        OutlinedTextField(gewicht, { gewicht = it }, label = { Text("Gewicht (kg)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(drohnen, { drohnen = it }); Text("Drohnenbrut geschnitten")
                        }
                        HorizontalDivider()
                        // Neue Aufgabe anlegen
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(aufgabeAktiv, { aufgabeAktiv = it })
                            Text("Zusätzlich neue Aufgabe anlegen", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (aufgabeAktiv) {
                            OutlinedTextField(aufgabeTodo, { aufgabeTodo = it },
                                label = { Text("Aufgabenbeschreibung") },
                                modifier = Modifier.fillMaxWidth(), maxLines = 3)
                            SimpleDropdown("Priorität", listOf("gering","normal","hoch"), aufgabePrio) { aufgabePrio = it }
                            OutlinedTextField(aufgabeDatum, { aufgabeDatum = it },
                                label = { Text("Fälligkeitsdatum (TT.MM.JJJJ)") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                        }
                    }
                    "Fuetterung" -> {
                        SimpleDropdown("Futterart", listOf("Eiweißfutterteig","Zucker (3:2)","Zucker (1:1)","Futtersirup","Futterteig","Honig aus eigener Produktion"), futterart) { futterart = it }
                        OutlinedTextField(menge, { menge = it }, label = { Text("Menge") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                        SimpleDropdown("Einheit", listOf("Cubitainer","kg","Liter","Stück"), einheit) { einheit = it }
                    }
                    "Varroakontrolle" -> {
                        SimpleDropdown("Methode", listOf("Windelbrett","Alkohol-Waschung","Puderzucker","Sonstiges"), methode) { methode = it }
                        OutlinedTextField(anzahlV,   { anzahlV   = it }, label = { Text("Anzahl Varroen") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(kontrollt, { kontrollt = it }, label = { Text("Kontrolltage") },   modifier = Modifier.fillMaxWidth(), singleLine = true)
                    }
                    "Varroabehandlung" -> {
                        SimpleDropdown("Behandlungsmittel", listOf("Oxalsäure","Ameisensäure","Thymol","Apiguard","Sonstiges"), mittel) { mittel = it }
                        SimpleDropdown("Methode", listOf("Träufelverfahren","Sprühen","Verdampfen","Verdunsten","Schwammtuch","Sonstiges"), behandMeth) { behandMeth = it }
                        OutlinedTextField(charge, { charge = it }, label = { Text("Chargennummer") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    }
                    "Honigernte" -> {
                        OutlinedTextField(
                            value = erntemenge,
                            onValueChange = { erntemenge = it.replace(",", ".") },
                            label = { Text("Menge (kg)") },
                            placeholder = { Text("z. B. 12,5") },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                            visualTransformation = androidx.compose.ui.text.input.VisualTransformation { text ->
                                val replaced = text.text.replace(".", ",")
                                androidx.compose.ui.text.input.TransformedText(
                                    androidx.compose.ui.text.AnnotatedString(replaced),
                                    object : androidx.compose.ui.text.input.OffsetMapping {
                                        override fun originalToTransformed(offset: Int) = offset.coerceAtMost(replaced.length)
                                        override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(text.text.length)
                                    }
                                )
                            },
                        )
                        OutlinedTextField(
                            value = wassergehalt,
                            onValueChange = { wassergehalt = it.replace(",", ".") },
                            label = { Text("Wassergehalt (%)") },
                            placeholder = { Text("z. B. 17,5") },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                            visualTransformation = androidx.compose.ui.text.input.VisualTransformation { text ->
                                val replaced = text.text.replace(".", ",")
                                androidx.compose.ui.text.input.TransformedText(
                                    androidx.compose.ui.text.AnnotatedString(replaced),
                                    object : androidx.compose.ui.text.input.OffsetMapping {
                                        override fun originalToTransformed(offset: Int) = offset.coerceAtMost(replaced.length)
                                        override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(text.text.length)
                                    }
                                )
                            },
                        )
                    }
                }
                OutlinedTextField(bemerkung, { bemerkung = it }, label = { Text("Bemerkung") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val params = mutableMapOf("taetigkeit" to taetigkeit, "datum" to datum, "bemerkung" to bemerkung)
                when (taetigkeit) {
                    "Durchschau"       -> params.putAll(mapOf(
                        "gesehen" to gesehen, "volksstaerke" to volksstaerke,
                        "wabensitz" to wabensitz, "sanftmut" to sanftmut,
                        "brut" to brut, "bienen" to bienen,
                        "mittelwaende" to mittelwaende.toInt().toString(),
                        "brutwaben" to brutwaben.toInt().toString(),
                        "futterwaben" to futterwaben.toInt().toString(),
                        "ausgebWaben" to ausgebWaben.toInt().toString(),
                        "beutengewicht" to gewicht,
                        "drohnenbrutgesch" to if (drohnen) "1" else "0",
                    ))
                    "Fuetterung"       -> params.putAll(mapOf("futterart" to futterart, "menge" to menge.replace(",", "."), "einheit" to einheit))
                    "Varroakontrolle"  -> params.putAll(mapOf("methode" to methode, "anzahlVarroa" to anzahlV, "anzahlKontrolltage" to kontrollt))
                    "Varroabehandlung" -> params.putAll(mapOf("behandlungsmittel" to mittel, "behandlungsmethode" to behandMeth, "chargennummer" to charge))
                    "Honigernte"       -> params.putAll(mapOf("menge" to erntemenge.replace(",", "."), "wassergehalt" to wassergehalt.replace(",", ".")))
                }
                if (aufgabeAktiv && aufgabeTodo.isNotBlank() && standId > 0) {
                    scope.launch {
                        bsePost("/smh-app/aufgabe/neu/$standId/$stockId", mapOf(
                            "todo" to aufgabeTodo, "prio" to aufgabePrio, "datum" to isoFromDeDate(aufgabeDatum)
                        ))
                    }
                }
                onSave(params)
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ─── Bild-Upload Dialog ───────────────────────────────────────────────────────

private suspend fun uploadPictureBytes(bytes: ByteArray, fileName: String, mimeType: String, uploadPath: String): Boolean =
    try {
        val resp = SmhApi.postMultipart(
            url       = "https://www.sags-mit-honig.de/index.php$uploadPath",
            fields    = emptyMap(),
            fileField = "picture[]",
            fileName  = fileName,
            mimeType  = mimeType,
            fileBytes = bytes,
            timeoutMs = 30_000,
        )
        Log.d("PicUpload", "HTTP ${resp.code} | $uploadPath")
        resp.code in 200..399
    } catch (e: Exception) {
        Log.e("PicUpload", "Exception: ${e.message}", e)
        false
    }

private suspend fun uploadPicture(bearbeitung: de.sags_mit_honig.app.ui.components.BildBearbeitung, image: PickedImage, uploadPath: String): Boolean {
    val prepared = withContext(Dispatchers.Default) { bearbeitung.anwenden(image) }
    val name = prepared.fileName.ifBlank { "picture.jpg" }
    return uploadPictureBytes(prepared.bytes, name, prepared.mimeType, uploadPath)
}

@Composable
private fun PictureUploadDialog(
    title: String,
    uploadPath: String,
    selected: PickedImage?,
    existingImageUrl: String? = null,
    onPickGallery: () -> Unit,
    onPickCamera: () -> Unit,
    onDismiss: () -> Unit,
    onUploaded: () -> Unit,
    onDelete: (suspend () -> Boolean)? = null,
    formate: List<de.sags_mit_honig.app.ui.components.Bildformat> = de.sags_mit_honig.app.ui.components.Bildformate.KARTE,
) {
    val context    = LocalContext.current
    val scope      = rememberCoroutineScope()
    var uploading  by remember { mutableStateOf(false) }
    var deleting   by remember { mutableStateOf(false) }
    var error      by remember { mutableStateOf<String?>(null) }
    val bearbeitung = de.sags_mit_honig.app.ui.components.rememberBildBearbeitung(formate)
    // existingBytes: geladenes Originalbild zum Drehen/Zuschneiden ohne neues Bild
    var existingBytes by remember { mutableStateOf<ByteArray?>(null) }

    // Bestehendes Bild laden wenn kein neues ausgewählt
    LaunchedEffect(existingImageUrl) {
        if (existingImageUrl != null && selected == null) {
            withContext(Dispatchers.IO) {
                try {
                    val bytes = bseConn(existingImageUrl).let { c ->
                        val b = c.inputStream.readBytes(); c.disconnect(); b
                    }
                    existingBytes = bytes
                } catch (_: Exception) {}
            }
        }
    }

    // Neu ausgewähltes Bild überschreibt Vorschau
    LaunchedEffect(selected) {
        if (selected != null) {
            bearbeitung.neuesBild()
            existingBytes = null
        }
    }

    AlertDialog(
        onDismissRequest = { if (!uploading && !deleting) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickGallery, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Photo, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Galerie")
                    }
                    OutlinedButton(onClick = onPickCamera, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kamera")
                    }
                }
                (selected?.bytes ?: existingBytes)?.let { bytes ->
                    de.sags_mit_honig.app.ui.components.BildEditor(bytes, bearbeitung, hoehe = 220.dp)
                    if (onDelete != null && existingImageUrl != null && selected == null) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    deleting = true; error = null
                                    val ok = onDelete()
                                    deleting = false
                                    // Bewusst onDismiss statt onUploaded: onUploaded() würde beim
                                    // Aufrufer u.U. "Bild vorhanden" setzen – hier ist das Gegenteil
                                    // der Fall. Der Aufrufer aktualisiert seinen "hasPicture"-Status
                                    // selbst innerhalb der onDelete-Lambda.
                                    if (ok) onDismiss() else error = "Löschen fehlgeschlagen"
                                }
                            },
                            enabled = !deleting && !uploading,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            if (deleting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            else {
                                Icon(Icons.Default.Delete, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Foto löschen")
                            }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            val canUpload = (selected != null || (existingBytes != null && bearbeitung.geaendert)) && !uploading && !deleting
            Button(
                enabled = canUpload,
                onClick = {
                    scope.launch {
                        uploading = true; error = null
                        val ok = when {
                            selected != null ->
                                uploadPicture(bearbeitung, selected, uploadPath)
                            existingBytes != null && bearbeitung.geaendert ->
                                uploadEditedBytes(bearbeitung, existingBytes!!, uploadPath)
                            else -> false
                        }
                        uploading = false
                        if (ok) onUploaded() else error = "Upload fehlgeschlagen"
                    }
                }
            ) {
                if (uploading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (selected != null) "Hochladen" else "Speichern")
            }
        },
        dismissButton = { TextButton(onClick = { if (!uploading && !deleting) onDismiss() }, enabled = !uploading && !deleting) { Text("Abbrechen") } },
    )
}

private suspend fun uploadEditedBytes(bearbeitung: de.sags_mit_honig.app.ui.components.BildBearbeitung, bytes: ByteArray, uploadPath: String): Boolean {
    val edited = withContext(Dispatchers.Default) { bearbeitung.anwenden(bytes) }
    return uploadPictureBytes(edited, "bearbeitet.jpg", "image/jpeg", uploadPath)
}

@Composable
private fun WabenSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    val v = value.toInt()
    val color = when {
        v > 0 -> MaterialTheme.colorScheme.primary
        v < 0 -> MaterialTheme.colorScheme.error
        else  -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = if (v > 0) "+$v" else v.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = color,
            )
        }
        Slider(
            value = value,
            onValueChange = { onChange(round(it).toFloat()) },
            valueRange = -10f..10f,
            steps = 19,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleDropdown(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected.ifBlank { label }, onValueChange = {}, readOnly = true,
            label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(), singleLine = true,
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(opt) }, onClick = { onSelect(opt); expanded = false })
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, modifier = modifier, singleLine = true)
}

@Composable
private fun MoveStockDialog(
    standId: Int, stockId: Int,
    onDismiss: () -> Unit,
    onMoved: () -> Unit,
    onError: (String) -> Unit,
) {
    var staende  by remember { mutableStateOf<List<Stand>>(emptyList()) }
    var selected by remember { mutableStateOf<Stand?>(null) }
    var loading  by remember { mutableStateOf(true) }
    val scope    = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try { staende = fetchStaende().filter { it.standId != standId } } catch (_: Exception) {}
        loading = false
        if (staende.isNotEmpty()) selected = staende.first()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stock umziehen") },
        text = {
            if (loading) {
                CircularProgressIndicator()
            } else if (staende.isEmpty()) {
                Text("Kein anderer Bienenstand vorhanden.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zielstand auswählen:")
                    SimpleDropdown(
                        label   = "Bienenstand",
                        options = staende.map { it.bezeichnung },
                        selected = selected?.bezeichnung ?: "",
                        onSelect = { name -> selected = staende.firstOrNull { it.bezeichnung == name } },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected != null && !loading,
                onClick = {
                    val target = selected ?: return@TextButton
                    scope.launch {
                        val r = bsePost("/smh-app/bienenstock/move/$standId/$stockId",
                            mapOf("newStandId" to target.standId.toString()))
                        if (r.optBoolean("success")) onMoved()
                        else onError("Fehler beim Umziehen")
                    }
                }
            ) { Text("Umziehen") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        },
    )
}

// ─── Völkerverlust-Erfassung ──────────────────────────────────────────────────

private val VERLUSTGRUENDE = listOf(
    "Varroa / Varroose",
    "Verhungert",
    "Weisellosigkeit",
    "Faulbrut (AFB)",
    "Kälteschaden",
    "Vergiftung",
    "Räuberei",
    "Unbekannt",
    "Sonstiges",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoelkerverlustDialog(
    stockId: Int,
    standId: Int,
    rasse: String,
    art: String,
    onDismiss: () -> Unit,
    onConfirm: (saison: String, grund: String, bemerkung: String) -> Unit,
) {
    // Wintersaison automatisch bestimmen: Oktober–März = laufende Saison endet im Frühjahr
    val currentYear = LocalDate.now().year
    val currentMonth = LocalDate.now().monthValue
    val saisonDefault = if (currentMonth >= 10) "$currentYear/${currentYear + 1}"
                        else "${currentYear - 1}/$currentYear"

    // Letzte 5 Saisons als Auswahloptionen
    val saisonOptionen = (0..4).map {
        val start = currentYear - it
        "$start/${start + 1}"
    }

    var saison    by remember { mutableStateOf(saisonDefault) }
    var grund     by remember { mutableStateOf(VERLUSTGRUENDE[0]) }
    var bemerkung by remember { mutableStateOf("") }
    var grundError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Winterverlust erfassen") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Info-Zeile
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Hive, null, Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Column {
                            Text("Stock $stockId", style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer)
                            if (rasse.isNotBlank() || art.isNotBlank())
                                Text("${rasse.ifBlank { "" }}${if (rasse.isNotBlank() && art.isNotBlank()) " · " else ""}${art.ifBlank { "" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f))
                        }
                    }
                }

                SimpleDropdown(
                    label    = "Wintersaison *",
                    options  = saisonOptionen,
                    selected = saison,
                    onSelect = { saison = it },
                )

                SimpleDropdown(
                    label    = "Verlustgrund *",
                    options  = VERLUSTGRUENDE,
                    selected = grund,
                    onSelect = { grund = it; grundError = false },
                )
                if (grundError) Text("Bitte einen Verlustgrund angeben.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

                OutlinedTextField(
                    value         = bemerkung,
                    onValueChange = { bemerkung = it },
                    label         = { Text("Bemerkung (optional)") },
                    modifier      = Modifier.fillMaxWidth(),
                    maxLines      = 3,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (grund.isBlank()) { grundError = true; return@TextButton }
                onConfirm(saison, grund, bemerkung)
            }) { Text("Verlust speichern & Stock auflösen", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        },
    )
}

@Composable
private fun WinterfutterConfigDialog(
    onDismiss: () -> Unit,
    onSave: (mengeKg: Float, literFaktor: Float) -> Unit,
) {
    var mengeKgStr     by remember { mutableStateOf(
        WinterfutterState.zielKg.let { if (it == 0f) "" else "%.1f".format(it).replace('.', ',') }
    ) }
    var literFaktorStr by remember { mutableStateOf(
        "%.2f".format(WinterfutterState.literFaktor).replace('.', ',')
    ) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Winterfutter-Konfiguration") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value         = mengeKgStr,
                    onValueChange = { mengeKgStr = it },
                    label         = { Text("Fütterungsmenge Winterfutter (kg pro Volk)") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                    ),
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value         = literFaktorStr,
                    onValueChange = { literFaktorStr = it },
                    label         = { Text("kg pro Liter (z.B. 1,30 für 2:1-Sirup)") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                    ),
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val kg     = mengeKgStr.replace(',', '.').toFloatOrNull() ?: 0f
                val faktor = literFaktorStr.replace(',', '.').toFloatOrNull() ?: 1.3f
                onSave(kg, faktor)
            }) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        },
    )
}
