package de.sags_mit_honig.web

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.verein.*
import kotlin.math.roundToInt

// Landesverband im Web: Verbandsauswahl (Admins/mehrere Verbände), Statistikblock mit allen
// Statistiken der App samt Diagramm und Tabelle, Standortkarte.

@Composable
fun LvbDashboard(role: UserRole) {
    var verbaende by remember { mutableStateOf<List<LvbVerband>?>(null) }
    var verband by remember { mutableStateOf<LvbVerband?>(null) }
    LaunchedEffect(Unit) {
        verbaende = LvbPortalRepository.loadVerbaende().also { liste ->
            // Einziger Verband oder der zuletzt gewählte (wie in der App)
            verband = liste.singleOrNull() ?: liste.find { it.id == UserSessionState.activeLvbAntragId }
        }
    }

    // Seite scrollt als Ganzes, mit sichtbarem Scrollbalken (wie das Vereins-Dashboard)
    val seite = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(seite).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    Column(Modifier.widthIn(max = 1280.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        val liste = verbaende
        when {
            liste == null -> Loading()
            liste.isEmpty() -> Empty("Kein Landesverband zugeordnet.")
            else -> {
                if (liste.size > 1 || role == UserRole.ADMIN) VerbandAuswahl(liste, verband) {
                    verband = it
                    UserSessionState.activeLvbAntragId = it.id; UserSessionState.activeLvbName = it.name
                }
                verband?.let { v ->
                    key(v.id) { StatistikPanel(v) }
                    KartePanel()
                } ?: Empty("Bitte einen Landesverband wählen.")
            }
        }
    }
    }
    VerticalScrollbar(rememberScrollbarAdapter(seite), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun VerbandAuswahl(liste: List<LvbVerband>, aktuell: LvbVerband?, onWahl: (LvbVerband) -> Unit) {
    var offen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Landesverband", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Box {
            OutlinedButton(onClick = { offen = true }) {
                Text(aktuell?.name ?: "Auswählen"); Spacer(Modifier.width(6.dp)); Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(offen, { offen = false }) {
                liste.forEach { v -> DropdownMenuItem(text = { Text(v.name) }, onClick = { offen = false; onWahl(v) }) }
            }
        }
    }
}

// ── Statistiken ──────────────────────────────────────────────────────────────

@Composable
private fun StatistikPanel(verband: LvbVerband) {
    val heute = remember { todayIso() }
    var typ by remember { mutableStateOf(LvbPortalRepository.statTypen.first { it.key == "voelker_stichtag" }) }
    var diagramm by remember { mutableStateOf(typ.diagramm) }
    var von by remember { mutableStateOf(deDate(heute.take(4) + "-01-01")) }
    var bis by remember { mutableStateOf(deDate(heute)) }
    var stichtag by remember { mutableStateOf(deDate(heute)) }
    var abfrage by remember { mutableStateOf(0) }
    var daten by remember { mutableStateOf<LvbStatistik?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var laedt by remember { mutableStateOf(false) }
    var abfrageParameter by remember { mutableStateOf(Triple("", "", "")) }   // von, bis, stichtag der Anzeige
    var zeigeDetails by remember { mutableStateOf(false) }

    LaunchedEffect(typ, abfrage) {
        val v = parseDeDate(von); val b = parseDeDate(bis); val s = parseDeDate(stichtag)
        if ((typ.datum == LvbDatum.ZEITRAUM && (v == null || b == null)) || (typ.datum == LvbDatum.STICHTAG && s == null)) {
            fehler = "Bitte gültige Daten (TT.MM.JJJJ) eingeben."; return@LaunchedEffect
        }
        laedt = true; fehler = null
        try {
            abfrageParameter = Triple(v ?: heute, b ?: heute, if (typ.datum == LvbDatum.STICHTAG) s!! else "")
            daten = LvbPortalRepository.loadStatistik(typ.key, abfrageParameter.first, abfrageParameter.second, verband.id,
                abfrageParameter.third)
        } catch (e: Exception) { fehler = e.message ?: "Fehler beim Laden"; daten = null }
        laedt = false
    }

    if (zeigeDetails) EinzeldatenDialog(typ, verband, abfrageParameter) { zeigeDetails = false }

    Panel("Statistiken – ${verband.name}") {
        BoxWithConstraints {
            val breit = maxWidth >= 860.dp
            val auswahl = @Composable { StatTypListe(typ, breit) { typ = it; diagramm = it.diagramm } }
            val inhalt = @Composable {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        Text(typ.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        key(typ.key) { InfoFeld(typ) }   // je Statistik neu, also wieder zugeklappt
                    }
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        when (typ.datum) {
                            LvbDatum.ZEITRAUM -> {
                                DateField("Von", von, { von = it }, Modifier.width(190.dp))
                                DateField("Bis", bis, { bis = it }, Modifier.width(190.dp))
                            }
                            LvbDatum.STICHTAG -> DateField("Stichtag", stichtag, { stichtag = it }, Modifier.width(190.dp))
                            LvbDatum.KEINE -> {}
                        }
                        if (typ.datum != LvbDatum.KEINE) Button(onClick = { abfrage++ }, enabled = !laedt) {
                            Icon(Icons.Default.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Anzeigen")
                        }
                    }
                    SingleChoiceSegmentedButtonRow {
                        LvbDiagramm.entries.forEachIndexed { i, d ->
                            SegmentedButton(selected = diagramm == d, onClick = { diagramm = d },
                                shape = SegmentedButtonDefaults.itemShape(i, LvbDiagramm.entries.size)) { Text(d.label) }
                        }
                    }
                    val d = daten
                    when {
                        laedt -> Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        fehler != null -> Text(fehler!!, color = MaterialTheme.colorScheme.error)
                        d == null || d.labels.isEmpty() -> Empty("Keine Daten für diese Auswahl.")
                        else -> {
                            if (d.canInspect) OutlinedButton(onClick = { zeigeDetails = true }) {
                                Icon(Icons.Default.TableChart, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                                Text("Einzeldaten (Admin)")
                            }
                            Kennzahlen(d)
                            Diagramm(d, diagramm, Modifier.fillMaxWidth().height(380.dp))
                            Tabelle(d)
                        }
                    }
                }
            }
            if (breit) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(Modifier.width(250.dp)) { auswahl() }
                Box(Modifier.weight(1f)) { inhalt() }
            } else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { auswahl(); inhalt() }
        }
    }
}

/** Breit: gruppierte Liste; schmal: Auswahlmenü. */
@Composable
private fun StatTypListe(aktuell: LvbStatTyp, breit: Boolean, onWahl: (LvbStatTyp) -> Unit) {
    val gruppen = LvbPortalRepository.statTypen.groupBy { it.gruppe }
    if (!breit) {
        var offen by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { offen = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Statistik: ${aktuell.label}", Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(offen, { offen = false }) {
                gruppen.forEach { (g, typen) ->
                    Text(g, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    typen.forEach { t -> DropdownMenuItem(text = { Text(t.label) }, onClick = { offen = false; onWahl(t) }) }
                }
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        gruppen.forEach { (g, typen) ->
            Text(g.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp, start = 8.dp))
            typen.forEach { t ->
                val aktiv = t.key == aktuell.key
                Text(t.label, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (aktiv) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (aktiv) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(if (aktiv) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .clickable { onWahl(t) }.padding(horizontal = 8.dp, vertical = 7.dp))
            }
        }
    }
}

private fun zahl(v: Double, unit: String): String {
    val text = if (unit == "kg" || v != v.roundToInt().toDouble()) {
        val r = (v * 10).roundToInt() / 10.0
        r.toString().removeSuffix(".0").replace('.', ',')
    } else v.roundToInt().toString()
    return text
}

@Composable
private fun Kennzahlen(d: LvbStatistik) {
    val maxIdx = d.values.indices.maxByOrNull { d.values[it] }
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Kachel("Gesamt", "${zahl(d.total, d.unit)} ${d.unit}".trim())
        Kachel("Einträge", d.labels.size.toString())
        maxIdx?.let { Kachel("Höchster Wert", "${d.labels[it]}: ${zahl(d.values[it], d.unit)}") }
    }
}

@Composable
private fun Kachel(titel: String, wert: String) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
        .padding(horizontal = 16.dp, vertical = 10.dp).widthIn(min = 140.dp)) {
        Text(titel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(wert, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Tabelle(d: LvbStatistik) {
    val summe = d.values.sum().takeIf { it > 0 }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text("Bezeichnung", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Wert", Modifier.width(110.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            if (summe != null) Text("Anteil", Modifier.width(70.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider()
        d.labels.forEachIndexed { i, l ->
            val v = d.values.getOrElse(i) { 0.0 }
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(farbe(i))); Spacer(Modifier.width(8.dp))
                Text(l, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("${zahl(v, d.unit)} ${d.unit}".trim(), Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium)
                if (summe != null) Text("${(v / summe * 100).roundToInt()} %", Modifier.width(70.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Fachliche Grundlage der gewählten Auswertung (keine Einzeldaten) – dezent, zum Aufklappen. */
@Composable
private fun InfoFeld(typ: LvbStatTyp) {
    var offen by remember { mutableStateOf(false) }
    val grau = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(6.dp)).clickable { offen = !offen }.padding(vertical = 2.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Info, null, Modifier.size(15.dp), tint = grau)
            Spacer(Modifier.width(4.dp))
            Text("Grundlage der Auswertung", style = MaterialTheme.typography.labelMedium, color = grau)
            Icon(if (offen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(16.dp), tint = grau)
        }
        if (offen) Column(Modifier.padding(start = 2.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(typ.beschreibung, style = MaterialTheme.typography.bodySmall, color = grau)
            Text(
                when (typ.datum) {
                    LvbDatum.ZEITRAUM -> "Zeitbezug: gewählter Zeitraum (von – bis)."
                    LvbDatum.STICHTAG -> "Zeitbezug: gewählter Stichtag."
                    LvbDatum.KEINE    -> "Zeitbezug: fest vorgegeben (aktueller Stand bzw. letzte fünf Jahre)."
                },
                style = MaterialTheme.typography.bodySmall, color = grau,
            )
            Text(LVB_STAT_GRUNDSATZ, style = MaterialTheme.typography.bodySmall, color = grau)
        }
    }
}

/** Nur Admins: Datensätze bzw. Imker hinter der Auswertung, mit Suche. */
@Composable
private fun EinzeldatenDialog(typ: LvbStatTyp, verband: LvbVerband, p: Triple<String, String, String>, onDismiss: () -> Unit) {
    var details by remember { mutableStateOf<LvbStatDetails?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var suche by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try { details = LvbPortalRepository.loadDetails(typ.key, p.first, p.second, verband.id, p.third) }
        catch (e: Exception) { fehler = e.message ?: "Fehler beim Laden" }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Einzeldaten – ${typ.label}") },
        text = {
            Column(Modifier.widthIn(min = 560.dp, max = 960.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${verband.name} · " + when (typ.datum) {
                        LvbDatum.ZEITRAUM -> "Zeitraum ${deDate(p.first)} – ${deDate(p.second)}"
                        LvbDatum.STICHTAG -> "Stichtag ${deDate(p.third)}"
                        LvbDatum.KEINE    -> "aktueller Stand / letzte fünf Jahre"
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val d = details
                when {
                    fehler != null -> Text(fehler!!, color = MaterialTheme.colorScheme.error)
                    d == null -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else -> {
                        d.freigabe?.let { f ->
                            val anteil = if (d.imkerGesamt > 0) d.mitFreigabe * 100 / d.imkerGesamt else 0
                            Text("Datennutzung „$f“: ${d.mitFreigabe} von ${d.imkerGesamt} Imkern im Verband haben zugestimmt ($anteil %).",
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                        d.hinweise.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (d.spalten.isNotEmpty()) {
                            OutlinedTextField(suche, { suche = it }, placeholder = { Text("Filtern (Name, ID, Wert …)") }, singleLine = true,
                                leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth())
                            val gefiltert = if (suche.isBlank()) d.zeilen
                                else d.zeilen.filter { z -> z.any { it.contains(suche.trim(), ignoreCase = true) } }
                            Text("${gefiltert.size} von ${d.zeilen.size} Zeilen", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            DetailTabelle(d.spalten, gefiltert)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

@Composable
private fun DetailTabelle(spalten: List<String>, zeilen: List<List<String>>) {
    // Name breiter, Zahlen schmal
    fun gewicht(s: String) = when {
        s == "Name" || s == "Bemerkung" || s == "Verlustgrund" -> 2.2f
        s.contains("ID") -> 0.8f
        else -> 1.2f
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 6.dp)) {
            spalten.forEach { Text(it, Modifier.weight(gewicht(it)), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
        }
        val scroll = rememberScrollState()
        Box(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
        Column(Modifier.fillMaxWidth().padding(end = 12.dp).verticalScroll(scroll)) {
            zeilen.forEachIndexed { i, z ->
                Row(Modifier.fillMaxWidth()
                    .background(if (i % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent)
                    .padding(horizontal = 8.dp, vertical = 4.dp)) {
                    spalten.forEachIndexed { k, s ->
                        Text(z.getOrElse(k) { "" }, Modifier.weight(gewicht(s)), style = MaterialTheme.typography.bodySmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).matchParentSize().wrapContentWidth(Alignment.End))
        }
    }
}

// ── Diagramme (plattformneutral mit Canvas + TextMeasurer) ───────────────────

private val FARBEN = listOf(
    Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFFEF4444),
    Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF14B8A6), Color(0xFFF97316),
    Color(0xFF06B6D4), Color(0xFF84CC16), Color(0xFF6366F1), Color(0xFFD97706),
)
private fun farbe(i: Int) = FARBEN[i % FARBEN.size]

@Composable
private fun Diagramm(d: LvbStatistik, art: LvbDiagramm, modifier: Modifier) {
    val tm = rememberTextMeasurer()
    val textFarbe = MaterialTheme.colorScheme.onSurface
    val gitter = MaterialTheme.colorScheme.outlineVariant
    val linie = MaterialTheme.colorScheme.primary
    val stil = TextStyle(fontSize = 12.sp, color = textFarbe)
    when (art) {
        LvbDiagramm.KREIS, LvbDiagramm.RING -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.weight(1f).fillMaxHeight()) { kreis(d, art == LvbDiagramm.RING) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val summe = d.values.sum().takeIf { it > 0 } ?: 1.0
                d.labels.forEachIndexed { i, l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(farbe(i))); Spacer(Modifier.width(8.dp))
                        Text("$l – ${(d.values.getOrElse(i) { 0.0 } / summe * 100).roundToInt()} %", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        LvbDiagramm.QUER -> Canvas(modifier) { querbalken(d, tm, stil) }
        LvbDiagramm.LINIE -> Canvas(modifier) { achsen(d, tm, stil, gitter, linie, linienart = true) }
        LvbDiagramm.BALKEN -> Canvas(modifier) { achsen(d, tm, stil, gitter, linie, linienart = false) }
    }
}

private fun DrawScope.text(tm: TextMeasurer, s: String, stil: TextStyle, maxBreite: Float, x: Float, y: Float, zentriert: Boolean = false, rechts: Boolean = false) {
    if (maxBreite < 8f) return
    val m = tm.measure(s, stil, overflow = TextOverflow.Ellipsis, maxLines = 1,
        constraints = Constraints(maxWidth = maxBreite.toInt().coerceAtLeast(1)))
    val dx = when { zentriert -> -m.size.width / 2f; rechts -> -m.size.width.toFloat(); else -> 0f }
    drawText(m, topLeft = Offset(x + dx, y - m.size.height / 2f))
}

/** Runde Achsenschritte (1, 2, 2,5, 5 × 10ⁿ); bei ganzzahligen Werten mindestens 1. */
private fun achsenSchritt(max: Double, ganzzahlig: Boolean): Double {
    val roh = max / 4
    var mag = 1.0
    while (mag * 10 <= roh) mag *= 10
    while (mag > roh && mag > 1e-6) mag /= 10
    val schritt = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= roh }
    return if (ganzzahlig) maxOf(1.0, kotlin.math.ceil(schritt)) else schritt
}

/** Balken oder Linie mit Raster und Achsenbeschriftung. */
private fun DrawScope.achsen(d: LvbStatistik, tm: TextMeasurer, stil: TextStyle, gitter: Color, linie: Color, linienart: Boolean) {
    val roh = d.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val schrittY = achsenSchritt(roh, d.values.all { it == kotlin.math.floor(it) })
    val stufen = kotlin.math.ceil(roh / schrittY).toInt().coerceAtLeast(1)
    val mx = schrittY * stufen
    val links = 56f; val unten = 34f; val oben = 26f
    val w = size.width - links - 8f; val h = size.height - unten - oben
    val n = d.labels.size.coerceAtLeast(1)
    for (i in 0..stufen) {
        val y = oben + h - h * i / stufen
        drawLine(gitter, Offset(links, y), Offset(links + w, y), 1f)
        text(tm, zahl(schrittY * i, ""), stil, links - 8f, links - 6f, y, rechts = true)
    }
    val spalte = w / n
    val schritt = ((70f / spalte).toInt() + 1).coerceAtLeast(1)   // Beschriftung nur jede n-te, wenn eng
    val punkte = d.labels.indices.map { i ->
        val v = d.values.getOrElse(i) { 0.0 }
        Offset(links + spalte * i + spalte / 2, oben + h - (h * v / mx).toFloat())
    }
    d.labels.forEachIndexed { i, l ->
        val p = punkte[i]; val v = d.values.getOrElse(i) { 0.0 }
        if (!linienart) {
            val bw = spalte * 0.65f
            drawRect(farbe(i), Offset(p.x - bw / 2, p.y), Size(bw, oben + h - p.y))
        }
        if (v > 0 && spalte > 22f) text(tm, zahl(v, d.unit), stil, spalte, p.x, p.y - 9f, zentriert = true)
        if (i % schritt == 0) text(tm, l, stil, spalte * schritt - 4f, p.x, oben + h + 17f, zentriert = true)
    }
    if (linienart) {
        for (i in 0 until punkte.size - 1) drawLine(linie, punkte[i], punkte[i + 1], 3f, StrokeCap.Round)
        punkte.forEach { drawCircle(linie, 5f, it); drawCircle(Color.White, 2.5f, it) }
    }
    drawLine(gitter, Offset(links, oben), Offset(links, oben + h), 1.5f)
}

private fun DrawScope.querbalken(d: LvbStatistik, tm: TextMeasurer, stil: TextStyle) {
    val mx = d.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val labelBreite = size.width * 0.32f; val rechts = 70f
    val n = d.labels.size.coerceAtLeast(1)
    val zeile = size.height / n; val bh = (zeile * 0.65f).coerceAtMost(28f)
    d.labels.forEachIndexed { i, l ->
        val v = d.values.getOrElse(i) { 0.0 }
        val y = zeile * i + zeile / 2
        val bw = ((size.width - labelBreite - rechts) * v / mx).toFloat()
        if (zeile >= 12f) text(tm, l, stil, labelBreite - 10f, labelBreite - 8f, y, rechts = true)
        drawRect(farbe(i), Offset(labelBreite, y - bh / 2), Size(bw, bh))
        if (zeile >= 12f) text(tm, zahl(v, d.unit), stil, rechts, labelBreite + bw + 6f, y)
    }
}

private fun DrawScope.kreis(d: LvbStatistik, ring: Boolean) {
    val summe = d.values.sum().takeIf { it > 0 } ?: return
    val r = minOf(size.width, size.height) * 0.42f
    val mitte = Offset(size.width / 2, size.height / 2)
    var start = -90f
    d.values.forEachIndexed { i, v ->
        val winkel = (360 * v / summe).toFloat()
        if (ring) drawArc(farbe(i), start, winkel, false, Offset(mitte.x - r * 0.8f, mitte.y - r * 0.8f), Size(r * 1.6f, r * 1.6f), style = Stroke(r * 0.4f))
        else drawArc(farbe(i), start, winkel, true, Offset(mitte.x - r, mitte.y - r), Size(r * 2, r * 2))
        start += winkel
    }
}

// ── Karte ────────────────────────────────────────────────────────────────────

@Composable
private fun KartePanel() {
    Panel("Standortkarte", action = {
        Button(onClick = { openServerUrl(LvbPortalRepository.karteUrl()) }) {
            Icon(Icons.Default.Map, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Karte öffnen")
        }
    }) {
        Text("Geografische Karte aller Bienenstände im Verband – öffnet sich in einem neuen Tab.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
