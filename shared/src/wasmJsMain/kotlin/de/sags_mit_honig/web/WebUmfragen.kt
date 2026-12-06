package de.sags_mit_honig.web

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.verein.*
import kotlinx.coroutines.launch

// Umfragen & Abstimmungen im Web: Detail mit Abstimmen und Ergebnis, Stimmübersicht,
// Druckansicht, Löschen sowie neue Umfrage anlegen (wie VereinUmfragenScreen in der App).

/** Detail einer Umfrage: abstimmen bzw. Stimme ändern, Ergebnis, Stimmübersicht, drucken, löschen. */
@Composable
fun UmfrageDialog(umfrage: PortalUmfrage, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<PortalUmfrageDetail?>(null) }
    var reload by remember { mutableStateOf(0) }
    var auswahl by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var aendern by remember { mutableStateOf(false) }
    var voters by remember { mutableStateOf<List<PortalUmfrageVoters>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loeschenFragen by remember { mutableStateOf(false) }
    var meldung by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) {
        detail = VereinPortalRepository.loadUmfrageDetail(umfrage.id)?.also { d ->
            auswahl = d.options.filter { it.isMyVote }.map { it.id }.toSet()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(umfrage.title) },
        text = {
            val d = detail
            Column(Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Von ${umfrage.creatorName.ifBlank { "–" }} · ${deDate(umfrage.createdAt)}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (d == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
                if (d.question.isNotBlank()) Text(d.question, style = MaterialTheme.typography.bodyLarge)

                val abstimmen = !d.hasVoted || aendern
                if (abstimmen) {
                    Text(if (d.allowMultiple) "Mehrere Antworten möglich" else "Eine Antwort wählen",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    d.options.forEach { o ->
                        val gewaehlt = o.id in auswahl
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                            auswahl = if (d.allowMultiple) (if (gewaehlt) auswahl - o.id else auswahl + o.id) else setOf(o.id)
                        }, verticalAlignment = Alignment.CenterVertically) {
                            if (d.allowMultiple) Checkbox(gewaehlt, onCheckedChange = null) else RadioButton(gewaehlt, onClick = null)
                            Spacer(Modifier.width(8.dp)); Text(o.text)
                        }
                    }
                } else {
                    // Ergebnis
                    Text("${d.totalVoters} ${if (d.totalVoters == 1) "Teilnehmer" else "Teilnehmende"}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    d.options.forEach { o ->
                        val anteil = if (d.totalVoters > 0) o.voteCount.toFloat() / d.totalVoters else 0f
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (o.isMyVote) { Icon(Icons.Default.Check, "Meine Stimme", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(4.dp)) }
                                Text(o.text, Modifier.weight(1f), fontWeight = if (o.isMyVote) FontWeight.Bold else FontWeight.Normal)
                                Text("${o.voteCount} (${(anteil * 100).toInt()} %)", style = MaterialTheme.typography.labelMedium)
                            }
                            LinearProgressIndicator(progress = { anteil }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                        }
                    }
                    // Stimmübersicht
                    val v = voters
                    if (v == null) TextButton(onClick = { scope.launch { voters = VereinPortalRepository.loadUmfrageVoters(umfrage.id) ?: emptyList() } }) {
                        Icon(Icons.Default.People, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Wer hat wie abgestimmt?")
                    } else Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (v.isEmpty()) Text("Keine Stimmübersicht verfügbar.", style = MaterialTheme.typography.bodySmall)
                        v.forEach { o ->
                            Text(o.optionText, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                            Text(o.voters.joinToString(", ").ifBlank { "–" }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                meldung?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                // Weitere Aktionen
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { openServerUrl(VereinPortalRepository.umfrageDruckUrl(umfrage.id)) }) {
                        Icon(Icons.Default.Print, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Drucken")
                    }
                    if (umfrage.canDelete) OutlinedButton(onClick = { loeschenFragen = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Löschen")
                    }
                }
            }
        },
        confirmButton = {
            val d = detail
            when {
                d == null -> {}
                !d.hasVoted || aendern -> Button(enabled = auswahl.isNotEmpty() && !busy, onClick = {
                    busy = true; meldung = null
                    scope.launch {
                        if (VereinPortalRepository.abstimmen(umfrage.id, auswahl.toList())) {
                            aendern = false; voters = null; reload++; onChanged()
                        } else meldung = "Stimme konnte nicht abgegeben werden."
                        busy = false
                    }
                }) { Text("Abstimmen") }
                else -> TextButton(onClick = { aendern = true }) { Text("Stimme ändern") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Schließen") } },
    )

    if (loeschenFragen) AlertDialog(
        onDismissRequest = { loeschenFragen = false },
        title = { Text("Umfrage löschen?") },
        text = { Text("„${umfrage.title}“ und alle abgegebenen Stimmen werden endgültig gelöscht.") },
        confirmButton = {
            Button(colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error), onClick = {
                loeschenFragen = false; busy = true
                scope.launch {
                    if (VereinPortalRepository.deleteUmfrage(umfrage.id)) { onChanged(); onDismiss() }
                    else meldung = "Umfrage konnte nicht gelöscht werden."
                    busy = false
                }
            }) { Text("Löschen") }
        },
        dismissButton = { TextButton(onClick = { loeschenFragen = false }) { Text("Abbrechen") } },
    )
}

/** Neue Umfrage: Titel, Frage, Antwortmöglichkeiten (mind. 2), Mehrfachauswahl. */
@Composable
fun NeueUmfrageDialog(onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var titel by remember { mutableStateOf("") }
    var frage by remember { mutableStateOf("") }
    var optionen by remember { mutableStateOf(listOf("", "")) }
    var mehrfach by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    val gueltig = optionen.map { it.trim() }.filter { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Neue Umfrage") },
        text = {
            Column(Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(titel, { titel = it }, label = { Text("Titel") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(frage, { frage = it }, label = { Text("Frage") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                Text("Antwortmöglichkeiten", style = MaterialTheme.typography.labelLarge)
                optionen.forEachIndexed { i, o ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(o, { neu -> optionen = optionen.toMutableList().also { it[i] = neu } },
                            label = { Text("Antwort ${i + 1}") }, singleLine = true, modifier = Modifier.weight(1f))
                        if (optionen.size > 2) IconButton(onClick = { optionen = optionen.filterIndexed { k, _ -> k != i } }) {
                            Icon(Icons.Default.Close, "Antwort entfernen")
                        }
                    }
                }
                TextButton(onClick = { optionen = optionen + "" }) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Antwort hinzufügen")
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { mehrfach = !mehrfach }) {
                    Switch(mehrfach, onCheckedChange = { mehrfach = it }); Spacer(Modifier.width(8.dp)); Text("Mehrere Antworten erlauben")
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = titel.isNotBlank() && gueltig.size >= 2 && !busy, onClick = {
                busy = true; fehler = null
                scope.launch {
                    fehler = VereinPortalRepository.createUmfrage(titel.trim(), frage.trim(), gueltig, mehrfach)
                    busy = false
                    if (fehler == null) onDone()
                }
            }) { Text("Anlegen") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}
