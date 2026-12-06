package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhHttp
import de.sags_mit_honig.shared.net.asJsonObjectOrNull
import de.sags_mit_honig.shared.net.optBoolean
import de.sags_mit_honig.shared.net.optDouble
import de.sags_mit_honig.shared.net.optInt
import de.sags_mit_honig.shared.net.optJsonArray
import de.sags_mit_honig.shared.net.optJsonObject
import de.sags_mit_honig.shared.net.optString
import de.sags_mit_honig.shared.net.parseJsonObject
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.parameters
import kotlinx.serialization.json.jsonPrimitive

private const val TAG = "ShopRepo"
private const val BASE = "https://www.sags-mit-honig.de/index.php"

data class ShopProduct(
    val id: Int,
    val title: String,
    val description: String,
    val price: Int,
    val priceSmall: Int,
    val slug: String,
    val status: String,
    val mainImage: String,
    val ranking: Int,
    val dealerId: Int = 0,
    val dealerZipcode: String = "",
    val dealerCity: String = "",
    val dealerName: String = "",   // Imker (Vor- und Nachname) für die Suche
    val preisHinweis: String = "",       // „inkl. MwSt., zzgl. ggf. Versandkosten“ bzw. Kleinunternehmer (PAngV)
    val grundpreisGross: String? = null, // z. B. „12,00 € / kg“
)

data class ProductDetail(
    val id: Int,
    val title: String,
    val description: String,
    val price: Int,
    val priceSmall: Int,
    val slug: String,
    val status: String,
    val mainImage: String,
    val dealerId: Int,
    val dealerFirstname: String,
    val dealerLastname: String,
    val dealerZipcode: String,
    val dealerCity: String,
    val dealerAbholung: Int,
    val dealerDeliveryOption: Int,
    val dealerDeliveryRange: Int,
    /** Etikett-Maße je Glasgröße ("3" = 500 g, "2" = 250 g) für Produkte mit Kundenbild. */
    val etiketten: Map<String, de.sags_mit_honig.app.ui.components.Etikett> = emptyMap(),
    /** Imker-Angaben für den Eindruck unten rechts auf dem neutralen Etikett. */
    val etikettEindruck: de.sags_mit_honig.app.ui.components.EtikettEindruck? = null,
    /** Wunschmotiv: wählbare Honigarten mit Aufpreis (Cent) gegenüber der günstigsten. */
    val honigarten: List<Honigart> = emptyList(),
    /** Wunschmotiv: Aufpreis für einen eigenen Hintergrund (Cent) oder null = nicht angeboten. */
    val hintergrundAufpreis: Int? = null,
    val groesseGross: String? = null,   // Bezeichnung der Variante aus der Kategorie (z. B. „500 g“, „Groß“)
    val preisHinweis: String = "",        // Steuer-/Versandhinweis (PAngV)
    val grundpreisGross: String? = null,  // Grundpreis je kg/l
    val grundpreisKlein: String? = null,
    val groesseKlein: String? = null,
    /** Pflichtangaben (Lebensmittel bzw. Produktsicherheit), vor dem Kauf anzuzeigen. */
    val pflichtangaben: List<PflichtAbschnitt> = emptyList(),
)

data class PflichtAbschnitt(val titel: String, val zeilen: List<Pair<String, String>>)

data class Honigart(val id: Int, val name: String, val aufpreis: Int, val aufpreisKlein: Int)

/** Etiketten aus der Server-Antwort ({"3": {...}, "2": {...}}). */
fun parseEtiketten(obj: kotlinx.serialization.json.JsonObject?): Map<String, de.sags_mit_honig.app.ui.components.Etikett> =
    obj?.mapNotNull { (groesse, wert) ->
        val e = wert.asJsonObjectOrNull() ?: return@mapNotNull null
        groesse to de.sags_mit_honig.app.ui.components.Etikett(
            breite = e.optDouble("breite").toFloat(), hoehe = e.optDouble("hoehe").toFloat(),
            fensterX = e.optDouble("fensterX").toFloat(), fensterY = e.optDouble("fensterY").toFloat(),
            fensterBreite = e.optDouble("fensterBreite").toFloat(), fensterHoehe = e.optDouble("fensterHoehe").toFloat(),
            vorlageUrl = e.optJsonObject("vorlage")?.optString("url")?.takeIf { it.isNotBlank() },
            fensterDurchsichtig = e.optJsonObject("vorlage")?.optBoolean("fensterDurchsichtig") ?: false,
            vorlageStandard = e.optJsonObject("vorlage")?.optBoolean("standard") ?: false,
            ebenenUrl = e.optJsonObject("vorlage")?.optString("ebenenUrl")?.takeIf { it.isNotBlank() },
            grund = e.optJsonObject("vorlage")?.optString("grund")?.takeIf { it.isNotBlank() } ?: "FFFFFF",
        )
    }?.filter { it.second.breite > 0 && it.second.hoehe > 0 && it.second.fensterBreite > 0 && it.second.fensterHoehe > 0 }
        ?.toMap().orEmpty()

sealed class ShopResult {
    data class Success(val products: List<ShopProduct>) : ShopResult()
    data class Failure(val reason: String) : ShopResult()
}

sealed class ProductDetailResult {
    data class Success(val product: ProductDetail) : ProductDetailResult()
    data class Failure(val reason: String) : ProductDetailResult()
}

object ShopRepository {

