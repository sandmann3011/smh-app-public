package de.sags_mit_honig.app.utils

import io.ktor.client.statement.readRawBytes
import io.ktor.client.request.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject

private const val TAG = "PatenschaftRepo"
private const val BASE = "https://www.sags-mit-honig.de/index.php"

data class PatenschaftDetail(
    val id: Int,
    val userId: Int,
    val title: String,
    val status: String,
    val startDatum: String,
    val endeDatum: String,
    val abschlussdatum: String,
    val amount: Int,
    val patenvolk: Int?,
    val patenschaftsKey: String,
    val orderId: Int?,
    val einladungAm: String? = null,   // letzte Einladungsmail zur App
    val urkunde: String? = null,       // Dateiname der Urkunde (Word), falls erstellt
)

data class PatenschaftPerson(
    val id: Int,
    val firstname: String,
    val lastname: String,
    val email: String,
    val telefon: String,
    val street: String,
    val streetnumber: String,
    val zipcode: String,
    val city: String,
    val customerNumber: String,
)

data class PatenschaftKontakt(
    val id: Int,
    val typ: String,
    val titel: String,
    val beschreibung: String,
    val dateipfad: String,
    val dateipfade: List<String> = emptyList(),
    val erstelltAm: String,
    val freigabeStatus: String = "entwurf",   // "entwurf" | "live"
    val freigegebenAm: String = "",
    val mailVersand: String = "nein",         // "nein" | "direkt" | "terminiert"
    val mailVersandDatum: String = "",
    val mailVersendet: Boolean = false,
    val mailVersendetAm: String = "",
)

data class PatenschaftFullDetail(
    val patenschaft: PatenschaftDetail,
    val pate: PatenschaftPerson,
    val buyer: PatenschaftPerson?,
    val kontakte: List<PatenschaftKontakt>,
)

sealed class PatenschaftDetailResult {
    data class Success(val data: PatenschaftFullDetail) : PatenschaftDetailResult()
    data class Failure(val reason: String) : PatenschaftDetailResult()
}

object PatenschaftRepository {

    suspend fun loadDetail(patenschaftId: Int): PatenschaftDetailResult = withContext(Dispatchers.IO) {
        try {
            val body = fetchGet("$BASE/smh-app/patenschaft/details/$patenschaftId")
                ?: return@withContext PatenschaftDetailResult.Failure("Verbindungsfehler")

            val root = JSONObject(body)
            if (root.has("error")) return@withContext PatenschaftDetailResult.Failure(root.optString("error"))

            val pj = root.optJSONObject("patenschaft") ?: return@withContext PatenschaftDetailResult.Failure("Keine Daten")
            val patej = root.optJSONObject("pate") ?: return@withContext PatenschaftDetailResult.Failure("Kein Pate")
            val buyerj = root.optJSONObject("buyer")

            val kontakteArr = root.optJSONArray("kontakte") ?: JSONArray()
            val kontakte = mutableListOf<PatenschaftKontakt>()
            for (i in 0 until kontakteArr.length()) {
                val k = kontakteArr.optJSONObject(i) ?: continue
                val dateipfadeArr = k.optJSONArray("dateipfade")
                val dateipfade = if (dateipfadeArr != null) {
                    (0 until dateipfadeArr.length()).mapNotNull { i ->
                        dateipfadeArr.optString(i).ifEmpty { null }
                    }
                } else {
                    val s = k.optString("dateipfad")
                    if (s.isNotEmpty()) listOf(s) else emptyList()
                }
                kontakte += PatenschaftKontakt(
                    id             = k.optInt("id"),
                    typ            = k.optString("typ"),
                    titel          = k.optString("titel"),
                    beschreibung   = k.optString("beschreibung"),
                    dateipfad      = k.optString("dateipfad"),
                    dateipfade     = dateipfade,
                    erstelltAm     = k.optString("erstelltAm"),
                    freigabeStatus = k.optString("freigabe_status", "live"),
                    freigegebenAm  = k.optString("freigegeben_am"),
                    mailVersand    = k.optString("mailVersand", "nein"),
                    mailVersandDatum = k.optString("mailVersandDatum"),
                    mailVersendet  = k.optInt("mailVersendet", 0) == 1,
                    mailVersendetAm = k.optString("mailVersendetAm"),
                )
            }

            PatenschaftDetailResult.Success(PatenschaftFullDetail(
                patenschaft = PatenschaftDetail(
                    id              = pj.optInt("id"),
                    userId          = pj.optInt("userId"),
                    title           = pj.optString("title"),
                    status          = pj.optString("status"),
                    startDatum      = pj.optString("startDatum"),
                    endeDatum       = pj.optString("endeDatum"),
                    abschlussdatum  = pj.optString("abschlussdatum"),
                    amount          = pj.optInt("amount"),
                    patenvolk       = if (pj.isNull("patenvolk")) null else pj.optInt("patenvolk"),
                    patenschaftsKey = pj.optString("patenschaftsKey"),
                    orderId         = if (pj.isNull("orderId")) null else pj.optInt("orderId"),
                    einladungAm     = if (pj.isNull("einladungAm")) null else pj.optString("einladungAm").ifBlank { null },
                    urkunde         = if (pj.isNull("urkunde")) null else pj.optString("urkunde").ifBlank { null },
                ),
                pate = parsePerson(patej),
                buyer = buyerj?.let { parsePerson(it) },
                kontakte = kontakte,
            ))
        } catch (e: Exception) {
            logError(TAG, "loadDetail failed", e)
            PatenschaftDetailResult.Failure("${e::class.simpleName}: ${e.message}")
        }
    }

