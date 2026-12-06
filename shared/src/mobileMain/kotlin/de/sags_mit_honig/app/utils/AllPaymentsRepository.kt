package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

/** Lesbare Bezeichnung einer Zahlungsart (DB-Kurzwerte wie "imker_bestaetigt" übersetzen). */
fun zahlungsartText(typ: String): String = when (typ.lowercase()) {
    "imker_bestaetigt" -> "Zahlung vom Imker bestätigt"
    else -> typ
}

private const val TAG = "AllPaymentsRepo"

data class Payment(
    val id: Int,
    val orderId: Int,
    val paymentType: String,
    val paymentDate: String,
    val amount: Int,
    val paymentDetails: String,
    val paymentState: String,
)

data class OrderBalance(
    val orderId: Int,
    val balance: Int,
) {
    val isSettled: Boolean get() = balance == 0
}

sealed class AllPaymentsResult {
    data class Success(
        val konto: String,
        val payments: List<Payment>,
        val orderBalances: Map<Int, OrderBalance>,
    ) : AllPaymentsResult()
    data class Failure(val reason: String) : AllPaymentsResult()
}

object AllPaymentsRepository {

    suspend fun load(): AllPaymentsResult = withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")

            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/allPayments")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }

            val code = conn.responseCode
            Log.d(TAG, "response=$code")
            if (code != 200) {
                conn.disconnect()
                return@withContext AllPaymentsResult.Failure("HTTP $code")
            }

            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val root = JSONObject(body)
            val konto = root.optString("konto", "")

            val paymentsArr = root.optJSONArray("payments") ?: JSONArray()
            val payments = mutableListOf<Payment>()
            for (i in 0 until paymentsArr.length()) {
                val p = paymentsArr.optJSONObject(i) ?: continue
                payments += Payment(
                    id             = p.optInt("id"),
                    orderId        = p.optInt("orderId"),
                    paymentType    = p.optString("paymentType"),
                    paymentDate    = p.optString("paymentDate"),
                    amount         = p.optInt("ammount"),
                    paymentDetails = p.optString("paymentDetails"),
                    paymentState   = p.optString("paymentState"),
                )
            }

            val balancesArr = root.optJSONArray("orderBalances") ?: JSONArray()
            val balances = mutableMapOf<Int, OrderBalance>()
            for (i in 0 until balancesArr.length()) {
                val b = balancesArr.optJSONObject(i) ?: continue
                val oid = b.optInt("orderId")
                balances[oid] = OrderBalance(
                    orderId = oid,
                    balance = b.optInt("balance"),
                )
            }

            AllPaymentsResult.Success(konto, payments, balances)
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            AllPaymentsResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
