package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// Öffentlicher Veranstaltungskalender im Shop-Menü: listet alle live/öffentlichen
// Veranstaltungen aller Bezirksverbände. Kostenlose Termine werden direkt angemeldet,
// kostenpflichtige laufen über den normalen Warenkorb/Checkout (siehe bvb.veranstaltung.php
// und der products.eventId-Hook in createOrder()).

private data class PublicVeranstaltung(
    val id: Int,
    val bezirk: String,
    val titel: String,
    val beschreibung: String,
    val vonDatum: LocalDate,
    val vonUhrzeit: String?,
    val bisUhrzeit: String?,
    val ortName: String,
    val ortAdresse: String,
    val preisCent: Int,
    val productId: Int?,
    val meineAnmeldung: String?,
    val maxTeilnehmer: Int?,
    val frei: Int?,
    val ausgebucht: Boolean,
)

private val pvDateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private fun pvCookies() = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private suspend fun loadPublicVeranstaltungen(): Pair<List<PublicVeranstaltung>, String?> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/veranstaltungen").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000; setRequestProperty("Cookie", pvCookies()) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val j   = JSONObject(raw)
        val err = if (!j.isNull("error")) j.optString("error") else null
        if (err != null) return@withContext Pair(emptyList(), err)
        val arr  = j.optJSONArray("events") ?: return@withContext Pair(emptyList(), null)
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            PublicVeranstaltung(
                id             = o.optInt("id"),
                bezirk         = o.optString("bezirk"),
                titel          = o.optString("titel"),
                beschreibung   = o.optString("beschreibung"),
                vonDatum       = LocalDate.parse(o.optString("vonDatum"), pvDateFmt),
                vonUhrzeit     = if (o.isNull("vonUhrzeit")) null else o.optString("vonUhrzeit").ifBlank { null },
                bisUhrzeit     = if (o.isNull("bisUhrzeit")) null else o.optString("bisUhrzeit").ifBlank { null },
                ortName        = o.optString("ortName"),
                ortAdresse     = o.optString("ortAdresse"),
                preisCent      = o.optInt("preisCent"),
                productId      = if (o.isNull("productId")) null else o.optInt("productId"),
                meineAnmeldung = if (o.isNull("meineAnmeldung")) null else o.optString("meineAnmeldung").ifBlank { null },
                maxTeilnehmer  = if (o.isNull("maxTeilnehmer")) null else o.optInt("maxTeilnehmer"),
                frei           = if (o.isNull("frei")) null else o.optInt("frei"),
                ausgebucht     = o.optBoolean("ausgebucht"),
            )
        }
        Pair(list, null)
    } catch (e: Exception) { Pair(emptyList(), e.message ?: "Fehler") }
}