    suspend fun performAction(action: String, patenschaftId: Int, extras: Map<String, Any> = emptyMap()): String? =
        withContext(Dispatchers.IO) {
            try {
                val json = JSONObject().apply {
                    put("action", action)
                    put("patenschaftId", patenschaftId)
                    extras.forEach { (k, v) ->
                    when (v) {
                        is List<*> -> put(k, JSONArray(v))
                        else       -> put(k, v)
                    }
                }
                }
                val response = SmhApi.postJson("$BASE/smh-app/patenschaft/action", json.toString())
                val code = response.code
                val body = response.body
                // Leere oder nicht-JSON-Antwort = serverseitiger Abbruch (z.B. PHP-Fatal-Error) -
                // verständlich melden statt "JSONException: End of input at character 0".
                if (!body.trimStart().startsWith("{")) {
                    logError(TAG, "action '$action' HTTP $code, body: ${body.take(500)}")
                    return@withContext if (body.isBlank())
                        "Serverfehler (HTTP $code): keine Antwort vom Server"
                    else "Serverfehler (HTTP $code): unerwartete Antwort"
                }
                val resp = JSONObject(body)
                if (resp.optBoolean("success")) null
                else resp.optString("message", resp.optString("error", "Unbekannter Fehler"))
            } catch (e: Exception) {
                logError(TAG, "action failed", e)
                "${e::class.simpleName}: ${e.message}"
            }
        }

    /** Urkunde (Word-Datei) laden; Inhalt oder null. */
    suspend fun ladeUrkunde(patenschaftId: Int): ByteArray? = try {
        val resp = de.sags_mit_honig.shared.net.SmhHttp.detached {
            de.sags_mit_honig.shared.net.SmhHttp.client.get("$BASE/smh-app/patenschaft/urkunde/$patenschaftId")
        }
        if (resp.status.value == 200) resp.readRawBytes() else null
    } catch (e: Exception) { logError(TAG, "Urkunde laden fehlgeschlagen", e); null }

    suspend fun uploadFile(patenschaftId: Int, fileBytes: ByteArray, fileName: String, mimeType: String): String? =
        withContext(Dispatchers.IO) {
            try {
                val response = SmhApi.postMultipart(
                    url       = "$BASE/smh-app/patenschaft/upload",
                    fields    = mapOf("patenschaftId" to patenschaftId.toString()),
                    fileField = "file",
                    fileName  = fileName,
                    mimeType  = mimeType,
                    fileBytes = fileBytes,
                )
                if (response.code != 200) return@withContext null
                val body = response.body
                val resp = JSONObject(body)
                if (resp.optBoolean("success")) resp.optString("dateipfad")
                else { logError(TAG, "upload error: ${resp.optString("error")}"); null }
            } catch (e: Exception) {
                logError(TAG, "upload failed", e)
                null
            }
        }

    suspend fun triggerScheduledMails() = withContext(Dispatchers.IO) {
        try {
            SmhApi.get("$BASE/smh-app/patenschaft/sendscheduled", timeoutMs = 15_000)
        } catch (_: Exception) {}
    }

    private fun parsePerson(j: JSONObject) = PatenschaftPerson(
        id             = j.optInt("id"),
        firstname      = j.optString("firstname"),
        lastname       = j.optString("lastname"),
        email          = j.optString("email"),
        telefon        = j.optString("telefon"),
        street         = j.optString("street"),
        streetnumber   = j.optString("streetnumber"),
        zipcode        = j.optString("zipcode"),
        city           = j.optString("city"),
        customerNumber = j.optString("customerNumber"),
    )

    private suspend fun fetchGet(url: String): String? {
        return try {
            SmhApi.getText(url)
        } catch (e: Exception) {
            logError(TAG, "fetchGet failed: $url", e)
            null
        }
    }
}
