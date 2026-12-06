package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

object ProposalState {
    var pendingCount by mutableStateOf(0)
}

suspend fun refreshProposalCount() {
    val count = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/myorders/proposalcount")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout    = 10_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }
            val code = conn.responseCode
            if (code != 200) { conn.disconnect(); return@withContext 0 }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            JSONObject(body).optInt("count", 0)
        } catch (e: Exception) { 0 }
    }
    ProposalState.pendingCount = count
}
