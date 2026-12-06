package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "AllUsersRepo"

data class AppUser(
    val id: Int,
    val username: String,
    val email: String,
    val customerNumber: String,
    val userRights: String,
    val status: String,
)

sealed class AllUsersResult {
    data class Success(val konto: String, val users: List<AppUser>) : AllUsersResult()
    data class Failure(val reason: String) : AllUsersResult()
}

object AllUsersRepository {

    suspend fun load(): AllUsersResult = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")

            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/allUsers")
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
                return@withContext AllUsersResult.Failure("HTTP $code")
            }

            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val root  = JSONObject(body)
            val konto = root.optString("konto", "")
            val arr   = root.optJSONArray("users") ?: JSONArray()
            val users = mutableListOf<AppUser>()

            for (i in 0 until arr.length()) {
                val u = arr.optJSONObject(i) ?: continue
                users += AppUser(
                    id             = u.optInt("id"),
                    username       = u.optString("username"),
                    email          = u.optString("email"),
                    customerNumber = u.optString("customerNumber"),
                    userRights     = u.optString("userRights"),
                    status         = u.optString("status"),
                )
            }

            AllUsersResult.Success(konto, users)
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            AllUsersResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