    suspend fun loadProducts(locationFilter: LocationFilter? = null): ShopResult =
        try {
            val url = "$BASE/smh-app/shop" + (locationFilter?.toQueryParams() ?: "")
            val body = fetchGet(url)
                ?: return ShopResult.Failure("Verbindungsfehler")
            val root = parseJsonObject(body)
            val arr  = root.optJsonArray("products").orEmpty()
            val products = mutableListOf<ShopProduct>()
            for (element in arr) {
                val p = element.asJsonObjectOrNull() ?: continue
                products += ShopProduct(
                    id            = p.optInt("id"),
                    title         = p.optString("title"),
                    description   = p.optString("description"),
                    price         = p.optInt("price"),
                    priceSmall    = p.optInt("priceSmall"),
                    slug          = p.optString("slug"),
                    status        = p.optString("status"),
                    mainImage     = p.optString("mainImage"),
                    ranking       = p.optInt("ranking", 999),
                    dealerId      = p.optInt("dealerId"),
                    dealerZipcode = p.optString("dealerZipcode", ""),
                    preisHinweis  = p.optString("preisHinweis"),
                    grundpreisGross = p.optString("grundpreisGross").takeIf { it.isNotBlank() && it != "null" },
                    dealerCity    = p.optString("dealerCity", ""),
                    dealerName    = p.optString("dealerName", ""),
                )
            }
            ShopResult.Success(products)
        } catch (e: Exception) {
            logError(TAG, "loadProducts failed", e)
            ShopResult.Failure("${e::class.simpleName}: ${e.message}")
        }

    suspend fun loadProduct(slug: String): ProductDetailResult =
        try {
            val body = fetchGet("$BASE/smh-app/product/$slug")
                ?: return ProductDetailResult.Failure("Verbindungsfehler")
            val root = parseJsonObject(body)
            if (root.containsKey("error")) return ProductDetailResult.Failure(root.optString("error"))
            val p = root.optJsonObject("product")
                ?: return ProductDetailResult.Failure("Keine Produktdaten")
            ProductDetailResult.Success(ProductDetail(
                id                  = p.optInt("id"),
                title               = p.optString("title"),
                description         = p.optString("description"),
                price               = p.optInt("price"),
                priceSmall          = p.optInt("priceSmall"),
                slug                = p.optString("slug"),
                status              = p.optString("status"),
                mainImage           = p.optString("mainImage"),
                dealerId            = p.optInt("dealerId"),
                dealerFirstname     = p.optString("dealerFirstname"),
                dealerLastname      = p.optString("dealerLastname"),
                dealerZipcode       = p.optString("dealerZipcode"),
                dealerCity          = p.optString("dealerCity"),
                dealerAbholung      = p.optInt("dealerAbholung"),
                dealerDeliveryOption = p.optInt("dealerDeliveryOption"),
                dealerDeliveryRange = p.optInt("dealerDeliveryRange"),
                etiketten           = parseEtiketten(p.optJsonObject("etiketten")),
                etikettEindruck     = p.optJsonObject("etikettEindruck")?.let {
                    de.sags_mit_honig.app.ui.components.EtikettEindruck(it.optString("name"), it.optString("strasse"), it.optString("ort"))
                },
                hintergrundAufpreis = if (p.containsKey("hintergrundAufpreis")) p.optInt("hintergrundAufpreis") else null,
                groesseGross        = p.optString("groesseGross").ifBlank { null },
                preisHinweis        = p.optString("preisHinweis"),
                grundpreisGross     = p.optString("grundpreisGross").takeIf { it.isNotBlank() && it != "null" },
                grundpreisKlein     = p.optString("grundpreisKlein").takeIf { it.isNotBlank() && it != "null" },
                groesseKlein        = p.optString("groesseKlein").ifBlank { null },
                pflichtangaben      = p.optJsonArray("pflichtangaben")?.mapNotNull { it.asJsonObjectOrNull() }?.map { a ->
                    PflichtAbschnitt(a.optString("titel"), a.optJsonArray("zeilen")?.mapNotNull { it.asJsonObjectOrNull() }
                        ?.map { z -> z.optString("label") to z.optString("text") }.orEmpty())
                }.orEmpty(),
                honigarten          = p.optJsonArray("honigarten")?.mapNotNull { it.asJsonObjectOrNull() }?.map {
                    Honigart(it.optInt("id"), it.optString("name"), it.optInt("aufpreis"), it.optInt("aufpreisKlein"))
                }.orEmpty(),
            ))
        } catch (e: Exception) {
            logError(TAG, "loadProduct failed", e)
            ProductDetailResult.Failure("${e::class.simpleName}: ${e.message}")
        }

    suspend fun loadFavoriteIds(): List<Int> =
        try {
            val body = fetchGet("$BASE/smh-app/dealer/favorites") ?: return emptyList()
            val root = parseJsonObject(body)
            if (!root.optBoolean("success")) return emptyList()
            val arr = root.optJsonArray("favoriteIds") ?: return emptyList()
            arr.map { it.jsonPrimitive.content.toInt() }
        } catch (e: Exception) { emptyList() }

    suspend fun toggleFavorite(dealerId: Int): Boolean =
        try {
            val resp = SmhHttp.detached { SmhHttp.client.submitForm(
                url = "$BASE/smh-app/dealer/favorite/toggle",
                formParameters = parameters { append("dealerId", dealerId.toString()) },
            ) }.bodyAsText()
            parseJsonObject(resp).optBoolean("isFavorite", false)
        } catch (e: Exception) {
            logError(TAG, "toggleFavorite failed", e)
            false
        }

    private suspend fun fetchGet(url: String): String? {
        return try {
            val response = SmhHttp.detached { SmhHttp.client.get(url) {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            } }
            if (response.status.value != 200) return null
            response.bodyAsText()
        } catch (e: Exception) {
            logError(TAG, "fetchGet failed: $url", e)
            null
        }
    }
}
