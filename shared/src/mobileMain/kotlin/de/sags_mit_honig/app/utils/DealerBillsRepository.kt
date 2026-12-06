package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "DealerBillsRepo"

data class DealerBill(
    val id: Int,
    val amount: Int,
    val provision: Int,
    val date: String,
    val iban: String,
    val status: String,
    val billLink: String,
)

data class DealerWithBills(
    val dealerId: Int,
    val firstname: String,
    val lastname: String,
    val customerNumber: String,
    val email: String,
    val bills: List<DealerBill>,
)

sealed class DealerBillsResult {
    data class Success(val konto: String, val dealers: List<DealerWithBills>) : DealerBillsResult()
    data class Failure(val reason: String) : DealerBillsResult()
}

object DealerBillsRepository {

    suspend fun load(): DealerBillsResult = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")

            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/dealer_bills")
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
                return@withContext DealerBillsResult.Failure("HTTP $code")
            }

            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val root = JSONObject(body)
            val konto = root.optString("konto", "")
            val dataObj = root.optJSONObject("dataForContent") ?: JSONObject()

            val dealers = mutableListOf<DealerWithBills>()
            dataObj.keys().forEach { key ->
                val entry = dataObj.optJSONObject(key) ?: return@forEach
                val daten = entry.optJSONObject("Daten") ?: return@forEach
                val billsArr = entry.optJSONArray("bills") ?: return@forEach

                val bills = mutableListOf<DealerBill>()
                for (i in 0 until billsArr.length()) {
                    val b = billsArr.optJSONObject(i) ?: continue
                    bills += DealerBill(
                        id        = b.optInt("id"),
                        amount    = b.optInt("amount"),
                        provision = b.optInt("provision"),
                        date      = b.optString("date"),
                        iban      = b.optString("IBAN"),
                        status    = b.optString("status"),
                        billLink  = b.optString("billLink"),
                    )
                }

                dealers += DealerWithBills(
                    dealerId       = daten.optInt("id"),
                    firstname      = daten.optString("firstname"),
                    lastname       = daten.optString("lastname"),
                    customerNumber = daten.optString("customerNumber"),
                    email          = daten.optString("email"),
                    bills          = bills,
                )
            }

            DealerBillsResult.Success(konto, dealers)
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            DealerBillsResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
