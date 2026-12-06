package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.media.ShareAttachment
import de.sags_mit_honig.shared.media.rememberSharer
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

// Landesverband → „Digitaler Vereinsbeitritt“: Angebot ein-/ausschalten, Konfiguration (Zielgruppen, Versicherungen,
// D.I.B.-Beitrag, Werbebeitrag je Volk, Zusatzversicherungen, PLZ-Bereiche, Links) und Übersicht der laufenden Anträge.
// Über die Aufnahme entscheidet der Ortsverein (OvbBeitrittsantraegeScreen); der LVB nur ersatzweise,
// wenn der Ortsverein nicht in der App ist.

private class LvbEinstellungen(val j: JSONObject) {
    val aktiv = j.optBoolean("aktiv"); val erwachsene = j.optBoolean("erwachsene", true); val minderjaehrige = j.optBoolean("minderjaehrige")
    val mitBetrag = j.optInt("mitVersicherungBetrag"); val dibBetrag = j.optInt("dibBeitrag"); val werbeBetrag = j.optInt("werbeBeitrag"); val ohneAktiv = j.optBoolean("ohneVersicherungAktiv", true); val ohneBetrag = j.optInt("ohneVersicherungBetrag")
    val zusatz = (0 until (j.optJSONArray("zusatz")?.length() ?: 0)).mapNotNull { j.optJSONArray("zusatz")!!.optJSONObject(it) }
        .map { it.optString("name") to it.optInt("betrag") }
    val plz = j.optString("plzBereiche"); val satzung = j.optString("satzungUrl"); val datenschutz = j.optString("datenschutzUrl"); val hinweis = j.optString("hinweis")
}

private class LvbDaten(val freigeschaltet: Boolean, val einstellungen: LvbEinstellungen, val antraege: List<JSONObject>)

private fun lvbParam(lvb: Int) = if (lvb > 0) "lvb=$lvb" else ""

private suspend fun ladeLvbDaten(lvb: Int): LvbDaten? = try {
    val j = JSONObject(SmhApi.get("$BASE_URL/smh-app/digbeitritt/lvb?${lvbParam(lvb)}", timeoutMs = 15_000).body)
    val a = j.optJSONArray("antraege")
    LvbDaten(j.optBoolean("freigeschaltet"), LvbEinstellungen(j.optJSONObject("einstellungen") ?: JSONObject()),
        (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) })
} catch (_: Exception) { null }

private fun centText(c: Int) = if (c == 0) "" else ((c / 100).toString() + if (c % 100 != 0) "," + (c % 100).toString().padStart(2, '0') else "")

private suspend fun speichereEinstellungen(lvb: Int, e: Map<String, String>): JSONObject? = try {
    val b = SmhApi.postForm("$BASE_URL/smh-app/digbeitritt/einstellungen", e + ("lvb" to lvb.toString())).body
    JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
} catch (_: Exception) { null }

private fun einstellungenFelder(e: LvbEinstellungen, aktiv: Boolean = e.aktiv): Map<String, String> = mapOf(
    "aktiv" to if (aktiv) "1" else "", "erwachsene" to if (e.erwachsene) "1" else "", "minderjaehrige" to if (e.minderjaehrige) "1" else "",
    "mitVersicherungBetrag" to centText(e.mitBetrag).replace(',', '.'), "dibBeitrag" to centText(e.dibBetrag).replace(',', '.'), "werbeBeitrag" to centText(e.werbeBetrag).replace(',', '.'), "ohneVersicherungAktiv" to if (e.ohneAktiv) "1" else "",
    "ohneVersicherungBetrag" to centText(e.ohneBetrag).replace(',', '.'),
    "zusatz" to JSONArray().also { arr -> e.zusatz.forEach { (n, b) -> arr.put(JSONObject().put("name", n).put("betrag", b)) } }.toString(),
    "plzBereiche" to e.plz, "satzungUrl" to e.satzung, "datenschutzUrl" to e.datenschutz, "hinweis" to e.hinweis,
)

private val STATUS_TEXT = mapOf("eingereicht" to "Offen", "aufgenommen" to "Aufgenommen", "abgelehnt" to "Abgelehnt", "zurueckgezogen" to "Zurückgezogen")

