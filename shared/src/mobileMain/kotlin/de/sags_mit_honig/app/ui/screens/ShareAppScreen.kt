package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.ShareAttachment
import de.sags_mit_honig.shared.media.renderSvgToJpeg
import de.sags_mit_honig.shared.media.rememberSharer
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// „App weiterempfehlen“: ein QR-Code für Android und iPhone (Kurzadresse /app?von=<Imker>, der Server
// leitet je nach Handy weiter), Store-Links zum Teilen und die Empfehlungskarte als PDF.

@Composable
fun ShareAppScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val share = rememberSharer()
    var link      by remember { mutableStateOf("") }
    var playStore by remember { mutableStateOf("") }
    var appStore  by remember { mutableStateOf("") }
    var jpeg      by remember { mutableStateOf<ByteArray?>(null) }
    var qrBild    by remember { mutableStateOf<ImageBitmap?>(null) }
    var laedt     by remember { mutableStateOf(true) }
    var materialien by remember { mutableStateOf<List<Werbematerial>>(emptyList()) }
    var erstellt  by remember { mutableStateOf<String?>(null) }
    var fehler    by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val j = JSONObject(SmhApi.get("$BASE_URL/smh-app/werbematerial/app-empfehlung", timeoutMs = 15_000).body)
            link = j.optString("link"); playStore = j.optString("playStore"); appStore = j.optString("appStore")
            val svg = j.optString("qrSvg")
            if (svg.isNotBlank()) {
                jpeg = renderSvgToJpeg(svg.encodeToByteArray(), 720)
                qrBild = jpeg?.let { withContext(Dispatchers.Default) { it.decodeImageBitmap() } }
            }
        } catch (_: Exception) { fehler = "Keine Verbindung zum Server." }
        laedt = false
        materialien = ladeWerbematerial("app")?.first.orEmpty()
    }

    val teilText = "Meinen Honig kannst du jetzt auch in der App sags-mit-Honig bestellen – für Android und iPhone:\n$link"

    Scaffold(topBar = { SmhTopBar(title = "App weiterempfehlen", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Großer gemeinsamer QR-Code im Stil der Empfehlungskarte
            item {
                Surface(color = Color(0xFFFF9F00), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Honig von hier?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            color = Color(0xFF222222))
                        Text("Scannen & App laden – für Android und iPhone", style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF222222), textAlign = TextAlign.Center)
                        Box(
                            Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                qrBild != null -> Image(qrBild!!, "QR-Code zur App für Android und iPhone", Modifier.fillMaxSize())
                                laedt -> CircularProgressIndicator()
                                else -> Text("QR-Code konnte nicht geladen werden.", textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Button(
                            onClick = { share("sags-mit-Honig App", teilText, jpeg?.let { ShareAttachment("sags-mit-honig_app-qr.jpg", "image/jpeg", it) }) },
                            enabled = link.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2420), contentColor = Color.White),
                        ) {
                            Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("QR-Code teilen")
                        }
                    }
                }
            }
            fehler?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }

            // Direkte Store-Links
            item {
                StoreZeile(
                    icon = Icons.Outlined.Android, titel = "Android",
                    text = if (playStore.isNotBlank()) "Google Play Store" else "Wird geladen …",
                    aktiv = playStore.isNotBlank(),
                    onTeilen = { share("sags-mit-Honig für Android", "Die App sags-mit-Honig für Android:\n$playStore", null) },
                )
            }
            item {
                StoreZeile(
                    icon = Icons.Outlined.PhoneIphone, titel = "iPhone",
                    text = if (appStore.isNotBlank()) "Apple App Store" else "Bald im App Store – der QR-Code führt bis dahin zum Shop im Browser",
                    aktiv = appStore.isNotBlank(),
                    onTeilen = { share("sags-mit-Honig für iPhone", "Die App sags-mit-Honig für iPhone:\n$appStore", null) },
                )
            }

            // Empfehlungskarte als PDF
            if (materialien.isNotEmpty()) item {
                Text("Empfehlungskarte zum Drucken", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp))
            }
            items(materialien, key = { it.key }) { m ->
                MaterialKarte(m, emptyList(), busy = erstellt == m.key, gesperrt = erstellt != null, onErstellen = {
                    erstellt = m.key; fehler = null
                    scope.launch {
                        val pdf = ladeWerbematerialPdf(m.key, null)
                        erstellt = null
                        if (pdf == null) fehler = "${m.titel} konnte nicht erstellt werden."
                        else share(m.titel, "${m.titel} von sags-mit-honig.de", ShareAttachment("sags-mit-honig_${m.key}.pdf", "application/pdf", pdf))
                    }
                })
            }
        }
    }
}

@Composable
private fun StoreZeile(icon: androidx.compose.ui.graphics.vector.ImageVector, titel: String, text: String, aktiv: Boolean, onTeilen: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onTeilen, enabled = aktiv) { Text("Link teilen") }
        }
    }
}
