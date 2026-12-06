package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import kotlinx.coroutines.launch

// Chat-Moderation: blockierte Nutzer (Konto) und gemeldete Inhalte (Dashboard, Admin).

private const val CM_URL = "$BASE_URL/smh-app/chat/moderation"
private fun JSONArray?.objekte(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }

/** Konto → Einstellungen → Blockierte Nutzer */
@Composable
fun BlockierteNutzerScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var liste by remember { mutableStateOf<List<JSONObject>?>(null) }
    var laden by remember { mutableStateOf(0) }
    LaunchedEffect(laden) {
        liste = try { JSONObject(SmhApi.get("$CM_URL?aktion=blockiert", timeoutMs = 15_000).body).optJSONArray("nutzer").objekte() }
                catch (_: Exception) { emptyList() }
    }
    Scaffold(topBar = { SmhTopBar(title = "Blockierte Nutzer", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Von blockierten Nutzern siehst du keine Chat-Nachrichten, und ihr könnt euch keine Direktnachrichten schicken.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val l = liste
            when {
                l == null -> Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
                l.isEmpty() -> Text("Du hast niemanden blockiert.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> l.forEach { n ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(n.optString("name"), fontWeight = FontWeight.SemiBold)
                                Text("blockiert seit ${n.optString("seit")}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = { scope.launch { chatBlockieren(n.optInt("id"), false); laden++ } }) { Text("Freigeben") }
                        }
                    }
                }
            }
        }
    }
}

/** Dashboard → Gemeldete Chat-Inhalte (Admin) */
@Composable
fun ChatMeldungenScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var liste by remember { mutableStateOf<List<JSONObject>?>(null) }
    var alle by remember { mutableStateOf(false) }
    var laden by remember { mutableStateOf(0) }
    var arbeitet by remember { mutableStateOf(0) }
    LaunchedEffect(laden, alle) {
        liste = try { JSONObject(SmhApi.get("$CM_URL?aktion=meldungen&status=${if (alle) "alle" else "offen"}", timeoutMs = 15_000).body)
                    .optJSONArray("meldungen").objekte() } catch (_: Exception) { emptyList() }
    }
    fun entscheiden(id: Int, entscheidung: String) {
        arbeitet = id
        scope.launch {
            try { SmhApi.postJson(CM_URL, JSONObject().put("aktion", "entscheiden").put("id", id).put("entscheidung", entscheidung).toString(), timeoutMs = 15_000) }
            catch (_: Exception) {}
            arbeitet = 0; laden++
        }
    }
    Scaffold(topBar = { SmhTopBar(title = "Gemeldete Chat-Inhalte", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !alle, onClick = { alle = false }, label = { Text("Offen") })
                FilterChip(selected = alle, onClick = { alle = true }, label = { Text("Alle") })
            }
            Text("Bitte innerhalb von 24 Stunden prüfen. „Entfernen“ löscht die Nachricht für alle Teilnehmer. " +
                "Nutzer mit wiederholten Verstößen kannst du unter „Alle Nutzer“ sperren.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val l = liste
            when {
                l == null -> Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
                l.isEmpty() -> Text(if (alle) "Keine Meldungen." else "Keine offenen Meldungen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> l.forEach { m ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(m.optString("grund"), fontWeight = FontWeight.SemiBold)
                            Text("${m.optString("erstellt")} · ${m.optString("chat")}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Gemeldet: ${m.optString("gemeldet")} (Nr. ${m.optInt("gemeldetId")}) · von ${m.optString("melder")}",
                                style = MaterialTheme.typography.bodySmall)
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                                Text(m.optString("inhalt").ifBlank { "(kein Text übermittelt)" } +
                                    m.optString("anhang").let { if (it.isNotBlank()) "\nAnhang: $it" else "" },
                                    modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                            if (m.optString("kommentar").isNotBlank()) Text("Anmerkung: ${m.optString("kommentar")}", style = MaterialTheme.typography.bodySmall)
                            if (m.optString("status") == "offen") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { entscheiden(m.optInt("id"), "kein_verstoss") }, enabled = arbeitet == 0,
                                        modifier = Modifier.weight(1f)) { Text("Kein Verstoß") }
                                    Button(onClick = { entscheiden(m.optInt("id"), "entfernen") }, enabled = arbeitet == 0,
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.weight(1f)) { Text("Entfernen") }
                                }
                            } else Text(if (m.optString("status") == "entfernt") "Entfernt" else "Kein Verstoß",
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
