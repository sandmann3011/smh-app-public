package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private const val BASE = "https://www.sags-mit-honig.de/index.php/smh-app/honigbuch"

// ── Datenmodelle ──────────────────────────────────────────────────────────────

data class HonigbuchListItem(
    val id: Int,
    val chargeNr: String,
    val schleuderungDatum: String,
    val sorte: String,
    val bienenstandort: String,
    val abfuellungDatum: String = "",
    val mhd: String = "",
    val losnummer: String = "",
    /** Eintragszeitpunkt „JJJJ-MM-TT HH:MM:SS“ */
    val erstelltAm: String = "",
)

data class HonigbuchEntry(
    val id: Int,
    val chargeNr: String,
    val schleuderungDatum: String,
    val bienenstandort: String,
    val bienenstandortIds: String,
    val voelker: String,
    val voelkerIds: String,
    val sorte: String,
    val hygieneGereinigtVorher: Boolean,
    val hygieneGereinigtNachher: Boolean,
    val hygieneGereinigtDatum: String,
    val hygieneTrinkwasser: Boolean,
    val hygieneArbeitskleidung: Boolean,
    val hygieneSiebe: Boolean,
    val wassergehalt: String,
    val gewichtBrutto: String,
    val lagerBeschreibung: String,
    val lagerort: String,
    val abfuellungDatum: String,
    val losnummer: String,
    val mhd: String,
    val abfuellungMengen: String,
    val verbleib: String,
) {
    companion object {
        fun empty() = HonigbuchEntry(
            0,"","","","","","","",
            false,false,"",false,false,false,
            "","","","","","","","",""
        )
    }
}

data class StandOption(
    val standId: Int,
    val bezeichnung: String,
    val stocks: List<StockOption>,
)

data class StockOption(
    val stockId: Int,
    val rank: Int,
    val color: String,
    val standId: Int,
    val standBezeichnung: String,
) {
    val label: String get() = "Volk $rank${if (color.isNotBlank()) " ($color)" else ""}"
}

// ── Netzwerk-Helfer ───────────────────────────────────────────────────────────

private fun cookies() = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""

private fun hbGet(url: String): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.apply {
        requestMethod = "GET"; connectTimeout = 10_000; readTimeout = 15_000
        setRequestProperty("Cookie", cookies())
        setRequestProperty("Accept", "application/json")
    }
    val body = conn.inputStream.bufferedReader().readText()
    conn.disconnect()
    return body
}

private fun hbPost(url: String, params: Map<String, String>): String {
    val body = params.entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.apply {
        requestMethod = "POST"; doOutput = true; connectTimeout = 10_000; readTimeout = 15_000
        setRequestProperty("Cookie", cookies())
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        outputStream.write(body.toByteArray())
    }
    val resp = conn.inputStream.bufferedReader().readText()
    conn.disconnect()
    return resp
}

// ── Repository ────────────────────────────────────────────────────────────────

object HonigbuchRepository {

