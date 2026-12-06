package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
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
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

// Kontomenü → Vereinsfunktionen → „Mitglied in einem Imkerverein werden“:
// digitaler Beitrittsantrag über den Landesverband (zunächst nur für Volljährige).
// Sichtbar nur, wenn der Portal-Parameter DIGBEITRITTLVB auf „ja“ steht (Server meldet „verfuegbar“).

internal class BeitrittLvb(
    val id: Int, val name: String, val erwachsene: Boolean,
    val mitBetrag: Int, val dibBetrag: Int, val ohneAktiv: Boolean, val ohneBetrag: Int,
    val werbeBetrag: Int,   // Werbebeitrag je Bienenvolk (nur Anzeige)
    val zusatz: List<Pair<String, Int>>, val satzungUrl: String, val datenschutzUrl: String, val hinweis: String,
    val ortsvereine: List<Pair<Int, String>>,
)

internal class BeitrittAntrag(val j: JSONObject) {
    val id = j.optInt("id"); val status = j.optString("status"); val lvbName = j.optString("lvbName")
    val ortsverein = j.optString("ortsverein"); val name = j.optString("name"); val eingereicht = j.optString("eingereicht")
    val entschieden = j.optString("entschieden"); val mitgliedAb = j.optString("mitgliedAb"); val pdf = j.optString("pdf")
    val statusText get() = when (status) {
        "eingereicht" -> if (j.optBoolean("ortsvereinInApp")) "In Prüfung beim Ortsverein" else "In Prüfung beim Landesverband"; "aufgenommen" -> "Aufgenommen"
        "abgelehnt" -> "Abgelehnt"; "zurueckgezogen" -> "Zurückgezogen"; else -> status
    }
}

private class BeitrittStart(
    val verfuegbar: Boolean, val lvbs: List<BeitrittLvb>, val vorschlag: Int,
    val vorbelegung: JSONObject?, val staende: List<String>, val antraege: List<BeitrittAntrag>,
)

private fun JSONArray?.objekte(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }

private suspend fun ladeBeitrittStart(): BeitrittStart? = try {
    val j = JSONObject(SmhApi.get("$BASE_URL/smh-app/digbeitritt/start", timeoutMs = 15_000).body)
    val v = j.optJSONObject("vorbelegung")
    BeitrittStart(
        verfuegbar = j.optBoolean("verfuegbar"),
        lvbs = j.optJSONArray("lvbs").objekte().map { l ->
            BeitrittLvb(l.optInt("id"), l.optString("name"), l.optBoolean("erwachsene", true),
                l.optInt("mitVersicherungBetrag"), l.optInt("dibBeitrag"), l.optBoolean("ohneVersicherungAktiv"), l.optInt("ohneVersicherungBetrag"),
                l.optInt("werbeBeitrag"),
                l.optJSONArray("zusatz").objekte().map { it.optString("name") to it.optInt("betrag") },
                l.optString("satzungUrl"), l.optString("datenschutzUrl"), l.optString("hinweis"),
                l.optJSONArray("ortsvereine").objekte().map { it.optInt("id") to it.optString("name") })
        },
        vorschlag = j.optInt("vorschlagLvbId"),
        vorbelegung = v,
        staende = v?.optJSONArray("staende")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
        antraege = j.optJSONArray("antraege").objekte().map { BeitrittAntrag(it) },
    )
} catch (_: Exception) { null }

/** Ist der digitale Beitritt freigeschaltet (Portal-Parameter)? Für die Sichtbarkeit des Menüpunkts. */
internal suspend fun digitalerBeitrittVerfuegbar(): Boolean = ladeBeitrittStart()?.verfuegbar == true

internal fun euro(cent: Int): String = (cent / 100).toString() + "," + (cent % 100).toString().padStart(2, '0') + " €"

/** Geburtsdatum beim Tippen in TT.MM.JJJJ bringen (Punkte werden automatisch gesetzt). */
private fun datumFormatieren(eingabe: String): String {
    if (eingabe.contains('.') && Regex("""^\d{1,2}\.\d{0,2}\.?\d{0,4}$""").matches(eingabe)) return eingabe.take(10)
    val z = eingabe.filter(Char::isDigit).take(8)
    return buildString {
        z.forEachIndexed { i, c -> if (i == 2 || i == 4) append('.'); append(c) }
    }
}

