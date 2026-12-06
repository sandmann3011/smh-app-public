package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object CustomerUnloader {

    suspend fun unload(): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("https://www.sags-mit-honig.de/index.php/customer/remove")
            val connection = url.openConnection() as HttpURLConnection
            connection.apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 5000
                val cookies = CookieManager.getInstance()
                    .getCookie("https://www.sags-mit-honig.de")
                if (!cookies.isNullOrEmpty()) {
                    setRequestProperty("Cookie", cookies)
                }
            }
            val responseCode = connection.responseCode
            connection.disconnect()
            responseCode in 200..399
        } catch (e: Exception) {
            false
        }
    }
}