    suspend fun list(): Result<List<HonigbuchListItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(hbGet("$BASE/list"))
            val arr  = root.optJSONArray("entries") ?: return@runCatching emptyList()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                HonigbuchListItem(
                    id                = o.optInt("id"),
                    chargeNr          = o.optString("chargeNr"),
                    schleuderungDatum = o.optString("schleuderungDatum"),
                    sorte             = o.optString("sorte"),
                    bienenstandort    = o.optString("bienenstandort"),
                    abfuellungDatum   = o.optString("abfuellungDatum"),
                    mhd               = o.optString("mhd"),
                    losnummer         = o.optString("losnummer"),
                    erstelltAm        = o.optString("createdAt"),
                )
            }
        }
    }

    suspend fun get(id: Int): Result<HonigbuchEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val o = JSONObject(hbGet("$BASE/get?id=$id")).getJSONObject("entry")
            fun nullStr(s: String) = if (s == "null") "" else s
            HonigbuchEntry(
                id                      = o.optInt("id"),
                chargeNr                = o.optString("chargeNr"),
                schleuderungDatum       = nullStr(o.optString("schleuderungDatum")),
                bienenstandort          = o.optString("bienenstandort"),
                bienenstandortIds       = o.optString("bienenstandortIds"),
                voelker                 = o.optString("voelker"),
                voelkerIds              = o.optString("voelkerIds"),
                sorte                   = o.optString("sorte"),
                hygieneGereinigtVorher  = o.optInt("hygieneGereinigtVorher") == 1,
                hygieneGereinigtNachher = o.optInt("hygieneGereinigtNachher") == 1,
                hygieneGereinigtDatum   = nullStr(o.optString("hygieneGereinigtDatum")),
                hygieneTrinkwasser      = o.optInt("hygieneTrinkwasser") == 1,
                hygieneArbeitskleidung  = o.optInt("hygieneArbeitskleidung") == 1,
                hygieneSiebe            = o.optInt("hygieneSiebe") == 1,
                wassergehalt            = nullStr(o.optString("wassergehalt")),
                gewichtBrutto           = nullStr(o.optString("gewichtBrutto")),
                lagerBeschreibung       = o.optString("lagerBeschreibung"),
                lagerort                = o.optString("lagerort"),
                abfuellungDatum         = nullStr(o.optString("abfuellungDatum")),
                losnummer               = o.optString("losnummer"),
                mhd                     = nullStr(o.optString("mhd")),
                abfuellungMengen        = o.optString("abfuellungMengen"),
                verbleib                = o.optString("verbleib"),
            )
        }
    }

    suspend fun save(entry: HonigbuchEntry): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val params = buildMap<String, String> {
                if (entry.id > 0) put("id", entry.id.toString())
                put("chargeNr",                entry.chargeNr)
                put("schleuderungDatum",        entry.schleuderungDatum)
                put("bienenstandort",           entry.bienenstandort)
                put("bienenstandortIds",        entry.bienenstandortIds)
                put("voelker",                  entry.voelker)
                put("voelkerIds",               entry.voelkerIds)
                put("sorte",                    entry.sorte)
                put("hygieneGereinigtVorher",   if (entry.hygieneGereinigtVorher) "1" else "0")
                put("hygieneGereinigtNachher",  if (entry.hygieneGereinigtNachher) "1" else "0")
                put("hygieneGereinigtDatum",    entry.hygieneGereinigtDatum)
                put("hygieneTrinkwasser",       if (entry.hygieneTrinkwasser) "1" else "0")
                put("hygieneArbeitskleidung",   if (entry.hygieneArbeitskleidung) "1" else "0")
                put("hygieneSiebe",             if (entry.hygieneSiebe) "1" else "0")
                put("wassergehalt",             entry.wassergehalt)
                put("gewichtBrutto",            entry.gewichtBrutto)
                put("lagerBeschreibung",        entry.lagerBeschreibung)
                put("lagerort",                 entry.lagerort)
                put("abfuellungDatum",          entry.abfuellungDatum)
                put("losnummer",                entry.losnummer)
                put("mhd",                      entry.mhd)
                put("abfuellungMengen",         entry.abfuellungMengen)
                put("verbleib",                 entry.verbleib)
            }
            JSONObject(hbPost("$BASE/save", params)).optInt("id", 0)
        }
    }

    suspend fun delete(id: Int): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(hbPost("$BASE/delete", mapOf("id" to id.toString()))).optBoolean("success", false)
        }
    }

    suspend fun fetchStands(): Result<List<StandOption>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(hbGet("$BASE/stands"))
            val arr  = root.optJSONArray("stands") ?: return@runCatching emptyList()
            (0 until arr.length()).map { i ->
                val s    = arr.getJSONObject(i)
                val sid  = s.optInt("standId")
                val bez  = s.optString("bezeichnung")
                val stArr = s.optJSONArray("stocks")
                val stocks = if (stArr != null) (0 until stArr.length()).map { j ->
                    val v = stArr.getJSONObject(j)
                    StockOption(
                        stockId         = v.optInt("stockId"),
                        rank            = v.optInt("rank"),
                        color           = v.optString("color"),
                        standId         = sid,
                        standBezeichnung = bez,
                    )
                } else emptyList()
                StandOption(standId = sid, bezeichnung = bez, stocks = stocks)
            }
        }
    }
}
