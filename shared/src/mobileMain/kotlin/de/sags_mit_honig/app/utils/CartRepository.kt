package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logDebug
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

private const val TAG = "CartRepo"
private const val BASE = "https://www.sags-mit-honig.de/index.php"

data class CartItem(
    val title: String,
    val slug: String,
    val quantity: Int,
    val cartPrice: Int,
    val mengenSchritt: Int = 1,
    val groesseText: String = "",   // Bezeichnung der Variante aus der Kategorie (Server)   // Wunschmotiv: 4 (500 g) bzw. 6 (250 g) = ganzer Bogen
    val size: String,
    val path: String,
    val deliveryOption: String,
    val dealerName: String,
    val dealerCity: String,
    val dealerZipcode: String,
    val description: String,
    val isEvent: Boolean = false,
)

data class CartVoucher(
    val code: String,
    val amount: Int,        // in diesem Warenkorb angerechnet (Cent)
    val guthaben: Int = 0,  // Guthaben des Gutscheins vor der Bestellung; Rest = guthaben - amount
) {
    val rest: Int get() = (guthaben - amount).coerceAtLeast(0)
}

data class PaymentMethod(
    val key: String,
    val label: String,
)

data class CartData(
    val konto: String,
    val userPlz: String,
    val items: List<CartItem>,
    val cartSum: Int,
    val deliveryCosts: Int,
    val deliveryCity: String,
    val vouchers: List<CartVoucher>,
    val paymentSum: Int,
    val itemCount: Int,
    val paymentMethods: List<PaymentMethod>,
    val isCustomerMode: Boolean,
    val customerName: String,
    /** Rabatt der Kundenbestellung (Admin) oder null; [rabattMoeglich] = Admin im Kundenmodus. */
    val rabatt: KundenRabatt? = null,
    val rabattMoeglich: Boolean = false,
)

/** Rabatt: art "prozent"|"betrag", wert in % bzw. Cent, summe in Cent. */
data class KundenRabatt(val art: String, val wert: Double, val summe: Int, val text: String)

internal fun JSONObject.kundenRabatt(): KundenRabatt? = optJSONObject("rabatt")?.let {
    KundenRabatt(it.optString("art"), it.optDouble("wert", 0.0), it.optInt("summe"), it.optString("text", "Rabatt"))
}

data class CheckoutOverview(
    val paymentMethod: String,
    val items: List<CartItem>,
    val cartSum: Int,
    val deliveryCosts: Int,
    val deliveryZip: String,
    val deliveryCity: String,
    val vouchers: List<CartVoucher>,
    val paymentSum: Int,
    val itemCount: Int,
    val isCustomerMode: Boolean,
    val customerName: String,
    val rabatt: KundenRabatt? = null,
)

data class OwnVoucher(
    val id: Int,
    val code: String,
    val amount: Int,
    val status: String,
)

sealed class CartResult {
    data class Success(val data: CartData) : CartResult()
    data class Failure(val reason: String) : CartResult()
}

object CartRepository {

