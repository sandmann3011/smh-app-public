package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

private const val TAG  = "DeliveryAddrRepo"
private const val BASE = "https://www.sags-mit-honig.de/index.php"

data class DeliveryAddress(
    val id:           Int,
    val recipient:    String,
    val street:       String,
    val streetNumber: String,
    val zipCode:      String,
    val city:         String,
    val status:       String = "active",
)

data class DeliveryAddressesResponse(
    val selectedId: Int?,
    val addresses:  List<DeliveryAddress>,
)

data class AddressCartUpdate(
    val deliveryCosts: Int,
    val deliveryCity:  String,
    val paymentSum:    Int,
)

object DeliveryAddressRepository {

    suspend fun loadAddresses(): DeliveryAddressesResponse? = withContext(Dispatchers.IO) {
        try {
            val raw = get("$BASE/smh-app/deliveryAddresses") ?: return@withContext null
            val json = JSONObject(raw)
            if (!json.optBoolean("success", false)) return@withContext null
            val arr = json.optJSONArray("addresses")
            val list = mutableListOf<DeliveryAddress>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    list += DeliveryAddress(
                        id           = a.optInt("id"),
                        recipient    = a.optString("recipient"),
                        street       = a.optString("street"),
                        streetNumber = a.optString("streetNumber"),
                        zipCode      = a.optString("zipCode"),
                        city         = a.optString("city"),
                        status       = a.optString("status", "active"),
                    )
                }
            }
            val selId = if (json.isNull("selectedId")) null else json.optInt("selectedId")
            DeliveryAddressesResponse(selId, list)
        } catch (e: Exception) {
            logError(TAG, "loadAddresses failed", e)
            null
        }
    }

    suspend fun selectAddress(addressId: Int): AddressCartUpdate? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply { put("deliveryAddressId", addressId) }.toString()
            val raw  = post("$BASE/smh-app/selectDeliveryAddress", body) ?: return@withContext null
            val json = JSONObject(raw)
            if (!json.optBoolean("success", false)) return@withContext null
            AddressCartUpdate(
                deliveryCosts = json.optInt("deliveryCosts"),
                deliveryCity  = json.optString("deliveryCity"),
                paymentSum    = json.optInt("paymentSum"),
            )
        } catch (e: Exception) {
            logError(TAG, "selectAddress failed", e)
            null
        }
    }

    /** Gibt bei Erfolg die neue Adress-ID und aktualisierte Kosten zurück, sonst null. */
    suspend fun addAddress(
        recipient:    String,
        street:       String,
        streetNumber: String,
        zipcode:      String,
        city:         String,
    ): Pair<Int, AddressCartUpdate>? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("recipient",    recipient)
                put("street",       street)
                put("streetNumber", streetNumber)
                put("zipcode",      zipcode)
                put("city",         city)
            }.toString()
            val raw  = post("$BASE/smh-app/deliveryAddress/add", body) ?: return@withContext null
            val json = JSONObject(raw)
            if (!json.optBoolean("success", false)) {
                logError(TAG, "addAddress error: ${json.optString("error")}")
                return@withContext null
            }
            val newId = json.optInt("id")
            val update = AddressCartUpdate(
                deliveryCosts = json.optInt("deliveryCosts"),
                deliveryCity  = json.optString("deliveryCity"),
                paymentSum    = json.optInt("paymentSum"),
            )
            Pair(newId, update)
        } catch (e: Exception) {
            logError(TAG, "addAddress failed", e)
            null
        }
    }

    suspend fun updateAddress(
        id:           Int,
        recipient:    String,
        street:       String,
        streetNumber: String,
        zipcode:      String,
        city:         String,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("id",           id)
                put("recipient",    recipient)
                put("street",       street)
                put("streetNumber", streetNumber)
                put("zipcode",      zipcode)
                put("city",         city)
            }.toString()
            val raw  = post("$BASE/smh-app/deliveryAddress/update", body) ?: return@withContext false
            JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) {
            logError(TAG, "updateAddress failed", e)
            false
        }
    }

    suspend fun deleteAddress(addressId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val raw = get("$BASE/smh-app/deliveryAddress/delete/$addressId") ?: return@withContext false
            JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) {
            logError(TAG, "deleteAddress failed", e)
            false
        }
    }

    // ── HTTP helpers ─────────────────────────────────────────────────────────

    /** Schneidet evtl. vorangestellte PHP-Hinweise vor dem JSON ab. */
    private fun jsonPart(raw: String) = raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)

    private suspend fun get(url: String): String? =
        try {
            SmhApi.getText(url)?.let(::jsonPart)
        } catch (e: Exception) { logError(TAG, "get failed: $url", e); null }

    private suspend fun post(url: String, body: String): String? =
        try {
            SmhApi.postJson(url, body).takeIf { it.code == 200 }?.body?.let(::jsonPart)
        } catch (e: Exception) { logError(TAG, "post failed: $url", e); null }
}