@Composable
fun LvbDigitalerBeitrittScreen(lvbAntragId: Int, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var daten by remember { mutableStateOf<LvbDaten?>(null) }
    var fehler by remember { mutableStateOf(false) }
    var laden by remember { mutableStateOf(0) }
    var konfig by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var nurOffen by remember { mutableStateOf(true) }
    var meldung by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(laden) { val d = ladeLvbDaten(lvbAntragId); if (d == null) fehler = true else daten = d }

    val d = daten
    if (konfig && d != null) { LvbBeitrittKonfiguration(lvbAntragId, d.einstellungen, onBack = { konfig = false }, onGespeichert = { konfig = false; meldung = "Einstellungen gespeichert"; laden++ }); return }
    detail?.let { a -> LvbAntragDetail(lvbAntragId, a, onBack = { detail = null }, onEntschieden = { detail = null; meldung = it; laden++ }); return }

    Scaffold(topBar = {
        SmhTopBar(title = "Digitaler Vereinsbeitritt", canNavigateBack = true, onNavigateBack = onBack, actions = {
            if (d != null) IconButton(onClick = { konfig = true }) { Icon(Icons.Default.Settings, "Konfiguration", tint = MaterialTheme.colorScheme.onPrimary) }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (d == null) {
                if (fehler) Text("Die Daten konnten nicht geladen werden.", color = MaterialTheme.colorScheme.error)
                else Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Digitalen Beitritt anbieten", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(if (d.einstellungen.aktiv) "Mitglieder können den Antrag in der App stellen." else "Zurzeit ausgeschaltet.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = d.einstellungen.aktiv, onCheckedChange = { an ->
                            scope.launch {
                                val j = speichereEinstellungen(lvbAntragId, einstellungenFelder(d.einstellungen, an))
                                meldung = if (j?.optBoolean("success") == true) (if (an) "Digitaler Beitritt eingeschaltet" else "Digitaler Beitritt ausgeschaltet")
                                          else j?.optString("error")?.ifBlank { null } ?: "Speichern fehlgeschlagen"
                                laden++
                            }
                        })
                    }
                    if (!d.freigeschaltet) Text("Hinweis: Für Mitglieder sichtbar wird der Beitritt erst, wenn die Plattform ihn freischaltet (Portal-Parameter DIGBEITRITTLVB).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { konfig = true }, modifier = Modifier.fillMaxWidth()) { Text("Konfiguration: Beiträge, Versicherungen, Links") }
                    Text("Über die Aufnahme entscheidet der gewählte Ortsverein. Ihr seht hier alle Anträge und entscheidet nur, wenn der Ortsverein nicht in der App ist.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            meldung?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Laufende Anträge", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                FilterChip(selected = nurOffen, onClick = { nurOffen = true }, label = { Text("Offen (${d.antraege.count { it.optString("status") == "eingereicht" }})") })
                FilterChip(selected = !nurOffen, onClick = { nurOffen = false }, label = { Text("Alle (${d.antraege.size})") })
            }
            val liste = if (nurOffen) d.antraege.filter { it.optString("status") == "eingereicht" } else d.antraege
            if (liste.isEmpty()) Text(if (nurOffen) "Keine offenen Anträge." else "Noch keine Anträge.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            liste.forEach { a ->
                Card(Modifier.fillMaxWidth().clickable { detail = a }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(a.optString("name"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${a.optString("ortsverein")} · ${a.optString("anschrift")}", style = MaterialTheme.typography.bodySmall)
                        if (!a.optBoolean("ortsvereinInApp")) Text("Ortsverein nicht in der App – ihr entscheidet ersatzweise", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary)
                        Text("Eingereicht ${a.optString("eingereicht")} · ${a.optString("mitgliedschaft")}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(STATUS_TEXT[a.optString("status")] ?: a.optString("status"), style = MaterialTheme.typography.labelLarge,
                            color = if (a.optString("status") == "eingereicht") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun LvbBeitrittKonfiguration(lvb: Int, e: LvbEinstellungen, onBack: () -> Unit, onGespeichert: () -> Unit) {
    val scope = rememberCoroutineScope()
    var erwachsene by remember { mutableStateOf(e.erwachsene) }
    var minderjaehrige by remember { mutableStateOf(e.minderjaehrige) }
    var mitBetrag by remember { mutableStateOf(centText(e.mitBetrag)) }
    var dibBetrag by remember { mutableStateOf(centText(e.dibBetrag)) }
    var werbeBetrag by remember { mutableStateOf(centText(e.werbeBetrag)) }
    var ohneAktiv by remember { mutableStateOf(e.ohneAktiv) }
    var ohneBetrag by remember { mutableStateOf(centText(e.ohneBetrag)) }
    var zusatz by remember { mutableStateOf(e.zusatz.map { it.first to centText(it.second) }) }
    var plz by remember { mutableStateOf(e.plz) }
    var satzung by remember { mutableStateOf(e.satzung) }
    var datenschutz by remember { mutableStateOf(e.datenschutz) }
    var hinweis by remember { mutableStateOf(e.hinweis) }
    var sendet by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    val euroTastatur = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    fun cent(t: String) = ((t.replace(',', '.').toDoubleOrNull() ?: 0.0) * 100).toInt()

    Scaffold(topBar = { SmhTopBar(title = "Konfiguration Beitritt", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Zielgruppen", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(erwachsene, { erwachsene = it }); Text("Erwachsene (ab 18 Jahren)") }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(minderjaehrige, { minderjaehrige = it }); Text("Minderjährige") }
            if (minderjaehrige) Text("Der digitale Antrag für Minderjährige (durch den gesetzlichen Vertreter, § 3 Satzung) ist in Vorbereitung. Bis dahin sehen Jugendliche den Hinweis auf das Papierformular.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text("Mitgliedschaft und Versicherung", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text("Standard für Imker mit Bienenvölkern: Vollmitglied mit Versicherung.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(mitBetrag, { mitBetrag = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("Vollmitglied mit Versicherung – € pro Jahr") },
                singleLine = true, keyboardOptions = euroTastatur, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vollmitglied ohne Versicherung anbieten", modifier = Modifier.weight(1f)); Switch(ohneAktiv, { ohneAktiv = it })
            }
            if (ohneAktiv) OutlinedTextField(ohneBetrag, { ohneBetrag = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("ohne Versicherung – € pro Jahr") },
                singleLine = true, keyboardOptions = euroTastatur, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(dibBetrag, { dibBetrag = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("Beitrag Deutscher Imkerbund (D.I.B.) – € pro Jahr") },
                singleLine = true, keyboardOptions = euroTastatur, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(werbeBetrag, { werbeBetrag = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("Werbebeitrag – € je Bienenvolk und Jahr") },
                singleLine = true, keyboardOptions = euroTastatur, modifier = Modifier.fillMaxWidth())
            Text("Der Werbebeitrag wird im Antrag als Betrag je Volk angezeigt, aber nicht hochgerechnet (leer = kein Werbebeitrag).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Der D.I.B.-Beitrag wird dem Antragsteller als eigene Zeile gezeigt und zum Beitrag dazugerechnet. Den Hinweis, dass der Ortsverein ggf. einen eigenen Beitrag erhebt, zeigt die App automatisch.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Zusatzversicherungen (freiwillig für das Mitglied)", style = MaterialTheme.typography.titleSmall)
            zusatz.forEachIndexed { i, (name, betrag) ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { neu -> zusatz = zusatz.toMutableList().also { it[i] = neu.take(80) to betrag } }, label = { Text("Bezeichnung") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(betrag, { neu -> zusatz = zusatz.toMutableList().also { it[i] = name to neu.filter { c -> c.isDigit() || c == ',' || c == '.' } } },
                        label = { Text("€/Jahr") }, singleLine = true, keyboardOptions = euroTastatur, modifier = Modifier.width(100.dp))
                    IconButton(onClick = { zusatz = zusatz.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Default.Delete, "Entfernen") }
                }
            }
            TextButton(onClick = { zusatz = zusatz + ("" to "") }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Zusatzversicherung hinzufügen") }
            HorizontalDivider()
            Text("Zuständigkeit und Links", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            OutlinedTextField(plz, { plz = it }, label = { Text("PLZ-Bereiche, z. B. 80-87, 89-97") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Mitgliedern mit passender Postleitzahl wird euer Verband vorgeschlagen (die ersten Ziffern der PLZ).", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(satzung, { satzung = it.trim() }, label = { Text("Link zur Satzung (https://…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(datenschutz, { datenschutz = it.trim() }, label = { Text("Link zu den Datenschutzhinweisen (https://…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(hinweis, { hinweis = it.take(1000) }, label = { Text("Hinweis für Antragsteller (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = {
                sendet = true; fehler = null
                scope.launch {
                    val neu = LvbEinstellungen(JSONObject()
                        .put("aktiv", e.aktiv).put("erwachsene", erwachsene).put("minderjaehrige", minderjaehrige)
                        .put("mitVersicherungBetrag", cent(mitBetrag)).put("dibBeitrag", cent(dibBetrag)).put("werbeBeitrag", cent(werbeBetrag)).put("ohneVersicherungAktiv", ohneAktiv).put("ohneVersicherungBetrag", cent(ohneBetrag))
                        .put("zusatz", JSONArray().also { arr -> zusatz.filter { it.first.isNotBlank() }.forEach { (n, b) -> arr.put(JSONObject().put("name", n).put("betrag", cent(b))) } })
                        .put("plzBereiche", plz).put("satzungUrl", satzung).put("datenschutzUrl", datenschutz).put("hinweis", hinweis))
                    val j = speichereEinstellungen(lvb, einstellungenFelder(neu))
                    sendet = false
                    if (j?.optBoolean("success") == true) onGespeichert() else fehler = j?.optString("error")?.ifBlank { null } ?: "Speichern fehlgeschlagen"
                }
            }, enabled = !sendet && (erwachsene || minderjaehrige), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                if (sendet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Speichern")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun LvbAntragDetail(lvb: Int, a: JSONObject, onBack: () -> Unit, onEntschieden: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val share = rememberSharer()
    val offen = a.optString("status") == "eingereicht"
    val darfEntscheiden = offen && a.optBoolean("darfEntscheiden")
    val ersterNaechsterMonat = remember {
        val heute = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val n = heute.plus(DatePeriod(months = 1))
        "01." + n.month.number.toString().padStart(2, '0') + "." + n.year
    }
    var mitgliedAb by remember { mutableStateOf(ersterNaechsterMonat) }
    var mandat by remember { mutableStateOf("") }
    var bemerkung by remember { mutableStateOf("") }
    var arbeitet by remember { mutableStateOf(false) }
    var meldung by remember { mutableStateOf<String?>(null) }

    fun entscheiden(status: String) {
        arbeitet = true; meldung = null
        scope.launch {
            val j = try {
                val b = SmhApi.postForm("$BASE_URL/smh-app/digbeitritt/entscheidung", mapOf("lvb" to lvb.toString().takeIf { lvb > 0 }.orEmpty(), "id" to a.optInt("id").toString(),
                    "status" to status, "mitgliedAb" to mitgliedAb, "mandatsreferenz" to mandat, "bemerkung" to bemerkung)).body
                JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
            } catch (_: Exception) { null }
            arbeitet = false
            if (j?.optBoolean("success") == true) onEntschieden(if (status == "aufgenommen") "${a.optString("name")} aufgenommen" else "Antrag abgelehnt")
            else meldung = j?.optString("error")?.ifBlank { null } ?: "Keine Verbindung zum Server."
        }
    }

    Scaffold(topBar = { SmhTopBar(title = "Beitrittsantrag", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(a.optString("name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Zeile("Status", STATUS_TEXT[a.optString("status")] ?: a.optString("status"))
                    Zeile("Eingereicht", a.optString("eingereicht"))
                    if (a.optString("entschieden").isNotBlank()) Zeile("Entschieden", a.optString("entschieden"))
                    if (a.optString("mitgliedAb").isNotBlank()) Zeile("Mitglied ab", a.optString("mitgliedAb"))
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Zeile("Ortsverein", a.optString("ortsverein"))
                    Zeile("Geburtsdatum", "${a.optString("geburtsdatum")} (${a.optInt("alter")} Jahre)")
                    Zeile("Anschrift", a.optString("anschrift"))
                    if (a.optString("beruf").isNotBlank()) Zeile("Beruf", a.optString("beruf"))
                    Zeile("E-Mail", a.optString("email"))
                    if (a.optString("telefon").isNotBlank()) Zeile("Telefon", a.optString("telefon"))
                    Zeile("Bienenvölker", if (a.optBoolean("bienen")) "ja" + a.optString("stand").let { if (it.isNotBlank()) " · $it" else "" } else "nein")
                    Zeile("Honig-Schulung", if (a.optBoolean("honigschulung")) "ja" else "nein")
                    Zeile("Frühere Mitgliedschaft", a.optString("fruehereMitgliedschaft").ifBlank { "nein" })
                    Zeile("Mitgliedschaft", "Vollmitglied " + a.optString("mitgliedschaft"))
                    val zusatz = a.optJSONArray("zusatz")?.let { z -> (0 until z.length()).map { z.optString(it) } }.orEmpty()
                    Zeile("Zusatzversicherungen", zusatz.joinToString().ifBlank { "keine" })
                    if (a.optInt("beitrag") > 0) Zeile("Jahresbeitrag", euro(a.optInt("beitrag")) +
                        (if (a.optInt("dibBeitrag") > 0) " (darin D.I.B. ${euro(a.optInt("dibBeitrag"))})" else ""))
                    if (a.optInt("werbeBeitrag") > 0) Zeile("Werbebeitrag", "${euro(a.optInt("werbeBeitrag"))} je Bienenvolk (zusätzlich)")
                    Zeile("Kontoinhaber", a.optString("kontoinhaber"))
                    Zeile("IBAN", a.optString("iban"))
                    if (a.optString("mandatsreferenz").isNotBlank()) Zeile("Mandatsreferenz", a.optString("mandatsreferenz"))
                    Zeile("bienen&natur", if (a.optBoolean("biennatur")) "Interesse am Einsteigerangebot" else "kein Interesse")
                    if (a.optString("bemerkung").isNotBlank()) Zeile("Bemerkung", a.optString("bemerkung"))
                }
            }
            OutlinedButton(onClick = {
                scope.launch {
                    val pdf = ladeBytes(a.optString("pdf"))
                    if (pdf != null && pdf.size > 4 && pdf.decodeToString(0, 4) == "%PDF")
                        share("Beitrittsantrag ${a.optString("name")}", "Digitale Beitrittserklärung", ShareAttachment("beitrittsantrag-${a.optInt("id")}.pdf", "application/pdf", pdf))
                    else meldung = "Das PDF konnte nicht geladen werden."
                }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("PDF ansehen / drucken") }
            if (offen && !darfEntscheiden) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)) {
                    Text(if (a.optString("entscheider") == "ortsverein") "Über diesen Antrag entscheidet der Ortsverein ${a.optString("ortsverein")}."
                         else "Über diesen Antrag entscheidet ersatzweise der Landesverband.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
            if (darfEntscheiden) {
                Text("Entscheidung", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(mitgliedAb, { mitgliedAb = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, label = { Text("Mitglied ab (TT.MM.JJJJ)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(mandat, { mandat = it.take(40) }, label = { Text("Mandatsreferenz (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(bemerkung, { bemerkung = it.take(1000) }, label = { Text("Nachricht an den Antragsteller (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                meldung?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { entscheiden("abgelehnt") }, enabled = !arbeitet, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Ablehnen") }
                    Button(onClick = { entscheiden("aufgenommen") }, enabled = !arbeitet, modifier = Modifier.weight(2f).heightIn(min = 48.dp)) {
                        if (arbeitet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Aufnehmen")
                    }
                }
                Text("Der Antragsteller erhält eine E-Mail mit der Entscheidung.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else meldung?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Zeile(titel: String, wert: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(130.dp))
        Text(wert, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

// Ortsverein (Vereinsuser) → „Beitrittsanträge“: digitale Anträge an den eigenen Ortsverein, mit PDF und Entscheidung.
@Composable
fun OvbBeitrittsantraegeScreen(onBack: () -> Unit) {
    var antraege by remember { mutableStateOf<List<JSONObject>?>(null) }
    var fehler by remember { mutableStateOf(false) }
    var laden by remember { mutableStateOf(0) }
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var nurOffen by remember { mutableStateOf(true) }
    var meldung by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(laden) {
        antraege = try {
            val a = JSONObject(SmhApi.get("$BASE_URL/smh-app/digbeitritt/verein", timeoutMs = 15_000).body).optJSONArray("antraege")
            (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
        } catch (_: Exception) { fehler = true; null }
    }
    detail?.let { a -> LvbAntragDetail(0, a, onBack = { detail = null }, onEntschieden = { detail = null; meldung = it; laden++ }); return }

    Scaffold(topBar = { SmhTopBar(title = "Beitrittsanträge", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val liste0 = antraege
            if (liste0 == null) {
                if (fehler) Text("Die Anträge konnten nicht geladen werden.", color = MaterialTheme.colorScheme.error)
                else Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            Text("Digitale Beitrittsanträge an euren Ortsverein. Ihr entscheidet über die Aufnahme; der Antragsteller erhält eine E-Mail, der Landesverband sieht die Entscheidung.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            meldung?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.weight(1f))
                FilterChip(selected = nurOffen, onClick = { nurOffen = true }, label = { Text("Offen (${liste0.count { it.optString("status") == "eingereicht" }})") })
                FilterChip(selected = !nurOffen, onClick = { nurOffen = false }, label = { Text("Alle (${liste0.size})") })
            }
            val liste = if (nurOffen) liste0.filter { it.optString("status") == "eingereicht" } else liste0
            if (liste.isEmpty()) Text(if (nurOffen) "Keine offenen Anträge." else "Noch keine Anträge.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            liste.forEach { a ->
                Card(Modifier.fillMaxWidth().clickable { detail = a }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(a.optString("name"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(a.optString("anschrift"), style = MaterialTheme.typography.bodySmall)
                        Text("Eingereicht ${a.optString("eingereicht")} · ${a.optString("mitgliedschaft")}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(STATUS_TEXT[a.optString("status")] ?: a.optString("status"), style = MaterialTheme.typography.labelLarge,
                            color = if (a.optString("status") == "eingereicht") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
