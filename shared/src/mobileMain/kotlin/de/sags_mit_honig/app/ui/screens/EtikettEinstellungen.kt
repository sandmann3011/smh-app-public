package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.Etikett
import de.sags_mit_honig.app.ui.components.HonigglasVorschau
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Produktverwaltung: Maße des Etiketts, in das das Kundenbild (Wunschmotiv) eingesetzt wird –
// je Glasgröße Länge und Höhe des Etiketts sowie Größe und Lage des Bildausschnitts.

private val GROESSEN = listOf("3" to "500 g", "2" to "250 g")

private fun zahlText(v: Float): String =
    if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else ((v * 10).roundToInt() / 10f).toString().replace('.', ',')

private fun zahl(t: String): Float? = t.trim().replace(',', '.').toFloatOrNull()

/** Gleiche Prüfung wie auf dem Server (function/etikett.php). */
private fun pruefen(e: Etikett): String? = when {
    e.breite <= 0 || e.hoehe <= 0 || e.fensterBreite <= 0 || e.fensterHoehe <= 0 -> "Alle Maße müssen größer als 0 sein."
    e.breite > 400 || e.hoehe > 300 -> "Das Etikett ist zu groß (max. 400 × 300 mm)."
    e.fensterX < 0 || e.fensterY < 0 -> "Der Bildausschnitt darf nicht links oder oberhalb des Etiketts beginnen."
    e.fensterX + e.fensterBreite > e.breite + 0.01f -> "Der Bildausschnitt ragt rechts über das Etikett hinaus."
    e.fensterY + e.fensterHoehe > e.hoehe + 0.01f -> "Der Bildausschnitt ragt unten über das Etikett hinaus."
    else -> null
}

