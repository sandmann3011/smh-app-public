package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.media.prepareForUpload
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ─── Models ──────────────────────────────────────────────────────────────────

private data class Category(val id: Int, val label: String, val taxRate: Int)

internal data class Produkt(
    val id: Int,
    val title: String,
    val description: String,
    val price: Int,
    val priceSmall: Int,
    val slug: String,
    val status: String,  // "LIVE" | "DRAFT"
    val ranking: Int,
    val pictureUrl: String?,
    val categoryId: Int = 0,
    val categoryLabel: String = "",
    /** Mehrwertsteuer wie gespeichert: Hunderterwert (700 = 7 %), ältere Einträge auch direkt in Prozent. */
    val taxCategory: Int = 0,
    /** Etikett-Maße je Glasgröße ("3" = 500 g, "2" = 250 g); nur bei Produkten mit Kundenbild. */
    val etiketten: Map<String, de.sags_mit_honig.app.ui.components.Etikett>? = null,
    val etikettEindruck: de.sags_mit_honig.app.ui.components.EtikettEindruck? = null,
    /** Pflichtangaben (Lebensmittel / Produktsicherheit) fürs Bearbeiten. */
    val angaben: ProduktAngaben? = null,
) {
    val mwstText: String get() {
        if (taxCategory <= 0) return "–"
        val prozent = if (taxCategory >= 100) taxCategory / 100.0 else taxCategory.toDouble()
        return (if (prozent % 1.0 == 0.0) prozent.toInt().toString() else prozent.toString().replace('.', ',')) + " %"
    }
    val isLive get() = status == "LIVE"
    val priceFormatted get() = "%.2f €".format(price / 100.0)
}

/** Pflichtangaben: art = "lebensmittel" | "nonfood" | "keine"; werte/vorschlag mit den Schlüsseln aus ANGABEN_FELDER. */
internal data class ProduktAngaben(
    val art: String,
    val werte: Map<String, String>,
    val vorschlag: Map<String, String>,
    val fehlend: List<String>,
)

internal val ANGABEN_FELDER = listOf("ursprung", "zutaten", "allergene", "alkohol", "lm_hinweise", "sicherheit")

private fun parseAngaben(o: JSONObject): ProduktAngaben {
    fun map(k: String): Map<String, String> {
        val m = o.optJSONObject(k) ?: return emptyMap()
        return ANGABEN_FELDER.associateWith { f -> m.optString(f, "").takeIf { it != "null" } ?: "" }
    }
    val fehlt = o.optJSONArray("fehlend")
    return ProduktAngaben(o.optString("art", "keine"), map("werte"), map("vorschlag"),
        if (fehlt == null) emptyList() else (0 until fehlt.length()).map { fehlt.optString(it) })
}

// ─── Netzwerk ─────────────────────────────────────────────────────────────────

private fun prodConn(path: String): HttpURLConnection =
    (URL("https://www.sags-mit-honig.de/index.php$path").openConnection() as HttpURLConnection).apply {
        connectTimeout = 12000; readTimeout = 12000
        setRequestProperty("Cookie", CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: "")
    }

internal suspend fun prodGet(path: String): JSONObject = withContext(Dispatchers.IO) {
    val conn = prodConn(path)
    val code = conn.responseCode
    val stream = if (code < 400) conn.inputStream else (conn.errorStream ?: conn.inputStream)
    val raw = stream.bufferedReader().readText()
    conn.disconnect()
    if (raw.isBlank()) throw Exception("Leere Antwort vom Server (HTTP $code)")
    val body = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
    JSONObject(body)
}

internal suspend fun prodPost(path: String, params: Map<String, String>): JSONObject = withContext(Dispatchers.IO) {
    val body = params.entries.joinToString("&") {
        "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
    }
    val conn = prodConn(path)
    conn.requestMethod = "POST"; conn.doOutput = true
    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
    conn.outputStream.write(body.toByteArray())
    val resp = conn.inputStream.bufferedReader().readText()
    conn.disconnect()
    JSONObject(resp)
}

internal suspend fun loadProdImage(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
    try {
        val conn = prodConn(url.removePrefix("https://www.sags-mit-honig.de/index.php"))
        val bytes = conn.inputStream.readBytes()
        conn.disconnect()
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) { null }
}

