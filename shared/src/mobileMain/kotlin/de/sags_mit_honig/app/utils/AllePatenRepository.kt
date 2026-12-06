package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "AllePatenRepo"

data class Pate(
    val userId: Int,
    val username: String,
    val email: String,
    val customerNumber: String,
    val userRights: String,
    val title: String,
    val status: String,
    val startDatum: String,
    val endeDatum: String,
    val abschlussdatum: String,
    val patenschaftsId: Int,
    val patenvolk: Int,
    val patenschaftsKey: String,
)

sealed class AllePatenResult {
    data class Success(val konto: String, val paten: List<Pate>) : AllePatenResult()
    data class Failure(val reason: String) : AllePatenResult()
}

object AllePatenRepository {

    suspend fun load(): AllePatenResult = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")

            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/allePaten")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }

            val code = conn.responseCode
            Log.d(TAG, "response=$code")
            if (code != 200) {
                conn.disconnect()
                return@withContext AllePatenResult.Failure("HTTP $code")
            }

            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val root  = JSONObject(body)
            val konto = root.optString("konto", "")
            val arr   = root.optJSONArray("users") ?: JSONArray()
            val paten = mutableListOf<Pate>()

            for (i in 0 until arr.length()) {
                val u = arr.optJSONObject(i) ?: continue
                paten += Pate(
                    userId          = u.optInt("userId"),
                    username        = u.optString("username"),
                    email           = u.optString("email"),
                    customerNumber  = u.optString("customerNumber"),
                    userRights      = u.optString("userRights"),
                    title           = u.optString("title"),
                    status          = u.optString("status"),
                    startDatum      = u.optString("startDatum"),
                    endeDatum       = u.optString("endeDatum"),
                    abschlussdatum  = u.optString("Abschlussdatum"),
                    patenschaftsId  = u.optInt("PatenschaftsId"),
                    patenvolk       = u.optInt("Patenvolk"),
                    patenschaftsKey = u.optString("patenschaftsKey"),
                )
            }

            AllePatenResult.Success(konto, paten)
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            AllePatenResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
