package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi

// Nur für Admins: Rechenweg des Preisvergleichs nachvollziehen – welche Händler und Preise
// eingeflossen sind und warum andere fehlen – und den Vergleich für eine andere PLZ anzeigen.

private data class PvProdukt(val title: String, val price: Int, val priceSmall: Int, val kategorie: String, val zaehlt: Boolean)
private data class PvHaendler(
    val id: Int, val name: String, val plz: String, val km: Double?, val status: String,
    val isSelf: Boolean, val produkte: List<PvProdukt>,
)
private data class PvDetails(
    val basisPlz: String, val myPlz: String, val radiusKm: Int?, val coordsFound: Boolean,
    val own250: Int?, val own500: Int?, val region250: Int?, val region500: Int?,
    val werte250: List<Int>, val werte500: List<Int>, val eigeneProdukte: List<PvProdukt>,
    val haendler: List<PvHaendler>, val ohneFreigabe: Int,
    val geoDiagnose: List<Pair<String, String>>,   // nur wenn die Bezugs-PLZ nicht aufgelöst wurde
    val honigKategorien: List<String>,
)

private fun JSONArray?.ints(): List<Int> = (0 until (this?.length() ?: 0)).map { this!!.optInt(it) }
private fun JSONArray?.produkte(): List<PvProdukt> = (0 until (this?.length() ?: 0)).mapNotNull { i ->
    this!!.optJSONObject(i)?.let {
        PvProdukt(it.optString("title"), it.optInt("price"), it.optInt("priceSmall"),
            it.optString("category"), it.optBoolean("zaehlt", true))
    }
}
private fun JSONObject.intOrNull(name: String): Int? = if (isNull(name)) null else optInt(name)

/** Liefert die Details oder wirft eine Exception mit verständlicher Meldung. */
private suspend fun loadDetails(plz: String): PvDetails {
    val q = if (plz.isBlank()) "" else "&plz=${plz.trim()}"
    val r = SmhApi.get("${SmhConfig.BASE_URL}/smh-app/preisvergleich?details=1$q", timeoutMs = 60_000)
    val j = JSONObject(r.body.substring(r.body.indexOf('{').coerceAtLeast(0)))
    if (j.has("error")) throw IllegalStateException(j.optString("error"))
    val d = j.optJSONObject("details") ?: throw IllegalStateException("Keine Detaildaten – nur für Admins.")
    val arr = d.optJSONArray("dealers")
    return PvDetails(
        basisPlz = d.optString("basisPlz"), myPlz = d.optString("myPlz"),
        radiusKm = d.intOrNull("radiusKm"), coordsFound = !d.isNull("coords"),
        own250 = j.intOrNull("own250"), own500 = j.intOrNull("own500"),
        region250 = j.intOrNull("region250"), region500 = j.intOrNull("region500"),
        werte250 = d.optJSONArray("region250vals").ints(), werte500 = d.optJSONArray("region500vals").ints(),
        eigeneProdukte = d.optJSONArray("ownProducts").produkte(),
        haendler = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
            arr!!.optJSONObject(i)?.let {
                PvHaendler(it.optInt("dealerId"), it.optString("name").trim(), it.optString("zipcode"),
                    if (it.isNull("km")) null else it.optDouble("km"), it.optString("status"),
                    it.optBoolean("isSelf"), it.optJSONArray("products").produkte())
            }
        },
        ohneFreigabe = d.optInt("ohneFreigabe"),
        honigKategorien = d.optJSONArray("honigKategorien").let { a -> (0 until (a?.length() ?: 0)).map { a!!.optString(it) } }.sorted(),
        geoDiagnose = d.optJSONObject("geoDiagnose")?.let { g ->
            g.keys().asSequence().toList().map { k -> k to (if (g.isNull(k)) "–" else g.opt(k).toString()) }
        } ?: emptyList(),
    )
}

private val STATUS_REIHENFOLGE = listOf("einbezogen", "plz_unbekannt", "keine_produkte", "ausserhalb")
private fun statusText(s: String) = when (s) {
    "einbezogen"     -> "Einbezogen"
    "plz_unbekannt"  -> "Einbezogen – PLZ nicht auffindbar, ohne Entfernungsprüfung"
    "keine_produkte" -> "Nicht einbezogen – keine aktiven Honigprodukte mit Preis"
    "ausserhalb"     -> "Nicht einbezogen – außerhalb des Umkreises"
    else             -> s
}

/** Cent als Euro-Betrag, z. B. 650 → „6,50 €“. */
private fun ct(v: Int?) = v?.let { "${it / 100},${(it % 100).toString().padStart(2, '0')} €" } ?: "–"
private fun median(v: List<Int>): Int? = v.sorted().let { s ->
    if (s.isEmpty()) null else if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
}

