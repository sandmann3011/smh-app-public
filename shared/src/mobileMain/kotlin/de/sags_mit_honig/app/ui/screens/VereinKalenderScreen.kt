package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.media.PickedFile
import de.sags_mit_honig.shared.media.guessMimeType
import de.sags_mit_honig.shared.media.rememberFileOpener
import de.sags_mit_honig.shared.media.rememberFilePicker
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import de.sags_mit_honig.shared.ui.rememberMapsNavigator
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.encodeURLParameter
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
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
import androidx.compose.ui.window.Dialog
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

// ── Datenmodell ───────────────────────────────────────────────────────────────

private data class KalenderEvent(
    val id: Int,
    val titel: String,
    val beschreibung: String,
    val vonDatum: LocalDate,
    val bisDatum: LocalDate? = null,   // Ende mehrtägiger Termine (null = eintägig)
    val vonUhrzeit: String?,
    val bisUhrzeit: String?,
    val ortName: String,
    val ortAdresse: String,
    val ortLat: Double?,
    val ortLng: Double?,
    val attachmentName: String?,
    val attachmentUrl: String?,
    val anhaenge: List<String> = emptyList(),   // alle Anhänge (Dateinamen)
    val status: String,
    val createdByName: String,
    val canDelete: Boolean,
    val canEdit: Boolean,
    val rsvpJa: Int,
    val rsvpNein: Int,
    val rsvpVielleicht: Int,
    val myRsvp: String?,
)

private data class KalenderLoadResult(
    val events: List<KalenderEvent>,
    val isOvb: Boolean,
    val canCreate: Boolean,
    val berechtigung: String,
    val error: String?,
)

private data class Teilnehmer(
    val name: String,
    val email: String,
    val antwort: String?,
    val updatedAt: String?,
)

// ── Netzwerk ──────────────────────────────────────────────────────────────────

private fun kalCookies() =
    CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
private val kalDateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")

private fun JSONObject.toKalEvent(isOvb: Boolean, canCreate: Boolean, userId: Int = 0): KalenderEvent {
    return KalenderEvent(
        id             = optInt("id"),
        titel          = optString("titel"),
        beschreibung   = optString("beschreibung"),
        vonDatum       = LocalDate.parse(optString("vonDatum"), kalDateFmt),
        bisDatum       = if (isNull("bisDatum")) null else optString("bisDatum").takeIf { it.length == 10 }
            ?.let { LocalDate.parse(it, kalDateFmt) },
        vonUhrzeit     = if (isNull("vonUhrzeit")) null else optString("vonUhrzeit").ifBlank { null },
        bisUhrzeit     = if (isNull("bisUhrzeit")) null else optString("bisUhrzeit").ifBlank { null },
        ortName        = optString("ortName"),
        ortAdresse     = optString("ortAdresse"),
        ortLat         = if (isNull("ortLat")) null else optDouble("ortLat"),
        ortLng         = if (isNull("ortLng")) null else optDouble("ortLng"),
        attachmentName = if (isNull("attachmentName")) null else optString("attachmentName").ifBlank { null },
        attachmentUrl  = if (isNull("attachmentUrl")) null else optString("attachmentUrl").ifBlank { null },
        anhaenge       = optJSONArray("anhaenge")?.let { a -> (0 until a.length()).map { a.getString(it) } }
            ?: listOfNotNull(if (isNull("attachmentName")) null else optString("attachmentName").ifBlank { null }),
        status         = optString("status", "live"),
        createdByName  = optString("createdByName"),
        canDelete      = optBoolean("canDelete"),
        canEdit        = optBoolean("canEdit"),
        rsvpJa         = optInt("rsvpJa"),
        rsvpNein       = optInt("rsvpNein"),
        rsvpVielleicht = optInt("rsvpVielleicht"),
        myRsvp         = if (isNull("myRsvp")) null else optString("myRsvp").ifBlank { null },
    )
}

private suspend fun loadKalenderEvents(
    year: Int, month: Int,
): KalenderLoadResult = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/kalender?year=$year&month=$month")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", kalCookies())
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        if (raw.isBlank()) return@withContext KalenderLoadResult(emptyList(), false, false, "ovb", "Leere Serverantwort")
        val j = JSONObject(raw)
        val err = if (!j.isNull("error")) j.optString("error") else null
        if (err != null) return@withContext KalenderLoadResult(emptyList(), false, false, "ovb", err)
        val isOvb         = j.optBoolean("isOvb", false)
        val canCreate     = j.optBoolean("canCreate", false)
        val berechtigung  = j.optString("berechtigung", "ovb")
        val arr           = j.optJSONArray("events") ?: return@withContext KalenderLoadResult(emptyList(), isOvb, canCreate, berechtigung, null)
        val list          = (0 until arr.length()).map { arr.getJSONObject(it).toKalEvent(isOvb, canCreate) }
        KalenderLoadResult(list, isOvb, canCreate, berechtigung, null)
    } catch (e: Exception) { KalenderLoadResult(emptyList(), false, false, "ovb", e.message ?: "Fehler") }
}

private suspend fun loadKalenderEvent(eventId: Int): KalenderEvent? = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/kalender/event?eventId=$eventId")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", kalCookies())
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        if (raw.isBlank()) return@withContext null
        val j   = JSONObject(raw)
        if (!j.optBoolean("success", false)) return@withContext null
        val isOvb    = j.optBoolean("isOvb", false)
        val canCreate = j.optBoolean("canCreate", false)
        j.optJSONObject("event")?.toKalEvent(isOvb, canCreate)
    } catch (_: Exception) { null }
}

