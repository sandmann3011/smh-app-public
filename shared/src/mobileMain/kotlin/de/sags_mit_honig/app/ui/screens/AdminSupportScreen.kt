package de.sags_mit_honig.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.SupportRepository
import de.sags_mit_honig.app.utils.SupportTicket
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSupportScreen(onBack: () -> Unit) {
    val scope        = rememberCoroutineScope()
    var tickets      by remember { mutableStateOf<List<SupportTicket>>(emptyList()) }
    var loading      by remember { mutableStateOf(true) }
    var openTicketId by remember { mutableStateOf<Int?>(null) }

    fun reload() { scope.launch { loading = true; tickets = SupportRepository.getAllTickets(); loading = false } }
    LaunchedEffect(Unit) { reload() }

    openTicketId?.let { tid ->
        SupportChatScreen(ticketId = tid, isAdmin = true, onBack = { openTicketId = null; reload() })
        return
    }

    Scaffold(
        topBar = { SmhTopBar(title = "Business Support", canNavigateBack = true, onNavigateBack = onBack) }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (tickets.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Keine Support-Anfragen.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(tickets, key = { it.id }) { ticket ->
                    SwipeToHideItem(
                        onHide = {
                            val hidden = ticket
                            tickets = tickets.filter { it.id != hidden.id }
                            scope.launch {
                                val ok = SupportRepository.hideTicket(hidden.id, mode = "admin")
                                if (!ok) tickets = tickets + hidden
                            }
                        }
                    ) {
                        TicketListItem(
                            ticket   = ticket,
                            showUser = true,
                            onClick  = { openTicketId = ticket.id },
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}



@Composable
fun TicketListItem(ticket: SupportTicket, showUser: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier          = Modifier.clickable(onClick = onClick),
        headlineContent   = { Text(ticket.subject, style = MaterialTheme.typography.titleSmall) },
        supportingContent = {
            Column {
                if (showUser && ticket.firstname.isNotEmpty()) {
                    Text("${ticket.firstname} ${ticket.lastname}", style = MaterialTheme.typography.bodySmall)
                }
                if (ticket.lastMessage.isNotEmpty()) {
                    Text(ticket.lastMessage, style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ticket.unreadCount > 0) { Badge { Text("${ticket.unreadCount}") } }
                StatusChip(ticket.status)
            }
        }
    )
}

@Composable
private fun StatusChip(status: String) {
    val (label, color) = when (status) {
        "answered" -> "Beantwortet" to MaterialTheme.colorScheme.tertiary
        "closed"   -> "Geschlossen" to MaterialTheme.colorScheme.outline
        else       -> "Offen"       to MaterialTheme.colorScheme.error
    }
    Surface(shape = MaterialTheme.shapes.small, color = color.copy(alpha = 0.15f)) {
        Text(label, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall, color = color)
    }
}