@Composable
fun PreisvergleichDetailScreen(onBack: () -> Unit) {
    var plzEingabe by remember { mutableStateOf("") }
    var abfrage by remember { mutableStateOf("") }   // „“ = eigene PLZ
    var details by remember { mutableStateOf<PvDetails?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(abfrage) {
        loading = true; fehler = null
        try { details = loadDetails(abfrage) } catch (e: Exception) { fehler = e.message ?: "Fehler beim Laden"; details = null }
        loading = false
    }
    fun anzeigen() { abfrage = plzEingabe.filter { it.isDigit() } }

    Scaffold(topBar = { SmhTopBar(title = "Preisvergleich – Rechenweg", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        plzEingabe, { plzEingabe = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("PLZ für andere Region") }, placeholder = { Text("leer = eigene PLZ") },
                        singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { anzeigen() }),
                    )
                    Button(onClick = ::anzeigen, enabled = !loading) {
                        Icon(Icons.Default.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Anzeigen")
                    }
                }
            }
            when {
                loading -> item {
                    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text("Postleitzahlen werden aufgelöst – das kann beim ersten Mal dauern.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                fehler != null -> item { Text(fehler!!, color = MaterialTheme.colorScheme.error) }
                else -> details?.let { d -> detailInhalt(d) }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.detailInhalt(d: PvDetails) {
    item { Grundlage(d) }
    if (d.geoDiagnose.isNotEmpty()) item {
        Abschnitt("Warum kein Umkreis? (Diagnose)") { d.geoDiagnose.forEach { (k, v) -> Zeile(k, v) } }
    }
    item { Ergebnis("500 g Glas", d.own500, d.region500, d.werte500) }
    item { Ergebnis("250 g Glas", d.own250, d.region250, d.werte250) }
    if (d.eigeneProdukte.isNotEmpty()) item {
        Abschnitt("Eigene Produkte (Dein Preis)") { d.eigeneProdukte.forEach { ProduktZeile(it) } }
    }
    val gruppen = d.haendler.groupBy { it.status }
    STATUS_REIHENFOLGE.filter { gruppen[it] != null }.forEach { status ->
        val liste = gruppen.getValue(status).sortedWith(compareBy<PvHaendler, Double?>(nullsLast()) { it.km }.thenBy { it.name })
        item {
            Text("${statusText(status)} (${liste.size})", fontWeight = FontWeight.Bold,
                color = if (status == "einbezogen" || status == "plz_unbekannt") MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp))
        }
        items(liste, key = { "${status}_${it.id}" }) { HaendlerKarte(it) }
    }
}

@Composable
private fun Grundlage(d: PvDetails) {
    Abschnitt("Grundlage") {
        Zeile("Bezugs-PLZ", d.basisPlz.ifBlank { "keine" } + if (d.basisPlz == d.myPlz) " (eigene)" else "")
        Zeile("Umkreis", d.radiusKm?.let { "$it km" } ?: "keiner – PLZ nicht auffindbar, alle Händler zählen")
        Zeile("Händler mit Preisfreigabe", "${d.haendler.size}")
        Zeile("Händler ohne Preisfreigabe", "${d.ohneFreigabe} (fließen nie ein)")
        Zeile("Honig-Kategorien", d.honigKategorien.joinToString(", ").ifBlank { "keine gefunden" })
        Text(
            "Berücksichtigt werden aktive Produkte im Kundenshop aus Kategorien mit „Honig“ im Namen " +
                "und deren Unterkategorien sowie Produkte ohne Kategorie (ohne steuerfreie Artikel). " +
                "„Preis“ zählt als 500-g-, „Kleiner Preis“ als 250-g-Glas. Der Regionsschnitt ist der " +
                "Mittelwert aller einzelnen Produktpreise – Händler mit vielen Produkten wiegen stärker.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun Ergebnis(titel: String, eigen: Int?, region: Int?, werte: List<Int>) {
    Abschnitt(titel) {
        Zeile("Dein Preis (Ø)", ct(eigen))
        Zeile("Region Ø", "${ct(region)} aus ${werte.size} Preisen")
        if (werte.isNotEmpty()) {
            Zeile("Median", ct(median(werte)))
            Zeile("Spanne", "${ct(werte.min())} – ${ct(werte.max())}")
            Text("Einzelwerte: " + werte.sorted().joinToString(" · ") { ct(it) },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun HaendlerKarte(h: PvHaendler) {
    var offen by remember { mutableStateOf(false) }
    Card(onClick = { offen = !offen }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(h.name.ifBlank { "Händler ${h.id}" } + if (h.isSelf) " (du)" else "", fontWeight = FontWeight.SemiBold)
                    Text("PLZ ${h.plz}" + (h.km?.let { " · ${it.toString().replace('.', ',')} km" } ?: "") +
                        " · ${h.produkte.size} Produkt${if (h.produkte.size == 1) "" else "e"}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (offen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (offen) {
                Spacer(Modifier.height(6.dp))
                if (h.produkte.isEmpty()) Text("Keine aktiven Honigprodukte.", style = MaterialTheme.typography.bodySmall)
                h.produkte.forEach { ProduktZeile(it) }
            }
        }
    }
}

@Composable
private fun ProduktZeile(p: PvProdukt) {
    val farbe = if (p.zaehlt) Color.Unspecified else MaterialTheme.colorScheme.outline
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Column(Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.bodySmall, color = farbe)
            Text(
                when {
                    p.kategorie.isBlank() -> "ohne Kategorie – zählt, bitte zuordnen"
                    p.zaehlt              -> p.kategorie
                    else                  -> "${p.kategorie} – zählt nicht"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (p.zaehlt && p.kategorie.isNotBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        Text("500 g: ${if (p.price > 0) ct(p.price) else "–"}   250 g: ${if (p.priceSmall > 0) ct(p.priceSmall) else "–"}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Abschnitt(titel: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titel, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun Zeile(label: String, wert: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(wert, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Color.Unspecified)
    }
}
