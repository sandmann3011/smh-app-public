package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "BusinessPaymentsRepo"

data class AccountTransaction(
    val id: Int,
    val bookingDate: String,
    val vwz: String,
    val recipient: String,
    val orderId: String,
    val amount: Int,
    val balance: Int,
)

data class BusinessPaymentsData(
    val balance: Int,
    val transactions: List<AccountTransaction>,
)

sealed class BusinessPaymentsResult {
    data class Success(val data: BusinessPaymentsData) : BusinessPaymentsResult()
    data class Failure(val reason: String) : BusinessPaymentsResult()
}

object BusinessPaymentsRepository {

    suspend fun load(): BusinessPaymentsResult = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""

            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/businesspayments")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies)
            }

            val code = conn.responseCode
            if (code != 200) { conn.disconnect(); return@withContext BusinessPaymentsResult.Failure("HTTP $code") }

            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val body = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
            val root = JSONObject(body)

            val balance = root.optInt("balance", 0)
            val arr     = root.optJSONArray("transactions") ?: JSONArray()

            val transactions = (0 until arr.length()).mapNotNull { i ->
                val t = arr.optJSONObject(i) ?: return@mapNotNull null
                AccountTransaction(
                    id          = t.optInt("id"),
                    bookingDate = t.optString("bookingDate"),
                    vwz         = t.optString("vwz"),
                    recipient   = t.optString("recipient"),
                    orderId     = t.optString("orderId"),
                    amount      = t.optInt("amount"),
                    balance     = t.optInt("balance"),
                )
            }

            BusinessPaymentsResult.Success(BusinessPaymentsData(balance, transactions))
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            BusinessPaymentsResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