    suspend fun load(forCustomer: Boolean = false, locationFilter: LocationFilter? = null): CartResult = withContext(Dispatchers.IO) {
        try {
            val base = if (forCustomer) "$BASE/smh-app/customer/cart" else "$BASE/smh-app/cart"
            val url = base + (locationFilter?.toQueryParams() ?: "")
            val body = fetchGet(url)
                ?: return@withContext CartResult.Failure("Verbindungsfehler")

            logDebug(TAG, "cart response (${url.takeLast(30)}): ${body.take(300)}")
            val root = JSONObject(body)
            if (root.has("error")) return@withContext CartResult.Failure(root.optString("error"))

            val itemsArr = root.optJSONArray("cartItems") ?: JSONArray()
            val items = mutableListOf<CartItem>()
            for (i in 0 until itemsArr.length()) {
                val c = itemsArr.optJSONObject(i) ?: continue
                items += CartItem(
                    title          = c.optString("title") + c.optString("variante").let { if (it.isNotBlank()) " · $it" else "" },   // Wunschmotiv: Honigart
                    slug           = c.optString("slug"),
                    quantity       = c.optInt("quantity"),
                    mengenSchritt  = c.optInt("mengenSchritt", 1).coerceAtLeast(1),
                    groesseText    = c.optString("groesseText"),
                    cartPrice      = c.optInt("cartPrice"),
                    size           = c.optString("size", "3"),
                    path           = c.optString("path", ""),
                    deliveryOption = c.optString("deliveryOption"),
                    dealerName     = "${c.optString("firstname")} ${c.optString("lastname")}".trim(),
                    dealerCity     = "${c.optString("zipcode")} ${c.optString("city")}".trim(),
                    dealerZipcode  = c.optString("zipcode", ""),
                    description    = c.optString("description", ""),
                    isEvent        = c.optBoolean("isEvent", false),
                )
            }

            val vouchersArr = root.optJSONArray("vouchers") ?: JSONArray()
            val vouchers = mutableListOf<CartVoucher>()
            for (i in 0 until vouchersArr.length()) {
                val v = vouchersArr.optJSONObject(i) ?: continue
                vouchers += CartVoucher(
                    code   = v.optString("code"),
                    amount = v.optInt("ammount"),
                    guthaben = v.optInt("guthaben", v.optInt("ammount")),
                )
            }

            val methodsArr = root.optJSONArray("paymentMethods") ?: JSONArray()
            val methods = mutableListOf<PaymentMethod>()
            for (i in 0 until methodsArr.length()) {
                val m = methodsArr.optJSONObject(i) ?: continue
                methods += PaymentMethod(m.optString("key"), m.optString("label"))
            }

            CartResult.Success(CartData(
                konto          = root.optString("konto"),
                userPlz        = root.optString("userPlz", ""),
                items          = items,
                cartSum        = root.optInt("cartSum"),
                deliveryCosts  = root.optInt("deliveryCosts"),
                deliveryCity   = root.optString("deliveryCity"),
                vouchers       = vouchers,
                paymentSum     = root.optInt("paymentSum").coerceAtLeast(0),   // nie unter 0,00 €
                itemCount      = root.optInt("itemCount"),
                paymentMethods = methods,
                isCustomerMode = root.optBoolean("isCustomerMode", false),
                customerName   = root.optString("customerName", ""),
                rabatt         = root.kundenRabatt(),
                rabattMoeglich = root.optBoolean("rabattMoeglich", false),
            ))
        } catch (e: Exception) {
            logError(TAG, "load failed", e)
            CartResult.Failure("${e::class.simpleName}: ${e.message}")
        }
    }

    data class PayPalResult(val approveUrl: String?, val error: String?)

    suspend fun createPayPalOrder(): PayPalResult = withContext(Dispatchers.IO) {
        try {
            val response = SmhApi.get("$BASE/smh-app/paypal/createOrder", timeoutMs = 15_000)
            val code = response.code
            if (code != 200) {
                val err = response.body.take(300)
                logError(TAG, "createPayPalOrder HTTP $code: $err")
                return@withContext PayPalResult(null, "HTTP $code: $err")
            }
            val body = response.body
            logDebug(TAG, "paypal response: ${body.take(300)}")
            val root = JSONObject(body)
            if (root.has("error")) {
                val msg = root.optString("error")
                logError(TAG, "paypal error: $msg")
                return@withContext PayPalResult(null, msg)
            }
            val url = root.optString("approveUrl")
            if (url.isBlank()) PayPalResult(null, "Keine Approve-URL erhalten")
            else PayPalResult(url, null)
        } catch (e: Exception) {
            logError(TAG, "createPayPalOrder failed", e)
            PayPalResult(null, "${e::class.simpleName}: ${e.message}")
        }
    }