/** Reihenfolge speichern: erster Eintrag = Rang 0 (gilt auch für die Anzeige im Kundenshop). */
private suspend fun speichereReihenfolge(ids: List<Int>): Boolean = withContext(Dispatchers.IO) {
    try {
        val conn = prodConn("/smh-app/myproducts/reorder")
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.outputStream.write(JSONObject().put("ids", de.sags_mit_honig.shared.json.JSONArray().also { a -> ids.forEach { a.put(it) } }).toString().toByteArray())
        val resp = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        JSONObject(resp).optBoolean("success")
    } catch (_: Exception) { false }
}

private suspend fun fetchProdukte(): List<Produkt> {
    val j = prodGet("/smh-app/myproducts")
    val arr = j.getJSONArray("products")
    return (0 until arr.length()).map { i ->
        val p = arr.getJSONObject(i)
        Produkt(p.getInt("id"), p.optString("title"), p.optString("description"),
            p.optInt("price"), p.optInt("priceSmall"), p.optString("slug"),
            p.optString("status"), p.optInt("ranking"),
            p.optString("pictureUrl").takeIf { it.isNotBlank() })
    }
}

internal suspend fun fetchProduktDetail(id: Int): Produkt {
    val p = prodGet("/smh-app/myproduct/detail/$id")
    val err = p.optString("error")
    if (err.isNotBlank()) throw Exception(err)
    return Produkt(p.getInt("id"), p.optString("title"), p.optString("description"),
        p.optInt("price"), p.optInt("priceSmall"), p.optString("slug"),
        p.optString("status"), p.optInt("ranking"),
        p.optString("pictureUrl").takeIf { it.isNotBlank() },
        p.optInt("categoryId"), p.optString("categoryLabel"), p.optString("taxCategory").toDoubleOrNull()?.toInt() ?: 0,
        p.optJSONObject("etiketten")?.let(::parseEtikettenJson),
        p.optJSONObject("etikettEindruck")?.let {
            de.sags_mit_honig.app.ui.components.EtikettEindruck(it.optString("name"), it.optString("strasse"), it.optString("ort"))
        },
        p.optJSONObject("angaben")?.let(::parseAngaben))
}

internal fun parseEtikettenJson(o: JSONObject): Map<String, de.sags_mit_honig.app.ui.components.Etikett> {
    val m = mutableMapOf<String, de.sags_mit_honig.app.ui.components.Etikett>()
    for (k in o.keys()) {
        val e = o.optJSONObject(k) ?: continue
        m[k] = de.sags_mit_honig.app.ui.components.Etikett(
            e.optDouble("breite", 0.0).toFloat(), e.optDouble("hoehe", 0.0).toFloat(),
            e.optDouble("fensterX", 0.0).toFloat(), e.optDouble("fensterY", 0.0).toFloat(),
            e.optDouble("fensterBreite", 0.0).toFloat(), e.optDouble("fensterHoehe", 0.0).toFloat(),
            vorlageUrl = e.optJSONObject("vorlage")?.optString("url")?.takeIf { it.isNotBlank() },
            fensterDurchsichtig = e.optJSONObject("vorlage")?.optBoolean("fensterDurchsichtig") ?: false,
            vorlageStandard = e.optJSONObject("vorlage")?.optBoolean("standard") ?: false,
        )
    }
    return m
}

private suspend fun fetchCategories(): List<Category> = withContext(Dispatchers.IO) {
    try {
        val j = prodGet("/smh-app/categories")
        val arr = j.optJSONArray("categories") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            Category(c.getInt("id"), c.optString("label"), c.optInt("taxRate"))
        }
    } catch (_: Exception) { emptyList() }
}

