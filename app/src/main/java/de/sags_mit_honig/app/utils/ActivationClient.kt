package de.sags_mit_honig.app.utils

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ActivationClient {

    suspend fun activate(username: String, activationKey: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("https://www.sags-mit-honig.de/index.php/smh-app/account/activate/$username/$activationKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            }
            val code = conn.responseCode
            if (code != 200) { conn.disconnect(); return@withContext false }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val root = JSONObject(body)
            root.optBoolean("success", false)
        } catch (e: Exception) {
            Log.e("ActivationClient", "activate failed", e)
            false
        }
    }
}
