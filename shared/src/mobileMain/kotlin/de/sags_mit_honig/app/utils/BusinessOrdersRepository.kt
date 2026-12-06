package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "BusinessOrdersRepo"

data class BusinessOrderProduct(
    val orderProductId: Int,
    val productId: Int,
    val title: String,
    val quantity: Int,
    val price: Int,
    val size: String,
    val productstatus: String,
    val deliveryOption: String,
    /** Nassklebeetiketten: Druckdatei (PDF) des Entwurfs. */
    val druckdatei: String? = null,
    /** Zahlung und Lieferung getrennt (ältere Server: aus productstatus abgeleitet). */
    val bezahlt: Boolean = productstatus in setOf("payed", "delivered"),
    val geliefert: Boolean = productstatus == "delivered",
)

data class BusinessOrder(
    val id: Int,
    val orderDate: String,
    val status: String,
    val recipient: String,
    val addrRecipient: String,
    val addrStreet: String,
    val addrZip: String,
    val addrCity: String,
    val liefervorschlagFormatted: String,
    val liefervorschlagStatus: String?,  // null | "proposed" | "confirmed" | "rejected"
    val orderUserId: Int,
    val products: List<BusinessOrderProduct>,
)

sealed class BusinessOrdersResult {
    data class Success(val orders: List<BusinessOrder>) : BusinessOrdersResult()
    data class Failure(val reason: String) : BusinessOrdersResult()
}

object BusinessOrdersRepository {

    private fun cookies() = CookieManager.getInstance()
        .getCookie("https://www.sags-mit-honig.de") ?: ""

    suspend fun load(): BusinessOrdersResult = withContext(Dispatchers.IO) {
        try {
            val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/businessorders")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                val c = cookies()
                if (c.isNotEmpty()) setRequestProperty("Cookie", c)
            }

            val code = conn.responseCode
            if (code != 200) { conn.disconnect(); return@withContext BusinessOrdersResult.Failure("HTTP $code") }

            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val body = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
            val root = JSONObject(body)
            val arr  = root.optJSONArray("orders") ?: JSONArray()

            val orders = mutableListOf<BusinessOrder>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pa = o.optJSONArray("products") ?: JSONArray()
                val products = (0 until pa.length()).mapNotNull { j ->
                    val p = pa.optJSONObject(j) ?: return@mapNotNull null
                    BusinessOrderProduct(
                        orderProductId = p.optInt("orderProductId"),
                        productId      = p.optInt("productId"),
                        title          = p.optString("title"),
                        quantity       = p.optInt("quantity"),
                        price          = p.optInt("price"),
                        size           = p.optString("size"),
                        productstatus  = p.optString("productstatus"),
                        bezahlt        = p.optBoolean("bezahlt", p.optString("productstatus") in setOf("payed", "delivered")),
                        geliefert      = p.optBoolean("geliefert", p.optString("productstatus") == "delivered"),
                        deliveryOption = p.optString("deliveryOption"),
                        druckdatei     = p.optString("druckdatei").takeIf { it.startsWith("http") },
                    )
                }
                orders += BusinessOrder(
                    id                       = o.optInt("id"),
                    orderDate                = o.optString("orderDate"),
                    status                   = o.optString("status"),
                    recipient                = o.optString("recipient"),
                    addrRecipient            = o.optString("addrRecipient"),
                    addrStreet               = o.optString("addrStreet"),
                    addrZip                  = o.optString("addrZip"),
                    addrCity                 = o.optString("addrCity"),
                    liefervorschlagFormatted = o.optString("liefervorschlagFormatted", ""),
                    liefervorschlagStatus    = o.optString("liefervorschlagStatus").takeIf { it.isNotBlank() },
                    orderUserId              = o.optInt("orderUserId"),
                    products                 = products,
                )
            }

            BusinessOrdersResult.Success(orders)
        } catch (e: Exception) {
            Log.e(TAG, "load failed", e)
            BusinessOrdersResult.Failure("${e.javaClass.simpleName}: ${e.message}")
        }
    }

    suspend fun deliver(orderId: Int, orderProductId: Int): Boolean =
        postAction("businessorder/deliver", orderId, orderProductId)

    suspend fun markAsPaid(orderId: Int, orderProductId: Int): Boolean =
        postAction("businessorder/markpaid", orderId, orderProductId)

    suspend fun proposeDelivery(orderId: Int, datetime: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val body = "orderId=${URLEncoder.encode(orderId.toString(), "UTF-8")}" +
                           "&datetime=${URLEncoder.encode(datetime, "UTF-8")}"
                val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/businessorder/proposedelivery")
                    .openConnection() as HttpURLConnection
                conn.apply {
                    requestMethod = "POST"; doOutput = true
                    instanceFollowRedirects = false
                    connectTimeout = 10_000; readTimeout = 10_000
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                    val c = cookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
                    outputStream.write(body.toByteArray())
                }
                val raw = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                JSONObject(raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)).optBoolean("success", false)
            } catch (e: Exception) { Log.e(TAG, "proposeDelivery failed", e); false }
        }

    private suspend fun postAction(path: String, orderId: Int, orderProductId: Int): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val body = "orderId=${URLEncoder.encode(orderId.toString(), "UTF-8")}" +
                           "&orderProductId=${URLEncoder.encode(orderProductId.toString(), "UTF-8")}"
                val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/$path")
                    .openConnection() as HttpURLConnection
                conn.apply {
                    requestMethod = "POST"
                    doOutput = true
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                    val c = cookies()
                    if (c.isNotEmpty()) setRequestProperty("Cookie", c)
                    outputStream.write(body.toByteArray())
                }
                val code = conn.responseCode
                val raw = (if (code < 400) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText() ?: ""
                conn.disconnect()
                val json = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
                JSONObject(json).optBoolean("success", false)
            } catch (e: Exception) {
                Log.e(TAG, "$path failed", e)
                false
            }
        }
}