private suspend fun uploadProduktPicture(image: PickedImage, slug: String, bearbeitung: de.sags_mit_honig.app.ui.components.BildBearbeitung): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val prepared = bearbeitung.anwenden(image)
            val bytes = prepared.bytes
            val mime = prepared.mimeType
            var fileName = prepared.fileName
            val boundary = "----Upload${System.currentTimeMillis()}"
            val conn = prodConn("/smh-app/myproduct/picture/upload/${URLEncoder.encode(slug, "UTF-8")}")
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.outputStream.use { out ->
                val w = out.bufferedWriter()
                w.write("--$boundary\r\nContent-Disposition: form-data; name=\"picture[]\"; filename=\"$fileName\"\r\nContent-Type: $mime\r\n\r\n"); w.flush()
                out.write(bytes); out.write("\r\n".toByteArray())
                w.write("--$boundary--\r\n"); w.flush()
            }
            val code = conn.responseCode; conn.disconnect()
            code in 200..399
        } catch (_: Exception) { false }
    }

// ─── 1. Produktliste ──────────────────────────────────────────────────────────

private suspend fun createProdukt(params: Map<String, String>): Int =
    withContext(Dispatchers.IO) {
        try {
            val cookies  = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val body     = params.entries.joinToString("&") { "${URLEncoder.encode(it.key,"UTF-8")}=${URLEncoder.encode(it.value,"UTF-8")}" }
            val conn     = URL("https://www.sags-mit-honig.de/index.php/smh-app/myproduct/create").openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                connectTimeout = 15_000; readTimeout = 15_000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(body.toByteArray()) }
            val response = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val j = JSONObject(response)
            if (j.optBoolean("success")) j.optInt("id", 0) else 0
        } catch (_: Exception) { 0 }
    }

