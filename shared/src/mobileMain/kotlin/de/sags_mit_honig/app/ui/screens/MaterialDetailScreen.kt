package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.media.prepareForUpload
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.MaterialItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private fun formatCentsMD(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "%d,%02d €".format(euro, cent)
}

private suspend fun addMaterialToCart(productId: Int, size: String): AddToCartResult = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("https://www.sags-mit-honig.de/index.php/cart/add/${productId}_$size")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val code = conn.responseCode
        val location = conn.getHeaderField("Location") ?: ""
        conn.disconnect()
        when {
            code in 200..399 && !location.contains("login") -> AddToCartResult.SUCCESS
            location.contains("login") -> AddToCartResult.NOT_LOGGED_IN
            else -> AddToCartResult.ERROR
        }
    } catch (e: Exception) { AddToCartResult.ERROR }
}

private suspend fun uploadMaterialPicture(
    image: PickedImage,
    slug: String,
    bearbeitung: de.sags_mit_honig.app.ui.components.BildBearbeitung,
): Boolean = withContext(Dispatchers.IO) {
    try {
        val prepared = bearbeitung.anwenden(image)
        val bytes = prepared.bytes
        val mime = prepared.mimeType
        var fileName = prepared.fileName
        val cookies   = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val boundary  = "----Upload${System.currentTimeMillis()}"
        val uploadUrl = "https://www.sags-mit-honig.de/index.php/smh-app/material/picture/upload/${URLEncoder.encode(slug, "UTF-8")}"
        val conn = URL(uploadUrl).openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 15_000; readTimeout = 15_000
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { out ->
            val w = out.bufferedWriter()
            w.write("--$boundary\r\nContent-Disposition: form-data; name=\"picture[]\"; filename=\"$fileName\"\r\nContent-Type: $mime\r\n\r\n")
            w.flush()
            out.write(bytes)
            out.write("\r\n".toByteArray())
            w.write("--$boundary--\r\n")
            w.flush()
        }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..399
    } catch (_: Exception) { false }
}

@Composable
fun MaterialDetailScreen(item: MaterialItem, onBack: () -> Unit) {
    // Nassklebeetiketten: eigener Ablauf zum Gestalten
    if (item.slug.lowercase().startsWith("nassklebeetiketten")) {
        EtikettenGestaltenScreen(onBack = onBack)
        return
    }
    val scope   = rememberCoroutineScope()
    val context = LocalContext.current

    // Warenkorb-Zustand
    var isBusy      by remember { mutableStateOf(false) }
    var showCart    by remember { mutableStateOf(false) }
    var successMsg  by remember { mutableStateOf<String?>(null) }
    var errorMsg    by remember { mutableStateOf<String?>(null) }
    var showConfirm by remember { mutableStateOf(false) }

    // Bild-Upload-Zustand
    var showPicUp   by remember { mutableStateOf(false) }
    var picUri      by remember { mutableStateOf<PickedImage?>(null) }
    val bearbeitung = de.sags_mit_honig.app.ui.components.rememberBildBearbeitung(de.sags_mit_honig.app.ui.components.Bildformate.KARTE)
    var uploading   by remember { mutableStateOf(false) }
    var picKey      by remember { mutableStateOf(0) }  // bump to reload NetworkImage

    // Neues Bild: Drehung und Zuschnitt zurücksetzen
    LaunchedEffect(picUri) { bearbeitung.neuesBild() }

    // Galerie / Kamera (Android: System-Auswahl, iOS: Fotos/Kamera)
    val imagePicker = rememberImagePicker { picUri = it }

    if (showCart) {
        CartScreen(onBack = { showCart = false })
        return
    }

    // ── In den Warenkorb legen ───────────────────────────────────────────────
    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("In den Warenkorb") },
            text  = { Text("\"${item.title}\" in den Warenkorb legen?") },
            confirmButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        showConfirm = false
                        scope.launch {
                            isBusy = true
                            when (addMaterialToCart(item.id, "3")) {
                                AddToCartResult.SUCCESS -> {
                                    successMsg = "In den Warenkorb gelegt."
                                    errorMsg = null
                                }
                                AddToCartResult.NOT_LOGGED_IN -> {
                                    errorMsg = "Bitte erneut anmelden."
                                    successMsg = null
                                }
                                AddToCartResult.ERROR, AddToCartResult.AUSSERHALB_LIEFERGEBIET -> {
                                    errorMsg = "Hinzufügen fehlgeschlagen. Bitte wende dich direkt ans Team."
                                    successMsg = null
                                }
                            }
                            isBusy = false
                        }
                    },
                ) { Text("In den Warenkorb legen") }
            },
            dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("Abbrechen") } },
        )
    }

    // ── Bild-Upload-Dialog ───────────────────────────────────────────────────
    if (showPicUp) {
        AlertDialog(
            onDismissRequest = { if (!uploading) { showPicUp = false; picUri = null } },
            title = { Text("Produktbild ändern") },
            text  = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            val ok = uploadMaterialPicture(picUri!!, item.slug, bearbeitung)
                            uploading = false
                            showPicUp = false; picUri = null
                            if (ok) picKey++ else errorMsg = "Bild-Upload fehlgeschlagen"
                        }
                    },
                ) {
                    if (uploading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Hochladen")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPicUp = false; picUri = null },
                    enabled = !uploading,
                ) { Text("Abbrechen") }
            },
        )
    }

    // ── Hauptscreen ──────────────────────────────────────────────────────────
    Scaffold(
        topBar = {
            SmhTopBar(
                title           = item.title,
                canNavigateBack = true,
                onNavigateBack  = onBack,
                actions = {
                    IconButton(onClick = { showCart = true }) {
                        Icon(Icons.Outlined.ShoppingCart, contentDescription = "Warenkorb")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            // Bild mit Kamera-Icon-Overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                val picUrl = item.pictureUrl
                if (picUrl != null) {
                    var vollbild by remember { mutableStateOf(false) }
                    NetworkImage(
                        url                = picUrl,
                        contentDescription = item.title,
                        cacheKey           = "$picUrl-$picKey",
                        modifier           = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { vollbild = true },   // Tipp: Bild ganz und groß
                    )
                    if (vollbild) de.sags_mit_honig.app.ui.components.NetzbildVollbild(picUrl, item.title, "$picUrl-$picKey") { vollbild = false }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                        color    = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Image,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint     = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
                // Kamera-Button unten rechts
                SmallFloatingActionButton(
                    onClick      = { showPicUp = true },
                    modifier     = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Bild ändern",
                        tint = MaterialTheme.colorScheme.primary)
                }
            }

            Column(
                modifier            = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    item.title,
                    style      = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )

                if (item.description.isNotBlank()) {
                    Text(
                        item.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider()

                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            "Preis",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            formatCentsMD(item.price),
                            style      = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.primary,
                        )
                        if (item.priceSmall > 0 && item.priceSmall != item.price) {
                            Text(
                                "Kleinstmenge: " + formatCentsMD(item.priceSmall),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalDivider()

                Button(
                    onClick  = { showConfirm = true },
                    enabled  = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    if (isBusy) CircularProgressIndicator(
                        modifier = Modifier.size(20.dp), strokeWidth = 2.dp,
                        color    = MaterialTheme.colorScheme.onPrimary,
                    ) else Text("In den Warenkorb legen", style = MaterialTheme.typography.labelLarge)
                }

                successMsg?.let {
                    Card(
                        colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onTertiaryContainer) }
                }
                errorMsg?.let {
                    Card(
                        colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer) }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}
