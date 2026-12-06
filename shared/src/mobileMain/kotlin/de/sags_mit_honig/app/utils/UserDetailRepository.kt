package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "UserDetailRepo"
private const val BASE = "https://www.sags-mit-honig.de/index.php"

data class UserDetail(
    val id: Int,
    val username: String,
    val email: String,
    val firstname: String,
    val lastname: String,
    val customerNumber: String,
    val street: String,
    val streetnumber: String,
    val zipcode: String,
    val city: String,
    val telefon: String,
    val contactEmail: String,
    val userRights: String,
    val status: String,
    val loginFailures: Int,
    /** Zuletzt genutzte App: Version, System, Gerät, Zeitpunkt (null = App noch nicht genutzt bzw. vor 1.0.19 nicht erfasst). */
    val appInfo: AppInfo? = null,
    val deliveryAddresses: List<DeliveryAddress>,
    val vouchers: List<UserVoucher>,
    val orders: List<UserOrder>,
    val patenschaften: List<UserPatenschaft>,
)


data class AppInfo(val version: String, val system: String, val geraet: String, val zuletzt: String) {
    /** z. B. "Android 15 · Pixel 6" */
    val systemText get() = listOf(system, geraet).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "unbekannt" }
}

data class UserVoucher(
    val id: Int,
    val voucherCode: String,
    val amount: Int,
    val orderId: Int,
    val status: String,
)

data class UserOrder(
    val id: Int,
    val orderDate: String,
    val status: String,
)

data class UserPatenschaft(
    val patenschaftsId: Int,
    val title: String,
    val status: String,
    val startDatum: String,
    val endeDatum: String,
    val abschlussdatum: String,
    val amount: Int,
)

sealed class UserDetailResult {
    data class Success(val user: UserDetail) : UserDetailResult()
    data class Failure(val reason: String) : UserDetailResult()
}

object UserDetailRepository {

