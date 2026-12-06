package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Push-Mitteilung an ausgewählte App-Nutzer senden: Admin (Dashboard) oder Vereinszugang (an Mitglieder).
// Rolle und erlaubte Empfängergruppen bestimmt der Server (/smh-app/push/mitteilung).

private const val PM_URL = "$BASE_URL/smh-app/push/mitteilung"

private fun JSONArray?.liste(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }

private suspend fun pmGet(query: String): JSONObject? = try {
    JSONObject(SmhApi.get("$PM_URL?$query", timeoutMs = 20_000).body)
} catch (_: Exception) { null }

private suspend fun pmPost(body: JSONObject): JSONObject? = try {
    val r = SmhApi.postJson(PM_URL, body.toString(), timeoutMs = 30_000).body
    JSONObject(r.substring(r.indexOf('{').coerceAtLeast(0)))
} catch (_: Exception) { null }

private data class PmNutzer(val id: Int, val name: String, val ort: String, val geraet: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PushMitteilungScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<JSONObject?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var verlaufOffen by remember { mutableStateOf(false) }
    var gruppe by remember { mutableStateOf("") }
    var vereinId by remember { mutableStateOf(0) }
    var plz by remember { mutableStateOf("") }
    var gewaehlt by remember { mutableStateOf<List<PmNutzer>>(emptyList()) }
    var suche by remember { mutableStateOf("") }
    var treffer by remember { mutableStateOf<List<PmNutzer>>(emptyList()) }
    var titel by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var zahl by remember { mutableStateOf<JSONObject?>(null) }
    var sendet by remember { mutableStateOf(false) }
    var bestaetigen by remember { mutableStateOf(false) }
    var meldung by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val j = pmGet("aktion=gruppen")
        if (j == null || j.has("error")) fehler = j?.optString("error") ?: "Keine Verbindung zum Server."
        else { info = j; gruppe = j.optJSONArray("gruppen").liste().firstOrNull()?.optString("id").orEmpty() }
    }
    fun anfrage(nurZaehlen: Boolean) = JSONObject().put("gruppe", gruppe).put("vereinId", vereinId).put("plz", plz)
        .put("nutzerIds", JSONArray().also { a -> gewaehlt.forEach { a.put(it.id) } })
        .put("titel", titel).put("text", text).put("nurZaehlen", nurZaehlen)
    // Empfänger zählen, sobald sich die Auswahl ändert
    LaunchedEffect(gruppe, vereinId, plz, gewaehlt) {
        zahl = null
        if (gruppe.isBlank()) return@LaunchedEffect
        delay(300)
        zahl = pmPost(anfrage(true))
    }
    LaunchedEffect(suche) {
        if (suche.trim().length < 2) { treffer = emptyList(); return@LaunchedEffect }
        delay(350)
        treffer = pmGet("aktion=suche&q=" + de.sags_mit_honig.shared.compat.URLEncoder.encode(suche.trim(), "UTF-8"))
            ?.optJSONArray("nutzer").liste().map { PmNutzer(it.optInt("id"), it.optString("name"), it.optString("ort"), it.optBoolean("geraet")) }
    }

    if (verlaufOffen) { PushVerlauf(onBack = { verlaufOffen = false }); return }

    fun senden() {
        sendet = true; meldung = null
        scope.launch {
            val j = pmPost(anfrage(false))
            sendet = false
            if (j?.optBoolean("success") == true) {
                meldung = "Gesendet an ${j.optInt("erreichbar")} Nutzer."
                titel = ""; text = ""
            } else meldung = j?.optString("error")?.ifBlank { null } ?: "Senden fehlgeschlagen."
        }
    }

    if (bestaetigen) {
        AlertDialog(onDismissRequest = { bestaetigen = false },
            title = { Text("Mitteilung senden?") },
            text = { Text("Die Mitteilung geht an ${zahl?.optInt("erreichbar") ?: 0} Nutzer und lässt sich nicht zurückholen.") },
            confirmButton = { Button(onClick = { bestaetigen = false; senden() }) { Text("Senden") } },
            dismissButton = { TextButton(onClick = { bestaetigen = false }) { Text("Abbrechen") } })
    }

    Scaffold(topBar = {
        SmhTopBar(title = "Push-Mitteilung", canNavigateBack = true, onNavigateBack = onBack, actions = {
            IconButton(onClick = { verlaufOffen = true }) { Icon(Icons.Default.History, "Verlauf", tint = MaterialTheme.colorScheme.onPrimary) }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val i = info
            if (i == null) {
                if (fehler != null) Text(fehler!!, color = MaterialTheme.colorScheme.error)
                else Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            if (i.optString("rolle") == "verein") Text("Mitteilung von ${i.optString("vereinName")} an eure Mitglieder.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text("Empfänger", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            i.optJSONArray("gruppen").liste().forEach { g ->
                val id = g.optString("id")
                Row(Modifier.fillMaxWidth().clickable { gruppe = id }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = gruppe == id, onClick = { gruppe = id })
                    Column(Modifier.weight(1f)) {
                        Text(g.optString("name"))
                        if (g.has("mitGeraet")) Text("${g.optInt("mitGeraet")} mit App-Gerät", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            when (gruppe) {
                "verein" -> {
                    var offen by remember { mutableStateOf(false) }
                    val vereine = i.optJSONArray("vereine").liste()
                    ExposedDropdownMenuBox(expanded = offen, onExpandedChange = { offen = it }) {
                        OutlinedTextField(value = vereine.firstOrNull { it.optInt("id") == vereinId }?.optString("name") ?: "Verein wählen",
                            onValueChange = {}, readOnly = true, label = { Text("Verein") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(offen) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                        ExposedDropdownMenu(expanded = offen, onDismissRequest = { offen = false }) {
                            vereine.forEach { v -> DropdownMenuItem(text = { Text(v.optString("name")) }, onClick = { vereinId = v.optInt("id"); offen = false }) }
                        }
                    }
                }
                "plz" -> OutlinedTextField(plz, { plz = it.filter(Char::isDigit).take(5) }, label = { Text("PLZ-Anfang, z. B. 89 oder 893") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                "nutzer" -> {
                    gewaehlt.forEach { n ->
                        InputChip(selected = true, onClick = { gewaehlt = gewaehlt - n }, label = { Text(n.name) },
                            trailingIcon = { Icon(Icons.Default.Close, "Entfernen", Modifier.size(16.dp)) })
                    }
                    OutlinedTextField(suche, { suche = it }, label = { Text("Name suchen") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    treffer.filter { t -> gewaehlt.none { it.id == t.id } }.take(10).forEach { t ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = t.geraet) { gewaehlt = gewaehlt + t; suche = "" }.padding(vertical = 6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(t.name)
                                Text(t.ort + if (!t.geraet) " · kein App-Gerät" else "", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            zahl?.let { z ->
                Text("Erreichbar: ${z.optInt("erreichbar")} von ${z.optInt("empfaenger")} Nutzern" +
                    (if (z.optInt("abgemeldet") > 0) " · ${z.optInt("abgemeldet")} haben solche Mitteilungen abgeschaltet" else ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            HorizontalDivider()
            Text("Nachricht", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            OutlinedTextField(titel, { titel = it.take(65) }, label = { Text("Titel") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("${titel.length}/65") })
            OutlinedTextField(text, { text = it.take(240) }, label = { Text("Text") }, minLines = 3, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("${text.length}/240") })

            // Vorschau wie auf dem Sperrbildschirm
            if (titel.isNotBlank() || text.isNotBlank()) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Notifications, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(titel.ifBlank { "Titel" }, fontWeight = FontWeight.SemiBold)
                            Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                        }
                    }
                }
            }
            meldung?.let { Text(it, color = if (it.startsWith("Gesendet")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
            Button(onClick = { bestaetigen = true },
                enabled = !sendet && titel.trim().length >= 2 && text.trim().length >= 2 && (zahl?.optInt("erreichbar") ?: 0) > 0,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                if (sendet) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Senden")
            }
            Text("Höchstens 5 Mitteilungen je Stunde. Empfänger können solche Mitteilungen in ihrem Konto abschalten.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PushVerlauf(onBack: () -> Unit) {
    var liste by remember { mutableStateOf<List<JSONObject>?>(null) }
    LaunchedEffect(Unit) { liste = pmGet("aktion=verlauf")?.optJSONArray("verlauf").liste() }
    Scaffold(topBar = { SmhTopBar(title = "Gesendete Mitteilungen", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val l = liste
            when {
                l == null -> Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
                l.isEmpty() -> Text("Noch keine Mitteilungen gesendet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> l.forEach { m ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(m.optString("titel"), fontWeight = FontWeight.SemiBold)
                            Text(m.optString("text"), style = MaterialTheme.typography.bodySmall)
                            Text("${m.optString("gesendet")} · ${m.optString("absender")} · an ${m.optInt("mitGeraet")} Geräte-Nutzer",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Konto → Einstellungen → Benachrichtigungen: Mitteilungen abschalten (Systembenachrichtigungen bleiben). */
@Composable
fun PushEinstellungenScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var neuigkeiten by remember { mutableStateOf<Boolean?>(null) }
    var verein by remember { mutableStateOf(true) }
    val url = "$BASE_URL/smh-app/push/einstellungen"
    LaunchedEffect(Unit) {
        try {
            val j = JSONObject(SmhApi.get(url, timeoutMs = 15_000).body)
            neuigkeiten = j.optBoolean("neuigkeiten", true); verein = j.optBoolean("verein", true)
        } catch (_: Exception) { neuigkeiten = true }
    }
    fun speichern() = scope.launch {
        try { SmhApi.postJson(url, JSONObject().put("neuigkeiten", neuigkeiten == true).put("verein", verein).toString(), timeoutMs = 15_000) } catch (_: Exception) {}
    }
    Scaffold(topBar = { SmhTopBar(title = "Benachrichtigungen", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (neuigkeiten == null) { CircularProgressIndicator(); return@Column }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Neuigkeiten von sags-mit-honig")
                    Text("Hinweise und Aktionen per Push", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(neuigkeiten == true, { neuigkeiten = it; speichern() })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mitteilungen meines Vereins")
                    Text("Push-Mitteilungen des Vereinsvorstands", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(verein, { verein = it; speichern() })
            }
            Text("Benachrichtigungen zu Chats, Bestellungen und Support-Anfragen erhältst du weiterhin.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
