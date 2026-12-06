package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Businessmenü (nur Admin): Etiketten-Designs für den Businessshop ein-/ausblenden, neue hochladen,
// hochgeladene löschen. Ein Design = Hintergrundbild je Format + Farben; die Texte setzt der Server darauf.

private class EtikettDesignEintrag(val key: String, val titel: String, val text: String, val aktiv: Boolean,
                                   val hochgeladen: Boolean, val vorschau: String)

private suspend fun ladeDesigns(): Pair<List<EtikettDesignEintrag>, String>? = try {
    val j = JSONObject(SmhApi.get("$BASE_URL/smh-app/etiketten/designs", timeoutMs = 15_000).body)
    val arr = j.optJSONArray("designs")
    val f = j.optJSONArray("formate")
    val pixel = (0 until (f?.length() ?: 0)).joinToString(" · ") { i ->
        val o = f!!.getJSONObject(i); val p = o.optJSONArray("pixel")
        "${o.optString("name")}: ${p?.optInt(0)} × ${p?.optInt(1)} Pixel"
    }
    (0 until (arr?.length() ?: 0)).map { i ->
        arr!!.getJSONObject(i).let {
            EtikettDesignEintrag(it.optString("key"), it.optString("titel"), it.optString("text"),
                it.optBoolean("aktiv"), it.optBoolean("hochgeladen"), it.optString("vorschau"))
        }
    } to pixel
} catch (_: Exception) { null }

private suspend fun antwort(url: String, felder: Map<String, String>): JSONObject? = try {
    val b = SmhApi.postForm(url, felder).body
    JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
} catch (_: Exception) { null }

@Composable
fun EtikettDesignsScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var designs by remember { mutableStateOf<List<EtikettDesignEintrag>?>(null) }
    var pixelHinweis by remember { mutableStateOf("") }
    var meldung by remember { mutableStateOf<String?>(null) }
    var neuOffen by remember { mutableStateOf(false) }
    var loeschen by remember { mutableStateOf<EtikettDesignEintrag?>(null) }
    var laden by remember { mutableStateOf(0) }

    LaunchedEffect(laden) {
        val r = ladeDesigns()
        if (r == null) meldung = "Die Designs konnten nicht geladen werden." else { designs = r.first; pixelHinweis = r.second }
    }

    if (neuOffen) {
        NeuesDesignScreen(pixelHinweis, onBack = { neuOffen = false }, onFertig = { neuOffen = false; meldung = "Design hochgeladen"; laden++ })
        return
    }

    loeschen?.let { d ->
        AlertDialog(
            onDismissRequest = { loeschen = null },
            title = { Text("Design löschen?") },
            text = { Text("„${d.titel}“ wird dauerhaft entfernt. Ist es schon in Entwürfen verwendet, kann es nur ausgeblendet werden.") },
            confirmButton = {
                Button(onClick = {
                    loeschen = null
                    scope.launch {
                        val j = antwort("$BASE_URL/smh-app/etiketten/designloeschen", mapOf("key" to d.key))
                        meldung = if (j?.optBoolean("success") == true) "Design gelöscht" else j?.optString("error") ?: "Löschen fehlgeschlagen"
                        laden++
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { loeschen = null }) { Text("Abbrechen") } },
        )
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Etiketten-Designs", canNavigateBack = true, onNavigateBack = onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { neuOffen = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Neues Design") })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Nur aktive Designs werden den Imkern bei den Nassklebeetiketten angeboten. Bereits erstellte Entwürfe behalten ihr Design.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            meldung?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            val liste = designs
            if (liste == null) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else liste.forEach { d ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesignVorschau(d.vorschau)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text((if (d.hochgeladen) "Hochgeladen" else "Mitgeliefert") + (if (d.text.isNotBlank()) " · ${d.text}" else ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (d.hochgeladen) IconButton(onClick = { loeschen = d }) {
                                Icon(Icons.Default.Delete, "Design löschen", tint = MaterialTheme.colorScheme.error)
                            }
                            Switch(checked = d.aktiv, onCheckedChange = { an ->
                                scope.launch {
                                    val j = antwort("$BASE_URL/smh-app/etiketten/designstatus", mapOf("key" to d.key, "aktiv" to if (an) "1" else ""))
                                    meldung = if (j?.optBoolean("success") == true) (if (an) "„${d.titel}“ wird angeboten" else "„${d.titel}“ ist ausgeblendet")
                                              else j?.optString("error")?.ifBlank { null } ?: "Ändern fehlgeschlagen"
                                    laden++
                                }
                            })
                        }
                    }
                }
            }
            Spacer(Modifier.height(80.dp))
        }
    }
}

