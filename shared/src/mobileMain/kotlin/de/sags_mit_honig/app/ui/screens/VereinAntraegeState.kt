package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.app.utils.VereinInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

object VereinAntraegeState {
    var pendingCount       by mutableStateOf(0)
    var unreadChatCount    by mutableStateOf(0)
    var lvbUnreadChatCount by mutableStateOf(0)
    var bvbUnreadChatCount by mutableStateOf(0)
}

suspend fun refreshVereinAntraege() {
    val count = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE_URL/smh-app/verein/mitglieder")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            if (!raw.trimStart().startsWith("{")) return@withContext 0
            JSONObject(raw).optJSONArray("pending")?.length() ?: 0
        } catch (e: Exception) { 0 }
    }
    VereinAntraegeState.pendingCount = count
}

suspend fun refreshUnreadChats() {
    val count = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE_URL/smh-app/verein/chat")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            if (!raw.trimStart().startsWith("{")) return@withContext 0
            JSONObject(raw).optInt("totalUnread", 0)
        } catch (e: Exception) { 0 }
    }
    VereinAntraegeState.unreadChatCount = count
}

suspend fun refreshLvbUnreadChats() {
    val count = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE_URL/smh-app/lvb/chat")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            if (!raw.trimStart().startsWith("{")) return@withContext 0
            JSONObject(raw).optInt("totalUnread", 0)
        } catch (e: Exception) { 0 }
    }
    VereinAntraegeState.lvbUnreadChatCount = count
}

suspend fun refreshBvbUnreadChats() {
    val count = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE_URL/smh-app/bvb/chat")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            if (!raw.trimStart().startsWith("{")) return@withContext 0
            JSONObject(raw).optInt("totalUnread", 0)
        } catch (e: Exception) { 0 }
    }
    VereinAntraegeState.bvbUnreadChatCount = count
}
