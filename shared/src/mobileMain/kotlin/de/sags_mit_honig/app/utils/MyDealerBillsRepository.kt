package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "MyDealerBillsRepo"

data class MyDealerBills(
    val firstname: String,
    val lastname: String,
    val customerNumber: String,
    val bills: List<DealerBill>,
)

sealed class MyDealerBillsResult {
    data class Success(val data: MyDealerBills) : MyDealerBillsResult()
    data class Failure(val reason: String) : MyDealerBillsResult()
}

object MyDealerBillsRepository {

    suspend fun load(): MyDealerBillsResult = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")

            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/mydealerbills")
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
                return@withContext MyDealerBillsResult.Failure("HTTP $code")
            }

            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val body = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
            val root = JSONObject(body)

            val billsArr = root.optJSONArray("bills")
            val bills = mutableListOf<DealerBill>()
            if (billsArr != null) {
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
            }

            MyDealerBillsResult.Success(
                MyDealerBills(
                    firstname      = root.optString("firstname"),
                    lastname       = root.optString("lastname"),
                    customerNumber = root.optString("customerNumber"),
                    bills          = bills,
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            MyDealerBillsResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