@Composable
private fun DesignVorschau(url: String) {
    var bild by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { bild = ladeBytes(url)?.let { withContext(Dispatchers.Default) { it.decodeImageBitmap() } } }
    Box(Modifier.fillMaxWidth().aspectRatio(145f / 55f).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center) {
        bild?.let { Image(it, "Vorschau des Designs", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } ?: CircularProgressIndicator(Modifier.size(20.dp))
    }
}

private val TEXTFARBEN = listOf("3B2A12" to "Dunkelbraun", "141414" to "Schwarz", "1B3A5C" to "Dunkelblau", "F3E9D2" to "Hell")
private val AKZENTFARBEN = listOf("5E8C3A" to "Grün", "8A5A0B" to "Honig", "C0392B" to "Rot", "E0B04A" to "Gold", "141414" to "Schwarz")

private fun farbe(hex: String) = Color(("FF$hex").toLong(16))

@Composable
private fun NeuesDesignScreen(pixelHinweis: String, onBack: () -> Unit, onFertig: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var beschreibung by remember { mutableStateOf("") }
    var textfarbe by remember { mutableStateOf("3B2A12") }
    var akzentfarbe by remember { mutableStateOf("5E8C3A") }
    var mitFeld by remember { mutableStateOf(false) }
    var unten by remember { mutableStateOf("3.5") }
    var bild500 by remember { mutableStateOf<PickedImage?>(null) }
    var bild250 by remember { mutableStateOf<PickedImage?>(null) }
    var vorschau500 by remember { mutableStateOf<ImageBitmap?>(null) }
    var vorschau250 by remember { mutableStateOf<ImageBitmap?>(null) }
    var sendet by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    val waehler500 = rememberImagePicker { bild500 = it }
    val waehler250 = rememberImagePicker { bild250 = it }
    LaunchedEffect(bild500) { vorschau500 = bild500?.let { b -> withContext(Dispatchers.Default) { b.bytes.decodeImageBitmap() } } }
    LaunchedEffect(bild250) { vorschau250 = bild250?.let { b -> withContext(Dispatchers.Default) { b.bytes.decodeImageBitmap() } } }

    Scaffold(topBar = { SmhTopBar(title = "Neues Etiketten-Design", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Ein Design ist ein Hintergrundbild im Etikettformat. Sorte, Füllmenge, Pflichtfelder, Bildfenster und den Imker-Eindruck setzt der Server darauf – " +
                "lass diese Bereiche im Bild ruhig (links Sorte, Mitte Bildfenster, rechts Füllmenge und Imker-Angaben).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(beschreibung, { beschreibung = it.take(80) }, label = { Text("Kurzbeschreibung (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            HintergrundWahl("Hintergrund 500 g (Pflicht)", "145 × 55 mm · 1713 × 650 Pixel (300 dpi) · PNG oder JPG",
                vorschau500, 1713, 650, streng = true) { waehler500.pickFromGallery() }
            HintergrundWahl("Hintergrund 250 g (optional)", "125 × 42 mm · 1476 × 496 Pixel (300 dpi) · PNG oder JPG – ohne eigenes Bild wird es aus dem 500-g-Bild geschnitten",
                vorschau250, 1476, 496) { waehler250.pickFromGallery() }

            FarbWahl("Textfarbe", TEXTFARBEN, textfarbe) { textfarbe = it }
            FarbWahl("Akzentfarbe („Honig aus der Region“)", AKZENTFARBEN, akzentfarbe) { akzentfarbe = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Weißes Feld hinter dem Imker-Eindruck", style = MaterialTheme.typography.bodyMedium)
                    Text("Für unruhige Hintergründe, damit die Anschrift lesbar bleibt.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(mitFeld, { mitFeld = it })
            }
            Text("Abstand des Imker-Eindrucks vom unteren Rand", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("3.5" to "3,5 mm", "8" to "8 mm", "12" to "12 mm (über Motiv am Rand)").forEach { (w, l) ->
                    FilterChip(selected = unten == w, onClick = { unten = w }, label = { Text(l) })
                }
            }
            fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = {
                    val b5 = bild500 ?: return@Button
                    sendet = true; fehler = null
                    scope.launch {
                        try {
                            val dateien = buildList {
                                add(SmhApi.MultipartDatei("hintergrund500", b5.fileName, b5.mimeType, b5.bytes))
                                bild250?.let { add(SmhApi.MultipartDatei("hintergrund250", it.fileName, it.mimeType, it.bytes)) }
                            }
                            val felder = mapOf("name" to name, "beschreibung" to beschreibung, "textfarbe" to textfarbe,
                                "akzentfarbe" to akzentfarbe, "rahmenfarbe" to "FFFFFF", "grundfarbe" to "FFFFFF",
                                "eindruckFeld" to if (mitFeld) "1" else "", "eindruckUnten" to unten)
                            val b = SmhApi.postMultipartDateien("$BASE_URL/smh-app/etiketten/designneu", felder, dateien, 120_000).body
                            val j = JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
                            if (j.optBoolean("success")) onFertig() else fehler = j.optString("error").ifBlank { "Hochladen fehlgeschlagen" }
                        } catch (e: Exception) { fehler = "Keine Verbindung zum Server." }
                        sendet = false
                    }
                },
                enabled = name.trim().length >= 3 && bild500 != null && !sendet,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { if (sendet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Design hochladen") }
            Text("Neue Designs sind sofort aktiv. In der Liste siehst du die Vorschau mit Mustertexten und kannst es wieder ausblenden.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HintergrundWahl(titel: String, format: String, bild: ImageBitmap?, sollB: Int, sollH: Int, streng: Boolean = false, onWaehlen: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(titel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(format, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.fillMaxWidth().aspectRatio(sollB.toFloat() / sollH).clip(RoundedCornerShape(6.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onWaehlen),
            contentAlignment = Alignment.Center) {
            if (bild != null) Image(bild, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Photo, null); Spacer(Modifier.width(6.dp)); Text("Bild wählen")
            }
        }
        // Größe des gewählten Bildes prüfen (gleiches Seitenverhältnis wie auf dem Server, ±4 %)
        bild?.let {
            val soll = sollB.toFloat() / sollH
            val ist = it.width.toFloat() / it.height
            val formatOk = kotlin.math.abs(ist - soll) / soll <= 0.04f
            val groesseOk = it.width >= sollB / 2
            val (text, ok) = when {
                !groesseOk -> "Gewählt: ${it.width} × ${it.height} Pixel – zu klein (mindestens ${sollB / 2} Pixel breit)" to false
                !formatOk && streng -> "Gewählt: ${it.width} × ${it.height} Pixel – falsches Seitenverhältnis, bitte ein Bild im Format $sollB × $sollH wählen" to false
                !formatOk -> "Gewählt: ${it.width} × ${it.height} Pixel – anderes Seitenverhältnis, wird mittig beschnitten" to false
                it.width == sollB && it.height == sollH -> "Gewählt: ${it.width} × ${it.height} Pixel – passt genau" to true
                else -> "Gewählt: ${it.width} × ${it.height} Pixel – passendes Format, wird auf $sollB × $sollH umgerechnet" to true
            }
            Text(text, style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun FarbWahl(titel: String, farben: List<Pair<String, String>>, gewaehlt: String, onWahl: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(titel, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            farben.forEach { (hex, name) ->
                FilterChip(selected = gewaehlt == hex, onClick = { onWahl(hex) }, label = { Text(name) },
                    leadingIcon = { Box(Modifier.size(16.dp).clip(CircleShape).background(farbe(hex)).border(1.dp, Color.Gray, CircleShape)) })
            }
        }
    }
}
