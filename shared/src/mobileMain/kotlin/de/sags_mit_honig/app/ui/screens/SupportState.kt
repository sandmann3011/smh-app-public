package de.sags_mit_honig.app.ui.screens

import kotlinx.coroutines.IO
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.sags_mit_honig.app.utils.SupportRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SupportState {
    var unreadCount        by mutableStateOf(0)
    var dealerUnreadCount  by mutableStateOf(0)
    var vereinUnreadCount  by mutableStateOf(0)
}

suspend fun refreshSupportUnread() {
    val count = withContext(Dispatchers.IO) { SupportRepository.getUnreadCount() }
    SupportState.unreadCount = count
}

suspend fun refreshDealerSupportUnread() {
    val count = withContext(Dispatchers.IO) { SupportRepository.getDealerUnreadCount() }
    SupportState.dealerUnreadCount = count
}

suspend fun refreshVereinSupportUnread() {
    val count = withContext(Dispatchers.IO) { SupportRepository.getVereinUnreadCount() }
    SupportState.vereinUnreadCount = count
}
