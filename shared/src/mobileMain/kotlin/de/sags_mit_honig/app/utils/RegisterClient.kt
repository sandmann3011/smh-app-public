package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RegisterData(
    val firstname: String,
    val lastname: String,
    val email: String,
    val email2: String,
    val password: String,
    val password2: String,
    val street: String = "",
    val streetnumber: String = "",
    val zipcode: String = "",
    val city: String = "",
)

object RegisterClient {

    /** Gibt null bei Erfolg zurück, sonst die Fehlermeldung vom Server. */
    suspend fun register(data: RegisterData): String? = withContext(Dispatchers.IO) {
        try {
            fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
            val postData = listOf(
                "firstname=${enc(data.firstname)}",
                "lastname=${enc(data.lastname)}",
                "email=${enc(data.email)}",
                "email2=${enc(data.email2)}",
                "password=${enc(data.password)}",
                "password2=${enc(data.password2)}",
                "street=${enc(data.street)}",
                "streetnumber=${enc(data.streetnumber)}",
                "zipcode=${enc(data.zipcode)}",
                "city=${enc(data.city)}",
            ).joinToString("&")

            val url = URL("https://www.sags-mit-honig.de/index.php/smh-app/register")
            val connection = url.openConnection() as HttpURLConnection
            connection.apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Content-Length", postData.length.toString())
                setRequestProperty("X-Smh-App-Secret", "smh-2f8a9c4e1b7d3f6e")
            }
            connection.outputStream.use { it.write(postData.toByteArray()) }

            val responseCode = connection.responseCode
            val raw = try { connection.inputStream } catch (e: Exception) { connection.errorStream }
                ?.bufferedReader()?.readText() ?: ""

            var i = 1
            while (true) {
                val key = connection.getHeaderFieldKey(i) ?: break
                val value = connection.getHeaderField(i)
                if (key.equals("Set-Cookie", ignoreCase = true) && value != null) {
                    CookieManager.getInstance().setCookie("https://www.sags-mit-honig.de", value)
                }
                i++
            }
            CookieManager.getInstance().flush()
            connection.disconnect()

            if (raw.trimStart().startsWith("{")) {
                val json = de.sags_mit_honig.shared.json.JSONObject(raw)
                if (json.optBoolean("success", false)) null
                else json.optString("error", "Registrierung fehlgeschlagen.")
            } else {
                "Registrierung fehlgeschlagen (HTTP $responseCode)."
            }
        } catch (e: Exception) {
            "Verbindungsfehler: ${e.message}"
        }
    }
}