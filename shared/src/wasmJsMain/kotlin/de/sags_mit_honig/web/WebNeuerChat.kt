package de.sags_mit_honig.web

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.verein.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Neue Chats im Web (wie in der App): Direktnachricht an ein Vereinsmitglied oder einen
// Kontakt aus dem Adressbuch, eigene Gruppe mit Mitgliedern aus Verein und Adressbuch.

/** Person zur Auswahl – aus dem eigenen Verein oder dem vereinsübergreifenden Adressbuch. */
private data class Person(val userId: Int, val name: String, val zusatz: String)

/** Direktnachricht: Person wählen, Chat wird geöffnet bzw. angelegt. */
@Composable
fun NeuerDirektchatDialog(onStarted: (chatId: Int) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Direktnachricht") },
        text = {
            Column(Modifier.widthIn(min = 360.dp, max = 520.dp)) {
                PersonenAuswahl(gewaehlt = emptySet(), onTap = { p ->
                    if (busy) return@PersonenAuswahl
                    busy = true; fehler = null
                    scope.launch {
                        val chatId = VereinPortalRepository.startDirectChat(p.userId)
                        busy = false
                        if (chatId != null) onStarted(chatId) else fehler = "Chat mit ${p.name} konnte nicht gestartet werden."
                    }
                })
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}

/** Eigene Gruppe: Name und Mitglieder (Verein und Adressbuch) wählen. */
@Composable
fun NeueGruppeDialog(onCreated: (chatId: Int) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var gewaehlt by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }   // userId → Name
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Gruppe erstellen") },
        text = {
            Column(Modifier.widthIn(min = 360.dp, max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Gruppenname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    if (gewaehlt.isEmpty()) "Noch niemand ausgewählt"
                    else "${gewaehlt.size} ausgewählt: " + gewaehlt.values.joinToString(", "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                PersonenAuswahl(gewaehlt = gewaehlt.keys, onTap = { p ->
                    gewaehlt = if (p.userId in gewaehlt) gewaehlt - p.userId else gewaehlt + (p.userId to p.name)
                })
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = name.isNotBlank() && gewaehlt.isNotEmpty() && !busy, onClick = {
                busy = true; fehler = null
                scope.launch {
                    val chatId = VereinPortalRepository.createGroup(name.trim(), gewaehlt.keys.toList())
                    busy = false
                    if (chatId != null) onCreated(chatId) else fehler = "Gruppe konnte nicht angelegt werden."
                }
            }) { Text("Erstellen") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}

/**
 * Reiter „Verein“ (Mitglieder des eigenen Vereins) und „Adressbuch“ (Nutzer mit Kontaktfreigabe,
 * vereinsübergreifend), jeweils mit Suche. [gewaehlt] markiert ausgewählte Personen mit Haken.
 */
@Composable
private fun PersonenAuswahl(gewaehlt: Set<Int>, onTap: (Person) -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var suche by remember { mutableStateOf("") }
    var verein by remember { mutableStateOf<List<Person>?>(null) }
    var adressbuch by remember { mutableStateOf<List<Person>?>(null) }
    var adressbuchFehler by remember { mutableStateOf<String?>(null) }
    val ich = UserSessionState.chatUserId

    LaunchedEffect(Unit) {
        verein = VereinPortalRepository.loadMitglieder().members
            .filter { it.userId > 0 && it.userId != ich }
            .map { Person(it.userId, it.name.trim(), "") }
            .sortedBy { it.name.lowercase() }
    }
    LaunchedEffect(tab, suche) {
        if (tab != 1) return@LaunchedEffect
        if (suche.isNotEmpty()) delay(300)   // Entprellung beim Tippen
        val r = VereinPortalRepository.loadAdressbuch(suche)
        adressbuch = r.kontakte?.filter { it.userId != ich }?.map { Person(it.userId, it.name, it.imkerverein) }
        adressbuchFehler = r.fehler
    }

    TabRow(selectedTabIndex = tab) {
        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Verein") })
        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Adressbuch") })
    }
    OutlinedTextField(
        suche, { suche = it }, placeholder = { Text("Name suchen") }, singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, null) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
    val liste: List<Person>? = when (tab) {
        0 -> verein?.filter { suche.isBlank() || it.name.contains(suche.trim(), ignoreCase = true) }
        else -> adressbuch
    }
    Column(Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
        when {
            tab == 1 && adressbuchFehler != null -> Hinweis(adressbuchFehler!!)
            liste == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            liste.isEmpty() -> Hinweis(if (suche.isBlank()) "Niemand gefunden." else "Keine Treffer.")
            else -> liste.forEach { p -> PersonRow(p, p.userId in gewaehlt) { onTap(p) } }
        }
    }
}

@Composable
private fun PersonRow(p: Person, checked: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (checked) Icon(Icons.Default.CheckCircle, "Ausgewählt", tint = MaterialTheme.colorScheme.primary)
        else Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(p.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.zusatz.isNotBlank()) Text(p.zusatz, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Hinweis(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(24.dp))
}
