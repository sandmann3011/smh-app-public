package de.sags_mit_honig.app.tracking

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object AppTracker {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val ENDPOINT = "https://www.sags-mit-honig.de/index.php/smh-app/track"

    fun sessionStart()              = track("session_start", "app")
    fun screenView(screen: String)  = track("screen_view",   screen)
    fun action(name: String)        = track("action",        name)

    private fun track(eventType: String, eventName: String) {
        scope.launch {
            try {
                val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
                val body = "event_type=${URLEncoder.encode(eventType, "UTF-8")}" +
                           "&event_name=${URLEncoder.encode(eventName, "UTF-8")}"
                val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
                conn.apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty("Cookie", cookies)
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    outputStream.write(body.toByteArray())
                }
                conn.inputStream.close() // Antwort lesen damit Connection sauber geschlossen wird
                conn.disconnect()
            } catch (_: Exception) {
                // Tracking-Fehler still ignorieren — nie den User stören
            }
        }
    }
}
