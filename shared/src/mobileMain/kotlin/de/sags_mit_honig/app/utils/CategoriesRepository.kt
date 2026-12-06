package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG  = "CategoriesRepo"
private const val BASE = "https://www.sags-mit-honig.de/index.php"

data class Category(
    val id:      Int,
    val label:   String,
    val taxRate: Int,
    val bezGross: String = "",        // Bezeichnung der großen Variante (leer = Standard)
    val bezKlein: String = "",
    val standardGross: String = "",   // Standard der Kategorie (Platzhalter)
    val standardKlein: String = "",
)

object CategoriesRepository {

    suspend fun load(): List<Category> = withContext(Dispatchers.IO) {
        try {
            val raw  = get("$BASE/smh-app/categories") ?: return@withContext emptyList()
            val root = JSONObject(raw)
            val arr  = root.optJSONArray("categories") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(Category(
                        id      = o.optInt("id"),
                        label   = o.optString("label"),
                        taxRate = o.optInt("taxRate"),
                        bezGross = if (o.isNull("bez_gross")) "" else o.optString("bez_gross"),
                        bezKlein = if (o.isNull("bez_klein")) "" else o.optString("bez_klein"),
                        standardGross = o.optString("standardGross"),
                        standardKlein = o.optString("standardKlein"),
                    ))
                }
            }
        } catch (e: Exception) { Log.e(TAG, "load failed", e); emptyList() }
    }

    suspend fun create(label: String, taxRate: Int): Int = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply { put("label", label); put("taxRate", taxRate) }.toString()
            val raw  = post("$BASE/smh-app/category/create", body) ?: return@withContext 0
            JSONObject(raw).optInt("id", 0)
        } catch (e: Exception) { Log.e(TAG, "create failed", e); 0 }
    }

    suspend fun update(id: Int, label: String, taxRate: Int, bezGross: String? = null, bezKlein: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply { put("id", id); put("label", label); put("taxRate", taxRate)
                if (bezGross != null) put("bezGross", bezGross); if (bezKlein != null) put("bezKlein", bezKlein) }.toString()
            val raw  = post("$BASE/smh-app/category/update", body) ?: return@withContext false
            JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) { Log.e(TAG, "update failed", e); false }
    }

    suspend fun delete(id: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val raw = get("$BASE/smh-app/category/delete/$id") ?: return@withContext false
            JSONObject(raw).optBoolean("success", false)
        } catch (e: Exception) { Log.e(TAG, "delete failed", e); false }
    }

    private fun cookies() = CookieManager.getInstance()
        .getCookie("https://www.sags-mit-honig.de") ?: ""

    private fun get(url: String): String? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                val c = cookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
            }
            if (conn.responseCode != 200) { conn.disconnect(); return null }
            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
        } catch (e: Exception) { Log.e(TAG, "get failed", e); null }
    }

    private fun post(url: String, body: String): String? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                val c = cookies(); if (c.isNotEmpty()) setRequestProperty("Cookie", c)
                outputStream.write(body.toByteArray())
            }
            if (conn.responseCode != 200) { conn.disconnect(); return null }
            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            raw.substring(raw.indexOf('{').takeIf { it >= 0 } ?: 0)
        } catch (e: Exception) { Log.e(TAG, "post failed", e); null }
    }
}
