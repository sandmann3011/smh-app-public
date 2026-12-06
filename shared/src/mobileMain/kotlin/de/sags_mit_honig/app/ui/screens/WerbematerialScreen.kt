package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.ShareAttachment
import de.sags_mit_honig.shared.media.rememberSharer
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Honigvermarktung: personalisierte Flyer, QR-Karte und Poster als PDF (Server erzeugt sie mit
// Name, Ort, Bienenstand und QR-Code zur eigenen Imker-Seite), dazu die App-Weiterempfehlung.

internal data class Werbematerial(
    val key: String, val titel: String, val format: String, val beschreibung: String,
    val vorschau: String, val brauchtStand: Boolean, val verfuegbar: Boolean, val hinweis: String,
)

internal data class WerbeStand(val id: Int, val name: String)

internal suspend fun ladeBytes(url: String): ByteArray? = try {
    val r = SmhHttp.detached { SmhHttp.client.get(url) }
    if (r.status.value == 200) r.readRawBytes() else null
} catch (_: Exception) { null }

/** Materialliste einer Gruppe (honig | app); null bei Fehler. */
internal suspend fun ladeWerbematerial(gruppe: String): Pair<List<Werbematerial>, String>? = try {
    val j = JSONObject(SmhApi.get("$BASE_URL/smh-app/werbematerial/liste?gruppe=$gruppe", timeoutMs = 15_000).body)
    if (!j.isNull("error")) null else {
        val arr = j.getJSONArray("materialien")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Werbematerial(o.optString("key"), o.optString("titel"), o.optString("format"), o.optString("beschreibung"),
                o.optString("vorschau"), o.optBoolean("brauchtStand"), o.optBoolean("verfuegbar", true), o.optString("hinweis"))
        } to j.optString("imkerSeite")
    }
} catch (_: Exception) { null }

/** Lädt das PDF vom Server; null, wenn es nicht erstellt werden konnte. */
internal suspend fun ladeWerbematerialPdf(key: String, standId: Int?): ByteArray? {
    val url = "$BASE_URL/smh-app/werbematerial/pdf/$key" + (standId?.let { "?stand=$it" } ?: "")
    val pdf = ladeBytes(url)
    return if (pdf == null || pdf.size < 5 || pdf.decodeToString(0, 4) != "%PDF") null else pdf
}

@Composable
fun WerbematerialScreen(onBack: () -> Unit, onAppEmpfehlen: () -> Unit) {
    val scope = rememberCoroutineScope()
    val share = rememberSharer()
    var materialien by remember { mutableStateOf<List<Werbematerial>?>(null) }
    var imkerSeite  by remember { mutableStateOf("") }
    var staende     by remember { mutableStateOf<List<WerbeStand>>(emptyList()) }
    var fehler      by remember { mutableStateOf<String?>(null) }
    var erstellt    by remember { mutableStateOf<String?>(null) }   // Key des Materials, das gerade erzeugt wird

    LaunchedEffect(Unit) {
        val geladen = ladeWerbematerial("honig")
        if (geladen == null) fehler = "Die Vorlagen konnten nicht geladen werden."
        else { materialien = geladen.first; imkerSeite = geladen.second }
        try {
            val s = JSONObject(SmhApi.get("$BASE_URL/smh-app/bienenstaende", timeoutMs = 15_000).body).optJSONArray("staende")
            if (s != null) staende = (0 until s.length()).map { i ->
                val o = s.getJSONObject(i); WerbeStand(o.optInt("standId"), o.optString("bezeichnung"))
            }.filter { it.id > 0 }
        } catch (_: Exception) { }
    }

    fun erstellen(m: Werbematerial, standId: Int?) {
        erstellt = m.key; fehler = null
        scope.launch {
            val pdf = ladeWerbematerialPdf(m.key, standId)
            erstellt = null
            if (pdf == null) {
                fehler = "${m.titel} konnte nicht erstellt werden."
                return@launch
            }
            share(m.titel, "${m.titel} von sags-mit-honig.de", ShareAttachment("sags-mit-honig_${m.key}.pdf", "application/pdf", pdf))
        }
    }

    Scaffold(topBar = { SmhTopBar(title = "Honigvermarktung", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Druckfertige Vorlagen mit deinem Namen und einem QR-Code zu deiner Imker-Seite. " +
                    "Tippe auf „PDF erstellen“ und speichere, drucke oder teile die Datei.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            fehler?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
            if (imkerSeite.isNotBlank()) item {
                LinkKarte(
                    titel = "Deine Imker-Seite",
                    text = "Deine Produkte auf einer eigenen Seite – dorthin führt der QR-Code auf Flyer und QR-Karte.",
                    icon = Icons.Outlined.Storefront,
                    knopf = "Link teilen",
                    onClick = { share("Meine Imker-Seite", "Mein Honig online: $imkerSeite", null) },
                )
            }
            val liste = materialien
            if (liste == null && fehler == null) item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            items(liste.orEmpty(), key = { it.key }) { m ->
                MaterialKarte(m, staende, busy = erstellt == m.key, gesperrt = erstellt != null, onErstellen = { erstellen(m, it) })
            }
            item {
                LinkKarte(
                    titel = "App weiterempfehlen",
                    text = "Ein QR-Code für Android und iPhone, Store-Links und die Empfehlungskarte als PDF.",
                    icon = Icons.Outlined.QrCode2,
                    knopf = "Öffnen",
                    onClick = onAppEmpfehlen,
                )
            }
        }
    }
}

@Composable
internal fun MaterialKarte(m: Werbematerial, staende: List<WerbeStand>, busy: Boolean, gesperrt: Boolean, onErstellen: (Int?) -> Unit) {
    var bild by remember(m.vorschau) { mutableStateOf<ImageBitmap?>(null) }
    var stand by remember(staende) { mutableStateOf(staende.firstOrNull()) }
    var auswahlOffen by remember { mutableStateOf(false) }
    LaunchedEffect(m.vorschau) {
        bild = ladeBytes(m.vorschau)?.let { b -> withContext(Dispatchers.Default) { try { b.decodeImageBitmap() } catch (_: Exception) { null } } }
    }

    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.width(92.dp).heightIn(min = 120.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                bild?.let { Image(it, "Vorschau ${m.titel}", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                    ?: Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(m.titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(m.format, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(m.beschreibung, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (m.brauchtStand && m.verfuegbar) {
                    Box {
                        Row(
                            Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = staende.isNotEmpty()) { auswahlOffen = true }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Place, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stand?.name?.ifBlank { "Bienenstand ${stand?.id}" } ?: "Ohne Bienenstand (zum Ausfüllen)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (staende.isNotEmpty()) Icon(Icons.Outlined.ArrowDropDown, "Bienenstand wählen", Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = auswahlOffen, onDismissRequest = { auswahlOffen = false }) {
                            staende.forEach { s ->
                                DropdownMenuItem(text = { Text(s.name.ifBlank { "Bienenstand ${s.id}" }) }, onClick = { stand = s; auswahlOffen = false })
                            }
                            DropdownMenuItem(text = { Text("Ohne Bienenstand (zum Ausfüllen)") }, onClick = { stand = null; auswahlOffen = false })
                        }
                    }
                }

                if (!m.verfuegbar) {
                    Text(m.hinweis.ifBlank { "Nicht verfügbar." }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else {
                    Button(
                        onClick = { onErstellen(if (m.brauchtStand) stand?.id else null) },
                        enabled = !gesperrt,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else { Icon(Icons.Outlined.PictureAsPdf, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("PDF erstellen") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkKarte(titel: String, text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, knopf: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onClick) { Text(knopf) }
        }
    }
}
