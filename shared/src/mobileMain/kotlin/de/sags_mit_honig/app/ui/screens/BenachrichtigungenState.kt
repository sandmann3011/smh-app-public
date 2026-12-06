package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

object BenachrichtigungenState {
    var pendingCount by mutableStateOf(0)
}

suspend fun refreshBenachrichtigungenCount() {
    val count = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/benachrichtigungen/count")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"; connectTimeout = 8_000; readTimeout = 8_000
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            JSONObject(raw).optInt("count", 0)
        } catch (e: Exception) { 0 }
    }
    BenachrichtigungenState.pendingCount = count
}