    suspend fun setPayPalToken(token: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply { put("token", token) }
            val code = SmhApi.postJson("$BASE/smh-app/paypal/setToken", json.toString()).code
            code == 200
        } catch (e: Exception) {
            logError(TAG, "setPayPalToken failed", e)
            false
        }
    }

    suspend fun removeProduct(slug: String, size: String, path: String, forCustomer: Boolean = false): Boolean {
        val prefix = if (forCustomer) "$BASE/customer/cart" else "$BASE/cart"
        return callAction("$prefix/removeProduct/$slug/$size/$path")
    }

    suspend fun quantityIncrease(slug: String, size: String, path: String, forCustomer: Boolean = false): Boolean {
        val prefix = if (forCustomer) "$BASE/customer/cart" else "$BASE/cart"
        return callAction("$prefix/quantityIncrease/$slug/$size/$path")
    }

    suspend fun quantityReduce(slug: String, size: String, path: String, forCustomer: Boolean = false): Boolean {
        val prefix = if (forCustomer) "$BASE/customer/cart" else "$BASE/cart"
        return callAction("$prefix/quantityReduce/$slug/$size/$path")
    }

    /** Menge einer Position direkt setzen (1–999); true = gespeichert. */
    suspend fun setQuantity(slug: String, size: String, path: String, quantity: Int, forCustomer: Boolean = false): Boolean =
        try {
            val body = JSONObject().put("slug", slug).put("size", size).put("path", path)
                .put("quantity", quantity).put("forCustomer", forCustomer).toString()
            val b = SmhApi.postJson("$BASE/smh-app/warenkorb/menge", body, timeoutMs = 15_000).body
            JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0))).optBoolean("success", false)
        } catch (e: Exception) { logError(TAG, "setQuantity failed", e); false }

    /** [bestaetigt]: Abholung trotz Gutschein im Warenkorb (Gutschein wird dann gedruckt statt per E-Mail versendet). */
    suspend fun changeDeliveryOption(slug: String, size: String, option: String, forCustomer: Boolean = false, bestaetigt: Boolean = false): Boolean {
        val prefix = if (forCustomer) "$BASE/customer/cart" else "$BASE/cart"
        return callAction("$prefix/changeDeliveryOption/$slug/$size/$option" + if (bestaetigt) "?bestaetigt=1" else "")
    }

    suspend fun removeVoucher(code: String, forCustomer: Boolean = false): Boolean {
        val prefix = if (forCustomer) "$BASE/customer/cart" else "$BASE/cart"
        return callAction("$prefix/removeVoucherUse/$code")
    }

    /** Ergebnis einer Gutschein-Einlösung. [abgelaufenBis] gesetzt: abgelaufen, im Kundenmodus mit Bestätigung möglich. */
    data class VoucherApplyResult(val ok: Boolean, val error: String? = null,
                                  val abgelaufenBis: String? = null, val guthaben: Int = 0)

    /**
     * Löst einen Gutschein ein – im eigenen Warenkorb oder (forCustomer, nur Admin) im Kundenwarenkorb.
     * Abgelaufene Gutscheine lehnt der Server ab; im Kundenmodus liefert er abgelaufenBis, und nach
     * ausdrücklicher Bestätigung (abgelaufenBestaetigt) wird der Gutschein trotzdem angerechnet.
     */
    suspend fun applyVoucher(code: String, forCustomer: Boolean = false,
                             abgelaufenBestaetigt: Boolean = false): VoucherApplyResult = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("voucherCode", code)
                if (forCustomer) put("forCustomer", true)
                if (abgelaufenBestaetigt) put("abgelaufenBestaetigt", true)
            }.toString()
            val raw = SmhApi.postJson("$BASE/smh-app/voucherUse", body).body
            val json = JSONObject(raw)
            when {
                json.optBoolean("success", false) -> VoucherApplyResult(true)
                json.optBoolean("abgelaufen", false) -> VoucherApplyResult(false, json.optString("error", "Gutschein ist abgelaufen"),
                    abgelaufenBis = json.optString("gueltigBis"), guthaben = json.optInt("guthaben"))
                else -> VoucherApplyResult(false, json.optString("error", "Fehler"))
            }
        } catch (e: Exception) {
            logError(TAG, "applyVoucher failed", e)
            VoucherApplyResult(false, e.message)
        }
    }

    /** Lädt die eigenen Gutscheine des Nutzers (für die Auswahl im Warenkorb). */
    suspend fun loadOwnVouchers(): List<OwnVoucher> = withContext(Dispatchers.IO) {
        try {
            val raw = fetchGet("$BASE/smh-app/myvouchers") ?: return@withContext emptyList()
            val json = JSONObject(raw)
            val arr = json.optJSONArray("vouchers") ?: return@withContext emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val v = arr.optJSONObject(i) ?: return@mapNotNull null
                val status = v.optString("status")
                if (status == "used") return@mapNotNull null  // komplett verbraucht
                OwnVoucher(
                    id     = v.optInt("id"),
                    code   = v.optString("voucherCode"),
                    amount = v.optInt("ammount"),
                    status = status,
                )
            }
        } catch (e: Exception) {
            logError(TAG, "loadOwnVouchers failed", e)
            emptyList()
        }
    }

    suspend fun selectPaymentAndGetOverview(method: String, forCustomer: Boolean = false): CheckoutOverview? = withContext(Dispatchers.IO) {
        val selectUrl = if (forCustomer) "$BASE/smh-app/customer/selectPayment" else "$BASE/smh-app/selectPayment"
        try {
            val json = JSONObject().apply { put("paymentMethod", method) }
            val response = SmhApi.postJson(selectUrl, json.toString())
            if (response.code != 200) return@withContext null
            val body = response.body

            val root = JSONObject(body)
            if (root.has("error")) return@withContext null

            val itemsArr = root.optJSONArray("cartItems") ?: JSONArray()
            val items = mutableListOf<CartItem>()
            for (i in 0 until itemsArr.length()) {
                val c = itemsArr.optJSONObject(i) ?: continue
                items += CartItem(
                    title          = c.optString("title") + c.optString("variante").let { if (it.isNotBlank()) " · $it" else "" },   // Wunschmotiv: Honigart
                    slug           = c.optString("slug"),
                    quantity       = c.optInt("quantity"),
                    mengenSchritt  = c.optInt("mengenSchritt", 1).coerceAtLeast(1),
                    groesseText    = c.optString("groesseText"),
                    cartPrice      = c.optInt("cartPrice"),
                    size           = c.optString("size", "3"),
                    path           = c.optString("path", ""),
                    deliveryOption = c.optString("deliveryOption"),
                    dealerName     = "${c.optString("firstname")} ${c.optString("lastname")}".trim(),
                    dealerCity     = "${c.optString("zipcode")} ${c.optString("city")}".trim(),
                    dealerZipcode  = c.optString("zipcode", ""),
                    description    = c.optString("description", ""),
                    isEvent        = c.optBoolean("isEvent", false),
                )
            }

            val vouchersArr = root.optJSONArray("vouchers") ?: JSONArray()
            val vouchers = mutableListOf<CartVoucher>()
            for (i in 0 until vouchersArr.length()) {
                val v = vouchersArr.optJSONObject(i) ?: continue
                vouchers += CartVoucher(v.optString("code"), v.optInt("ammount"), v.optInt("guthaben", v.optInt("ammount")))
            }

            CheckoutOverview(
                paymentMethod  = root.optString("paymentMethod"),
                items          = items,
                cartSum        = root.optInt("cartSum"),
                deliveryCosts  = root.optInt("deliveryCosts"),
                deliveryZip    = root.optString("deliveryZip"),
                deliveryCity   = root.optString("deliveryCity"),
                vouchers       = vouchers,
                paymentSum     = root.optInt("paymentSum").coerceAtLeast(0),   // nie unter 0,00 €
                itemCount      = root.optInt("itemCount"),
                isCustomerMode = root.optBoolean("isCustomerMode", false),
                customerName   = root.optString("customerName", ""),
                rabatt         = root.kundenRabatt(),
            )
        } catch (e: Exception) {
            logError(TAG, "selectPayment failed", e)
            null
        }
    }

    /** Rabatt der Kundenbestellung setzen (wert 0 = entfernen). null = ok, sonst Fehlertext. */
    suspend fun setRabatt(art: String, wert: String): String? = try {
        val b = SmhApi.postJson("$BASE/smh-app/customer/rabatt", JSONObject().put("art", art).put("wert", wert).toString(), timeoutMs = 15_000).body
        val j = JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
        if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Rabatt konnte nicht gesetzt werden." }
    } catch (_: Exception) { "Keine Verbindung zum Server." }

    suspend fun completeOrder(isCustomerMode: Boolean = false, sendConfirmation: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            try {
                if (isCustomerMode) {
                    // Debug: Session-Zustand vor der Bestellung loggen
                    try {
                        val dbgBody = SmhApi.get("$BASE/smh-app/customer/orderDebug").body
                        logDebug(TAG, "orderDebug: $dbgBody")
                    } catch (e: Exception) {
                        logError(TAG, "orderDebug failed", e)
                    }

                    // Nativer JSON-Endpunkt mit korrekter Fehlerauswertung
                    val body = JSONObject().apply {
                        put("sendConfirmation", sendConfirmation)
                    }.toString()
                    val response = SmhApi.postJson("$BASE/smh-app/customer/completeOrder", body, timeoutMs = 30_000)
                    val code = response.code
                    val responseBody = response.body
                    logDebug(TAG, "completeCustomerOrder HTTP $code: ${responseBody.take(300)}")
                    if (code != 200) return@withContext false
                    JSONObject(responseBody).optBoolean("success", false)
                } else {
                    // Bestehender Web-Endpunkt für eigene Bestellungen (leeres Formular)
                    val response = SmhApi.postForm("$BASE/completeOrder", emptyMap(), timeoutMs = 15_000)
                    val code = response.code
                    val location = response.location ?: ""
                    logDebug(TAG, "completeOrder HTTP $code, Location: $location")
                    // Bei fehlender Lieferadresse/Zahlart leitet das Backend per 302 auf
                    // /checkout bzw. /selectPayment um, ohne eine Bestellung anzulegen -
                    // das ist rein am HTTP-Code (auch 3xx) nicht von einem echten
                    // Erfolg (Redirect auf die Startseite) zu unterscheiden.
                    code in 200..399 &&
                        !location.contains("/checkout") &&
                        !location.contains("/selectPayment")
                }
            } catch (e: Exception) {
                logError(TAG, "completeOrder failed", e)
                false
            }
        }

    private suspend fun callAction(url: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val code = SmhApi.get(url).code
            logDebug(TAG, "action $url → $code")
            code in 200..399
        } catch (e: Exception) {
            logError(TAG, "action failed: $url", e)
            false
        }
    }

    private suspend fun fetchGet(url: String): String? {
        return try {
            SmhApi.getText(url)
        } catch (e: Exception) {
            logError(TAG, "fetchGet failed: $url", e)
            null
        }
    }
}
