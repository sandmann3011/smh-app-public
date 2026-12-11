package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.Image
import io.ktor.http.encodeURLParameter
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.ProductDetail
import de.sags_mit_honig.app.utils.ProductDetailResult
import de.sags_mit_honig.app.utils.ShopRepository
import de.sags_mit_honig.app.utils.ShopResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.media.rotateImageBytes
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.IO
import kotlin.math.abs

private val GRAM_SLUGS = setOf("honig", "blueten", "waldhonig", "rapshonig", "lindenblueten",
    "akazienhonig", "sommerhonig", "fruehlingshonig", "goldenestroepfchen", "gastgeschenk")

private fun isPatenschaft(slug: String) = slug.lowercase().contains("patenschaft")

private fun sizeLabel(slug: String, size: String): String {
    val isGram = GRAM_SLUGS.any { slug.lowercase().contains(it) }
    return when {
        slug == "gutschein" -> when (size) { "1" -> "Promo"; "2" -> "Small"; else -> "Normal" }
        slug == "gastgeschenk" -> "30g"
        isPatenschaft(slug) -> when (size) { "2" -> "Zum Verschenken"; else -> "Für mich" }
        isGram -> when (size) { "1" -> "30g"; "2" -> "250g"; else -> "500g" }
        else -> when (size) { "2" -> "Small"; else -> "Normal" }
    }
}

private fun sizeLabelWunschmotiv(size: String) = if (size == "2") "250 g" else "500 g"

/** Bezeichnung der Variante: aus der Kategorie (Server), Sonderfälle wie Gutschein/Patenschaft wie bisher. */
private fun variantenText(p: de.sags_mit_honig.app.utils.ProductDetail, size: String): String {
    val sonderfall = p.slug == "gutschein" || p.slug == "gastgeschenk" || isPatenschaft(p.slug) || p.slug == "wunschmotiv"
    val vomServer = if (size == "2") p.groesseKlein else p.groesseGross
    return if (!sonderfall && vomServer != null) vomServer else sizeLabel(p.slug, size)
}

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "$euro,${cent.toString().padStart(2, '0')} €"
}

// AddToCartResult liegt im shared-Modul (ProductListContent.kt)

private suspend fun addToCart(
    productId: Int,
    size: String,
    customerId: Int? = null,
    wunschmotivPath: String? = null,
    trotzdem: Boolean = false,
    honigId: Int? = null,
    hintergrund: String? = null,   // Wunschmotiv: Bildpfad des eigenen Hintergrunds
    hgAb: Int = 60,
    rechte: Boolean = false,
    herkunft: String? = null,      // Wunschmotiv (Standard-Vorlage): Herkunftsländer
    gutscheinFuer: String = "",    // Gutschein: Name des Beschenkten (optional, für die Geschenkkarte)
    gutscheinGruss: String = "",   // Gutschein: persönlicher Gruß (optional)
): AddToCartResult = withContext(Dispatchers.IO) {
    try {
        val cartUrl = when {
            wunschmotivPath != null && customerId != null ->
                "https://www.sags-mit-honig.de/index.php/cart/customeradd/${productId}_${size}/$wunschmotivPath/$customerId"
            wunschmotivPath != null ->
                "https://www.sags-mit-honig.de/index.php/cart/add/${productId}_${size}/$wunschmotivPath"
            customerId != null ->
                "https://www.sags-mit-honig.de/index.php/cart/customeradd/${productId}_${size}/$customerId"
            else ->
                "https://www.sags-mit-honig.de/index.php/cart/add/${productId}_$size" + (if (trotzdem) "/1" else "")
        }
        // Wunschmotiv: gewählte Honigart (Aufpreis berechnet der Server)
        // Eigener Hintergrund mit Abschwächung; Bildrechte bestätigt (rechte=1)
        val parameter = if (wunschmotivPath == null) listOfNotNull(
            gutscheinFuer.trim().takeIf { it.isNotEmpty() }?.let { "fuer=" + it.encodeURLParameter() },
            gutscheinGruss.trim().takeIf { it.isNotEmpty() }?.let { "gruss=" + it.encodeURLParameter() },
        ) else listOfNotNull(
            honigId?.let { "honig=$it" }, hintergrund?.let { "hg=$it" }, hintergrund?.let { "hgab=$hgAb" }, if (rechte) "rechte=1" else null,
            herkunft?.takeIf { it.isNotBlank() }?.let { "herkunft=" + it.encodeURLParameter() })
        val response = SmhApi.get(if (parameter.isEmpty()) cartUrl else cartUrl + "?" + parameter.joinToString("&"))
        addToCartErgebnis(response.code, response.location ?: "")
    } catch (e: Exception) { AddToCartResult.ERROR }
}