@Composable
internal fun EtikettEinstellungenKarte(
    produktId: Int,
    etikettenStart: Map<String, Etikett>,
    eindruck: de.sags_mit_honig.app.ui.components.EtikettEindruck?,
    onGespeichert: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var etiketten by remember(produktId) { mutableStateOf(etikettenStart) }
    var groesse by remember { mutableStateOf("3") }
    val gespeichert = etiketten[groesse] ?: Etikett.standard(groesse)

    // Eingabefelder (Text, damit Komma und leere Felder beim Tippen gehen)
    var breite by remember { mutableStateOf("") }
    var hoehe by remember { mutableStateOf("") }
    var fx by remember { mutableStateOf("") }
    var fy by remember { mutableStateOf("") }
    var fb by remember { mutableStateOf("") }
    var fh by remember { mutableStateOf("") }
    fun setzen(e: Etikett) {
        breite = zahlText(e.breite); hoehe = zahlText(e.hoehe)
        fx = zahlText(e.fensterX); fy = zahlText(e.fensterY)
        fb = zahlText(e.fensterBreite); fh = zahlText(e.fensterHoehe)
    }
    LaunchedEffect(groesse, etiketten) { setzen(etiketten[groesse] ?: Etikett.standard(groesse)) }

    val eingabe = run {
        val werte = listOf(breite, hoehe, fx, fy, fb, fh).map(::zahl)
        if (werte.any { it == null }) null
        else Etikett(werte[0]!!, werte[1]!!, werte[2]!!, werte[3]!!, werte[4]!!, werte[5]!!)
    }
    val fehler = if (eingabe == null) "Bitte alle Felder als Zahl in mm ausfüllen." else pruefen(eingabe)
    val nurMasse = gespeichert.copy(vorlageUrl = null, fensterDurchsichtig = false, vorlageStandard = false)
    val eigeneVorlage = gespeichert.vorlageUrl != null && !gespeichert.vorlageStandard
    val geaendert = eingabe != null && eingabe != nurMasse
    var speichert by remember { mutableStateOf(false) }
    var vorlageArbeit by remember { mutableStateOf(false) }

    // Eigene Vorlage hochladen (PNG mit durchsichtigem Bildausschnitt)
    val vorlageWaehler = de.sags_mit_honig.shared.media.rememberImagePicker { datei ->
        vorlageArbeit = true
        scope.launch {
            try {
                val antwort = de.sags_mit_honig.shared.net.SmhApi.postMultipart(
                    url = "https://www.sags-mit-honig.de/index.php/smh-app/myproduct/etikett/$produktId",
                    fields = mapOf("groesse" to groesse),
                    fileField = "vorlage", fileName = datei.fileName, mimeType = datei.mimeType, fileBytes = datei.bytes,
                    timeoutMs = 60_000,
                ).body
                val j = de.sags_mit_honig.shared.json.JSONObject(antwort.substring(antwort.indexOf('{').coerceAtLeast(0)))
                if (j.optBoolean("success")) {
                    j.optJSONObject("etiketten")?.let { etiketten = parseEtikettenJson(it) }
                    onGespeichert(j.optString("hinweis").ifBlank { "Vorlage gespeichert" })
                } else onGespeichert(j.optString("error").ifBlank { "Vorlage konnte nicht gespeichert werden" })
            } catch (ex: Exception) { onGespeichert("Fehler: ${ex.message}") }
            vorlageArbeit = false
        }
    }

    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Etikett mit Kundenbild", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
            Text("Maße in Millimetern. Der Kunde schneidet sein Bild genau auf den Bildausschnitt zu " +
                "und sieht vor dem Kauf das Glas mit Etikett. Startwerte: übliche Honigglas-Etiketten von Bienen Ruck.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GROESSEN.forEach { (g, name) ->
                    FilterChip(selected = groesse == g, onClick = { groesse = g }, label = { Text("Glas $name") })
                }
            }

            Text("Etikett", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmFeld("Länge", breite, { breite = it }, Modifier.weight(1f))
                MmFeld("Höhe", hoehe, { hoehe = it }, Modifier.weight(1f))
            }
            Text("Bildausschnitt", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmFeld("Breite", fb, { fb = it }, Modifier.weight(1f))
                MmFeld("Höhe", fh, { fh = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MmFeld("Abstand links", fx, { fx = it }, Modifier.weight(1f))
                MmFeld("Abstand oben", fy, { fy = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val b = zahl(breite); val h = zahl(hoehe); val w = zahl(fb); val ht = zahl(fh)
                        if (b != null && h != null && w != null && ht != null) {
                            fx = zahlText(((b - w) / 2).coerceAtLeast(0f)); fy = zahlText(((h - ht) / 2).coerceAtLeast(0f))
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Mittig") }
                OutlinedButton(onClick = { setzen(Etikett.standard(groesse)) }, modifier = Modifier.weight(1f)) {
                    Text("Startwerte")
                }
            }

            fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            // Vorschau mit leerem Bildausschnitt
            eingabe?.takeIf { fehler == null }?.let {
                HonigglasVorschau(
                    etikett = it.copy(vorlageUrl = gespeichert.vorlageUrl, fensterDurchsichtig = gespeichert.fensterDurchsichtig, vorlageStandard = gespeichert.vorlageStandard),
                    groesse = groesse, bild = null, ausschnitt = null, eindruck = eindruck,
                )
            }

            HorizontalDivider()
            Text("Eigene Etikett-Vorlage", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            Text(
                if (eigeneVorlage) {
                    if (gespeichert.fensterDurchsichtig) "Vorlage aktiv – das Kundenbild erscheint im durchsichtigen Bildausschnitt."
                    else "Vorlage aktiv – der Bildausschnitt ist nicht durchsichtig, das Kundenbild wird darübergelegt."
                } else "Ohne eigene Vorlage nutzt der Shop das Design „Apfelblüte“ mit deinen Angaben unten rechts.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "PNG im Etikettformat, ${(gespeichert.breite / 25.4f * 300).roundToInt()} × ${(gespeichert.hoehe / 25.4f * 300).roundToInt()} Pixel (300 dpi), " +
                    "Bildausschnitt durchsichtig. Pflichtangaben gehören auf die Vorlage.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vorlageWaehler.pickFromGallery() }, enabled = !vorlageArbeit, modifier = Modifier.weight(1f)) {
                    if (vorlageArbeit) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text(if (eigeneVorlage) "Vorlage ersetzen" else "Vorlage hochladen")
                }
                if (eigeneVorlage) {
                    OutlinedButton(
                        onClick = {
                            vorlageArbeit = true
                            scope.launch {
                                try {
                                    val j = prodPost("/smh-app/myproduct/etikett/$produktId", mapOf("groesse" to groesse, "vorlageLoeschen" to "1"))
                                    j.optJSONObject("etiketten")?.let { etiketten = parseEtikettenJson(it) }
                                    onGespeichert("Vorlage entfernt")
                                } catch (ex: Exception) { onGespeichert("Fehler: ${ex.message}") }
                                vorlageArbeit = false
                            }
                        },
                        enabled = !vorlageArbeit,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Entfernen") }
                }
            }

            Button(
                onClick = {
                    val e = eingabe ?: return@Button
                    speichert = true
                    scope.launch {
                        try {
                            val j = prodPost("/smh-app/myproduct/etikett/$produktId", mapOf(
                                "groesse" to groesse,
                                "breite" to e.breite.toString(), "hoehe" to e.hoehe.toString(),
                                "fensterX" to e.fensterX.toString(), "fensterY" to e.fensterY.toString(),
                                "fensterBreite" to e.fensterBreite.toString(), "fensterHoehe" to e.fensterHoehe.toString(),
                            ))
                            if (j.optBoolean("success")) {
                                j.optJSONObject("etiketten")?.let { etiketten = parseEtikettenJson(it) }
                                onGespeichert("Etikett gespeichert")
                            } else onGespeichert(j.optString("error").ifBlank { "Speichern fehlgeschlagen" })
                        } catch (ex: Exception) { onGespeichert("Fehler: ${ex.message}") }
                        speichert = false
                    }
                },
                enabled = fehler == null && geaendert && !speichert,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (speichert) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Etikett für ${GROESSEN.first { it.first == groesse }.second} speichern")
            }
        }
    }
}

@Composable
private fun MmFeld(label: String, wert: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = wert,
        onValueChange = { neu -> if (neu.length <= 6 && neu.all { it.isDigit() || it == ',' || it == '.' }) onChange(neu) },
        label = { Text(label) },
        suffix = { Text("mm") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}
