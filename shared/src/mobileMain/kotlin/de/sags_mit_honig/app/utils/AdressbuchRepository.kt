package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import de.sags_mit_honig.app.navigation.BASE_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// Öffentliches Adressbuch: App-Nutzer, die im Datennutzungsmenü die Kontaktfreigabe
// erteilt haben. Nur für Nutzer mit Vereinsfunktion sichtbar/nutzbar (siehe
// hasVereinsfunktion() im Backend) - ermöglicht vereinsübergreifende Chats und Gruppen
// bei Direktchat, Gruppenerstellung und Gruppenpflege (OVB/LVB/BVB).

data class AdressbuchEintrag(
    val userId: Int,
    val name: String,
    val imkerverein: String,
)

sealed interface AdressbuchResult {
    data class Success(val entries: List<AdressbuchEintrag>) : AdressbuchResult
    object Forbidden : AdressbuchResult
    data class Failure(val message: String) : AdressbuchResult
}

object AdressbuchRepository {

    suspend fun load(search: String = ""): AdressbuchResult = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val url = if (search.isNotBlank())
                "$BASE_URL/smh-app/user/adressbuch?q=${URLEncoder.encode(search, "UTF-8")}"
            else
                "$BASE_URL/smh-app/user/adressbuch"
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"; connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Cookie", cookies)
            }
            val code = conn.responseCode
            if (code == 403) { conn.disconnect(); return@withContext AdressbuchResult.Forbidden }
            val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val json = JSONObject(raw)
            if (!json.isNull("error")) {
                val err = json.optString("error")
                return@withContext if (err.contains("Vereinsfunktion")) AdressbuchResult.Forbidden
                                   else AdressbuchResult.Failure(err)
            }
            val arr = json.optJSONArray("entries") ?: return@withContext AdressbuchResult.Success(emptyList())
            val list = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AdressbuchEintrag(
                    userId      = o.optInt("userId"),
                    name        = o.optString("name"),
                    imkerverein = o.optString("imkerverein"),
                )
            }
            AdressbuchResult.Success(list)
        } catch (e: Exception) { AdressbuchResult.Failure(e.message ?: "Fehler") }
    }
}