private suspend fun uploadWunschmotivPicture(
    image: PickedImage,
    bearbeitung: de.sags_mit_honig.app.ui.components.BildBearbeitung,
): String? = withContext(Dispatchers.IO) {
    // Gedrehte/zugeschnittene Bilder werden als JPEG neu kodiert
    uploadWunschmotivVorbereitet(bearbeitung.anwenden(image))
}

private suspend fun uploadWunschmotivVorbereitet(prepared: PickedImage): String? = withContext(Dispatchers.IO) {
    try {
        val bytes = prepared.bytes
        val mime = prepared.mimeType
        val fileName = prepared.fileName
        val raw = SmhApi.postMultipart(
            url       = "https://www.sags-mit-honig.de/index.php/smh-app/wunschmotiv/upload",
            fields    = emptyMap(),
            fileField = "picture[]",
            fileName  = fileName,
            mimeType  = mime,
            fileBytes = bytes,
            timeoutMs = 15_000,
        ).body
        val json = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
        val obj = JSONObject(json)
        if (obj.optBoolean("success", false)) obj.optString("path").takeIf { it.length >= 11 } else null
    } catch (_: Exception) { null }
}

@Composable
fun ProductDetailScreen(
    slug: String,
    onBack: () -> Unit,
    onLogout: () -> Unit = {},
    onLoginRequired: (() -> Unit)? = null,
    customerId: Int? = null,
    initialSize: String? = null,
) {
    val scope   = rememberCoroutineScope()

    var result    by remember { mutableStateOf<ProductDetailResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    var selectedSize     by remember { mutableStateOf(initialSize ?: "3") }
    var honigId          by remember { mutableStateOf<Int?>(null) }
    var addBusy          by remember { mutableStateOf(false) }
    var showCart         by remember { mutableStateOf(false) }
    var addError         by remember { mutableStateOf<String?>(null) }
    var lieferhinweisOffen by remember { mutableStateOf(false) }
    var showLoginDialog  by remember { mutableStateOf(false) }
    var isFavorite       by remember { mutableStateOf(false) }
    var favBusy          by remember { mutableStateOf(false) }

    // ── Wunschmotiv Upload-Zustand ─────────────────────────────────────────
    val isWunschmotiv = slug == "wunschmotiv"
    var uploadedPath    by remember { mutableStateOf<String?>(null) }
    var picked          by remember { mutableStateOf<PickedImage?>(null) }
    var uploading       by remember { mutableStateOf(false) }
    var uploadError     by remember { mutableStateOf<String?>(null) }
    // Etikett der gewählten Glasgröße: das Bild wird genau auf das Bildfenster zugeschnitten
    val etikett = result?.product?.etiketten?.get(selectedSize) ?: de.sags_mit_honig.app.ui.components.Etikett.standard(selectedSize)
    // Wunschmotiv: Herkunft fest „Deutschland“ (Standard-Vorlage ohne Länderzusatz)
    val etikettAnzeige = etikett
    val bearbeitung = remember(etikett) {
        de.sags_mit_honig.app.ui.components.BildBearbeitung(listOf(de.sags_mit_honig.app.ui.components.Bildformat("Etikett", etikett.fensterVerhaeltnis)))
    }

    LaunchedEffect(picked) { bearbeitung.neuesBild() }
    // Andere Glasgröße = anderes Bildfenster: neu zuschneiden und hochladen
    LaunchedEffect(etikett) { uploadedPath = null }

    // Galerie / Kamera (Android: System-Auswahl, iOS: Fotos/Kamera)
    val imagePicker = rememberImagePicker { picked = it }
    // Eigener Hintergrund (optional, nur mit Standard-Vorlage): aufs Etikettformat zugeschnitten, Abschwächung per Regler
    var rechteWm      by remember { mutableStateOf(false) }
    val isGutschein = slug == "gutschein"
    var gsFuer        by remember { mutableStateOf("") }
    var gsGruss       by remember { mutableStateOf("") }
    var hgPicked      by remember { mutableStateOf<PickedImage?>(null) }
    var hgPath        by remember { mutableStateOf<String?>(null) }
    var hgBitmap      by remember { mutableStateOf<ImageBitmap?>(null) }
    var hgAb          by remember { mutableStateOf(60f) }
    var hgUploading   by remember { mutableStateOf(false) }
    val hgBearbeitung = remember(etikett) {
        de.sags_mit_honig.app.ui.components.BildBearbeitung(listOf(de.sags_mit_honig.app.ui.components.Bildformat("Etikett", etikett.breite / etikett.hoehe)))
    }
    val hgPicker = rememberImagePicker { hgPicked = it; hgPath = null; hgBitmap = null }
    LaunchedEffect(hgPicked) { hgBearbeitung.neuesBild() }
    LaunchedEffect(etikett) { hgPath = null; hgBitmap = null }
    // ───────────────────────────────────────────────────────────────────────

    if (showCart) {
        CartScreen(onBack = { showCart = false }, onLogout = onLogout, forCustomer = customerId != null)
        return
    }

    LaunchedEffect(slug) {
        when (val r = ShopRepository.loadProduct(slug)) {
            is ProductDetailResult.Success -> {
                result = r
                selectedSize = "3"
                val favIds = ShopRepository.loadFavoriteIds().toSet()
                isFavorite = r.product.dealerId in favIds
            }
            is ProductDetailResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = result?.product?.title ?: "Produkt",
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions         = {
                    IconButton(onClick = { showCart = true }) {
                        Icon(Icons.Outlined.ShoppingCart, contentDescription = "Warenkorb")
                    }
                },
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
                    Text("Produkt konnte nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null -> {
                    val p = result!!.product
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {

                        if (isWunschmotiv) {
                            // ── Wunschmotiv: Bild-Upload-Bereich ─────────────────
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors   = CardDefaults.cardColors(
                                    containerColor = if (uploadedPath != null)
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    else
                                        MaterialTheme.colorScheme.secondaryContainer,
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            if (uploadedPath != null) Icons.Default.CheckCircle else Icons.Default.Upload,
                                            contentDescription = null,
                                            tint = if (uploadedPath != null)
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            else
                                                MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                        Text(
                                            if (uploadedPath != null) "Bild hochgeladen" else "Wunschmotiv hochladen",
                                            style      = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            color      = if (uploadedPath != null)
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            else
                                                MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }

                                    if (uploadedPath == null) {
                                        Text(
                                            "Bitte lade zuerst dein Wunschmotiv hoch. Erst danach kannst du das Produkt in den Warenkorb legen.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    } else {
                                        Text(
                                            "Referenz-Nr.: ${uploadedPath!!.take(10)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }

                                    // Zuschneiden auf das Bildfenster des Etiketts
                                    if (uploadedPath == null) picked?.let { image ->
                                        Text("Bildausschnitt fürs Etikett", style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                        de.sags_mit_honig.app.ui.components.BildEditor(image.bytes, bearbeitung, hoehe = 240.dp)
                                    }

                                    // So sieht das Glas aus
                                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Vorschau: ${sizeLabelWunschmotiv(selectedSize)}-Glas mit deinem Etikett",
                                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                            de.sags_mit_honig.app.ui.components.HonigglasVorschau(
                                                etikett = etikettAnzeige, groesse = selectedSize,
                                                bild = if (picked != null) bearbeitung.bild else null,
                                                ausschnitt = if (picked != null) bearbeitung.ausschnitt else null,
                                                eindruck = p.etikettEindruck,
                                                hintergrund = if (hgPath != null) hgBitmap else null,
                                                hgAb = hgAb / 100f,
                                            )
                                        }
                                    }

                                    // Galerie / Kamera
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        OutlinedButton(
                                            onClick  = { imagePicker.pickFromGallery() },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Default.Photo, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Galerie")
                                        }
                                        OutlinedButton(
                                            onClick  = { imagePicker.takePhoto() },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Kamera")
                                        }
                                    }

                                    // Upload-Button (nur wenn Bild ausgewählt)
                                    if (picked != null && uploadedPath == null) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    uploading   = true
                                                    uploadError = null
                                                    val path = uploadWunschmotivPicture(picked!!, bearbeitung)
                                                    uploading = false
                                                    if (path != null) {
                                                        uploadedPath = path   // Bild bleibt für die Vorschau erhalten
                                                    } else {
                                                        uploadError = "Upload fehlgeschlagen. Bitte erneut versuchen."
                                                    }
                                                }
                                            },
                                            enabled  = !uploading,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            if (uploading) CircularProgressIndicator(
                                                Modifier.size(16.dp), strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                            )
                                            else {
                                                Icon(Icons.Default.Upload, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Bild hochladen")
                                            }
                                        }
                                    }

                                    // Neues Bild wählen nach erfolg
                                    if (uploadedPath != null) {
                                        TextButton(
                                            onClick  = { uploadedPath = null; picked = null },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("Anderes Bild wählen") }
                                    }

                                    uploadError?.let {
                                        Text(it, color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }

                            // ── Eigener Hintergrund (optional) ─────────────────────
                            val hgAufpreis = p.hintergrundAufpreis
                            if (hgAufpreis != null && etikett.vorlageStandard && etikett.ebenenUrl != null) {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Eigener Hintergrund" + (if (hgAufpreis > 0) " (+ ${formatCents(hgAufpreis)})" else ""),
                                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                        Text("Statt der Apfelblüte kann auch dein eigenes Bild den Hintergrund des Etiketts bilden.",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            OutlinedButton(onClick = { hgPicker.pickFromGallery() }, modifier = Modifier.weight(1f)) {
                                                Icon(Icons.Default.Photo, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Galerie")
                                            }
                                            OutlinedButton(onClick = { hgPicker.takePhoto() }, modifier = Modifier.weight(1f)) {
                                                Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Kamera")
                                            }
                                        }
                                        hgPicked?.let { bild ->
                                            if (hgPath == null) {
                                                de.sags_mit_honig.app.ui.components.BildEditor(bild.bytes, hgBearbeitung, hoehe = 160.dp)
                                                Button(onClick = {
                                                    scope.launch {
                                                        hgUploading = true; uploadError = null
                                                        val fertig = withContext(Dispatchers.Default) { hgBearbeitung.anwenden(bild) }
                                                        val pfad = uploadWunschmotivVorbereitet(fertig)
                                                        if (pfad != null) {
                                                            hgBitmap = withContext(Dispatchers.Default) { fertig.bytes.decodeImageBitmap() }
                                                            hgPath = pfad
                                                        } else uploadError = "Hintergrund konnte nicht hochgeladen werden."
                                                        hgUploading = false
                                                    }
                                                }, enabled = !hgUploading, modifier = Modifier.fillMaxWidth()) {
                                                    if (hgUploading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                                    else Text("Hintergrund übernehmen")
                                                }
                                            } else {
                                                Text("Hintergrund abschwächen: ${hgAb.toInt()} %", style = MaterialTheme.typography.bodyMedium)
                                                Slider(value = hgAb, onValueChange = { hgAb = it }, valueRange = 0f..90f)
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    TextButton(onClick = { hgPath = null; hgBitmap = null }) { Text("Ausschnitt ändern") }
                                                    TextButton(onClick = { hgPath = null; hgBitmap = null; hgPicked = null }) { Text("Entfernen") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // ── Normales Produktbild ──────────────────────────────
                            if (p.mainImage.isNotBlank()) {
                                val bildUrl = "https://www.sags-mit-honig.de/index.php/product/image/${p.slug}/${p.mainImage}"
                                var vollbild by remember { mutableStateOf(false) }
                                NetworkImage(
                                    url                = bildUrl,
                                    contentDescription = p.title,
                                    modifier           = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { vollbild = true },   // Tipp: Bild ganz und groß
                                )
                                if (vollbild) de.sags_mit_honig.app.ui.components.NetzbildVollbild(bildUrl, p.title) { vollbild = false }
                            }
                        }

                        // ── Titel + Beschreibung ──────────────────────────────
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(p.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium)
                                if (p.description.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(p.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                // Pflichtangaben (Lebensmittel: Füllmenge, Ursprung, Zutaten …; sonst Hersteller und Sicherheitshinweise)
                                p.pflichtangaben.forEach { abschnitt ->
                                    Spacer(Modifier.height(10.dp))
                                    Text(abschnitt.titel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                                    abschnitt.zeilen.forEach { (label, text) ->
                                        Text("$label: $text", style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (p.status != "LIVE") {
                                    Spacer(Modifier.height(6.dp))
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(p.status,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                    }
                                }
                            }
                        }

                        // ── Imker / Händler ───────────────────────────────────
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment     = Alignment.CenterVertically,
                                ) {
                                    Text("Imker", style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary)
                                    OutlinedButton(
                                        onClick = {
                                            if (!favBusy) scope.launch {
                                                favBusy    = true
                                                isFavorite = ShopRepository.toggleFavorite(p.dealerId)
                                                favBusy    = false
                                            }
                                        },
                                        enabled       = !favBusy,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        colors = if (isFavorite)
                                            ButtonDefaults.outlinedButtonColors(
                                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                                contentColor   = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        else ButtonDefaults.outlinedButtonColors(),
                                    ) {
                                        Icon(
                                            imageVector = if (isFavorite) Icons.Default.Favorite
                                                          else Icons.Outlined.FavoriteBorder,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            if (isFavorite) "Favorit" else "Als Favorit",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Text("${p.dealerFirstname} ${p.dealerLastname}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(top = 2.dp),
                                ) {
                                    Icon(Icons.Outlined.LocationOn, null, modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${p.dealerZipcode} ${p.dealerCity}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (p.dealerAbholung == 1) DeliveryBadge("Abholung")
                                    if (p.dealerDeliveryRange > 0) DeliveryBadge("Lieferung (${p.dealerDeliveryRange} km)")
                                    if (p.dealerDeliveryOption == 1) DeliveryBadge("Versand")
                                }
                            }
                        }

                        // ── Größe + Preis (nicht bei Wunschmotiv) ─────────────
                        if (!isWunschmotiv) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    val isGramProduct = GRAM_SLUGS.any { p.slug.lowercase().contains(it) }
                                    val sectionTitle = when {
                                        isPatenschaft(p.slug) -> "Patenschaft & Preis"
                                        isGramProduct -> "Größe & Preis"
                                        else -> "Variante & Preis"
                                    }
                                    Text(sectionTitle, style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(bottom = 8.dp))
                                    HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        SizeOption(
                                            label    = variantenText(p, "3"),
                                            price    = p.price,
                                            grundpreis = p.grundpreisGross,
                                            selected = selectedSize == "3",
                                            onClick  = { selectedSize = "3" },
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (p.priceSmall > 0) {
                                            SizeOption(
                                                label    = variantenText(p, "2"),
                                                price    = p.priceSmall,
                                                grundpreis = p.grundpreisKlein,
                                                selected = selectedSize == "2",
                                                onClick  = { selectedSize = "2" },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                    if (p.preisHinweis.isNotBlank()) Text(p.preisHinweis, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        } else {
                            // Wunschmotiv: Glasgröße wählen (bestimmt das Etikett)
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Glasgröße & Preis", style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(bottom = 8.dp))
                                    HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
                                    val honig = p.honigarten.firstOrNull { it.id == honigId } ?: p.honigarten.firstOrNull()
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SizeOption(
                                            label    = sizeLabelWunschmotiv("3"),
                                            price    = p.price + (honig?.aufpreis ?: 0),
                                            selected = selectedSize == "3",
                                            onClick  = { selectedSize = "3" },
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (p.priceSmall > 0) {
                                            SizeOption(
                                                label    = sizeLabelWunschmotiv("2"),
                                                price    = p.priceSmall + (honig?.aufpreisKlein ?: 0),
                                                selected = selectedSize == "2",
                                                onClick  = { selectedSize = "2" },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                    if (p.preisHinweis.isNotBlank()) Text(p.preisHinweis, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                                    if (p.honigarten.isNotEmpty()) {
                                        Text("Honigart", style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                                        HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
                                        p.honigarten.forEach { h ->
                                            val aufpreis = if (selectedSize == "2") h.aufpreisKlein else h.aufpreis
                                            Row(Modifier.fillMaxWidth().clickable { honigId = h.id }.padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(selected = honig?.id == h.id, onClick = { honigId = h.id })
                                                Text(h.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                                if (aufpreis > 0) Text("+ ${formatCents(aufpreis)}", style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // ── Gutschein: Widmung für die Geschenkkarte (optional) ──
                        if (isGutschein) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Persönliche Widmung (optional)", style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary)
                                    HorizontalDivider()
                                    OutlinedTextField(
                                        value = gsFuer,
                                        onValueChange = { gsFuer = it.replace("\n", " ").take(60) },
                                        label = { Text("Für (Name des Beschenkten)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = gsGruss,
                                        onValueChange = { gsGruss = it.replace("\n", " ").take(180) },
                                        label = { Text("Persönlicher Gruß") },
                                        supportingText = { Text("${gsGruss.length}/180 · erscheint auf der Geschenkkarte") },
                                        minLines = 2,
                                        maxLines = 4,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        // ── In den Warenkorb ──────────────────────────────────
                        if (addError != null) {
                            Text(addError ?: "", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error)
                        }

                        // Wunschmotiv: Bildrechte bestätigen
                        if (isWunschmotiv) Row(Modifier.fillMaxWidth().clickable { rechteWm = !rechteWm }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(rechteWm, { rechteWm = it })
                            Text("Ich habe die Rechte an meinen Bildern" + (if (hgPath != null) " (Motiv und Hintergrund)" else "") + ".",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        val cartEnabled = !addBusy && (!isWunschmotiv || (uploadedPath != null && rechteWm))
                        Button(
                            onClick = {
                                scope.launch {
                                    addBusy  = true
                                    addError = null
                                    val honigWahl = if (isWunschmotiv) (p.honigarten.firstOrNull { it.id == honigId } ?: p.honigarten.firstOrNull()) else null
                                    val r = addToCart(p.id, selectedSize, customerId,
                                        wunschmotivPath = if (isWunschmotiv) uploadedPath else null, honigId = honigWahl?.id,
                                        hintergrund = if (isWunschmotiv) hgPath else null, hgAb = hgAb.toInt(), rechte = isWunschmotiv && rechteWm,
                                        gutscheinFuer = if (isGutschein) gsFuer else "", gutscheinGruss = if (isGutschein) gsGruss else "")
                                    addBusy = false
                                    when (r) {
                                        AddToCartResult.SUCCESS      -> showCart = true
                                        AddToCartResult.NOT_LOGGED_IN -> showLoginDialog = true
                                        AddToCartResult.ERROR        -> addError = "Produkt konnte nicht hinzugefügt werden."
                                        AddToCartResult.AUSSERHALB_LIEFERGEBIET ->
                                            if (customerId == null && !isWunschmotiv) lieferhinweisOffen = true
                                            else addError = "Der Imker liefert nicht an diese Postleitzahl."
                                    }
                                }
                            },
                            enabled  = cartEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (addBusy) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else if (isWunschmotiv && uploadedPath == null) {
                                Icon(Icons.Default.Upload, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Bitte zuerst Bild hochladen")
                            } else {
                                Icon(Icons.Outlined.ShoppingCart, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                val label = if (isWunschmotiv) "Wunschmotiv bestellen"
                                            else variantenText(p, selectedSize)
                                val honigAuf = if (isWunschmotiv) (p.honigarten.firstOrNull { it.id == honigId } ?: p.honigarten.firstOrNull())
                                    ?.let { if (selectedSize == "2") it.aufpreisKlein else it.aufpreis } ?: 0 else 0
                                val hgAuf = if (isWunschmotiv && hgPath != null) p.hintergrundAufpreis ?: 0 else 0
                                val price = (if (selectedSize == "2") p.priceSmall else p.price) + honigAuf + hgAuf
                                Text(if (isWunschmotiv) "$label · ${formatCents(price)}"
                                     else "$label in den Warenkorb · ${formatCents(price)}")
                            }
                        }

                        OutlinedButton(
                            onClick  = onBack,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Zurück zur Übersicht") }

                        Spacer(Modifier.height(88.dp))
                    }

                    if (lieferhinweisOffen) {
                        LieferhinweisDialog(
                            onTrotzdem = {
                                lieferhinweisOffen = false
                                scope.launch {
                                    addBusy = true
                                    val r = addToCart(p.id, selectedSize, null, trotzdem = true,
                                        gutscheinFuer = if (isGutschein) gsFuer else "", gutscheinGruss = if (isGutschein) gsGruss else "")
                                    addBusy = false
                                    if (r == AddToCartResult.SUCCESS) showCart = true
                                    else addError = "Produkt konnte nicht hinzugefügt werden."
                                }
                            },
                            onAbbrechen = { lieferhinweisOffen = false },
                        )
                    }
                    if (showLoginDialog) {
                        AlertDialog(
                            onDismissRequest = { showLoginDialog = false },
                            title = { Text("Anmeldung erforderlich") },
                            text  = {
                                Text("Um Produkte in den Warenkorb zu legen, musst du dich anmelden oder ein neues Konto erstellen.")
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    showLoginDialog = false
                                    onLoginRequired?.invoke() ?: onBack()
                                }) { Text("Anmelden") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showLoginDialog = false }) { Text("Abbrechen") }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SizeOption(
    label: String,
    price: Int,
    grundpreis: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
             else MaterialTheme.colorScheme.surface
    val borderColor = if (selected) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape    = MaterialTheme.shapes.medium,
        color    = bg,
        modifier = modifier
            .border(if (selected) 1.5.dp else 0.5.dp, borderColor, MaterialTheme.shapes.medium)
            .clickable { onClick() },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(formatCents(price),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary)
            grundpreis?.let { Text("($it)", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun DeliveryBadge(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer,
    ) {
        Text(text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}
