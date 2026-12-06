package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "MaterialRepo"

data class MaterialItem(
    val id: Int,
    val title: String,
    val description: String,
    val price: Int,
    val priceSmall: Int,
    val slug: String,
    val status: String,
    /** Eigenes Produkt des Admins – im eigenen Businessmenü nicht sichtbar, für andere Händler schon. */
    val eigen: Boolean = false,
    val pictureUrl: String?,
)

sealed class MaterialResult {
    data class Success(val materials: List<MaterialItem>) : MaterialResult()
    data class Failure(val reason: String) : MaterialResult()
}

object MaterialRepository {

    private fun cookies() = CookieManager.getInstance()
        .getCookie("https://www.sags-mit-honig.de") ?: ""

    /** Admin im Dashboard: Produkt live schalten bzw. als Entwurf aus dem Businessshop ausblenden. */
    suspend fun setLive(id: Int, live: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/businessmaterial/status")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                connectTimeout = 10_000; readTimeout = 15_000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                val c = cookies()
                if (c.isNotEmpty()) setRequestProperty("Cookie", c)
                outputStream.write("id=$id&live=${if (live) 1 else 0}".toByteArray())
            }
            val raw = (if (conn.responseCode < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            JSONObject(raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)).optBoolean("success", false)
        } catch (e: Exception) {
            Log.e(TAG, "setLive failed", e)
            false
        }
    }

    /** [verwaltung]: Admin-Dashboard – alle Produkte inkl. eigener und Entwürfe. */
    suspend fun loadList(verwaltung: Boolean = false): MaterialResult = withContext(Dispatchers.IO) {
        try {
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/businessmaterial" + if (verwaltung) "?verwaltung=1" else "")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                val c = cookies()
                if (c.isNotEmpty()) setRequestProperty("Cookie", c)
            }

            val code = conn.responseCode
            if (code != 200) { conn.disconnect(); return@withContext MaterialResult.Failure("HTTP $code") }

            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val body = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
            val arr  = JSONObject(body).optJSONArray("materials") ?: JSONArray()

            val items = (0 until arr.length()).mapNotNull { i ->
                val p = arr.optJSONObject(i) ?: return@mapNotNull null
                MaterialItem(
                    id          = p.optInt("id"),
                    title       = p.optString("title"),
                    description = p.optString("description"),
                    price       = p.optInt("price"),
                    priceSmall  = p.optInt("priceSmall"),
                    slug        = p.optString("slug"),
                    status      = p.optString("status"),
                    eigen       = p.optBoolean("eigen"),
                    pictureUrl  = p.optString("pictureUrl").takeIf { it.isNotBlank() },
                )
            }

            MaterialResult.Success(items)
        } catch (e: Exception) {
            Log.e(TAG, "loadList failed", e)
            MaterialResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
