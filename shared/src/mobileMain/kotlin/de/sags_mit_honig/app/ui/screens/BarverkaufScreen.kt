package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.compat.*
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.rememberFileOpener
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import kotlinx.coroutines.launch

// Barverkauf (Business-Menü): anonymer Verkauf eigener Produkte, den der Imker selbst erfasst.
// Bar = sofort bezahlt und übergeben (Umsatz im Händlerkonto), Überweisung = offen bis zur Bestätigung
// in „Bestellungen bei mir“. Danach Rechnung als PDF zum Zeigen, Drucken oder Teilen.

private const val BV_BASE = "https://www.sags-mit-honig.de/index.php"

private data class BvProdukt(
    val id: Int, val titel: String, val preis: Int, val preisKlein: Int,
    val groesseGross: String, val groesseKlein: String,
    val beschreibung: String = "", val bild: String? = null,
)

private data class BvZahlart(val key: String, val text: String)

private data class BvErgebnis(val rechnungNr: String, val summe: Int, val status: String, val rechnung: String?)

private fun bvEuro(cent: Int): String = "%d,%02d €".format(cent / 100, kotlin.math.abs(cent % 100))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarverkaufScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val oeffnen = rememberFileOpener()
    var laedt by remember { mutableStateOf(true) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var produkte by remember { mutableStateOf<List<BvProdukt>>(emptyList()) }
    var zahlarten by remember { mutableStateOf<List<BvZahlart>>(emptyList()) }
    var hinweis by remember { mutableStateOf<String?>(null) }
    // Menge je Produkt und Variante: "id_3" bzw. "id_2"
    val mengen = remember { mutableStateMapOf<String, Int>() }
    var zahlart by remember { mutableStateOf("bar") }
    var bestaetigen by remember { mutableStateOf(false) }
    var speichert by remember { mutableStateOf(false) }
    var ergebnis by remember { mutableStateOf<BvErgebnis?>(null) }
    var pdfLaedt by remember { mutableStateOf(false) }
    var neuLaden by remember { mutableStateOf(0) }

    LaunchedEffect(neuLaden) {
        laedt = true; fehler = null
        try {
            val b = SmhApi.get("$BV_BASE/smh-app/barverkauf", timeoutMs = 15_000).body
            val j = JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
            if (!j.optBoolean("success")) fehler = j.optString("error").ifBlank { "Barverkauf konnte nicht geladen werden." }
            else {
                val p = j.optJSONArray("produkte") ?: JSONArray()
                produkte = (0 until p.length()).map { i -> p.getJSONObject(i).let {
                    BvProdukt(it.optInt("id"), it.optString("titel"), it.optInt("preis"), it.optInt("preisKlein"),
                        it.optString("groesseGross"), it.optString("groesseKlein"), it.optString("beschreibung"),
                        if (it.isNull("bild")) null else it.optString("bild").ifBlank { null }) } }
                val z = j.optJSONArray("zahlarten") ?: JSONArray()
                zahlarten = (0 until z.length()).map { i -> z.getJSONObject(i).let { BvZahlart(it.optString("key"), it.optString("text")) } }
                hinweis = if (j.isNull("hinweis")) null else j.optString("hinweis").ifBlank { null }
                if (zahlarten.none { it.key == zahlart }) zahlart = zahlarten.firstOrNull()?.key ?: "bar"
            }
        } catch (e: Exception) { fehler = "Keine Verbindung zum Server." }
        laedt = false
    }

    val summe = produkte.sumOf { p ->
        (mengen["${p.id}_3"] ?: 0) * p.preis + (mengen["${p.id}_2"] ?: 0) * p.preisKlein
    }
    val anzahl = mengen.values.sum()

    if (bestaetigen) {
        AlertDialog(
            onDismissRequest = { if (!speichert) bestaetigen = false },
            title = { Text("Barverkauf abschließen?") },
            text = { Text("$anzahl Artikel · ${bvEuro(summe)} · " + (zahlarten.firstOrNull { it.key == zahlart }?.text ?: zahlart)) },
            confirmButton = {
                TextButton(enabled = !speichert, onClick = {
                    speichert = true; fehler = null
                    scope.launch {
                        try {
                            val pos = JSONArray()
                            mengen.filterValues { it > 0 }.forEach { (k, m) ->
                                val (id, size) = k.split("_")
                                pos.put(JSONObject().put("productId", id.toInt()).put("size", size).put("quantity", m))
                            }
                            val b = SmhApi.postJson("$BV_BASE/smh-app/barverkauf/abschliessen",
                                JSONObject().put("positionen", pos).put("zahlart", zahlart).toString(), timeoutMs = 60_000).body
                            val j = JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
                            if (j.optBoolean("success")) {
                                ergebnis = BvErgebnis(j.optString("rechnungNr"), j.optInt("summe"), j.optString("status"),
                                    if (j.isNull("rechnung")) null else j.optString("rechnung").ifBlank { null })
                                mengen.clear()
                            } else fehler = j.optString("error").ifBlank { "Barverkauf konnte nicht gespeichert werden." }
                        } catch (e: Exception) { fehler = "Keine Verbindung zum Server." }
                        speichert = false; bestaetigen = false
                    }
                }) { if (speichert) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Abschließen") }
            },
            dismissButton = { TextButton(enabled = !speichert, onClick = { bestaetigen = false }) { Text("Abbrechen") } },
        )
    }

    Scaffold(topBar = { SmhTopBar(title = "Barverkauf", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val e = ergebnis
            if (e != null) {
                // ── Abgeschlossen ──
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Barverkauf gespeichert", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Rechnung ${e.rechnungNr} · ${bvEuro(e.summe)}")
                        Text("Status: ${e.status}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e.rechnung != null) {
                            Button(onClick = {
                                pdfLaedt = true
                                scope.launch {
                                    try {
                                        val resp = SmhHttp.detached { SmhHttp.client.get(e.rechnung) }
                                        if (resp.status.value == 200) oeffnen("Rechnung-${e.rechnungNr}.pdf", "application/pdf", resp.readRawBytes())
                                        else fehler = "Rechnung konnte nicht geladen werden."
                                    } catch (_: Exception) { fehler = "Rechnung konnte nicht geladen werden." }
                                    pdfLaedt = false
                                }
                            }, enabled = !pdfLaedt, modifier = Modifier.fillMaxWidth()) {
                                if (pdfLaedt) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Text("Rechnung öffnen – drucken oder teilen")
                            }
                        } else Text("Die Rechnung konnte nicht erzeugt werden. Du findest die Bestellung in „Bestellungen bei mir“.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = { ergebnis = null; neuLaden++ }, modifier = Modifier.fillMaxWidth()) {
                            Text("Neuer Barverkauf")
                        }
                    }
                }
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                return@Column
            }

            if (laedt) { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            else if (produkte.isEmpty()) {
                Text(fehler ?: "Du hast noch keine eigenen Produkte im Shop. Lege sie unter „Produkte verwalten“ an.",
                    color = if (fehler != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Anonymer Verkauf deiner Produkte, z. B. am Stand. Er erscheint danach in „Bestellungen bei mir“ und im Händlerkonto.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                produkte.forEach { p ->
                    // Karte wie im Kundenshop: Bild oben, Titel und Kurzbeschreibung, darunter die Mengen
                    Card(Modifier.fillMaxWidth()) {
                        p.bild?.let { url ->
                            de.sags_mit_honig.app.ui.components.NetworkImage(
                                url = url, contentDescription = p.titel,
                                modifier = Modifier.fillMaxWidth().height(160.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                            )
                        }
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            if (p.beschreibung.isNotBlank()) Text(p.beschreibung, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            BvVariante("${p.groesseGross} · ${bvEuro(p.preis)}", mengen["${p.id}_3"] ?: 0) { mengen["${p.id}_3"] = it }
                            if (p.preisKlein > 0) BvVariante("${p.groesseKlein} · ${bvEuro(p.preisKlein)}", mengen["${p.id}_2"] ?: 0) { mengen["${p.id}_2"] = it }
                        }
                    }
                }

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Bezahlung", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        zahlarten.forEach { z ->
                            Row(Modifier.fillMaxWidth().selectable(selected = zahlart == z.key, onClick = { zahlart = z.key }),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = zahlart == z.key, onClick = { zahlart = z.key })
                                Text(z.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        hinweis?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Summe", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(bvEuro(summe), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Button(onClick = { bestaetigen = true }, enabled = anzahl > 0 && !speichert,
                    modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    Text("Barverkauf abschließen", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Zeile einer Variante: Bezeichnung mit Preis, Menge mit −/+ oder direkt eingeben. */
@Composable
private fun BvVariante(text: String, menge: Int, onMenge: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = { onMenge((menge - 1).coerceAtLeast(0)) }, enabled = menge > 0, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Remove, "Weniger")
        }
        var feld by remember(menge) { mutableStateOf(if (menge == 0) "" else menge.toString()) }
        OutlinedTextField(
            value = feld,
            onValueChange = { v -> feld = v.filter { it.isDigit() }.take(3); onMenge(feld.toIntOrNull() ?: 0) },
            singleLine = true, placeholder = { Text("0", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(72.dp),
        )
        IconButton(onClick = { onMenge((menge + 1).coerceAtMost(999)) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Add, "Mehr")
        }
    }
}
