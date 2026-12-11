package de.sags_mit_honig.app.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "MyOrdersRepo"

data class OrderProduct(
    val title: String,
    val quantity: Int,
    val price: Int,
    val dealerName: String,
    val dealerCity: String,
    val deliveryOption: String,
    val productId: Int,
    val productstatus: String,
    val size: String,
    /** Zahlung und Lieferung der Position (Server: bezahlt_am/geliefert_am). */
    val bezahlt: Boolean = productstatus in setOf("payed", "delivered"),
    val geliefert: Boolean = productstatus == "delivered",
    /** A4-Druckdatei (Nassklebeetiketten, Wunschmotiv) – nur im Dashboard (Admin). */
    val druckdatei: String? = null,
)

data class OrderPayment(
    val amount: Int,
    val paymentType: String,
    val paymentDate: String,
    val paymentDetails: String,
)

data class OrderInvoice(
    val invoicePath: String,
    val dealerName: String,
    val dealerId: Int,
)

data class VeranstaltungOrt(
    val titel: String,
    val vonDatum: String,
    val vonUhrzeit: String?,
    val ortName: String,
    val ortAdresse: String,
)

data class MyOrder(
    val id: Int,
    val orderDateFormatted: String,
    val deliveryDateFormatted: String,
    val status: String,
    val liefervorschlagFormatted: String,
    val liefervorschlagStatus: String?,  // null | "proposed" | "confirmed" | "rejected"
    val products: List<OrderProduct>,
    val payments: List<OrderPayment>,
    val invoices: List<OrderInvoice>,
    val veranstaltung: VeranstaltungOrt?,
)

sealed class MyOrdersResult {
    data class Success(val konto: String, val orders: List<MyOrder>) : MyOrdersResult()
    data class Failure(val reason: String) : MyOrdersResult()
}

object MyOrdersRepository {

    suspend fun load(): MyOrdersResult = withContext(Dispatchers.IO) {
        try {
            val response = SmhApi.get("https://www.sags-mit-honig.de/index.php/smh-app/myorders")
            val code = response.code
            val location = response.location ?: ""
            logDebug(TAG, "response=$code location=$location")

            if (code != 200) {
                val reason = if (code in 300..399)
                    "HTTP $code → Redirect nach: $location\n(Session abgelaufen?)"
                else {
                    logDebug(TAG, "HTTP $code body=${response.body.take(300)}")
                    "HTTP $code"
                }
                return@withContext MyOrdersResult.Failure(reason)
            }

            val body = response.body
            logDebug(TAG, "body prefix: ${body.take(200)}")

            parseData(JSONObject(body))
        } catch (e: Exception) {
            logError(TAG, "load failed", e)
            MyOrdersResult.Failure("${e::class.simpleName}: ${e.message}")
        }
    }

    private fun parseData(root: JSONObject): MyOrdersResult {
        val konto  = root.optString("konto", "")
        val orders = mutableListOf<MyOrder>()

        val arr: JSONArray = root.optJSONArray("myorders") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            orders += MyOrder(
                id                       = o.optInt("id"),
                orderDateFormatted       = o.optString("orderDateFormatted"),
                deliveryDateFormatted    = o.optString("deliveryDateFormatted"),
                status                   = o.optString("status"),
                liefervorschlagFormatted = o.optString("liefervorschlagFormatted", ""),
                liefervorschlagStatus    = o.optString("liefervorschlagStatus").takeIf { it.isNotBlank() },
                products                 = parseProducts(o.optJSONArray("products") ?: JSONArray()),
                payments                 = parsePayments(o.optJSONArray("payments") ?: JSONArray()),
                invoices                 = parseInvoices(o.optJSONObject("invoices") ?: JSONObject()),
                veranstaltung            = parseVeranstaltung(o.optJSONObject("veranstaltung")),
            )
        }

        return MyOrdersResult.Success(konto = konto, orders = orders)
    }

    suspend fun respondDelivery(orderId: Int, response: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val raw = SmhApi.postForm(
                "https://www.sags-mit-honig.de/index.php/smh-app/order/responddelivery",
                mapOf("orderId" to orderId.toString(), "response" to response),
            ).body
            JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) { logError(TAG, "respondDelivery failed", e); false }
    }

    private fun parseProducts(arr: JSONArray): List<OrderProduct> = buildList {
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val dealers = p.optJSONArray("dealer") ?: JSONArray()
            val dealer  = dealers.optJSONObject(0) ?: JSONObject()
            add(
                OrderProduct(
                    title          = p.optString("title") + p.optString("variante").let { if (it.isNotBlank()) " · $it" else "" },   // Wunschmotiv: Honigart
                    quantity       = p.optInt("quantity"),
                    price          = p.optInt("price"),
                    dealerName     = "${dealer.optString("firstname")} ${dealer.optString("lastname")}".trim(),
                    dealerCity     = "${dealer.optString("zipcode")} ${dealer.optString("city")}".trim(),
                    deliveryOption = p.optString("deliveryOption"),
                    productId      = p.optInt("productId"),
                    productstatus  = p.optString("productstatus"),
                    size           = p.optString("size", "3"),
                    bezahlt        = if (p.has("bezahlt_am")) !p.isNull("bezahlt_am") && p.optString("bezahlt_am").isNotBlank()
                                     else p.optString("productstatus") in setOf("payed", "delivered"),
                    geliefert      = if (p.has("geliefert_am")) !p.isNull("geliefert_am") && p.optString("geliefert_am").isNotBlank()
                                     else p.optString("productstatus") == "delivered",
                )
            )
        }
    }

    private fun parseVeranstaltung(o: JSONObject?): VeranstaltungOrt? {
        if (o == null) return null
        return VeranstaltungOrt(
            titel      = o.optString("titel"),
            vonDatum   = o.optString("vonDatum"),
            vonUhrzeit = if (o.isNull("vonUhrzeit")) null else o.optString("vonUhrzeit").ifBlank { null },
            ortName    = o.optString("ortName"),
            ortAdresse = o.optString("ortAdresse"),
        )
    }

    private fun parsePayments(arr: JSONArray): List<OrderPayment> = buildList {
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            add(
                OrderPayment(
                    amount         = p.optInt("ammount"),
                    paymentType    = p.optString("paymentType"),
                    paymentDate    = p.optString("paymentDate"),
                    paymentDetails = p.optString("paymentDetails"),
                )
            )
        }
    }

    private fun parseInvoices(obj: JSONObject): List<OrderInvoice> = buildList {
        obj.keys().forEach { key ->
            val inv = obj.optJSONObject(key) ?: return@forEach
            add(
                OrderInvoice(
                    invoicePath = inv.optString("invoicePfad"),
                    dealerName  = inv.optString("invoiceDealer"),
                    dealerId    = inv.optInt("dealerId"),
                )
            )
        }
    }
}
