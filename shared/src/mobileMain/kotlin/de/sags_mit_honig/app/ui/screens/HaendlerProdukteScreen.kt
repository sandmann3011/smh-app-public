package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.compat.*

// Kunden-Menü (Admin): Produkte des geladenen Händlers ansehen, aktiv und Entwurf, nur lesend.

@Composable
fun HaendlerProdukteScreen(haendlerName: String, onBack: () -> Unit) {
    var produkte by remember { mutableStateOf<List<Produkt>?>(null) }
    var fehler   by remember { mutableStateOf<String?>(null) }
    var aktivId  by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        try {
            val j = prodGet("/smh-app/customer/products")
            j.optString("error").takeIf { it.isNotBlank() }?.let { throw Exception(it) }
            val arr = j.getJSONArray("products")
            produkte = (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                Produkt(p.getInt("id"), p.optString("title"), p.optString("description"),
                    p.optInt("price"), p.optInt("priceSmall"), p.optString("slug"),
                    p.optString("status"), p.optInt("ranking"),
                    p.optString("pictureUrl").takeIf { it.isNotBlank() && it != "null" })
            }
        } catch (e: Exception) { fehler = e.message ?: "Laden fehlgeschlagen" }
    }

    aktivId?.let { HaendlerProduktDetail(it, onBack = { aktivId = null }); return }

    Scaffold(topBar = { SmhTopBar(title = "Händlerprodukte", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        val liste = produkte
        when {
            fehler != null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Text("Fehler: $fehler", color = MaterialTheme.colorScheme.error)
            }
            liste == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            liste.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Text("Dieser Händler hat keine Produkte.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item {
                    val live = liste.count { it.isLive }
                    Text(
                        "${haendlerName.ifBlank { "Händler" }}: ${liste.size} Produkte, davon $live aktiv",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    HorizontalDivider()
                }
                items(liste, key = { it.id }) { p ->
                    ProduktListItem(p, onClick = { aktivId = p.id })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun HaendlerProduktDetail(produktId: Int, onBack: () -> Unit) {
    var produkt by remember { mutableStateOf<Produkt?>(null) }
    var fehler  by remember { mutableStateOf<String?>(null) }
    var bild    by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(produktId) {
        try { produkt = fetchProduktDetail(produktId) } catch (e: Exception) { fehler = e.message ?: "Laden fehlgeschlagen" }
    }
    val p = produkt
    LaunchedEffect(p?.pictureUrl) { p?.pictureUrl?.let { bild = loadProdImage(it) } }

    Scaffold(topBar = { SmhTopBar(title = p?.title ?: "Produkt", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        when {
            fehler != null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Text(fehler!!, color = MaterialTheme.colorScheme.error)
            }
            p == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item {
                    Box(Modifier.fillMaxWidth().height(200.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        bild?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            ?: Icon(Icons.Default.ShoppingBag, null, Modifier.size(64.dp).align(Alignment.Center),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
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
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ProduktInfoRow("Titel", p.title)
                            ProduktInfoRow("Preis", p.priceFormatted)
                            if (p.priceSmall > 0) ProduktInfoRow("Kleinmenge", "%.2f €".format(p.priceSmall / 100.0))
                            ProduktInfoRow("MwSt.", p.mwstText)
                            ProduktInfoRow("Rang", p.ranking.toString())
                            if (p.categoryLabel.isNotBlank()) ProduktInfoRow("Kategorie", p.categoryLabel)
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Beschreibung", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Text(p.description.ifBlank { "–" }, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
    }
}