private fun alterAus(datum: String): Int? {
    val t = Regex("""^(\d{1,2})\.(\d{1,2})\.(\d{4})$""").find(datum.trim())?.destructured ?: return null
    val (tag, monat, jahr) = t
    val heute = kotlin.time.Clock.System.now().toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
    val m = heute.month.number
    var alter = heute.year - jahr.toInt()
    if (m < monat.toInt() || (m == monat.toInt() && heute.day < tag.toInt())) alter--
    return alter.takeIf { tag.toInt() in 1..31 && monat.toInt() in 1..12 && it in 0..120 }
}

@Composable
fun DigitalerBeitrittScreen(onBack: () -> Unit) {
    var start by remember { mutableStateOf<BeitrittStart?>(null) }
    var fehler by remember { mutableStateOf(false) }
    var neu by remember { mutableStateOf(false) }
    var laden by remember { mutableStateOf(0) }
    var gesendet by remember { mutableStateOf<BeitrittAntrag?>(null) }
    LaunchedEffect(laden) { val s = ladeBeitrittStart(); if (s == null) fehler = true else start = s }

    gesendet?.let { BeitrittStatusScreen(it, onBack = { gesendet = null; neu = false; laden++ }, onGeaendert = { gesendet = null; laden++ }); return }
    val s = start
    if (neu && s != null) {
        BeitrittAntragScreen(s, onBack = { neu = false }, onGesendet = { gesendet = it })
        return
    }

    Scaffold(topBar = { SmhTopBar(title = "Mitglied werden", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                s == null && fehler -> Text("Keine Verbindung zum Server.", color = MaterialTheme.colorScheme.error)
                s == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                !s.verfuegbar -> Text("Der digitale Vereinsbeitritt ist zurzeit nicht verfügbar.")
                else -> {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Beitritt in wenigen Minuten – ohne Papier", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Dein Antrag geht an deinen Ortsverein, der über die Aufnahme entscheidet; der Landesverband sieht den Antrag in seiner Übersicht. Deine Angaben aus dem Konto werden übernommen und lassen sich ändern.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Das brauchst du: Volljährigkeit (für Jugendliche weiter das Papierformular), Wohnsitz in Deutschland und eine IBAN für das Lastschriftmandat.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (s.antraege.isNotEmpty()) {
                        Text("Meine Anträge", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        s.antraege.forEach { a ->
                            Card(Modifier.fillMaxWidth().clickable { gesendet = a }) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(a.lvbName, style = MaterialTheme.typography.titleSmall)
                                    Text("${a.ortsverein} · eingereicht ${a.eingereicht}", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(a.statusText, style = MaterialTheme.typography.labelLarge,
                                        color = if (a.status == "abgelehnt") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    if (s.lvbs.isEmpty()) Text("Zurzeit bietet noch kein Landesverband den digitalen Beitritt an.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Button(onClick = { neu = true }, enabled = s.antraege.none { it.status == "eingereicht" },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (s.antraege.any { it.status == "eingereicht" }) "Ein Antrag ist noch in Prüfung" else "Antrag beginnen")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BeitrittAntragScreen(s: BeitrittStart, onBack: () -> Unit, onGesendet: (BeitrittAntrag) -> Unit) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val v = s.vorbelegung
    var schritt by remember { mutableStateOf(1) }
    var lvbId by remember { mutableStateOf(s.vorschlag.takeIf { id -> s.lvbs.any { it.id == id } } ?: s.lvbs.first().id) }
    val lvb = s.lvbs.first { it.id == lvbId }
    var ovId by remember(lvbId) { mutableStateOf(lvb.ortsvereine.firstOrNull()?.first ?: 0) }
    var ovName by remember(lvbId) { mutableStateOf("") }
    var vorname by remember { mutableStateOf(v?.optString("vorname").orEmpty()) }
    var nachname by remember { mutableStateOf(v?.optString("nachname").orEmpty()) }
    var geburt by remember { mutableStateOf("") }
    var strasse by remember { mutableStateOf(v?.optString("strasse").orEmpty()) }
    var plz by remember { mutableStateOf(v?.optString("plz").orEmpty()) }
    var ort by remember { mutableStateOf(v?.optString("ort").orEmpty()) }
    var beruf by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(v?.optString("email").orEmpty()) }
    var telefon by remember { mutableStateOf(v?.optString("telefon").orEmpty()) }
    var bienen by remember { mutableStateOf(s.staende.isNotEmpty()) }
    var stand by remember { mutableStateOf(s.staende.firstOrNull().orEmpty()) }
    var schulung by remember { mutableStateOf(false) }
    var frueher by remember { mutableStateOf(false) }
    var frueherText by remember { mutableStateOf("") }
    // Standard: Vollmitglied mit Versicherung, wenn Bienen vorhanden sind
    var mitgliedschaft by remember(lvbId, bienen) { mutableStateOf(if (bienen || !lvb.ohneAktiv) "mit" else "ohne") }
    var zusatz by remember(lvbId) { mutableStateOf(setOf<String>()) }
    var satzung by remember { mutableStateOf(false) }
    var datenschutz by remember { mutableStateOf(false) }
    var kontoinhaber by remember { mutableStateOf(v?.optString("kontoinhaber").orEmpty()) }
    var iban by remember { mutableStateOf(v?.optString("iban").orEmpty()) }
    var mandat by remember { mutableStateOf(false) }
    var biennatur by remember { mutableStateOf(false) }
    var sendet by remember { mutableStateOf(false) }
    var meldung by remember { mutableStateOf<String?>(null) }

    val alter = alterAus(geburt)
    val ortsvereinGewaehlt = if (ovId > 0) lvb.ortsvereine.firstOrNull { it.first == ovId }?.second.orEmpty() else ovName.trim()
    val beitrag = (if (mitgliedschaft == "mit") lvb.mitBetrag else lvb.ohneBetrag) + lvb.dibBetrag + lvb.zusatz.filter { it.first in zusatz }.sumOf { it.second }
    val titel = when (schritt) { 1 -> "Landesverband & Ortsverein"; 2 -> "Deine Angaben"; 3 -> "Mitgliedschaft"; else -> "Erklärungen & Lastschrift" }

    Scaffold(topBar = { SmhTopBar(title = titel, canNavigateBack = true, onNavigateBack = { if (schritt > 1) schritt-- else onBack() }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..4).forEach { i ->
                    Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp))
                        .then(Modifier.padding(0.dp)), contentAlignment = Alignment.Center) {
                        Surface(color = if (i <= schritt) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxSize()) {}
                    }
                }
            }
            when (schritt) {
                1 -> {
                    Text("Landesverband", style = MaterialTheme.typography.titleSmall)
                    s.lvbs.forEach { l ->
                        Row(Modifier.fillMaxWidth().selectable(selected = l.id == lvbId, onClick = { lvbId = l.id }).padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = l.id == lvbId, onClick = { lvbId = l.id })
                            Column {
                                Text(l.name)
                                if (l.id == s.vorschlag) Text("Vorschlag für deine Postleitzahl", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    if (lvb.hinweis.isNotBlank()) Text(lvb.hinweis, style = MaterialTheme.typography.bodySmall)
                    Text("Ortsverein", style = MaterialTheme.typography.titleSmall)
                    lvb.ortsvereine.forEach { (id, name) ->
                        Row(Modifier.fillMaxWidth().selectable(selected = ovId == id, onClick = { ovId = id }), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = ovId == id, onClick = { ovId = id }); Text(name)
                        }
                    }
                    Row(Modifier.fillMaxWidth().selectable(selected = ovId == 0, onClick = { ovId = 0 }), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = ovId == 0, onClick = { ovId = 0 })
                        Text(if (lvb.ortsvereine.isEmpty()) "Ortsverein eingeben" else "Anderer Ortsverein")
                    }
                    if (ovId == 0) OutlinedTextField(ovName, { ovName = it.take(120) }, label = { Text("Name des Ortsvereins") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                2 -> {
                    Text("Aus deinem Konto übernommen – bitte prüfen.", style = MaterialTheme.typography.bodySmall)
                    Feld("Vorname", vorname) { vorname = it }
                    Feld("Nachname", nachname) { nachname = it }
                    Feld("Geburtsdatum (TT.MM.JJJJ)", geburt, KeyboardType.Number) { geburt = datumFormatieren(it) }
                    if (alter != null && alter < 18) Text("Der digitale Antrag ist zurzeit nur für Volljährige möglich. Für Jugendliche bitte das Papierformular des Landesverbands verwenden.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Feld("Straße und Hausnummer", strasse) { strasse = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(110.dp)) { Feld("PLZ", plz, KeyboardType.Number) { plz = it.filter(Char::isDigit).take(5) } }
                        Box(Modifier.weight(1f)) { Feld("Wohnort", ort) { ort = it } }
                    }
                    Feld("Beruf (freiwillig)", beruf) { beruf = it }
                    Feld("E-Mail", email, KeyboardType.Email) { email = it }
                    Feld("Telefon / Mobil", telefon, KeyboardType.Phone) { telefon = it }
                    HorizontalDivider()
                    Text("Imkerei", style = MaterialTheme.typography.titleSmall)
                    Haken2("Ich besitze Bienenvölker", bienen) { bienen = it }
                    if (bienen) {
                        if (s.staende.isNotEmpty()) s.staende.forEach { st ->
                            Row(Modifier.fillMaxWidth().selectable(selected = stand == st, onClick = { stand = st }), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = stand == st, onClick = { stand = st }); Text(st, style = MaterialTheme.typography.bodyMedium)
                            }
                        } else Feld("Standort der Bienen", stand) { stand = it }
                        Text("Hinweis: Der Standort muss dem zuständigen Veterinäramt gemeldet werden.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Haken2("Ich habe an einer Honig-Schulung des Landesverbands teilgenommen", schulung) { schulung = it }
                    Haken2("Ich war bereits Mitglied in einem Imker-Ortsverein", frueher) { frueher = it }
                    if (frueher) Feld("Zeitraum und Vereins-Nr.", frueherText) { frueherText = it }
                }
                3 -> {
                    Text("Art der Mitgliedschaft", style = MaterialTheme.typography.titleSmall)
                    Wahl("Vollmitglied mit Versicherung", if (lvb.mitBetrag > 0) "${euro(lvb.mitBetrag)} pro Jahr" else "Beitrag laut Landesverband",
                        mitgliedschaft == "mit") { mitgliedschaft = "mit" }
                    if (lvb.ohneAktiv) Wahl("Vollmitglied ohne Versicherung", (if (lvb.ohneBetrag > 0) "${euro(lvb.ohneBetrag)} pro Jahr · " else "") + "z. B. ohne eigene Bienenvölker",
                        mitgliedschaft == "ohne") { mitgliedschaft = "ohne" }
                    if (bienen) Text("Standard für Imker mit Bienenvölkern: Vollmitglied mit Versicherung.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (lvb.zusatz.isNotEmpty()) {
                        Text("Zusatzversicherungen (freiwillig)", style = MaterialTheme.typography.titleSmall)
                        lvb.zusatz.forEach { (name, betrag) ->
                            Haken2("$name · ${euro(betrag)} pro Jahr", name in zusatz) { an -> zusatz = if (an) zusatz + name else zusatz - name }
                        }
                    }
                    if (lvb.dibBetrag > 0) {
                        Text("Beitrag Deutscher Imkerbund (D.I.B.)", style = MaterialTheme.typography.titleSmall)
                        Text("${euro(lvb.dibBetrag)} pro Jahr – wird über den Landesverband erhoben.", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (lvb.werbeBetrag > 0) {
                        Text("Werbebeitrag", style = MaterialTheme.typography.titleSmall)
                        Text("${euro(lvb.werbeBetrag)} je Bienenvolk und Jahr – zusätzlich, nach deiner gemeldeten Völkerzahl.", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (beitrag > 0) Text("Summe laut Angaben des Landesverbands: ${euro(beitrag)} pro Jahr" + (if (lvb.werbeBetrag > 0) " (ohne Werbebeitrag)" else ""), style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)) {
                        Text("Hinweis: Dein Ortsverein kann zusätzlich einen eigenen, örtlichen Mitgliedsbeitrag erheben. Die Höhe erfährst du beim Ortsverein.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
                else -> {
                    Text("Erklärungen", style = MaterialTheme.typography.titleSmall)
                    Haken2("Ich erkenne die Satzung des Ortsvereins und des Landesverbands als verbindlich an.", satzung) { satzung = it }
                    if (lvb.satzungUrl.isNotBlank()) TextButton(onClick = { uri.openUri(lvb.satzungUrl) }) { Text("Satzung ansehen") }
                    Haken2("Ich habe die Datenschutzhinweise des Landesverbands gelesen. Meine Daten werden für die Mitgliedschaft gespeichert und an den Landesverband übermittelt.", datenschutz) { datenschutz = it }
                    if (lvb.datenschutzUrl.isNotBlank()) TextButton(onClick = { uri.openUri(lvb.datenschutzUrl) }) { Text("Datenschutzhinweise ansehen") }
                    HorizontalDivider()
                    Text("SEPA-Lastschriftmandat für den Ortsverein", style = MaterialTheme.typography.titleSmall)
                    Text("Zahlungsempfänger: ${ortsvereinGewaehlt.ifBlank { "dein Ortsverein" }} · Gläubiger-ID und Mandatsreferenz werden nach der Aufnahme mitgeteilt.",
                        style = MaterialTheme.typography.bodySmall)
                    Feld("Kontoinhaber", kontoinhaber) { kontoinhaber = it }
                    Feld("IBAN", iban) { iban = it.uppercase().take(42) }
                    Haken2("Ich ermächtige den Ortsverein, Zahlungen von meinem Konto mittels Lastschrift einzuziehen, und weise mein Kreditinstitut an, diese einzulösen. Innerhalb von acht Wochen ab Belastung kann ich die Erstattung verlangen.", mandat) { mandat = it }
                    HorizontalDivider()
                    Haken2("Ich interessiere mich für das Einsteigerangebot der Fachzeitschrift bienen&natur (hier entsteht noch kein Abo).", biennatur) { biennatur = it }
                    Text("Mit dem Absenden stellst du den Aufnahmeantrag. Du erhältst eine Kopie als PDF per E-Mail.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            meldung?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            // Was fehlt noch? Wird unter dem Knopf angezeigt, damit klar ist, warum „Weiter“ grau ist
            val fehlt = buildList {
                when (schritt) {
                    1 -> if (ortsvereinGewaehlt.length < 3) add(if (ovId == 0) "Name des Ortsvereins" else "Ortsverein")
                    2 -> {
                        if (vorname.isBlank()) add("Vorname"); if (nachname.isBlank()) add("Nachname")
                        when { geburt.isBlank() -> add("Geburtsdatum"); alter == null -> add("Geburtsdatum im Format TT.MM.JJJJ"); alter < 18 -> add("Volljährigkeit") }
                        if (strasse.isBlank()) add("Straße"); if (plz.length != 5) add("PLZ (5 Ziffern)"); if (ort.isBlank()) add("Wohnort")
                        if (!email.contains('@')) add("E-Mail"); if (bienen && stand.isBlank()) add("Standort der Bienen")
                    }
                    3 -> {}
                    else -> {
                        if (!satzung) add("Satzung bestätigen"); if (!datenschutz) add("Datenschutzhinweise bestätigen")
                        if (kontoinhaber.isBlank()) add("Kontoinhaber"); if (iban.replace(" ", "").length < 15) add("IBAN")
                        if (!mandat) add("Lastschriftmandat bestätigen")
                    }
                }
            }
            val weiterOk = fehlt.isEmpty()
            Button(
                onClick = {
                    if (schritt < 4) { schritt++; meldung = null; return@Button }
                    sendet = true; meldung = null
                    scope.launch {
                        try {
                            val felder = mapOf(
                                "lvbId" to lvbId.toString(), "ortsvereinId" to ovId.toString(), "ortsvereinName" to ortsvereinGewaehlt,
                                "vorname" to vorname, "nachname" to nachname, "geburtsdatum" to geburt.trim(), "strasse" to strasse,
                                "plz" to plz, "ort" to ort, "beruf" to beruf, "email" to email.trim(), "telefon" to telefon,
                                "bienen" to if (bienen) "1" else "", "stand" to stand, "honigschulung" to if (schulung) "1" else "",
                                "fruehereMitgliedschaft" to if (frueher) frueherText.ifBlank { "ja" } else "",
                                "mitgliedschaft" to mitgliedschaft, "zusatz" to zusatz.joinToString(","),
                                "satzung" to "1", "datenschutz" to "1", "mandat" to "1",
                                "kontoinhaber" to kontoinhaber, "iban" to iban, "biennatur" to if (biennatur) "1" else "")
                            val b = SmhApi.postForm("$BASE_URL/smh-app/digbeitritt/antrag", felder, 60_000).body
                            val j = JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
                            if (j.optBoolean("success")) j.optJSONObject("antrag")?.let { onGesendet(BeitrittAntrag(it)) }
                            else meldung = j.optString("error").ifBlank { "Der Antrag konnte nicht gesendet werden." }
                        } catch (e: Exception) { meldung = "Keine Verbindung zum Server." }
                        sendet = false
                    }
                },
                enabled = weiterOk && !sendet, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                if (sendet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (schritt < 4) "Weiter" else "Beitrittsantrag verbindlich absenden")
            }
            if (fehlt.isNotEmpty()) Text("Bitte ergänzen: ${fehlt.joinToString()}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun BeitrittStatusScreen(a: BeitrittAntrag, onBack: () -> Unit, onGeaendert: () -> Unit) {
    val scope = rememberCoroutineScope()
    val share = rememberSharer()
    var meldung by remember { mutableStateOf<String?>(null) }
    var fragen by remember { mutableStateOf(false) }
    if (fragen) AlertDialog(
        onDismissRequest = { fragen = false },
        title = { Text("Antrag zurückziehen?") },
        text = { Text("Dein Ortsverein wird informiert. Du kannst später einen neuen Antrag stellen.") },
        confirmButton = {
            Button(onClick = {
                fragen = false
                scope.launch {
                    val j = try { JSONObject(SmhApi.postForm("$BASE_URL/smh-app/digbeitritt/zurueckziehen", mapOf("id" to a.id.toString())).body) } catch (_: Exception) { null }
                    if (j?.optBoolean("success") == true) onGeaendert() else meldung = j?.optString("error") ?: "Keine Verbindung zum Server."
                }
            }) { Text("Zurückziehen") }
        },
        dismissButton = { TextButton(onClick = { fragen = false }) { Text("Abbrechen") } },
    )
    Scaffold(topBar = { SmhTopBar(title = "Mein Beitrittsantrag", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(a.lvbName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Ortsverein: ${a.ortsverein}", style = MaterialTheme.typography.bodyMedium)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Stufe("Antrag eingereicht", a.eingereicht, true)
                    Stufe(when (a.status) { "aufgenommen" -> "Aufgenommen"; "abgelehnt" -> "Abgelehnt"; "zurueckgezogen" -> "Zurückgezogen"; else -> if (a.j.optBoolean("ortsvereinInApp")) "Prüfung durch den Ortsverein" else "Prüfung durch den Landesverband" },
                        when (a.status) { "aufgenommen" -> "Mitglied ab ${a.mitgliedAb}"; "eingereicht" -> "Du erhältst eine Mitteilung per E-Mail."; else -> a.entschieden },
                        a.status != "eingereicht", aktiv = a.status == "eingereicht")
                }
            }
            meldung?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedButton(onClick = {
                scope.launch {
                    val pdf = ladeBytes(a.pdf)
                    if (pdf != null && pdf.size > 4 && pdf.decodeToString(0, 4) == "%PDF")
                        share("Beitrittsantrag", "Mein Beitrittsantrag", ShareAttachment("beitrittsantrag-${a.id}.pdf", "application/pdf", pdf))
                    else meldung = "Das PDF konnte nicht geladen werden."
                }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("PDF ansehen") }
            if (a.status == "eingereicht") TextButton(onClick = { fragen = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Antrag zurückziehen", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Stufe(titel: String, text: String, fertig: Boolean, aktiv: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(when { fertig -> Icons.Default.CheckCircle; aktiv -> Icons.Outlined.Schedule; else -> Icons.Outlined.RadioButtonUnchecked }, null,
            tint = if (fertig || aktiv) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        Column { Text(titel, style = MaterialTheme.typography.titleSmall); if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun Feld(label: String, wert: String, tastatur: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(wert, onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = tastatur), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Haken2(text: String, an: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!an) }.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Checkbox(an, onChange)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun Wahl(titel: String, text: String, an: Boolean, onWahl: () -> Unit) {
    Card(Modifier.fillMaxWidth().selectable(selected = an, onClick = onWahl),
        colors = CardDefaults.cardColors(containerColor = if (an) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = an, onClick = onWahl)
            Column { Text(titel, style = MaterialTheme.typography.titleSmall); Text(text, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