private suspend fun deleteKalenderEvent(eventId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = """{"eventId":$eventId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/kalender/delete").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", kalCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (e: Exception) { false }
}

private suspend fun createKalenderEvent(
    titel: String, beschreibung: String,
    vonDatum: LocalDate, vonUhrzeit: String?, bisUhrzeit: String?,
    ortName: String, ortAdresse: String, ortLat: Double?, ortLng: Double?,
    status: String, bisDatum: LocalDate? = null,
): Pair<Int?, String?> = withContext(Dispatchers.IO) {
    try {
        val j = JSONObject()
            .put("titel", titel).put("beschreibung", beschreibung)
            .put("vonDatum", vonDatum.format(kalDateFmt)).put("status", status)
        // Enddatum nur bei mehrtägigen Terminen; leer = eintägig (auch beim Bearbeiten zurücksetzbar)
        j.put("bisDatum", if (bisDatum != null && bisDatum.isAfter(vonDatum)) bisDatum.format(kalDateFmt) else "")
        if (!vonUhrzeit.isNullOrBlank()) j.put("vonUhrzeit", vonUhrzeit)
        if (!bisUhrzeit.isNullOrBlank()) j.put("bisUhrzeit", bisUhrzeit)
        if (ortName.isNotBlank()) j.put("ortName", ortName)
        if (ortAdresse.isNotBlank()) j.put("ortAdresse", ortAdresse)
        if (ortLat != null) j.put("ortLat", ortLat)
        if (ortLng != null) j.put("ortLng", ortLng)
        val body = j.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/kalender").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", kalCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val jr = JSONObject(raw)
        Pair(if (jr.optBoolean("success", false)) jr.optInt("eventId") else null,
             if (!jr.isNull("error")) jr.optString("error") else null)
    } catch (e: Exception) { Pair(null, e.message) }
}

private suspend fun updateKalenderEvent(
    eventId: Int,
    titel: String, beschreibung: String,
    vonDatum: LocalDate, vonUhrzeit: String?, bisUhrzeit: String?,
    ortName: String, ortAdresse: String, ortLat: Double?, ortLng: Double?,
    status: String, bisDatum: LocalDate? = null,
): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    try {
        val j = JSONObject()
            .put("eventId", eventId)
            .put("titel", titel).put("beschreibung", beschreibung)
            .put("vonDatum", vonDatum.format(kalDateFmt)).put("status", status)
        // Enddatum nur bei mehrtägigen Terminen; leer = eintägig (auch beim Bearbeiten zurücksetzbar)
        j.put("bisDatum", if (bisDatum != null && bisDatum.isAfter(vonDatum)) bisDatum.format(kalDateFmt) else "")
        if (!vonUhrzeit.isNullOrBlank()) j.put("vonUhrzeit", vonUhrzeit)
        if (!bisUhrzeit.isNullOrBlank()) j.put("bisUhrzeit", bisUhrzeit)
        if (ortName.isNotBlank()) j.put("ortName", ortName)
        if (ortAdresse.isNotBlank()) j.put("ortAdresse", ortAdresse)
        if (ortLat != null) j.put("ortLat", ortLat)
        if (ortLng != null) j.put("ortLng", ortLng)
        val body = j.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/kalender/update").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", kalCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val jr = JSONObject(raw)
        Pair(jr.optBoolean("success", false),
             if (!jr.isNull("error")) jr.optString("error") else null)
    } catch (e: Exception) { Pair(false, e.message) }
}

private suspend fun saveKalenderConfig(berechtigung: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().put("berechtigung", berechtigung).toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/kalender/config").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", kalCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

private suspend fun sendRsvp(
    eventId: Int, antwort: String,
): Triple<Int, Int, Int>? = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().put("eventId", eventId).put("antwort", antwort).toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/kalender/rsvp").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", kalCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val jr = JSONObject(raw)
        if (jr.optBoolean("success", false))
            Triple(jr.optInt("rsvpJa"), jr.optInt("rsvpNein"), jr.optInt("rsvpVielleicht"))
        else null
    } catch (e: Exception) { null }
}

private suspend fun sendEinladung(eventId: Int): Pair<Int, String?> = withContext(Dispatchers.IO) {
    try {
        val body = """{"eventId":$eventId}""".toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/kalender/einladung").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 20_000; readTimeout = 20_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", body.size.toString())
            setRequestProperty("Cookie", kalCookies())
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val jr = JSONObject(raw)
        if (jr.optBoolean("success", false)) Pair(jr.optInt("sent"), null)
        else Pair(0, if (!jr.isNull("error")) jr.optString("error") else "Unbekannter Fehler")
    } catch (e: Exception) { Pair(0, e.message) }
}

private suspend fun loadTeilnehmer(eventId: Int): Pair<List<Teilnehmer>, String?> = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/kalender/teilnehmer?eventId=$eventId")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
            setRequestProperty("Cookie", kalCookies())
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""; conn.disconnect()
        val j = JSONObject(raw)
        val err = if (!j.isNull("error")) j.optString("error") else null
        if (err != null) return@withContext Pair(emptyList(), err)
        val arr  = j.optJSONArray("teilnehmer") ?: JSONArray()
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Teilnehmer(
                name      = o.optString("name"),
                email     = o.optString("email"),
                antwort   = if (o.isNull("antwort")) null else o.optString("antwort").ifBlank { null },
                updatedAt = if (o.isNull("updatedAt")) null else o.optString("updatedAt").ifBlank { null },
            )
        }
        Pair(list, null)
    } catch (e: Exception) { Pair(emptyList(), e.message) }
}

/** Teilnahmeliste als HTML; (Dateiname, Inhalt) oder null. */
private suspend fun downloadTeilnehmerHtml(eventId: Int, titel: String): Pair<String, ByteArray>? =
    try {
        val resp = SmhHttp.detached { SmhHttp.client.get("$BASE_URL/smh-app/verein/kalender/teilnehmer?eventId=$eventId&format=html") }
        if (resp.status.value != 200) null
        else {
            val safeName = titel.replace(Regex("[^a-zA-Z0-9_\\- ]"), "_")
            "Teilnahmeliste_$safeName.html" to resp.readRawBytes()
        }
    } catch (_: Exception) { null }

private suspend fun uploadKalenderAttachment(eventId: Int, file: PickedFile): Pair<String?, String?> =
    try {
        val resp = SmhApi.postMultipart(
            url       = "$BASE_URL/smh-app/verein/kalender/attachment",
            fields    = mapOf("eventId" to eventId.toString()),
            fileField = "file",
            fileName  = file.fileName.ifBlank { "anhang" },
            mimeType  = file.mimeType.ifBlank { "application/octet-stream" },
            fileBytes = file.bytes,
            timeoutMs = 30_000,
        )
        val jr = JSONObject(resp.body)
        Pair(if (!jr.isNull("attachmentName")) jr.optString("attachmentName") else null,
             if (!jr.isNull("error")) jr.optString("error") else null)
    } catch (e: Exception) { Pair(null, e.message) }

/** Anhang entfernen; null = erledigt, sonst Fehlertext. */
private suspend fun deleteKalAttachment(eventId: Int, fileName: String): String? = try {
    val resp = SmhApi.postForm("$BASE_URL/smh-app/verein/kalender/attachment",
        mapOf("eventId" to eventId.toString(), "loeschen" to fileName))
    val jr = JSONObject(resp.body.substring(resp.body.indexOf('{').coerceAtLeast(0)))
    if (jr.optBoolean("success")) null else jr.optString("error").ifBlank { "Anhang konnte nicht entfernt werden." }
} catch (e: Exception) { "Keine Verbindung zum Server." }

/** Kalender-Anhang laden; Inhalt oder null. */
private suspend fun downloadKalAttachment(eventId: Int, fileName: String): ByteArray? =
    try {
        val resp = SmhHttp.detached {
            SmhHttp.client.get("$BASE_URL/smh-app/verein/kalender/attachment?eventId=$eventId&name=${fileName.encodeURLParameter()}")
        }
        if (resp.status.value == 200) resp.readRawBytes() else null
    } catch (_: Exception) { null }

// ── Navigation ────────────────────────────────────────────────────────────────

private sealed interface KalNav {
    object List : KalNav
    object Neu  : KalNav
    data class Edit(val event: KalenderEvent) : KalNav
    data class Detail(val event: KalenderEvent) : KalNav
}

@Composable
fun VereinKalenderScreen(onBack: () -> Unit, initialEventId: Int? = null) {
    var nav       by remember { mutableStateOf<KalNav>(KalNav.List) }
    var reloadKey by remember { mutableStateOf(0) }

    // Deep-Link: wenn beim Öffnen eine Event-ID vorliegt, diese laden und direkt zur Detailseite
    LaunchedEffect(initialEventId) {
        if (initialEventId != null) {
            val event = loadKalenderEvent(initialEventId)
            if (event != null) nav = KalNav.Detail(event)
        }
    }

    when (val n = nav) {
        is KalNav.List   -> KalenderListScreen(
            onBack = onBack, onNeu = { nav = KalNav.Neu },
            onOpen = { nav = KalNav.Detail(it) }, reloadKey = reloadKey,
        )
        is KalNav.Neu    -> KalenderFormScreen(
            event     = null,
            onBack    = { nav = KalNav.List },
            onSaved   = { reloadKey++; nav = KalNav.List },
        )
        is KalNav.Edit   -> KalenderFormScreen(
            event     = n.event,
            onBack    = { nav = KalNav.Detail(n.event) },
            onSaved   = { reloadKey++; nav = KalNav.List },
        )
        is KalNav.Detail -> KalenderDetailScreen(
            event     = n.event,
            onBack    = { nav = KalNav.List },
            onEdit    = { nav = KalNav.Edit(n.event) },
            onDeleted = { reloadKey++; nav = KalNav.List },
        )
    }
}

// ── Hilfsfunktionen ───────────────────────────────────────────────────────────

private fun formatDatum(d: LocalDate): String {
    val day = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN)
    return "$day, ${d.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
}

/** Datum eines Termins, bei mehrtägigen „Fr., 05.06.2026 – So., 07.06.2026“. */
private fun formatDatumBereich(von: LocalDate, bis: LocalDate?): String =
    if (bis != null && bis.isAfter(von)) "${formatDatum(von)} – ${formatDatum(bis)}" else formatDatum(von)

/** Liegt der Tag im Zeitraum des Termins? */
private fun KalenderEvent.umfasst(tag: LocalDate): Boolean =
    !tag.isBefore(vonDatum) && !tag.isAfter(bisDatum ?: vonDatum)

private fun formatZeit(von: String?, bis: String?): String? {
    if (von.isNullOrBlank()) return null
    return if (!bis.isNullOrBlank()) "$von – $bis Uhr" else "$von Uhr"
}

private fun attachIcon(name: String?): androidx.compose.ui.graphics.vector.ImageVector =
    when (name?.substringAfterLast('.')?.lowercase()) {
        "pdf"                          -> Icons.Default.PictureAsPdf
        "jpg","jpeg","png","gif","webp" -> Icons.Default.Image
        "mp4","mov","avi"              -> Icons.Default.PlayCircle
        else                           -> Icons.Default.AttachFile
    }

// ── Listenscreen ──────────────────────────────────────────────────────────────

@Composable
private fun KalenderListScreen(
    onBack: () -> Unit, onNeu: () -> Unit,
    onOpen: (KalenderEvent) -> Unit, reloadKey: Int,
) {
    val scope        = rememberCoroutineScope()
    var events       by remember { mutableStateOf<List<KalenderEvent>>(emptyList()) }
    var isOvb        by remember { mutableStateOf(false) }
    var canCreate    by remember { mutableStateOf(false) }
    var berechtigung by remember { mutableStateOf("ovb") }
    var loading      by remember { mutableStateOf(true) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }
    var showCalendar by remember { mutableStateOf(true) }
    var calMonth     by remember { mutableStateOf(YearMonth.now()) }
    var selectedDay  by remember { mutableStateOf<LocalDate?>(null) }
    var showBerDialog by remember { mutableStateOf(false) }
    var dialogBer    by remember { mutableStateOf("ovb") }
    var savingBer    by remember { mutableStateOf(false) }

    fun reload() {
        loading = true; errorMsg = null
        scope.launch {
            val result = loadKalenderEvents(calMonth.year, calMonth.monthValue)
            events = result.events; isOvb = result.isOvb; canCreate = result.canCreate
            berechtigung = result.berechtigung; dialogBer = result.berechtigung
            errorMsg = result.error; loading = false
        }
    }
    LaunchedEffect(calMonth, reloadKey) { reload() }

    if (showBerDialog) {
        AlertDialog(
            onDismissRequest = { showBerDialog = false },
            title = { Text("Wer darf Termine erstellen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        "ovb"      to "Nur Vereinsuser (OVB)",
                        "vorstand" to "Alle definierten Vorstandsmitglieder",
                        "alle"     to "Alle Mitglieder",
                    ).forEach { (key, label) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { dialogBer = key },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = dialogBer == key, onClick = { dialogBer = key })
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (savingBer) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = {
                Button(onClick = {
                    savingBer = true
                    scope.launch {
                        saveKalenderConfig(dialogBer)
                        berechtigung = dialogBer; savingBer = false; showBerDialog = false
                    }
                }, enabled = !savingBer) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = { showBerDialog = false }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(title = "Kalender", canNavigateBack = true, onNavigateBack = onBack,
                actions = {
                    if (isOvb) IconButton(onClick = { dialogBer = berechtigung; showBerDialog = true }) {
                        Icon(Icons.Default.Settings, "Einstellungen", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    IconButton(onClick = { showCalendar = !showCalendar }) {
                        Icon(
                            if (showCalendar) Icons.Default.ViewList else Icons.Default.CalendarMonth,
                            "Ansicht wechseln", tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                })
        },
        floatingActionButton = {
            if (canCreate) {
                FloatingActionButton(onClick = onNeu) {
                    Icon(Icons.Default.Add, "Neuer Termin")
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            errorMsg?.let { msg ->
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(msg, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }

            when {
                showCalendar -> {
                    // Mehrtägige Termine markieren alle ihre Tage
                    val eventDays = events.flatMap { e ->
                        val ende = e.bisDatum ?: e.vonDatum
                        generateSequence(e.vonDatum) { d -> if (d.isBefore(ende)) d.plusDays(1) else null }.take(400).toList()
                    }.toSet()
                    val dayEvents = selectedDay?.let { d -> events.filter { it.umfasst(d) } } ?: emptyList()
                    Column(Modifier.fillMaxSize()) {
                        KalenderMonatsAnsicht(
                            month = calMonth, eventDays = eventDays, selectedDay = selectedDay,
                            onMonthChange = { calMonth = it; selectedDay = null },
                            onDayTap = { selectedDay = if (selectedDay == it) null else it },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        )
                        HorizontalDivider()
                        if (selectedDay == null) {
                            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                Text("Auf einen Tag tippen, um Termine zu sehen.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                            }
                        } else if (dayEvents.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text("Kein Termin an diesem Tag.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                                items(dayEvents, key = { it.id }) { ev ->
                                    KalenderEventItem(ev, onClick = { onOpen(ev) })
                                    HorizontalDivider(thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
                else -> {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(onClick = { calMonth = calMonth.minusMonths(1) }) {
                            Icon(Icons.Default.ChevronLeft, "Vorheriger Monat")
                        }
                        Text("${calMonth.month.getDisplayName(TextStyle.FULL, Locale.GERMAN)} ${calMonth.year}",
                            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = { calMonth = calMonth.plusMonths(1) }) {
                            Icon(Icons.Default.ChevronRight, "Nächster Monat")
                        }
                    }
                    HorizontalDivider()
                    if (events.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.CalendarToday, null, modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Keine Termine in diesem Monat.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                            items(events, key = { it.id }) { ev ->
                                KalenderEventItem(ev, onClick = { onOpen(ev) })
                                HorizontalDivider(thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Listenzeile ───────────────────────────────────────────────────────────────

@Composable
private fun KalenderEventItem(ev: KalenderEvent, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(shape = RoundedCornerShape(8.dp),
            color = if (ev.status == "draft") MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(width = 48.dp, height = 52.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Text(ev.vonDatum.dayOfMonth.toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = if (ev.status == "draft") MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onPrimaryContainer)
                Text(ev.vonDatum.month.getDisplayName(TextStyle.SHORT, Locale.GERMAN), fontSize = 11.sp,
                    color = if (ev.status == "draft") MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(ev.titel, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (ev.status == "draft") {
                    Surface(shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text("Entwurf", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                }
            }
            ev.bisDatum?.takeIf { it.isAfter(ev.vonDatum) }?.let { bis ->
                Text("bis ${formatDatum(bis)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            formatZeit(ev.vonUhrzeit, ev.bisUhrzeit)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ev.ortName.isNotBlank()) {
                Text(ev.ortName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (ev.rsvpJa > 0) Text("✓ ${ev.rsvpJa}", fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary)
            if (ev.anhaenge.isNotEmpty()) Icon(Icons.Default.AttachFile, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ── Monatskalender ────────────────────────────────────────────────────────────

@Composable
private fun KalenderMonatsAnsicht(
    month: YearMonth, eventDays: Set<LocalDate>, selectedDay: LocalDate?,
    onMonthChange: (YearMonth) -> Unit, onDayTap: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today       = LocalDate.now()
    val firstDay    = month.atDay(1)
    val daysInMonth = month.lengthOfMonth()
    val startOffset = (firstDay.dayOfWeek.value - 1 + 7) % 7
    val primary     = MaterialTheme.colorScheme.primary
    val onPrimary   = MaterialTheme.colorScheme.onPrimary
    val onSurface   = MaterialTheme.colorScheme.onSurface

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = { onMonthChange(month.minusMonths(1)) }) {
                Icon(Icons.Default.ChevronLeft, "Zurück")
            }
            Text("${month.month.getDisplayName(TextStyle.FULL, Locale.GERMAN)} ${month.year}",
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = { onMonthChange(month.plusMonths(1)) }) {
                Icon(Icons.Default.ChevronRight, "Weiter")
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("Mo","Di","Mi","Do","Fr","Sa","So").forEach { d ->
                Text(d, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    fontSize = 11.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val rows = ((startOffset + daysInMonth) + 6) / 7
        for (row in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0..6) {
                    val dayNum = row * 7 + col - startOffset + 1
                    if (dayNum < 1 || dayNum > daysInMonth) {
                        Box(Modifier.weight(1f).aspectRatio(1f))
                    } else {
                        val date       = month.atDay(dayNum)
                        val isToday    = date == today
                        val isSelected = date == selectedDay
                        val hasEvent   = date in eventDays
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).padding(2.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) primary else Color.Transparent)
                                .then(if (isToday && !isSelected) Modifier.border(1.dp, primary, CircleShape) else Modifier)
                                .clickable { onDayTap(date) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(dayNum.toString(), fontSize = 13.sp,
                                    color = if (isSelected) onPrimary else onSurface,
                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal)
                                if (hasEvent) Box(
                                    Modifier.size(4.dp).clip(CircleShape)
                                        .background(if (isSelected) onPrimary else primary))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Detailscreen ──────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KalenderDetailScreen(
    event: KalenderEvent, onBack: () -> Unit, onEdit: () -> Unit, onDeleted: () -> Unit,
) {
    val context        = LocalContext.current
    val scope          = rememberCoroutineScope()
    var showDelete     by remember { mutableStateOf(false) }
    var myRsvp         by remember { mutableStateOf(event.myRsvp) }
    var rsvpJa         by remember { mutableStateOf(event.rsvpJa) }
    var rsvpNein       by remember { mutableStateOf(event.rsvpNein) }
    var rsvpVielleicht by remember { mutableStateOf(event.rsvpVielleicht) }
    var rsvpLoading    by remember { mutableStateOf(false) }
    var anhaenge       by remember { mutableStateOf(event.anhaenge) }
    var uploading      by remember { mutableStateOf(false) }
    var uploadError    by remember { mutableStateOf<String?>(null) }
    var einladungSending   by remember { mutableStateOf(false) }
    var einladungResult    by remember { mutableStateOf<String?>(null) }
    var showTeilnehmer     by remember { mutableStateOf(false) }
    var teilnehmerLoading  by remember { mutableStateOf(false) }
    var teilnehmerList     by remember { mutableStateOf<List<Teilnehmer>>(emptyList()) }
    var teilnehmerError    by remember { mutableStateOf<String?>(null) }
    var druckLoading       by remember { mutableStateOf(false) }

    val filePicker = rememberFilePicker { picked ->
        uploading = true; uploadError = null
        scope.launch {
            val (name, err) = uploadKalenderAttachment(event.id, picked)
            if (name != null) anhaenge = anhaenge + name else uploadError = err
            uploading = false
        }
    }
    val openFileWith = rememberFileOpener()
    val navigateTo   = rememberMapsNavigator()

    fun openNavi() {
        navigateTo(if (event.ortLat != null && event.ortLng != null) "${event.ortLat},${event.ortLng}" else event.ortAdresse)
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Termin löschen?") },
            text  = { Text("\"${event.titel}\" wird unwiderruflich gelöscht.") },
            confirmButton = {
                TextButton(onClick = { showDelete = false; scope.launch { if (deleteKalenderEvent(event.id)) onDeleted() } }) {
                    Text("Löschen", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(title = "Termin", canNavigateBack = true, onNavigateBack = onBack,
                actions = {
                    if (event.canEdit) IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, "Bearbeiten", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    if (event.canDelete) IconButton(onClick = { showDelete = true }) {
                        Icon(Icons.Default.Delete, "Löschen", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                })
        }
    ) { padding ->
        val scrollState = rememberScrollState()
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {

            // ── Kopf ──────────────────────────────────────────────────────
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(event.titel, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (event.status == "draft") {
                            Surface(shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer) {
                                Text("Entwurf", fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CalendarToday, null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(formatDatumBereich(event.vonDatum, event.bisDatum), style = MaterialTheme.typography.bodyMedium)
                    }
                    formatZeit(event.vonUhrzeit, event.bisUhrzeit)?.let { zeit ->
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Schedule, null,
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(zeit, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (event.beschreibung.isNotBlank()) {
                        HorizontalDivider()
                        Text(event.beschreibung, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("Eingetragen von ${event.createdByName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // ── RSVP ─────────────────────────────────────────────────────
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Teilnahme", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RsvpChip("✓ Ja", rsvpJa, myRsvp == "ja", MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f))
                        RsvpChip("? Vielleicht", rsvpVielleicht, myRsvp == "vielleicht",
                            MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.tertiaryContainer,
                            Modifier.weight(1f))
                        RsvpChip("✗ Nein", rsvpNein, myRsvp == "nein", MaterialTheme.colorScheme.error,
                            MaterialTheme.colorScheme.errorContainer, Modifier.weight(1f))
                    }
                    Text("Meine Antwort:", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("ja" to "Ich bin dabei", "vielleicht" to "Vielleicht", "nein" to "Kann nicht").forEach { (val_, label) ->
                            val selected = myRsvp == val_
                            OutlinedButton(
                                onClick = {
                                    if (!rsvpLoading) {
                                        rsvpLoading = true
                                        scope.launch {
                                            val res = sendRsvp(event.id, val_)
                                            if (res != null) {
                                                myRsvp = val_
                                                rsvpJa = res.first; rsvpNein = res.second; rsvpVielleicht = res.third
                                            }
                                            rsvpLoading = false
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor   = MaterialTheme.colorScheme.onPrimaryContainer,
                                ) else ButtonDefaults.outlinedButtonColors(),
                            ) {
                                Text(label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (rsvpLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            // ── Ort ──────────────────────────────────────────────────────
            if (event.ortName.isNotBlank() || event.ortAdresse.isNotBlank()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Ort", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.LocationOn, null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp).padding(top = 2.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (event.ortName.isNotBlank()) Text(event.ortName,
                                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                if (event.ortAdresse.isNotBlank()) Text(event.ortAdresse,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (event.ortAdresse.isNotBlank() || event.ortLat != null) {
                            OutlinedButton(onClick = { openNavi() }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Navigation, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp)); Text("Navigation starten")
                            }
                        }
                    }
                }
            }

            // ── Anhänge ──────────────────────────────────────────────────
            if (anhaenge.isNotEmpty() || event.canEdit) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (anhaenge.size > 1) "Anhänge" else "Anhang", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    anhaenge.forEach { name ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .clickable { scope.launch { downloadKalAttachment(event.id, name)?.let { openFileWith(name, guessMimeType(name), it) } } }
                                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(attachIcon(name), null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp))
                            Text(name, modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Default.Download, "Öffnen",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp))
                            if (event.canEdit) IconButton(onClick = {
                                scope.launch {
                                    uploadError = deleteKalAttachment(event.id, name)
                                    if (uploadError == null) anhaenge = anhaenge - name
                                }
                            }, enabled = !uploading) {
                                Icon(Icons.Default.Close, "Anhang entfernen",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (anhaenge.isEmpty()) {
                        Text("Kein Anhang.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (uploading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else if (event.canEdit) OutlinedButton(onClick = { filePicker.pick() },
                        modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.AttachFile, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (anhaenge.isEmpty()) "Datei anhängen" else "Weitere Datei anhängen")
                    }
                    uploadError?.let { Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall) }
                }
            }

            // ── Teilnahmeliste (nur OVB) ──────────────────────────────────
            if (event.canDelete) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth().clickable {
                            if (!showTeilnehmer) {
                                showTeilnehmer = true
                                teilnehmerLoading = true
                                scope.launch {
                                    val (list, err) = loadTeilnehmer(event.id)
                                    teilnehmerList = list; teilnehmerError = err; teilnehmerLoading = false
                                    scrollState.animateScrollTo(scrollState.maxValue)
                                }
                            } else showTeilnehmer = false
                        }, verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Teilnahmeliste", style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Icon(
                                if (showTeilnehmer) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                null, tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (showTeilnehmer) {
                            if (teilnehmerLoading) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            } else {
                                teilnehmerError?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                if (teilnehmerList.isEmpty() && teilnehmerError == null) {
                                    Text("Noch keine Rückmeldungen.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (teilnehmerList.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        teilnehmerList.forEach { t ->
                                            val (color, label) = when (t.antwort) {
                                                "ja"         -> Pair(MaterialTheme.colorScheme.primary, "Ja")
                                                "nein"       -> Pair(MaterialTheme.colorScheme.error, "Nein")
                                                "vielleicht" -> Pair(MaterialTheme.colorScheme.tertiary, "Vielleicht")
                                                else         -> Pair(MaterialTheme.colorScheme.onSurfaceVariant, "–")
                                            }
                                            Row(Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(t.name, style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Medium)
                                                    if (t.email.isNotBlank()) Text(t.email,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Text(label, fontSize = 12.sp, color = color,
                                                    fontWeight = FontWeight.SemiBold)
                                            }
                                            HorizontalDivider(thickness = 0.5.dp)
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    OutlinedButton(
                                        onClick = {
                                            druckLoading = true
                                            scope.launch {
                                                downloadTeilnehmerHtml(event.id, event.titel)?.let { (n, b) -> openFileWith(n, "text/html", b) }
                                                druckLoading = false
                                            }
                                        },
                                        enabled = !druckLoading,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        if (druckLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        else {
                                            Icon(Icons.Default.Print, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Druckliste öffnen")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── Einladung versenden (nur OVB / canDelete) ─────────────────
            if (event.canDelete) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Einladung versenden", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text("Sendet eine Einladungsmail an alle Vereinsmitglieder mit App-Zugang.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        einladungResult?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall,
                                color = if (it.startsWith("Fehler")) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium)
                        }
                        Button(
                            onClick = {
                                einladungSending = true; einladungResult = null
                                scope.launch {
                                    val (sent, err) = sendEinladung(event.id)
                                    einladungResult = err?.let { "Fehler: $it" }
                                        ?: "Einladung versendet an $sent Mitglieder."
                                    einladungSending = false
                                }
                            },
                            enabled  = !einladungSending,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            if (einladungSending) CircularProgressIndicator(Modifier.size(18.dp),
                                strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else {
                                Icon(Icons.Default.Mail, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Einladung an alle Mitglieder senden", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RsvpChip(label: String, count: Int, selected: Boolean,
                     color: Color, bgColor: Color, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(8.dp),
        color = if (selected) bgColor else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(count.toString(), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                color = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, fontSize = 10.sp,
                color = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Formular-Hilfsfunktionen ──────────────────────────────────────────────────

private fun parseHM(s: String): Pair<Int, Int> {
    val p = s.trim().split(":")
    return Pair(p.getOrNull(0)?.toIntOrNull() ?: 9, p.getOrNull(1)?.toIntOrNull() ?: 0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmhTimePickerDialog(
    title: String,
    state: TimePickerState,
    onConfirm: (TimePickerState) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                TimePicker(state = state)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Abbrechen") }
                    TextButton(onClick = { onConfirm(state) }) { Text("OK") }
                }
            }
        }
    }
}

// ── Formular (Neu + Bearbeiten) ───────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KalenderFormScreen(
    event: KalenderEvent?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val isEdit       = event != null
    val scope        = rememberCoroutineScope()
    var titel        by remember { mutableStateOf(event?.titel ?: "") }
    var beschreibung by remember { mutableStateOf(event?.beschreibung ?: "") }
    var vonDatum     by remember { mutableStateOf(event?.vonDatum ?: LocalDate.now()) }
    var mehrtaegig   by remember { mutableStateOf(event?.bisDatum?.isAfter(event.vonDatum) == true) }
    var bisDatum     by remember { mutableStateOf(event?.bisDatum ?: (event?.vonDatum ?: LocalDate.now()).plusDays(1)) }
    var showBisDatePicker by remember { mutableStateOf(false) }
    // Neuer Termin: Dateien gleich mit anhängen (werden nach dem Speichern hochgeladen)
    var neueAnhaenge by remember { mutableStateOf<List<PickedFile>>(emptyList()) }
    var angelegtOhneAlleAnhaenge by remember { mutableStateOf(false) }
    val anhangWaehler = rememberFilePicker { picked -> neueAnhaenge = neueAnhaenge + picked }
    var vonUhrzeit   by remember { mutableStateOf(event?.vonUhrzeit ?: "") }
    var bisUhrzeit   by remember { mutableStateOf(event?.bisUhrzeit ?: "") }
    var ortName      by remember { mutableStateOf(event?.ortName ?: "") }
    var ortAdresse   by remember { mutableStateOf(event?.ortAdresse ?: "") }
    var latText      by remember { mutableStateOf(event?.ortLat?.toString() ?: "") }
    var lngText      by remember { mutableStateOf(event?.ortLng?.toString() ?: "") }
    var statusLive   by remember { mutableStateOf(event?.status != "draft") }
    var saving       by remember { mutableStateOf(false) }
    var errorMsg     by remember { mutableStateOf<String?>(null) }
    var showDatePicker    by remember { mutableStateOf(false) }
    var showVonTimePicker by remember { mutableStateOf(false) }
    var showBisTimePicker by remember { mutableStateOf(false) }

    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = vonDatum.toEpochDay() * 86_400_000L)

    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let {
                        vonDatum = LocalDate.ofEpochDay(it / 86_400_000L)
                        // Ende mitziehen, damit es nie vor dem Beginn liegt
                        if (!bisDatum.isAfter(vonDatum)) bisDatum = vonDatum.plusDays(1)
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Abbrechen") } },
        ) { DatePicker(state = datePickerState) }
    }

    if (showBisDatePicker) {
        val bisPickerState = rememberDatePickerState(initialSelectedDateMillis = bisDatum.toEpochDay() * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { showBisDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    bisPickerState.selectedDateMillis?.let { ms ->
                        val d = LocalDate.ofEpochDay(ms / 86_400_000L)
                        bisDatum = if (d.isAfter(vonDatum)) d else vonDatum.plusDays(1)
                    }
                    showBisDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showBisDatePicker = false }) { Text("Abbrechen") } },
        ) { DatePicker(state = bisPickerState) }
    }

    if (showVonTimePicker) {
        val (h, m) = parseHM(vonUhrzeit)
        val state  = rememberTimePickerState(initialHour = h, initialMinute = m, is24Hour = true)
        SmhTimePickerDialog(
            title     = "Beginn",
            state     = state,
            onConfirm = { vonUhrzeit = "%02d:%02d".format(it.hour, it.minute); showVonTimePicker = false },
            onDismiss = { showVonTimePicker = false },
        )
    }

    if (showBisTimePicker) {
        val (h, m) = parseHM(bisUhrzeit)
        val state  = rememberTimePickerState(initialHour = h, initialMinute = m, is24Hour = true)
        SmhTimePickerDialog(
            title     = "Ende",
            state     = state,
            onConfirm = { bisUhrzeit = "%02d:%02d".format(it.hour, it.minute); showBisTimePicker = false },
            onDismiss = { showBisTimePicker = false },
        )
    }

    Scaffold(topBar = {
        SmhTopBar(
            title = if (isEdit) "Termin bearbeiten" else "Neuer Termin",
            canNavigateBack = true, onNavigateBack = onBack,
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(value = titel, onValueChange = { titel = it },
                label = { Text("Titel *") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            OutlinedTextField(value = beschreibung, onValueChange = { beschreibung = it },
                label = { Text("Beschreibung") }, minLines = 2, maxLines = 4,
                modifier = Modifier.fillMaxWidth())

            OutlinedTextField(
                value = formatDatum(vonDatum), onValueChange = {}, readOnly = true,
                label = { Text(if (mehrtaegig) "Von (Datum) *" else "Datum *") },
                trailingIcon = { IconButton(onClick = { showDatePicker = true }) {
                    Icon(Icons.Default.CalendarToday, "Datum wählen") } },
                modifier = Modifier.fillMaxWidth().clickable { showDatePicker = true },
            )

            // Mehrtägiger Termin: Enddatum
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Mehrtägig", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = mehrtaegig, onCheckedChange = {
                    mehrtaegig = it
                    if (it && !bisDatum.isAfter(vonDatum)) bisDatum = vonDatum.plusDays(1)
                })
            }
            if (mehrtaegig) {
                OutlinedTextField(
                    value = formatDatum(bisDatum), onValueChange = {}, readOnly = true,
                    label = { Text("Bis (Datum) *") },
                    trailingIcon = { IconButton(onClick = { showBisDatePicker = true }) {
                        Icon(Icons.Default.CalendarToday, "Enddatum wählen") } },
                    supportingText = { Text("Beginn gilt am ersten, Ende am letzten Tag.") },
                    modifier = Modifier.fillMaxWidth().clickable { showBisDatePicker = true },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = vonUhrzeit, onValueChange = {}, readOnly = true,
                    label = { Text("Beginn") }, placeholder = { Text("09:00") },
                    trailingIcon = { IconButton(onClick = { showVonTimePicker = true }) {
                        Icon(Icons.Default.Schedule, "Uhrzeit wählen") } },
                    singleLine = true,
                    modifier = Modifier.weight(1f).clickable { showVonTimePicker = true },
                )
                OutlinedTextField(
                    value = bisUhrzeit, onValueChange = {}, readOnly = true,
                    label = { Text("Ende") }, placeholder = { Text("12:00") },
                    trailingIcon = { IconButton(onClick = { showBisTimePicker = true }) {
                        Icon(Icons.Default.Schedule, "Uhrzeit wählen") } },
                    singleLine = true,
                    modifier = Modifier.weight(1f).clickable { showBisTimePicker = true },
                )
            }

            HorizontalDivider()
            Text("Ort (optional)", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(value = ortName, onValueChange = { ortName = it },
                label = { Text("Ortsbezeichnung") }, placeholder = { Text("z.B. Vereinsheim") },
                singleLine = true, modifier = Modifier.fillMaxWidth())

            OutlinedTextField(value = ortAdresse, onValueChange = { ortAdresse = it },
                label = { Text("Adresse") }, placeholder = { Text("Straße, PLZ Ort") },
                singleLine = true, modifier = Modifier.fillMaxWidth())

            HorizontalDivider()
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Sofort veröffentlichen",
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Als Entwurf speichern = nur du siehst den Termin",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = statusLive, onCheckedChange = { statusLive = it })
                }
            }

            // ── Anhänge (nur beim Anlegen; später in den Details) ──
            if (!isEdit) {
                Text("Anhänge", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                neueAnhaenge.forEachIndexed { i, f ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(attachIcon(f.fileName), null, modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(f.fileName.ifBlank { "Datei ${i + 1}" }, modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                        IconButton(onClick = { neueAnhaenge = neueAnhaenge.filterIndexed { j, _ -> j != i } }, enabled = !saving) {
                            Icon(Icons.Default.Close, "Datei entfernen", modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
                OutlinedButton(onClick = { anhangWaehler.pick() }, enabled = !saving && !angelegtOhneAlleAnhaenge,
                    modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AttachFile, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (neueAnhaenge.isEmpty()) "Datei anhängen" else "Weitere Datei anhängen")
                }
            }

            Button(
                onClick = {
                    if (angelegtOhneAlleAnhaenge) { onSaved(); return@Button }
                    if (titel.isBlank()) { errorMsg = "Titel ist erforderlich."; return@Button }
                    saving = true; errorMsg = null
                    scope.launch {
                        if (isEdit) {
                            val (ok, err) = updateKalenderEvent(
                                eventId      = event!!.id,
                                titel        = titel.trim(),
                                beschreibung = beschreibung.trim(),
                                vonDatum     = vonDatum,
                                vonUhrzeit   = vonUhrzeit.ifBlank { null },
                                bisUhrzeit   = bisUhrzeit.ifBlank { null },
                                ortName      = ortName.trim(),
                                ortAdresse   = ortAdresse.trim(),
                                ortLat       = latText.toDoubleOrNull(),
                                ortLng       = lngText.toDoubleOrNull(),
                                status       = if (statusLive) "live" else "draft",
                                bisDatum     = if (mehrtaegig) bisDatum else null,
                            )
                            if (ok) onSaved()
                            else { errorMsg = err ?: "Termin konnte nicht gespeichert werden."; saving = false }
                        } else {
                            val (id, err) = createKalenderEvent(
                                titel        = titel.trim(),
                                beschreibung = beschreibung.trim(),
                                vonDatum     = vonDatum,
                                vonUhrzeit   = vonUhrzeit.ifBlank { null },
                                bisUhrzeit   = bisUhrzeit.ifBlank { null },
                                ortName      = ortName.trim(),
                                ortAdresse   = ortAdresse.trim(),
                                ortLat       = latText.toDoubleOrNull(),
                                ortLng       = lngText.toDoubleOrNull(),
                                status       = if (statusLive) "live" else "draft",
                                bisDatum     = if (mehrtaegig) bisDatum else null,
                            )
                            if (id != null) {
                                // Vorgemerkte Dateien nacheinander hochladen
                                val fehlgeschlagen = neueAnhaenge.filter { f -> uploadKalenderAttachment(id, f).first == null }
                                if (fehlgeschlagen.isEmpty()) onSaved()
                                else {
                                    errorMsg = "Termin angelegt, aber nicht hochgeladen: " +
                                        fehlgeschlagen.joinToString { it.fileName } + ". Bitte in den Details erneut anhängen."
                                    angelegtOhneAlleAnhaenge = true; saving = false
                                }
                            }
                            else { errorMsg = err ?: "Termin konnte nicht gespeichert werden."; saving = false }
                        }
                    }
                },
                enabled  = titel.isNotBlank() && !saving,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (angelegtOhneAlleAnhaenge) "Weiter" else if (isEdit) "Änderungen speichern" else "Termin speichern",
                    fontWeight = FontWeight.SemiBold)
            }

            errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall) }
        }
    }
}