    suspend fun load(userId: Int): UserDetailResult = withContext(Dispatchers.IO) {
        try {
            val body = fetchGet("$BASE/smh-app/user/details/$userId")
                ?: return@withContext UserDetailResult.Failure("Verbindungsfehler")

            val root = JSONObject(body)
            val c    = root.optJSONObject("customer") ?: return@withContext UserDetailResult.Failure("Keine Kundendaten")

            val addrArr = root.optJSONArray("deliveryAdresses") ?: JSONArray()
            val addrs   = mutableListOf<DeliveryAddress>()
            for (i in 0 until addrArr.length()) {
                val a = addrArr.optJSONObject(i) ?: continue
                addrs += DeliveryAddress(
                    id           = a.optInt("id"),
                    recipient    = a.optString("recipient"),
                    street       = a.optString("street"),
                    streetNumber = a.optString("streetNumber"),
                    zipCode      = a.optString("zipCode"),
                    city         = a.optString("city"),
                )
            }

            val ordersArr   = root.optJSONArray("orders") ?: JSONArray()
            val vouchersArr = root.optJSONArray("vouchersNotUsed") ?: JSONArray()
            val patenArr    = root.optJSONArray("patenschaften") ?: JSONArray()

            val vouchers = mutableListOf<UserVoucher>()
            for (i in 0 until vouchersArr.length()) {
                val v = vouchersArr.optJSONObject(i) ?: continue
                vouchers += UserVoucher(
                    id          = v.optInt("id"),
                    voucherCode = v.optString("voucherCode"),
                    amount      = v.optInt("ammount"),
                    orderId     = v.optInt("orderId"),
                    status      = v.optString("status"),
                )
            }

            val orders = mutableListOf<UserOrder>()
            for (i in 0 until ordersArr.length()) {
                val o = ordersArr.optJSONObject(i) ?: continue
                orders += UserOrder(
                    id        = o.optInt("id"),
                    orderDate = o.optString("orderDate"),
                    status    = o.optString("status"),
                )
            }

            val patenschaften = mutableListOf<UserPatenschaft>()
            for (i in 0 until patenArr.length()) {
                val p = patenArr.optJSONObject(i) ?: continue
                patenschaften += UserPatenschaft(
                    patenschaftsId = p.optInt("PatenschaftsId"),
                    title          = p.optString("title"),
                    status         = p.optString("status"),
                    startDatum     = p.optString("startDatum"),
                    endeDatum      = p.optString("endeDatum"),
                    abschlussdatum = p.optString("Abschlussdatum"),
                    amount         = p.optInt("amount"),
                )
            }

            UserDetailResult.Success(
                UserDetail(
                    id                = c.optInt("id"),
                    username          = c.optString("username"),
                    email             = c.optString("email"),
                    firstname         = c.optString("firstname"),
                    lastname          = c.optString("lastname"),
                    customerNumber    = c.optString("customerNumber"),
                    street            = c.optString("street"),
                    streetnumber      = c.optString("streetnumber"),
                    zipcode           = c.optString("zipcode"),
                    city              = c.optString("city"),
                    telefon           = c.optString("telefon"),
                    contactEmail      = c.optString("contact_email"),
                    userRights        = c.optString("userRights"),
                    status            = c.optString("status"),
                    loginFailures     = root.optInt("loginFailures", 0),
                    appInfo           = root.optJSONObject("appInfo")?.let {
                        AppInfo(it.optString("version"), it.optString("system"), it.optString("geraet"), it.optString("zuletzt"))
                    },
                    deliveryAddresses = addrs,
                    vouchers          = vouchers,
                    orders            = orders,
                    patenschaften     = patenschaften,
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            UserDetailResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }

    suspend fun changeStatus(userId: Int, newStatus: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")
            val body = de.sags_mit_honig.shared.json.JSONObject().apply {
                put("userId", userId)
                put("status", newStatus)
            }.toString().toByteArray()

            val conn = URL("$BASE/smh-app/user/changeStatus").openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(body) }
            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            Log.d(TAG, "changeStatus response: $raw")
            de.sags_mit_honig.shared.json.JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) {
            Log.e(TAG, "changeStatus failed", e)
            false
        }
    }

    /** Setzt den Zähler fehlgeschlagener Logins zurück (Status bleibt unverändert). Wird serverseitig protokolliert. */
    suspend fun resetLoginFailures(userId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")
            val body = de.sags_mit_honig.shared.json.JSONObject().apply {
                put("userId", userId)
            }.toString().toByteArray()

            val conn = URL("$BASE/smh-app/user/resetLoginFailures").openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(body) }
            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            de.sags_mit_honig.shared.json.JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) {
            Log.e(TAG, "resetLoginFailures failed", e)
            false
        }
    }

    /** Nutzerdaten speichern (Admin). null = gespeichert, sonst Fehlertext vom Server. */
    suspend fun updateUser(userId: Int, fields: Map<String, String>): String? = try {
        val json = de.sags_mit_honig.shared.json.JSONObject().put("userId", userId)
        fields.forEach { (k, v) -> json.put(k, v) }
        val b = de.sags_mit_honig.shared.net.SmhApi.postJson("$BASE/smh-app/user/update", json.toString(), timeoutMs = 15_000).body
        val j = de.sags_mit_honig.shared.json.JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
        if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Speichern fehlgeschlagen." }
    } catch (e: Exception) { "Keine Verbindung zum Server." }

    /** Lieferadresse eines Nutzers anlegen, ändern oder löschen (Admin). null = ok, sonst Fehlertext. */
    suspend fun lieferadresse(userId: Int, aktion: String, id: Int = 0, recipient: String = "", street: String = "",
                              streetNumber: String = "", zipcode: String = "", city: String = ""): String? = try {
        val json = de.sags_mit_honig.shared.json.JSONObject().put("userId", userId).put("aktion", aktion).put("id", id)
            .put("recipient", recipient).put("street", street).put("streetNumber", streetNumber).put("zipcode", zipcode).put("city", city)
        val b = de.sags_mit_honig.shared.net.SmhApi.postJson("$BASE/smh-app/user/deliveryAddress", json.toString(), timeoutMs = 15_000).body
        val j = de.sags_mit_honig.shared.json.JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
        if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Speichern fehlgeschlagen." }
    } catch (e: Exception) { "Keine Verbindung zum Server." }

    suspend fun deleteUser(userId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")
            val conn = URL("$BASE/user/delete/$userId").openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }
            val code = conn.responseCode
            conn.disconnect()
            Log.d(TAG, "deleteUser → $code")
            code in 200..399
        } catch (e: Exception) {
            Log.e(TAG, "deleteUser failed", e)
            false
        }
    }

    private fun fetchGet(url: String): String? {
        return try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")
            val conn = URL(url).openConnection() as HttpURLConnection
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
            Log.d(TAG, "GET $url → $code")
            if (code != 200) { conn.disconnect(); return null }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            body
        } catch (e: Exception) {
            Log.e(TAG, "fetchGet failed: $url", e)
            null
        }
    }
}