@Composable
fun ProduktVerwaltungScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var produkte    by remember { mutableStateOf<List<Produkt>?>(null) }
    var loading     by remember { mutableStateOf(true) }
    var error       by remember { mutableStateOf<String?>(null) }
    var activeId    by remember { mutableStateOf<Int?>(null) }
    var showCreate  by remember { mutableStateOf(false) }
    // Drag & Drop (wie bei den Stöcken eines Bienenstands): Griff lange drücken und ziehen
    val listState = rememberLazyListState()
    var gezogen by remember { mutableStateOf<Int?>(null) }
    var zugY by remember { mutableStateOf(0f) }
    var hinweis by remember { mutableStateOf<String?>(null) }

    fun load() { scope.launch { loading = true; error = null
        try { produkte = fetchProdukte() } catch (e: Exception) { error = e.message }
        loading = false } }

    LaunchedEffect(Unit) { load() }

    if (showCreate) {
        ProduktCreateDialog(
            onDismiss = { showCreate = false },
            onCreate  = { newId ->
                showCreate = false
                if (newId > 0) activeId = newId else load()
            }
        )
    }

    val sid = activeId
    if (sid != null) {
        ProduktDetailScreen(produktId = sid, onBack = { activeId = null; load() })
        return
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Produkte verwalten", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.Add, "Neues Produkt")
            }
        },
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            error != null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
            }
            produkte.isNullOrEmpty() -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Text("Keine Produkte vorhanden.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding), state = listState) {
                item {
                    Text(hinweis ?: "Reihenfolge ändern: Griff links lange drücken und nach oben oder unten ziehen. So erscheinen die Produkte auch im Kundenshop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hinweis != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                itemsIndexed(produkte!!, key = { _, p -> p.id }) { index, produkt ->
                    val ziehtGerade = gezogen == index
                    Column(Modifier.zIndex(if (ziehtGerade) 1f else 0f)
                        .graphicsLayer { translationY = if (ziehtGerade) zugY else 0f }
                        .background(MaterialTheme.colorScheme.surface)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DragHandle, contentDescription = "Reihenfolge ändern",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (ziehtGerade) 1f else 0.6f),
                                modifier = Modifier.padding(start = 12.dp).size(28.dp)
                                    .pointerInput(produkt.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { gezogen = produkte!!.indexOfFirst { it.id == produkt.id }; zugY = 0f },
                                            onDrag = { change, betrag ->
                                                change.consume()
                                                zugY += betrag.y
                                                val von = gezogen ?: return@detectDragGesturesAfterLongPress
                                                val liste = produkte ?: return@detectDragGesturesAfterLongPress
                                                val hoehe = listState.layoutInfo.visibleItemsInfo.find { it.key == produkt.id }?.size
                                                    ?: return@detectDragGesturesAfterLongPress
                                                if (zugY > hoehe / 2 && von < liste.lastIndex) {
                                                    produkte = liste.toMutableList().apply { add(von + 1, removeAt(von)) }
                                                    gezogen = von + 1; zugY -= hoehe
                                                } else if (zugY < -hoehe / 2 && von > 0) {
                                                    produkte = liste.toMutableList().apply { add(von - 1, removeAt(von)) }
                                                    gezogen = von - 1; zugY += hoehe
                                                }
                                            },
                                            onDragEnd = {
                                                gezogen = null; zugY = 0f
                                                val ids = produkte.orEmpty().map { it.id }
                                                scope.launch { hinweis = if (speichereReihenfolge(ids)) "Reihenfolge gespeichert." else "Reihenfolge konnte nicht gespeichert werden." }
                                            },
                                            onDragCancel = { gezogen = null; zugY = 0f },
                                        )
                                    })
                            Box(Modifier.weight(1f)) { ProduktListItem(produkt, onClick = { activeId = produkt.id }) }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProduktListItem(produkt: Produkt, onClick: () -> Unit) {
    var bmp by remember(produkt.pictureUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(produkt.pictureUrl) {
        val url = produkt.pictureUrl ?: return@LaunchedEffect
        bmp = loadProdImage(url)
    }

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (bmp != null)
                androidx.compose.foundation.Image(bmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else
                Icon(Icons.Default.ShoppingBag, null, Modifier.align(Alignment.Center).size(36.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(produkt.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(produkt.priceFormatted, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        }
        Surface(
            color = if (produkt.isLive) Color(0xFF388E3C) else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(if (produkt.isLive) "Live" else "Entwurf",
                Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                color = if (produkt.isLive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ─── 2. Produktdetail ─────────────────────────────────────────────────────────

@Composable
private fun ProduktDetailScreen(produktId: Int, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var produkt     by remember { mutableStateOf<Produkt?>(null) }
    var categories  by remember { mutableStateOf<List<Category>>(emptyList()) }
    var loading     by remember { mutableStateOf(true) }
    var loadError   by remember { mutableStateOf<String?>(null) }
    var showEdit    by remember { mutableStateOf(false) }
    var showDelete  by remember { mutableStateOf(false) }
    var showPicUp   by remember { mutableStateOf(false) }
    val snack       = remember { SnackbarHostState() }
    var snackMsg    by remember { mutableStateOf<String?>(null) }
    var picUri      by remember { mutableStateOf<PickedImage?>(null) }
    var uploading   by remember { mutableStateOf(false) }
    var bmp         by remember { mutableStateOf<ImageBitmap?>(null) }
    val bearbeitung = de.sags_mit_honig.app.ui.components.rememberBildBearbeitung(de.sags_mit_honig.app.ui.components.Bildformate.KARTE)

    fun load() { scope.launch { loading = true; loadError = null
        try { produkt = fetchProduktDetail(produktId) }
        catch (e: Exception) { loadError = e.message ?: "Unbekannter Fehler" }
        loading = false } }

    LaunchedEffect(Unit) { load(); categories = fetchCategories() }
    LaunchedEffect(snackMsg) { snackMsg?.let { snack.showSnackbar(it); snackMsg = null } }

    val p = produkt
    LaunchedEffect(p?.pictureUrl) {
        val url = p?.pictureUrl ?: return@LaunchedEffect
        bmp = loadProdImage(url)
    }
    LaunchedEffect(picUri) { bearbeitung.neuesBild() }

    // Galerie / Kamera (Android: System-Auswahl, iOS: Fotos/Kamera)
    val imagePicker = rememberImagePicker { picUri = it }

    // Bild-Upload Dialog
    if (showPicUp && p != null) {
        AlertDialog(
            onDismissRequest = { if (!uploading) showPicUp = false },
            title = { Text("Produktbild ändern") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { imagePicker.pickFromGallery() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Photo, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Galerie")
                        }
                        OutlinedButton(onClick = { imagePicker.takePhoto() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kamera")
                        }
                    }
                    picUri?.let { image ->
                        de.sags_mit_honig.app.ui.components.BildEditor(image.bytes, bearbeitung, hoehe = 220.dp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = picUri != null && !uploading,
                    onClick = {
                        scope.launch {
                            uploading = true
                            val ok = uploadProduktPicture(picUri!!, p.slug, bearbeitung)
                            uploading = false
                            showPicUp = false; picUri = null
                            if (ok) { snackMsg = "Bild aktualisiert"; load() }
                            else snackMsg = "Upload fehlgeschlagen"
                        }
                    }
                ) {
                    if (uploading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Hochladen")
                }
            },
            dismissButton = { TextButton(onClick = { showPicUp = false; picUri = null }, enabled = !uploading) { Text("Abbrechen") } },
        )
    }

    // Edit-Dialog
    if (showEdit && p != null) {
        ProduktEditDialog(
            produkt    = p,
            categories = categories,
            onDismiss  = { showEdit = false },
            onSave     = { params, newCategoryId ->
                scope.launch {
                    try {
                        val antwort = prodPost("/smh-app/myproduct/update/${p.id}", params)
                        if (newCategoryId > 0 && newCategoryId != p.categoryId) {
                            prodPost("/smh-app/myproduct/updateCategory/${p.id}", mapOf("categoryId" to newCategoryId.toString()))
                        }
                        val fehler = antwort.optString("error", "").takeIf { it.isNotBlank() && it != "null" }
                        snackMsg = fehler ?: "Gespeichert"
                    } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                    showEdit = false; load()
                }
            },
        )
    }

    // Löschen-Bestätigung
    if (showDelete && p != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Produkt löschen?") },
            text  = { Text("\"${p.title}\" wird aus der Produktübersicht entfernt. Die Aktion kann nicht rückgängig gemacht werden.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDelete = false
                        scope.launch {
                            try {
                                val j = prodPost("/smh-app/myproduct/delete/${p.id}", emptyMap())
                                if (j.optBoolean("success")) onBack()
                                else snackMsg = "Löschen fehlgeschlagen"
                            } catch (e: Exception) { snackMsg = "Fehler: ${e.message}" }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(
            title = p?.title ?: "Produkt",
            canNavigateBack = true, onNavigateBack = onBack,
            actions = {
                IconButton(onClick = { showDelete = true }) {
                    Icon(Icons.Default.Delete, "Löschen", tint = MaterialTheme.colorScheme.onPrimary)
                }
                IconButton(onClick = { showEdit = true }) {
                    Icon(Icons.Default.Edit, "Bearbeiten", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        )},
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        when {
            loading -> {
                Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
                return@Scaffold
            }
            loadError != null || p == null -> {
                Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(loadError ?: "Produkt nicht gefunden", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { load() }) { Text("Erneut versuchen") }
                    }
                }
                return@Scaffold
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            // Produktbild
            item {
                Box(
                    Modifier.fillMaxWidth().height(200.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { showPicUp = true },
                ) {
                    if (bmp != null)
                        androidx.compose.foundation.Image(bmp!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else
                        Icon(Icons.Default.ShoppingBag, null,
                            Modifier.size(64.dp).align(Alignment.Center),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Kamera-Overlay
                    Surface(
                        Modifier.align(Alignment.BottomEnd).padding(8.dp),
                        shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    ) {
                        Icon(Icons.Default.CameraAlt, "Bild ändern",
                            Modifier.padding(6.dp).size(18.dp), tint = Color.White)
                    }
                }
            }
            // Hinweis auf fehlende Pflichtangaben (Lebensmittel)
            val fehlend = p.angaben?.fehlend.orEmpty()
            if (fehlend.isNotEmpty()) item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable { showEdit = true },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text("Pflichtangaben fehlen: ${fehlend.joinToString(", ")}. Tippe hier zum Ergänzen.",
                        Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            // Status-Chip
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Status", style = MaterialTheme.typography.titleSmall)
                    Surface(
                        color = if (p.isLive) Color(0xFF388E3C) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(if (p.isLive) "Live" else "Entwurf",
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            color = if (p.isLive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium)
                    }
                }
                HorizontalDivider()
            }
            // Daten-Karte
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProduktInfoRow("Titel",       p.title)
                        ProduktInfoRow("Preis",       p.priceFormatted)
                        if (p.priceSmall > 0)
                            ProduktInfoRow("Kleinmenge", "%.2f €".format(p.priceSmall / 100.0))
                        ProduktInfoRow("Rang",        p.ranking.toString())
                        if (p.categoryLabel.isNotBlank())
                            ProduktInfoRow("Kategorie", p.categoryLabel)
                    }
                }
            }
            // Beschreibung
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Beschreibung", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        Text(p.description, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            // Etikett für Kundenbild (Wunschmotiv)
            p.etiketten?.let { etiketten ->
                item(key = "etikett-${p.id}") {
                    EtikettEinstellungenKarte(p.id, etiketten, p.etikettEindruck, onGespeichert = { snackMsg = it })
                }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
}

@Composable
internal fun ProduktInfoRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(90.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

// ─── 3. Edit-Dialog ───────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProduktEditDialog(
    produkt: Produkt,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>, newCategoryId: Int) -> Unit,
) {
    var title         by remember { mutableStateOf(produkt.title) }
    var description   by remember { mutableStateOf(produkt.description) }
    var priceStr      by remember { mutableStateOf("%.2f".format(produkt.price / 100.0)) }
    var priceSmallStr by remember { mutableStateOf("%.2f".format(produkt.priceSmall / 100.0)) }
    var isLive        by remember { mutableStateOf(produkt.isLive) }
    var selectedCategoryId by remember { mutableStateOf(produkt.categoryId) }
    var categoryExpanded   by remember { mutableStateOf(false) }
    // Pflichtangaben: leere Felder mit Vorschlägen vorbelegt
    val angaben = produkt.angaben
    val angabenWerte = remember {
        mutableStateMapOf<String, String>().apply {
            ANGABEN_FELDER.forEach { f -> put(f, angaben?.werte?.get(f)?.takeIf { it.isNotBlank() } ?: angaben?.vorschlag?.get(f) ?: "") }
        }
    }

    val selectedCategoryLabel = categories.find { it.id == selectedCategoryId }?.label
        ?: if (produkt.categoryLabel.isNotBlank()) produkt.categoryLabel else "Keine Kategorie"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Produkt bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Titel") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Beschreibung") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 5)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(priceStr, { priceStr = it }, label = { Text("Preis Brutto (€)") },
                        modifier = Modifier.weight(1f), singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                    OutlinedTextField(priceSmallStr, { priceSmallStr = it }, label = { Text("Kleinmenge Brutto (€)") },
                        modifier = Modifier.weight(1f), singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                }
                // Kategorie-Auswahl
                if (categories.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = categoryExpanded,
                        onExpandedChange = { categoryExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = selectedCategoryLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Kategorie") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(),
                        )
                        ExposedDropdownMenu(
                            expanded = categoryExpanded,
                            onDismissRequest = { categoryExpanded = false },
                        ) {
                            categories.forEach { cat ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(cat.label)
                                            Text("MwSt. ${cat.taxRate} %",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    },
                                    onClick = { selectedCategoryId = cat.id; categoryExpanded = false },
                                )
                            }
                        }
                    }
                }
                if (angaben != null && angaben.art != "keine") {
                    val istLm = angaben.art == "lebensmittel"
                    HorizontalDivider()
                    if (istLm) {
                        Text("Angaben zum Lebensmittel", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text("Werden vor dem Kauf angezeigt. Nettofüllmenge und Lebensmittelunternehmer (dein Name und deine Anschrift) ergänzt die App automatisch.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (angaben.fehlend.isNotEmpty()) Text("Es fehlt noch: " + angaben.fehlend.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        listOf("ursprung" to "Ursprungsland", "zutaten" to "Zutaten (bei Honig nicht nötig)", "allergene" to "Allergene",
                            "alkohol" to "Alkoholgehalt (nur Met o. Ä., z. B. 11 % vol)", "lm_hinweise" to "Hinweise (Aufbewahrung, Verwendung)").forEach { (f, l) ->
                            OutlinedTextField(angabenWerte[f] ?: "", { angabenWerte[f] = it }, label = { Text(l) },
                                modifier = Modifier.fillMaxWidth(), maxLines = 4)
                        }
                    }
                    Text("Produktsicherheit", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Als Hersteller werden dein Name, deine Anschrift und deine E-Mail-Adresse angezeigt." +
                        if (istLm) " Bei Lebensmitteln meist leer lassen." else " Der vorgeschlagene Text ist ein Entwurf – bitte prüfen und anpassen.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(angabenWerte["sicherheit"] ?: "", { angabenWerte["sicherheit"] = it }, label = { Text("Sicherheitshinweise") },
                        modifier = Modifier.fillMaxWidth(), maxLines = 8)
                }
                // Live/Draft-Schieberegler
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Status", style = MaterialTheme.typography.bodyMedium)
                        Text(if (isLive) "Live — im Shop sichtbar" else "Entwurf — nicht sichtbar",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isLive) Color(0xFF388E3C) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = isLive,
                        onCheckedChange = { isLive = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF388E3C)),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val priceInt = ((priceStr.replace(',', '.').toDoubleOrNull() ?: 0.0) * 100).toInt()
                val priceSmallInt = ((priceSmallStr.replace(',', '.').toDoubleOrNull() ?: 0.0) * 100).toInt()
                onSave(mapOf(
                    "title"       to title,
                    "description" to description,
                    "price"       to priceInt.toString(),
                    "priceSmall"  to priceSmallInt.toString(),
                    "status"      to if (isLive) "LIVE" else "DRAFT",
                ) + (if (angaben != null && angaben.art != "keine") ANGABEN_FELDER.associate { "angabe_$it" to (angabenWerte[it] ?: "") } else emptyMap()),
                    selectedCategoryId)
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ─── 4. Neu-anlegen-Dialog ────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProduktCreateDialog(
    onDismiss: () -> Unit,
    onCreate: (newId: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title              by remember { mutableStateOf("") }
    var description        by remember { mutableStateOf("") }
    var priceStr           by remember { mutableStateOf("") }
    var priceSmallStr      by remember { mutableStateOf("") }
    var saving             by remember { mutableStateOf(false) }
    var error              by remember { mutableStateOf<String?>(null) }
    var categories         by remember { mutableStateOf<List<Category>>(emptyList()) }
    var selectedCategoryId by remember { mutableStateOf(0) }
    var categoryExpanded   by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { categories = fetchCategories() }

    val selectedCategoryLabel = categories.find { it.id == selectedCategoryId }?.label ?: "Keine Kategorie"

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Neues Produkt") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Titel *") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Beschreibung") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 5)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(priceStr, { priceStr = it }, label = { Text("Preis Brutto (€)") },
                        modifier = Modifier.weight(1f), singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                    OutlinedTextField(priceSmallStr, { priceSmallStr = it }, label = { Text("Kleinmenge Brutto (€)") },
                        modifier = Modifier.weight(1f), singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                }
                // Kategorie-Auswahl
                if (categories.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = categoryExpanded,
                        onExpandedChange = { categoryExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = selectedCategoryLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Kategorie") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(),
                        )
                        ExposedDropdownMenu(
                            expanded = categoryExpanded,
                            onDismissRequest = { categoryExpanded = false },
                        ) {
                            categories.forEach { cat ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(cat.label)
                                            Text("MwSt. ${cat.taxRate} %",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    },
                                    onClick = { selectedCategoryId = cat.id; categoryExpanded = false },
                                )
                            }
                        }
                    }
                }
                Text("Das Produkt wird als Entwurf angelegt. Status und Bild können anschließend in den Produktdetails geändert werden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && !saving,
                onClick = {
                    scope.launch {
                        saving = true; error = null
                        val priceInt      = ((priceStr.replace(',', '.').toDoubleOrNull() ?: 0.0) * 100).toInt()
                        val priceSmallInt = ((priceSmallStr.replace(',', '.').toDoubleOrNull() ?: 0.0) * 100).toInt()
                        val params = buildMap<String, String> {
                            put("title", title.trim())
                            put("description", description.trim())
                            put("price", priceInt.toString())
                            put("priceSmall", priceSmallInt.toString())
                            if (selectedCategoryId > 0) put("categoryId", selectedCategoryId.toString())
                        }
                        val newId = createProdukt(params)
                        saving = false
                        if (newId > 0) onCreate(newId)
                        else error = "Anlage fehlgeschlagen"
                    }
                }
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Anlegen")
            }
        },
        dismissButton = { TextButton(onClick = { if (!saving) onDismiss() }, enabled = !saving) { Text("Abbrechen") } },
    )
}
