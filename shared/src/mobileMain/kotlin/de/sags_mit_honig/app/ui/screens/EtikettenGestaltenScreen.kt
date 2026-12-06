package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.BildBearbeitung
import de.sags_mit_honig.app.ui.components.BildEditor
import de.sags_mit_honig.app.ui.components.Bildformat
import de.sags_mit_honig.app.ui.components.Etikett
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.media.ShareAttachment
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.media.rememberSharer
import de.sags_mit_honig.shared.net.SmhApi
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Businessshop: Nassklebeetiketten gestalten. Das Etikett zeichnet der Server (gleich wie im
// Korrekturabzug und in der Druckdatei); die App zeigt die Vorschau und sammelt die Angaben.

private class EtikettenKatalog(
    val produktId: Int?, val pack: Int,
    val formate: List<Triple<String, String, Int>>,   // Größe, Name, Preis (Cent je Pack)
    val designs: List<Pair<String, String>>,          // Schlüssel, Titel
    val sorten: List<String>,
    val imker: String, val strasse: String, val ort: String,
    val grund: Map<String, String> = emptyMap(),       // Grundfarbe je Design (Hex) für die Abschwächung
    val hgAufpreis: Int = 0,                           // Aufpreis je Pack für eigenen Hintergrund (Cent)
    val packJeFormat: Map<String, Pair<Int, Int>> = emptyMap(),   // Größe → (Etiketten je Pack, je Bogen)
)

private suspend fun ladeEtikettenKatalog(): EtikettenKatalog? = try {
    val j = JSONObject(SmhApi.get("$BASE_URL/smh-app/etiketten/katalog", timeoutMs = 15_000).body)
    val v = j.optJSONObject("vorbelegung")
    val f = j.optJSONArray("formate"); val d = j.optJSONArray("designs"); val s = j.optJSONArray("sorten")
    EtikettenKatalog(
        produktId = j.optJSONObject("produkt")?.optInt("id"),
        pack = j.optInt("pack", 250),
        formate = (0 until (f?.length() ?: 0)).map { i -> f!!.getJSONObject(i).let { Triple(it.optString("groesse"), it.optString("name"), it.optInt("preis")) } },
        designs = (0 until (d?.length() ?: 0)).map { i -> d!!.getJSONObject(i).let { it.optString("key") to it.optString("titel") } },
        sorten = (0 until (s?.length() ?: 0)).map { s!!.optString(it) },
        imker = v?.optString("name").orEmpty(), strasse = v?.optString("strasse").orEmpty(), ort = v?.optString("ort").orEmpty(),
        grund = (0 until (d?.length() ?: 0)).associate { i -> d!!.getJSONObject(i).let { it.optString("key") to it.optString("grund", "FFFFFF") } },
        hgAufpreis = j.optInt("hgAufpreis"),
        packJeFormat = (0 until (f?.length() ?: 0)).associate { i -> f!!.getJSONObject(i).let {
            it.optString("groesse") to (it.optInt("pack", j.optInt("pack", 250)) to it.optInt("jeBogen", 0)) } },
    )
} catch (_: Exception) { null }

private fun enc(t: String) = t.encodeURLParameter()

/** Hex-Farbe "FBF7F0" als Compose-Farbe. */
private fun hexFarbe(hex: String): androidx.compose.ui.graphics.Color =
    androidx.compose.ui.graphics.Color((0xFF000000 or (hex.trim('#').toLongOrNull(16) ?: 0xFFFFFF)).toInt())

private fun cent(c: Int) = (c / 100).toString() + "," + (c % 100).toString().padStart(2, '0') + " €"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EtikettenGestaltenScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val share = rememberSharer()
    val fokus = LocalFocusManager.current
    // Tastatur: "Weiter" springt zum nächsten Feld, "Fertig" klappt sie ein
    val weiter = KeyboardOptions(imeAction = ImeAction.Next)
    val fertig = KeyboardOptions(imeAction = ImeAction.Done)
    val aktionen = KeyboardActions(onNext = { fokus.moveFocus(FocusDirection.Down) }, onDone = { fokus.clearFocus() })
    var katalog by remember { mutableStateOf<EtikettenKatalog?>(null) }
    var ladeFehler by remember { mutableStateOf(false) }

    var groesse by remember { mutableStateOf("3") }
    var design by remember { mutableStateOf("wiese") }
    var sorte by remember { mutableStateOf("Blütenhonig") }
    var herkunft by remember { mutableStateOf("Deutschland") }   // Herkunftsländer, mit Komma getrennt
    var imker by remember { mutableStateOf("") }
    var strasse by remember { mutableStateOf("") }
    var ort by remember { mutableStateOf("") }
    var web by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var mitBild by remember { mutableStateOf(false) }
    var bildCode by remember { mutableStateOf<String?>(null) }
    var gewaehlt by remember { mutableStateOf<PickedImage?>(null) }
    var bildLaedt by remember { mutableStateOf(false) }
    var meldung by remember { mutableStateOf<String?>(null) }
    var korrekturCode by remember { mutableStateOf<String?>(null) }
    var gepruft by remember { mutableStateOf(false) }
    var rechte by remember { mutableStateOf(false) }
    var arbeitet by remember { mutableStateOf(false) }
    var showCart by remember { mutableStateOf(false) }
    var lupeOffen by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf("wabe") }      // Bildfenster: wabe | rechteck
    var mitLos by remember { mutableStateOf(true) }      // Feld für die Los-Nr.
    var mitQr by remember { mutableStateOf(false) }      // QR-Code zur eigenen Imkerseite
    // Eigener Hintergrund: Bild aufs Etikettformat zugeschnitten, Abschwächung per Regler (Live-Vorschau)
    var mitHg by remember { mutableStateOf(false) }
    var hgGewaehlt by remember { mutableStateOf<PickedImage?>(null) }
    var hgCode by remember { mutableStateOf<String?>(null) }
    var hgBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var hgAb by remember { mutableStateOf(60f) }
    var hgLaedt by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val k = ladeEtikettenKatalog()
        if (k == null) ladeFehler = true else {
            katalog = k; imker = k.imker; strasse = k.strasse; ort = k.ort
            k.designs.firstOrNull()?.let { design = it.first }
        }
    }

    val etikett = Etikett.standard(groesse)
    // Seitenverhältnis des Bildfensters: Wabe (Sechseck, Spitze oben) bzw. Rechteck
    val fensterVerhaeltnis = if (form == "rechteck") 39f / 41f else 0.866f
    val bearbeitung = remember(groesse, form) { BildBearbeitung(listOf(Bildformat(if (form == "rechteck") "Rechteck" else "Wabe", fensterVerhaeltnis))) }
    val waehler = rememberImagePicker { gewaehlt = it; bildCode = null; mitBild = true }
    LaunchedEffect(gewaehlt, groesse) { bearbeitung.neuesBild() }
    val hgBearbeitung = remember(groesse) { BildBearbeitung(listOf(Bildformat("Etikett", etikett.breite / etikett.hoehe))) }
    val hgWaehler = rememberImagePicker { hgGewaehlt = it; hgCode = null; hgBitmap = null; mitHg = true }
    LaunchedEffect(hgGewaehlt, groesse) { hgBearbeitung.neuesBild() }
    val hgAktiv = mitHg && hgCode != null && hgBitmap != null

    // Jede Änderung macht einen erstellten Korrekturabzug ungültig
    LaunchedEffect(groesse, design, sorte, herkunft, imker, strasse, ort, web, email, bildCode, mitBild, form, mitLos, mitQr, mitHg, hgCode, hgAb.toInt()) { korrekturCode = null; gepruft = false }

    // Vorschau vom Server, kurz entprellt beim Tippen
    val basisUrl = "$BASE_URL/etikettentwurf/vorschau?design=$design&groesse=$groesse&sorte=${enc(sorte)}" +
        "&herkunft=${enc(herkunft.trim().ifBlank { "Deutschland" })}" +
        "&imker=${enc(imker)}&strasse=${enc(strasse)}&ort=${enc(ort)}&web=${enc(web)}&email=${enc(email)}" + (if (mitBild && bildCode != null) "&bild=$bildCode" else "") +
        "&form=$form&los=${if (mitLos) 1 else 0}&qr=${if (mitQr) 1 else 0}"
    // Vollständiges Etikett (Lupe, Vorschau ohne eigenen Hintergrund) und durchsichtige Ebene für die Live-Vorschau
    val vorschauUrl = basisUrl + (if (hgAktiv) "&hgBild=$hgCode&hgAb=${hgAb.toInt()}" else "")
    val ebenenUrl = "$basisUrl&ebenen=1"
    var vorschau by remember { mutableStateOf<ImageBitmap?>(null) }
    var ebene by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(basisUrl, hgAktiv, katalog) {
        if (katalog == null) return@LaunchedEffect
        delay(450)
        if (hgAktiv) ladeBytes(ebenenUrl)?.let { b -> withContext(Dispatchers.Default) { b.decodeImageBitmap() } }?.let { ebene = it }
        else ladeBytes(vorschauUrl)?.let { b -> withContext(Dispatchers.Default) { b.decodeImageBitmap() } }?.let { vorschau = it }
    }

    val fehlt = buildList {
        if (sorte.trim().length < 3) add("Sorte")
        if (imker.trim().length < 3) add("Name der Imkerei")
        if (strasse.trim().length < 3) add("Straße")
        if (!Regex("""\d{4,5}\s+\S""").containsMatchIn(ort)) add("PLZ und Ort")
        if (mitBild && bildCode == null) add("Bild hochladen")
        if (mitHg && hgCode == null) add("Hintergrund übernehmen")
    }

    if (showCart) {
        CartScreen(onBack = { showCart = false })
        return
    }

    if (lupeOffen) {
        EtikettLupe(url = "$vorschauUrl&px=16", vorschau = vorschau, verhaeltnis = etikett.breite / etikett.hoehe,
            onSchliessen = { lupeOffen = false })
    }

    Scaffold(topBar = { SmhTopBar(title = "Nassklebeetiketten", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        val k = katalog
        if (k == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (ladeFehler) Text("Die Etiketten konnten nicht geladen werden.") else CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding()
                // Tippen neben die Felder klappt die Tastatur ein
                .pointerInput(Unit) { detectTapGestures(onTap = { fokus.clearFocus() }) }
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (k.produktId == null) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Text("Die Etiketten sind im Businessshop noch nicht freigeschaltet. Gestalten und Korrekturabzug gehen schon.",
                        Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            // Vorschau
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(etikett.breite / etikett.hoehe).clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = vorschau != null || hgAktiv, onClickLabel = "Etikett vergrößern") { lupeOffen = true },
                        contentAlignment = Alignment.Center) {
                        if (hgAktiv) {
                            LiveEtikett(hgBitmap!!, hexFarbe(k.grund[design] ?: "FFFFFF"), hgAb / 100f, ebene)
                        } else vorschau?.let { Image(it, "Vorschau des Etiketts", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                            ?: CircularProgressIndicator(Modifier.size(24.dp))
                        // Lupe
                        if (vorschau != null || hgAktiv) Surface(
                            shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                        ) {
                            Icon(Icons.Default.ZoomIn, "Etikett vergrößern", Modifier.padding(6.dp).size(20.dp),
                                tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    Text("${etikett.text().substringBefore(" ·")} · nassklebend", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Format
            Abschnitt("Format") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    k.formate.forEach { (g, name, preis) ->
                        FilterChip(selected = groesse == g, onClick = { groesse = g; bildCode = null; gewaehlt = null; mitBild = false
                                hgCode = null; hgBitmap = null; hgGewaehlt = null; mitHg = false },
                            label = { Text(if (preis > 0) "$name · ${cent(preis + (if (hgAktiv) k.hgAufpreis else 0))}" else name) })
                    }
                }
                val (pack, jeBogen) = k.packJeFormat[groesse] ?: (k.pack to 0)
                Text("Preis je Pack mit $pack Etiketten" + (if (jeBogen > 0) " (${pack / jeBogen} Bogen à $jeBogen)" else "") +
                    ". Die Anzahl der Packs änderst du im Warenkorb.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Design
            Abschnitt("Design") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    k.designs.forEach { (key, titel) ->
                        val an = design == key
                        Column(
                            Modifier.width(150.dp).clip(RoundedCornerShape(10.dp))
                                .border(if (an) 2.dp else 1.dp, if (an) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                .clickable { design = key }.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            DesignBild("$BASE_URL/etikettentwurf/vorschau?design=$key&groesse=3&sorte=${enc(titel)}&imker=&strasse=&ort=&form=$form")
                            Text(titel, style = MaterialTheme.typography.labelMedium, fontWeight = if (an) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }

            // Angaben
            Abschnitt("Angaben auf dem Etikett") {
                var offen by remember { mutableStateOf(false) }
                // Sorte aus der Liste wählen (ohne Tastatur); eigene Sorte über den letzten Eintrag
                var eigeneSorte by remember { mutableStateOf(sorte !in k.sorten) }
                ExposedDropdownMenuBox(expanded = offen, onExpandedChange = { offen = it }) {
                    OutlinedTextField(
                        value = if (eigeneSorte) "Andere Sorte" else sorte, onValueChange = {}, readOnly = true,
                        label = { Text("Sorte") }, singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(offen) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded = offen, onDismissRequest = { offen = false }) {
                        k.sorten.forEach { s ->
                            DropdownMenuItem(text = { Text(s) }, onClick = { sorte = s; eigeneSorte = false; offen = false })
                        }
                        DropdownMenuItem(text = { Text("Andere Sorte eingeben …") }, onClick = { eigeneSorte = true; sorte = ""; offen = false })
                    }
                }
                if (eigeneSorte) {
                    OutlinedTextField(sorte, { sorte = it.take(40) }, label = { Text("Eigene Sorte") }, singleLine = true,
                        keyboardOptions = weiter, keyboardActions = aktionen, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(herkunft, { herkunft = it.take(200) }, label = { Text("Herkunftsländer") }, singleLine = true,
                    supportingText = { Text("Mit Komma trennen. Nur Deutschland: „Honig aus Deutschland“, sonst „Honig aus der Region“ und die Länder klein unten links.") },
                    keyboardOptions = weiter, keyboardActions = aktionen, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(imker, { imker = it.take(60) }, label = { Text("Imkerei") }, singleLine = true,
                    keyboardOptions = weiter, keyboardActions = aktionen, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(strasse, { strasse = it.take(60) }, label = { Text("Straße und Hausnummer") }, singleLine = true,
                    keyboardOptions = weiter, keyboardActions = aktionen, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ort, { ort = it.take(60) }, label = { Text("PLZ und Ort") }, singleLine = true,
                    keyboardOptions = weiter, keyboardActions = aktionen, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(web, { web = it.take(60) }, label = { Text("Website (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    keyboardActions = aktionen, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it.take(60) }, label = { Text("E-Mail (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                    keyboardActions = aktionen, modifier = Modifier.fillMaxWidth())
                Text("Unten rechts steht deine Imkerei mit Anschrift, vorbelegt aus deinem Konto. Website und E-Mail werden nur gedruckt, wenn du sie ausfüllst.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Hintergrund
            Abschnitt("Hintergrund") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !mitHg, onClick = { mitHg = false }, label = { Text("Design-Hintergrund") })
                    FilterChip(selected = mitHg, onClick = { mitHg = true }, label = { Text("Eigenes Bild") })
                }
                if (mitHg) {
                    if (k.hgAufpreis > 0) Text("Aufpreis für einen eigenen Hintergrund: ${cent(k.hgAufpreis)} je Pack.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { hgWaehler.pickFromGallery() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Photo, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Galerie")
                        }
                        OutlinedButton(onClick = { hgWaehler.takePhoto() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Kamera")
                        }
                    }
                    hgGewaehlt?.let { bild ->
                        if (hgCode == null) {
                            BildEditor(bild.bytes, hgBearbeitung, hoehe = 160.dp)
                            Button(
                                onClick = {
                                    hgLaedt = true; meldung = null
                                    scope.launch {
                                        try {
                                            val fertig = withContext(Dispatchers.Default) { hgBearbeitung.anwenden(bild) }
                                            val antwort = SmhApi.postMultipart("$BASE_URL/smh-app/etiketten/bild", mapOf("groesse" to groesse),
                                                "bild", fertig.fileName, fertig.mimeType, fertig.bytes, 60_000).body
                                            val j = JSONObject(antwort.substring(antwort.indexOf('{').coerceAtLeast(0)))
                                            if (j.optBoolean("success")) {
                                                hgBitmap = withContext(Dispatchers.Default) { fertig.bytes.decodeImageBitmap() }
                                                hgCode = j.optString("bild")
                                            } else meldung = j.optString("error").ifBlank { "Upload fehlgeschlagen" }
                                        } catch (e: Exception) { meldung = "Upload fehlgeschlagen" }
                                        hgLaedt = false
                                    }
                                },
                                enabled = !hgLaedt, modifier = Modifier.fillMaxWidth(),
                            ) { if (hgLaedt) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Hintergrund übernehmen") }
                        } else {
                            TextButton(onClick = { hgCode = null; hgBitmap = null }) { Text("Ausschnitt ändern") }
                        }
                    }
                    if (hgAktiv) {
                        // Vorschau direkt am Regler: Die große oben ist hier aus dem Bild gescrollt
                        Box(Modifier.fillMaxWidth().aspectRatio(etikett.breite / etikett.hoehe).clip(RoundedCornerShape(4.dp))
                            .clickable(onClickLabel = "Etikett vergrößern") { lupeOffen = true }, contentAlignment = Alignment.Center) {
                            LiveEtikett(hgBitmap!!, hexFarbe(k.grund[design] ?: "FFFFFF"), hgAb / 100f, ebene)
                        }
                        Text("Hintergrund abschwächen: ${hgAb.toInt()} %", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = hgAb, onValueChange = { hgAb = it }, valueRange = 0f..90f)
                        Text("Je kräftiger das Bild, desto stärker abschwächen – sonst sind Sorte und Pflichtangaben schlecht lesbar.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Mitte
            Abschnitt("In der Mitte") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !mitBild, onClick = { mitBild = false }, label = { Text("Wabenfoto") })
                    FilterChip(selected = mitBild, onClick = { mitBild = true }, label = { Text("Eigenes Logo/Bild") })
                }
                if (mitBild) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { waehler.pickFromGallery() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Photo, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Galerie")
                        }
                        OutlinedButton(onClick = { waehler.takePhoto() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Kamera")
                        }
                    }
                    gewaehlt?.let { bild ->
                        if (bildCode == null) {
                            BildEditor(bild.bytes, bearbeitung, hoehe = 220.dp)
                            Button(
                                onClick = {
                                    bildLaedt = true; meldung = null
                                    scope.launch {
                                        try {
                                            val fertig = withContext(Dispatchers.Default) { bearbeitung.anwenden(bild) }
                                            val antwort = SmhApi.postMultipart("$BASE_URL/smh-app/etiketten/bild", mapOf("groesse" to groesse),
                                                "bild", fertig.fileName, fertig.mimeType, fertig.bytes, 60_000).body
                                            val j = JSONObject(antwort.substring(antwort.indexOf('{').coerceAtLeast(0)))
                                            if (j.optBoolean("success")) bildCode = j.optString("bild")
                                            else meldung = j.optString("error").ifBlank { "Upload fehlgeschlagen" }
                                        } catch (e: Exception) { meldung = "Upload fehlgeschlagen" }
                                        bildLaedt = false
                                    }
                                },
                                enabled = !bildLaedt, modifier = Modifier.fillMaxWidth(),
                            ) { if (bildLaedt) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Bild übernehmen") }
                        } else {
                            TextButton(onClick = { bildCode = null }) { Text("Ausschnitt ändern") }
                        }
                    }
                }
            }

            // Form des Bildfensters und Zusätze
            Abschnitt("Bildfenster und Zusätze") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = form == "wabe", onClick = { form = "wabe" }, label = { Text("Wabe") })
                    FilterChip(selected = form == "rechteck", onClick = { form = "rechteck" }, label = { Text("Rechteck") })
                }
                Schalter("Feld für die Los-Nr.", "Ohne Los-Nr. muss das Mindesthaltbarkeitsdatum mindestens Tag und Monat enthalten.", mitLos) { mitLos = it }
                Schalter("QR-Code zu deiner Imkerseite", "Auf weißem Feld, damit er sich gut scannen lässt. Er führt zu deiner Seite bei sags-mit-honig und von dort in die App.", mitQr) { mitQr = it }
            }

            // Pflichtangaben
            Abschnitt("Pflichtangaben-Check") {
                PflichtZeile("Sorte: ${sorte.ifBlank { "–" }}", sorte.trim().length >= 3)
                PflichtZeile("Füllmenge ${if (groesse == "2") "250 g" else "500 g"} in 6 mm Schrift (mind. 4 mm)", true)
                PflichtZeile("Imkerei mit Anschrift", imker.trim().length >= 3 && strasse.trim().length >= 3 && Regex("""\d{4,5}\s+\S""").containsMatchIn(ort))
                PflichtZeile(if (mitLos) "Ursprungsland, Felder für Mindesthaltbarkeit und Los-Nr." else "Ursprungsland, Feld für Mindesthaltbarkeit (mit Tag und Monat)", true)
            }

            meldung?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            // Korrekturabzug
            OutlinedButton(
                onClick = {
                    fokus.clearFocus()
                    arbeitet = true; meldung = null
                    scope.launch {
                        try {
                            val felder = mapOf("design" to design, "groesse" to groesse, "sorte" to sorte, "imker" to imker,
                                "strasse" to strasse, "ort" to ort, "web" to web, "email" to email, "bild" to (if (mitBild) bildCode.orEmpty() else ""),
                                "form" to form, "los" to (if (mitLos) "1" else "0"), "qr" to (if (mitQr) "1" else "0"),
                                "hgBild" to (if (hgAktiv) hgCode.orEmpty() else ""), "hgAb" to hgAb.toInt().toString(),
                                "herkunft" to herkunft.trim().ifBlank { "Deutschland" })
                            val j = JSONObject(SmhApi.postForm("$BASE_URL/smh-app/etiketten/entwurf", felder).body.let { it.substring(it.indexOf('{').coerceAtLeast(0)) })
                            if (j.optBoolean("success")) {
                                val code = j.optString("code")
                                val pdf = ladeBytes(j.optString("pdf"))
                                if (pdf != null && pdf.size > 4 && pdf.decodeToString(0, 4) == "%PDF") {
                                    korrekturCode = code
                                    share("Korrekturabzug Etiketten", "Korrekturabzug Nassklebeetiketten",
                                        ShareAttachment("korrekturabzug-$code.pdf", "application/pdf", pdf))
                                } else meldung = "Der Korrekturabzug konnte nicht erstellt werden."
                            } else meldung = j.optString("error").ifBlank { "Der Entwurf konnte nicht gespeichert werden." }
                        } catch (e: Exception) { meldung = "Keine Verbindung zum Server." }
                        arbeitet = false
                    }
                },
                enabled = fehlt.isEmpty() && !arbeitet, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                if (arbeitet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (fehlt.isEmpty()) "Korrekturabzug als PDF" else "Bitte ergänzen: ${fehlt.joinToString()}")
            }

            if (korrekturCode != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Haken("Sorte, Imkerei, Anschrift und Füllmenge sind richtig – so soll gedruckt werden.", gepruft) { gepruft = it }
                        if (mitBild || hgAktiv) Haken("Ich habe die Rechte an Logo und Bildern auf dem Etikett (auch am Hintergrund).", rechte) { rechte = it }
                    }
                }
                Button(
                    onClick = {
                        val pid = k.produktId ?: return@Button
                        arbeitet = true; meldung = null
                        scope.launch {
                            try {
                                val r = SmhApi.get("$BASE_URL/cart/add/${pid}_$groesse/${korrekturCode}etk" + (if (rechte && (mitBild || hgAktiv)) "?rechte=1" else ""))
                                val ort2 = r.location ?: ""
                                if (ort2.contains("/product/")) meldung = "Der Entwurf konnte nicht in den Warenkorb gelegt werden."
                                else when (addToCartErgebnis(r.code, ort2)) {
                                    AddToCartResult.SUCCESS -> showCart = true
                                    else -> meldung = "Der Entwurf konnte nicht in den Warenkorb gelegt werden."
                                }
                            } catch (e: Exception) { meldung = "Keine Verbindung zum Server." }
                            arbeitet = false
                        }
                    },
                    enabled = k.produktId != null && gepruft && (rechte || !(mitBild || hgAktiv)) && !arbeitet,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("In den Warenkorb") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Live-Vorschau: eigenes Bild, darüber die Abschwächung in der Grundfarbe, darüber Texte und Fenster vom Server. */
@Composable
private fun LiveEtikett(bild: ImageBitmap, grund: Color, abschwaechung: Float, ebene: ImageBitmap?) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Image(bild, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Box(Modifier.fillMaxSize().background(grund.copy(alpha = abschwaechung)))
        if (ebene != null) Image(ebene, "Vorschau des Etiketts", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        else CircularProgressIndicator(Modifier.size(24.dp))
    }
}

@Composable
private fun Abschnitt(titel: String, inhalt: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(titel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            inhalt()
        }
    }
}

@Composable
private fun PflichtZeile(text: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(if (ok) Icons.Default.CheckCircle else Icons.Outlined.Error, null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Schalter(titel: String, hinweis: String, an: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!an) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(titel, style = MaterialTheme.typography.bodyMedium)
            Text(hinweis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = an, onCheckedChange = onChange)
    }
}

@Composable
private fun Haken(text: String, an: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!an) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(an, onChange)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DesignBild(url: String) {
    var bild by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { bild = ladeBytes(url)?.let { withContext(Dispatchers.Default) { it.decodeImageBitmap() } } }
    Box(Modifier.fillMaxWidth().aspectRatio(145f / 55f).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        bild?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

/** Lupe: Etikett in hoher Auflösung, mit zwei Fingern oder Doppeltippen vergrößern und verschieben. */
@Composable
private fun EtikettLupe(url: String, vorschau: ImageBitmap?, verhaeltnis: Float, onSchliessen: () -> Unit) {
    var scharf by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { scharf = ladeBytes(url)?.let { withContext(Dispatchers.Default) { it.decodeImageBitmap() } } }
    var zoom by remember { mutableStateOf(1f) }
    var versatz by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onSchliessen,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xF2141414))) {
            val breitePx = constraints.maxWidth.toFloat()
            val hoehePx = breitePx / verhaeltnis
            fun begrenzen(o: androidx.compose.ui.geometry.Offset, z: Float): androidx.compose.ui.geometry.Offset {
                val maxX = (breitePx * z - breitePx) / 2f
                val maxY = ((hoehePx * z - constraints.maxHeight).coerceAtLeast(0f)) / 2f
                return androidx.compose.ui.geometry.Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
            }
            val bild = scharf ?: vorschau
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, z, _ ->
                            val neu = (zoom * z).coerceIn(1f, 6f)
                            versatz = begrenzen(versatz + pan, neu)
                            zoom = neu
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = {
                            if (zoom > 1.2f) { zoom = 1f; versatz = androidx.compose.ui.geometry.Offset.Zero } else zoom = 3f
                        })
                    },
                contentAlignment = Alignment.Center,
            ) {
                bild?.let {
                    Image(it, "Etikett vergrößert", contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().aspectRatio(verhaeltnis).graphicsLayer {
                            scaleX = zoom; scaleY = zoom; translationX = versatz.x; translationY = versatz.y
                        })
                } ?: CircularProgressIndicator()
            }
            // Schließen und Hinweis auf dunklem Grund, damit sie auch über dem vergrößerten Etikett sichtbar bleiben
            Surface(shape = RoundedCornerShape(50), color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = 12.dp)) {
                IconButton(onClick = onSchliessen) {
                    Icon(Icons.Default.Close, "Schließen", tint = androidx.compose.ui.graphics.Color.White)
                }
            }
            Surface(shape = RoundedCornerShape(12.dp), color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp, start = 16.dp, end = 16.dp)) {
                Text(
                    if (scharf == null) "Lädt in voller Schärfe …" else "Mit zwei Fingern zoomen und verschieben · Doppeltippen vergrößert",
                    color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}