private suspend fun anmeldenKostenlos(eventId: Int): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    try {
        val body = """{"eventId":$eventId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/veranstaltung/anmelden").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", pvCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val jr = JSONObject(raw)
        Pair(jr.optBoolean("success", false), if (!jr.isNull("error")) jr.optString("error") else null)
    } catch (e: Exception) { Pair(false, e.message) }
}

private suspend fun addVeranstaltungToCart(productId: Int): Pair<AddToCartResult, String?> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/cart/add/${productId}_3").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            setRequestProperty("Cookie", pvCookies())
        }
        val code     = conn.responseCode
        val location = conn.getHeaderField("Location") ?: ""
        conn.disconnect()
        when {
            location.contains("ausgebucht") -> Pair(AddToCartResult.ERROR, "Diese Veranstaltung ist bereits ausgebucht.")
            code in 200..399 && !location.contains("login") -> Pair(AddToCartResult.SUCCESS, null)
            location.contains("login") -> Pair(AddToCartResult.NOT_LOGGED_IN, null)
            else -> Pair(AddToCartResult.ERROR, null)
        }
    } catch (_: Exception) { Pair(AddToCartResult.ERROR, null) }
}

private fun pvFormatDatum(d: LocalDate): String {
    val day = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN)
    return "$day, ${d.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
}

private fun pvFormatZeit(von: String?, bis: String?): String? {
    if (von.isNullOrBlank()) return null
    return if (!bis.isNullOrBlank()) "$von – $bis Uhr" else "$von Uhr"
}

private sealed interface PvNav {
    object List : PvNav
    data class Detail(val event: PublicVeranstaltung) : PvNav
}

@Composable
fun VeranstaltungskalenderScreen(
    onBack: () -> Unit,
    onLoginRequired: (() -> Unit)? = null,
    onNavigateToCart: () -> Unit = {},
) {
    var nav       by remember { mutableStateOf<PvNav>(PvNav.List) }
    var reloadKey by remember { mutableStateOf(0) }

    when (val n = nav) {
        is PvNav.List -> VeranstaltungskalenderListScreen(
            onBack = onBack, onOpen = { nav = PvNav.Detail(it) }, reloadKey = reloadKey,
            onLoginRequired = onLoginRequired,
        )
        is PvNav.Detail -> VeranstaltungskalenderDetailScreen(
            event            = n.event,
            onBack           = { nav = PvNav.List },
            onLoginRequired  = onLoginRequired,
            onNavigateToCart = onNavigateToCart,
            onAngemeldet     = { reloadKey++ },
        )
    }
}

@Composable
private fun VeranstaltungskalenderListScreen(
    onBack: () -> Unit, onOpen: (PublicVeranstaltung) -> Unit, reloadKey: Int,
    onLoginRequired: (() -> Unit)? = null,
) {
    var events   by remember { mutableStateOf<List<PublicVeranstaltung>>(emptyList()) }
    var loading  by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showLoginDialog by remember { mutableStateOf(false) }

    LaunchedEffect(reloadKey) {
        loading = true
        val (list, err) = loadPublicVeranstaltungen()
        // Ohne Anmeldung: Dialog wie bei „Meine Bestellungen“ statt der rohen Servermeldung
        if (err.equals("nicht eingeloggt", ignoreCase = true)) { showLoginDialog = true; errorMsg = null }
        else errorMsg = err
        events = list; loading = false
    }

    if (showLoginDialog) {
        AlertDialog(
            onDismissRequest = { showLoginDialog = false; onBack() },
            title = { Text("Anmeldung erforderlich") },
            text  = {
                Text("Um den Veranstaltungskalender zu sehen und dich zu Veranstaltungen anzumelden, musst du dich anmelden oder ein neues Konto erstellen.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showLoginDialog = false
                    onLoginRequired?.invoke() ?: onBack()
                }) { Text("Anmelden") }
            },
            dismissButton = {
                TextButton(onClick = { showLoginDialog = false; onBack() }) { Text("Abbrechen") }
            },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Veranstaltungskalender", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            errorMsg?.let {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (showLoginDialog) {
                // Ohne Anmeldung nichts anzeigen, der Dialog erklärt es
            } else if (!loading && events.isEmpty() && errorMsg == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Event, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Aktuell sind keine Veranstaltungen ausgeschrieben.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(events, key = { it.id }) { ev ->
                        VeranstaltungskalenderItem(ev, onClick = { onOpen(ev) })
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun VeranstaltungskalenderItem(ev: PublicVeranstaltung, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(width = 48.dp, height = 52.dp),
        ) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(ev.vonDatum.dayOfMonth.toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(ev.vonDatum.month.getDisplayName(TextStyle.SHORT, Locale.GERMAN), fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ev.titel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (ev.ortName.isNotBlank()) {
                Text(ev.ortName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (ev.meineAnmeldung != null) "Angemeldet"
                else if (ev.ausgebucht) "Bereits ausgebucht"
                else if (ev.preisCent > 0) "%.2f €".format(ev.preisCent / 100.0)
                else "Kostenlos",
                style = MaterialTheme.typography.labelSmall,
                color = if (ev.ausgebucht && ev.meineAnmeldung == null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary,
            )
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun VeranstaltungskalenderDetailScreen(
    event: PublicVeranstaltung,
    onBack: () -> Unit,
    onLoginRequired: (() -> Unit)?,
    onNavigateToCart: () -> Unit,
    onAngemeldet: () -> Unit,
) {
    val scope     = rememberCoroutineScope()
    var busy      by remember { mutableStateOf(false) }
    var resultMsg by remember { mutableStateOf<String?>(null) }
    var angemeldet by remember { mutableStateOf(event.meineAnmeldung != null) }

    Scaffold(
        topBar = { SmhTopBar(title = "Veranstaltung", canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(event.titel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CalendarToday, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(pvFormatDatum(event.vonDatum), style = MaterialTheme.typography.bodyMedium)
                    }
                    pvFormatZeit(event.vonUhrzeit, event.bisUhrzeit)?.let { zeit ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Schedule, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(zeit, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (event.beschreibung.isNotBlank()) {
                        HorizontalDivider()
                        Text(event.beschreibung, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (event.ortName.isNotBlank() || event.ortAdresse.isNotBlank()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ort", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.LocationOn, null, tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp).padding(top = 2.dp))
                            Column {
                                if (event.ortName.isNotBlank()) Text(event.ortName, fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium)
                                if (event.ortAdresse.isNotBlank()) Text(event.ortAdresse,
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (event.preisCent > 0) "Teilnahme: %.2f €".format(event.preisCent / 100.0) else "Teilnahme: kostenlos",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    )
                    if (event.maxTeilnehmer != null) {
                        Text(
                            if (event.ausgebucht) "Bereits ausgebucht"
                            else "Noch ${event.frei ?: 0} von ${event.maxTeilnehmer} Plätzen frei",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (event.ausgebucht) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        angemeldet -> Surface(
                            shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text("Du bist angemeldet.", color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                        event.ausgebucht -> Surface(
                            shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.EventBusy, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                Text("Bereits ausgebucht.", color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                        event.preisCent == 0 -> Button(
                            onClick = {
                                busy = true; resultMsg = null
                                scope.launch {
                                    val (ok, err) = anmeldenKostenlos(event.id)
                                    busy = false
                                    if (ok) { angemeldet = true; onAngemeldet() }
                                    else resultMsg = err ?: "Anmeldung fehlgeschlagen."
                                }
                            },
                            enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else Text("Kostenlos anmelden", fontWeight = FontWeight.SemiBold)
                        }
                        else -> Button(
                            onClick = {
                                val productId = event.productId
                                if (productId == null) { resultMsg = "Diese Veranstaltung kann derzeit nicht gebucht werden."; return@Button }
                                busy = true; resultMsg = null
                                scope.launch {
                                    val (result, msg) = addVeranstaltungToCart(productId)
                                    when (result) {
                                        AddToCartResult.SUCCESS -> { busy = false; onNavigateToCart() }
                                        AddToCartResult.NOT_LOGGED_IN -> { busy = false; onLoginRequired?.invoke() }
                                        AddToCartResult.ERROR, AddToCartResult.AUSSERHALB_LIEFERGEBIET -> { busy = false; resultMsg = msg ?: "Anmeldung fehlgeschlagen." }
                                    }
                                }
                            },
                            enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else {
                                Icon(Icons.Default.HowToReg, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Jetzt anmelden", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    resultMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}
