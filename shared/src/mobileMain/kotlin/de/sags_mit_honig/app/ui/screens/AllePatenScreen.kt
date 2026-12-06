package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.AllePatenRepository
import de.sags_mit_honig.app.utils.AllePatenResult
import de.sags_mit_honig.app.utils.Pate

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

private val ACTIVE_STATUSES = setOf("aktiv", "gekündigt")

@Composable
private fun statusColors(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "aktiv"      -> cs.tertiaryContainer to cs.onTertiaryContainer
        "gekündigt"  -> cs.errorContainer to cs.onErrorContainer
        "canceled"   -> cs.errorContainer to cs.onErrorContainer
        "abgelaufen" -> cs.secondaryContainer to cs.onSecondaryContainer
        else         -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

@Composable
fun AllePatenScreen(onBack: () -> Unit) {
    var result    by remember { mutableStateOf<AllePatenResult.Success?>(null) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var query     by remember { mutableStateOf("") }
    var selectedPatenschaftId by remember { mutableStateOf<Int?>(null) }
    var reloadTrigger by remember { mutableStateOf(0) }
    var archiveExpanded by remember { mutableStateOf(false) }

    if (selectedPatenschaftId != null) {
        PatenschaftDetailScreen(
            patenschaftId = selectedPatenschaftId!!,
            onBack        = { selectedPatenschaftId = null; reloadTrigger++ },
        )
        return
    }

    LaunchedEffect(reloadTrigger) {
        isLoading = true
        when (val r = AllePatenRepository.load()) {
            is AllePatenResult.Success -> result   = r
            is AllePatenResult.Failure -> errorMsg = r.reason
        }
        isLoading = false
    }

    val filtered = remember(result, query) {
        result?.paten?.filter { p ->
            if (query.isBlank()) return@filter true
            val q = query.trim().lowercase()
            p.username.lowercase().contains(q) ||
            p.email.lowercase().contains(q) ||
            p.customerNumber.lowercase().contains(q) ||
            p.title.lowercase().contains(q) ||
            p.status.lowercase().contains(q) ||
            p.userId.toString().contains(q)
        }?.sortedByDescending { it.status.lowercase() == "aktiv" }
         ?: emptyList()
    }

    val active   = remember(filtered) { filtered.filter { it.status.lowercase() in ACTIVE_STATUSES } }
    val archived = remember(filtered) { filtered.filter { it.status.lowercase() !in ACTIVE_STATUSES } }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Alle Paten",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                errorMsg != null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Paten konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                result != null -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value         = query,
                            onValueChange = { query = it },
                            placeholder   = { Text("Pate suchen …") },
                            leadingIcon   = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine    = true,
                            modifier      = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        Text(
                            text     = "${active.size} aktiv · ${archived.size} archiviert",
                            style    = MaterialTheme.typography.labelMedium,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    items(active, key = { it.patenschaftsId }) { pate ->
                        PateCard(pate, onClick = { selectedPatenschaftId = pate.patenschaftsId })
                    }

                    if (archived.isNotEmpty()) {
                        item(key = "archive-header") {
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { archiveExpanded = !archiveExpanded },
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text     = "Abgelaufen & Storniert (${archived.size})",
                                        style    = MaterialTheme.typography.titleMedium,
                                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = if (archiveExpanded) Icons.Outlined.KeyboardArrowUp
                                                      else Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        if (archiveExpanded) {
                            items(archived, key = { it.patenschaftsId }) { pate ->
                                PateCard(pate, onClick = { selectedPatenschaftId = pate.patenschaftsId })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PateCard(pate: Pate, onClick: () -> Unit = {}) {
    val (badgeBg, badgeFg) = statusColors(pate.status)

    Card(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text       = pate.title.ifBlank { pate.username },
                        style      = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text  = pate.username,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
                    Text(
                        text     = pate.status,
                        color    = badgeFg,
                        style    = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Laufzeit", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text  = "${formatDate(pate.startDatum)} – ${formatDate(pate.endeDatum)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Abschluss", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text  = formatDate(pate.abschlussdatum),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Text("${pate.customerNumber} · ${pate.email}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text("Patenvolk #${pate.patenvolk}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp))
        }
    }
}
