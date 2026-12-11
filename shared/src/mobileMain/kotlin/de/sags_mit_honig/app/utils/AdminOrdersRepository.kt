package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val ATAG = "AdminOrdersRepo"
private const val BASE = "https://www.sags-mit-honig.de/index.php"

// ── List models ─────────────────────────────────────────────────────────────

data class AdminOrderCustomer(
    val id: Int,
    val firstname: String,
    val lastname: String,
    val customerNumber: String,
    val email: String,
)

data class AdminOrder(
    val id: Int,
    val orderDate: String,
    val status: String,
    val customer: AdminOrderCustomer?,
    /** Zahlung und Lieferung getrennt (Server leitet aus den Positionen ab). */
    val bezahlt: Boolean = status.lowercase() in setOf("payed", "delivered"),
    val geliefert: Boolean = status.lowercase() == "delivered",
    val storniert: Boolean = status.lowercase() == "canceled",
)

// ── Detail models ────────────────────────────────────────────────────────────

data class AdminOrderDetail(
    val id: Int,
    val orderDateFormatted: String,
    val deliveryDateFormatted: String,
    val status: String,
    val products: List<OrderProduct>,
    val payments: List<OrderPayment>,
    val invoices: List<OrderInvoice>,
    val deliveryRecipient: String,
    val deliveryStreet: String,
    val deliveryZip: String,
    val deliveryCity: String,
    val deliveryCosts: Int,
    val invoiceLink: String,
    val cancelInvoiceUrl: String,
    val customer: AdminOrderCustomerFull,
)

data class AdminOrderCustomerFull(
    val id: Int,
    val firstname: String,
    val lastname: String,
    val customerNumber: String,
    val email: String,
    val telefon: String,
    val street: String,
    val streetnumber: String,
    val zipcode: String,
    val city: String,
)

// ── Result wrappers ──────────────────────────────────────────────────────────

sealed class AdminOrdersResult {
    data class Success(val konto: String, val orders: List<AdminOrder>) : AdminOrdersResult()
    data class Failure(val reason: String) : AdminOrdersResult()
}

sealed class AdminOrderDetailResult {
    data class Success(val detail: AdminOrderDetail) : AdminOrderDetailResult()
    data class Failure(val reason: String) : AdminOrderDetailResult()
}

// ── Repository ───────────────────────────────────────────────────────────────

object AdminOrdersRepository {

    suspend fun loadOrders(): AdminOrdersResult = withContext(Dispatchers.IO) {
        fetch("$BASE/smh-app/orders") { body ->
            val root   = JSONObject(body)
            val konto  = root.optString("konto", "")
            val arr    = root.optJSONArray("orders") ?: JSONArray()
            val orders = mutableListOf<AdminOrder>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val c = o.optJSONObject("customer")
                orders += AdminOrder(
                    id        = o.optInt("id"),
                    orderDate = o.optString("orderDate"),
                    status    = o.optString("status"),
                    bezahlt   = o.optBoolean("bezahlt", o.optString("status") in setOf("payed", "delivered")),
                    geliefert = o.optBoolean("geliefert", o.optString("status") == "delivered"),
                    storniert = o.optBoolean("storniert", o.optString("status") == "canceled"),
                    customer  = c?.let {
                        AdminOrderCustomer(
                            id             = it.optInt("id"),
                            firstname      = it.optString("firstname"),
                            lastname       = it.optString("lastname"),
                            customerNumber = it.optString("customerNumber"),
                            email          = it.optString("email"),
                        )
                    },
                )
            }
            AdminOrdersResult.Success(konto, orders)
        } ?: AdminOrdersResult.Failure("Verbindungsfehler")
    }

    suspend fun loadDetail(orderId: Int): AdminOrderDetailResult = withContext(Dispatchers.IO) {
        fetch("$BASE/smh-app/orders/details/$orderId") { body ->
            val root    = JSONObject(body)
            val od      = root.optJSONObject("orderDetails") ?: return@fetch null
            val custJ   = root.optJSONObject("customer") ?: JSONObject()
            val addrJ   = od.optJSONObject("deliveryAddressData") ?: JSONObject()

            val detail = AdminOrderDetail(
                id                    = od.optInt("id"),
                orderDateFormatted    = od.optString("orderDateFormatted"),
                deliveryDateFormatted = od.optString("deliveryDateFormatted"),
                status                = od.optString("status"),
                products              = parseProducts(od.optJSONArray("products") ?: JSONArray()),
                payments              = parsePayments(od.optJSONArray("payments") ?: JSONArray()),
                invoices              = parseInvoices(od.optJSONObject("invoices") ?: JSONObject()),
                deliveryRecipient     = addrJ.optString("recipient"),
                deliveryStreet        = "${addrJ.optString("street")} ${addrJ.optString("streetNumber")}".trim(),
                deliveryZip           = addrJ.optString("zipCode"),
                deliveryCity          = addrJ.optString("city"),
                deliveryCosts         = root.optInt("deliveryCosts"),
                invoiceLink           = "https://www.sags-mit-honig.de${root.optString("invoiceLink")}",
                cancelInvoiceUrl      = "https://www.sags-mit-honig.de${root.optString("cancelInvoice")}",
                customer              = AdminOrderCustomerFull(
                    id             = custJ.optInt("id"),
                    firstname      = custJ.optString("firstname"),
                    lastname       = custJ.optString("lastname"),
                    customerNumber = custJ.optString("customerNumber"),
                    email          = custJ.optString("email"),
                    telefon        = custJ.optString("telefon"),
                    street         = custJ.optString("street"),
                    streetnumber   = custJ.optString("streetnumber"),
                    zipcode        = custJ.optString("zipcode"),
                    city           = custJ.optString("city"),
                ),
            )
            AdminOrderDetailResult.Success(detail)
        } ?: AdminOrderDetailResult.Failure("Verbindungsfehler")
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun <T> fetch(url: String, parse: (String) -> T?): T? {
        return try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de")
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout    = 10_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            }
            val code = conn.responseCode
            Log.d(ATAG, "GET $url → $code")
            if (code != 200) { conn.disconnect(); return null }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            parse(body)
        } catch (e: Exception) {
            Log.e(ATAG, "fetch failed: $url", e)
            null
        }
    }

    private fun parseProducts(arr: JSONArray): List<OrderProduct> = buildList {
        for (i in 0 until arr.length()) {
            val p      = arr.optJSONObject(i) ?: continue
            val dealer = (p.optJSONArray("dealer") ?: JSONArray()).optJSONObject(0) ?: JSONObject()
            add(OrderProduct(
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
                druckdatei     = if (p.isNull("druckdatei")) null else p.optString("druckdatei").takeIf { it.startsWith("http") },
            ))
        }
    }

    private fun parsePayments(arr: JSONArray): List<OrderPayment> = buildList {
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            add(OrderPayment(
                amount         = p.optInt("ammount"),
                paymentType    = p.optString("paymentType"),
                paymentDate    = p.optString("paymentDate"),
                paymentDetails = p.optString("paymentDetails"),
            ))
        }
    }

    private fun parseInvoices(obj: JSONObject): List<OrderInvoice> = buildList {
        obj.keys().forEach { key ->
            val inv = obj.optJSONObject(key) ?: return@forEach
            add(OrderInvoice(
                invoicePath = inv.optString("invoicePfad"),
                dealerName  = inv.optString("invoiceDealer"),
                dealerId    = inv.optInt("dealerId"),
            ))
        }
    }
}
