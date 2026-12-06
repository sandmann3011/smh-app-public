package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

data class LoadedCustomer(
    val id: Int,
    val firstName: String,
    val lastName: String,
    /** Rolle des geladenen Kunden, z. B. DEALER. */
    val userRights: String = "",
) {
    val istHaendler get() = userRights == "DEALER" || userRights == "ADMIN"
}

object CustomerLoader {

    suspend fun getLoadedCustomer(): LoadedCustomer? = withContext(Dispatchers.IO) {
        try {
            val url = URL("https://www.sags-mit-honig.de/index.php/customer/loaded")
            val connection = url.openConnection() as HttpURLConnection
            connection.apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/json")
                val cookies = CookieManager.getInstance()
                    .getCookie("https://www.sags-mit-honig.de")
                if (!cookies.isNullOrEmpty()) {
                    setRequestProperty("Cookie", cookies)
                }
            }

            val responseCode = connection.responseCode
            if (responseCode != 200) {
                connection.disconnect()
                return@withContext null
            }

            val body = connection.inputStream.bufferedReader().readText()
            connection.disconnect()

            val json = JSONObject(body)
            val id = json.optInt("id", 0)
            if (id == 0) return@withContext null

            LoadedCustomer(
                id        = id,
                firstName = json.optString("firstname", ""),
                lastName  = json.optString("lastname", ""),
                userRights = json.optString("userRights", ""),
            )
        } catch (e: Exception) {
            null
        }
    }

    suspend fun loadById(customerId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/customer/load/$customerId")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }
            val code = conn.responseCode
            conn.disconnect()
            code == 200
        } catch (e: Exception) {
            false
        }
    }
}