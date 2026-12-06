package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.utils.AdressbuchEintrag
import de.sags_mit_honig.app.utils.AdressbuchRepository
import de.sags_mit_honig.app.utils.AdressbuchResult
import kotlinx.coroutines.delay

// Wiederverwendbarer Adressbuch-Tab-Inhalt: Suchfeld + Liste. Wird bei Direktchat,
// Gruppenerstellung und Gruppenpflege auf allen drei Ebenen (OVB/LVB/BVB) eingebettet.
// Der Aufrufer steuert per rowContent, was bei Auswahl passiert (Einfach- oder
// Mehrfachauswahl).
@Composable
fun AdressbuchSearchList(
    modifier: Modifier = Modifier,
    rowContent: @Composable (AdressbuchEintrag) -> Unit,
) {
    var search    by remember { mutableStateOf("") }
    var entries   by remember { mutableStateOf<List<AdressbuchEintrag>>(emptyList()) }
    var loading   by remember { mutableStateOf(true) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(search) {
        if (search.isNotEmpty()) delay(300) // kurze Entprellung bei Tippen
        loading = true
        when (val result = AdressbuchRepository.load(search)) {
            is AdressbuchResult.Success -> { entries = result.entries; errorMsg = null }
            is AdressbuchResult.Forbidden -> { entries = emptyList(); errorMsg = "Adressbuch nicht verfügbar." }
            is AdressbuchResult.Failure -> { entries = emptyList(); errorMsg = result.message }
        }
        loading = false
    }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = search, onValueChange = { search = it },
            label = { Text("Suchen") }, placeholder = { Text("Name eingeben") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            errorMsg != null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            entries.isEmpty() -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (search.isBlank()) "Noch niemand im Adressbuch gefunden." else "Keine Treffer.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                )
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(entries, key = { it.userId }) { entry -> rowContent(entry) }
            }
        }
    }
}
