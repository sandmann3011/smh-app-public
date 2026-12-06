package de.sags_mit_honig.shared.verein

import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi

// ---------------------------------------------------------------------------
// Landesverband im Web-Portal: Verbandsauswahl und Statistiken – gleiche Endpunkte wie
// LvbScreen/LvbStatisticsScreen der App, aber nicht-blockierend über SmhApi.
// ---------------------------------------------------------------------------

data class LvbVerband(val id: Int, val name: String)

/** Ergebnis einer Statistik: Beschriftungen und Werte gleich lang, [total] wie vom Server berechnet. */
data class LvbStatistik(
    val labels: List<String>, val values: List<Double>, val total: Double, val unit: String,
    val canInspect: Boolean = false,   // Admin: Einzeldaten abrufbar
)

/** Nur Admins: Datensätze hinter einer Statistik. [abdeckung]: Imker im Verband / davon mit Freigabe. */
data class LvbStatDetails(
    val spalten: List<String>, val zeilen: List<List<String>>, val hinweise: List<String>,
    val freigabe: String?, val imkerGesamt: Int, val mitFreigabe: Int,
)

/** Welche Datumseingabe eine Statistik braucht. */
enum class LvbDatum { ZEITRAUM, STICHTAG, KEINE }

enum class LvbDiagramm(val label: String) { BALKEN("Balken"), QUER("Querbalken"), LINIE("Linie"), KREIS("Kreis"), RING("Ring") }

/** [beschreibung]: fachliche Grundlage der Auswertung (Datenbasis, Zeitbezug, wer zählt). */
data class LvbStatTyp(
    val key: String, val label: String, val gruppe: String, val datum: LvbDatum, val diagramm: LvbDiagramm,
    val beschreibung: String = "",
)

/** Gilt für alle Auswertungen des Verbands. */
const val LVB_STAT_GRUNDSATZ =
    "Gezählt werden nur Nutzer, die diesem Landesverband zugeordnet sind. Auswertungen zu Völkern, " +
    "Ständen, Ernte, Varroa, Verlusten, Rassen und Schwärmen enthalten ausschließlich Imker, die der " +
    "jeweiligen Datennutzung in der App zugestimmt haben – die Zahlen sind daher eine Stichprobe der " +
    "App-Nutzer, keine Vollerhebung. Einzelne Imker werden nie namentlich ausgewiesen."

object LvbPortalRepository {
    private val BASE = "${SmhConfig.BASE_URL}/smh-app/lvb"

    /** Alle Statistiken der App, gruppiert wie im Menü. */
    val statTypen: List<LvbStatTyp> = listOf(
        LvbStatTyp("mitglieder", "App-Mitglieder", "Mitglieder", LvbDatum.ZEITRAUM, LvbDiagramm.BALKEN,
            "Anzahl verschiedener Nutzer, die sich im jeweiligen Monat mindestens einmal über die App angemeldet haben (aktive Nutzung, keine Neuregistrierungen). Grundlage ist das Anmeldeprotokoll. Ein Nutzer zählt pro Monat höchstens einmal; die Summe über mehrere Monate zählt wiederkehrende Nutzer daher mehrfach."),
        LvbStatTyp("website_mitglieder", "Website-Mitglieder", "Mitglieder", LvbDatum.ZEITRAUM, LvbDiagramm.BALKEN,
            "Wie „App-Mitglieder“, aber für Anmeldungen über die Website: verschiedene Nutzer mit mindestens einer Website-Anmeldung je Monat."),
        LvbStatTyp("nachwuchs", "Nachwuchsimker", "Mitglieder", LvbDatum.ZEITRAUM, LvbDiagramm.BALKEN,
            "Neu registrierte Imker-Konten (Nutzer und Händler) je Monat im gewählten Zeitraum, nach Registrierungsdatum. Funktionsträger-Konten (Vereine, Verbände) zählen nicht mit. Ein neues Konto ist nicht zwingend ein Jungimker – auch erfahrene Imker, die neu zur App kommen, zählen hier."),
        LvbStatTyp("voelker_stichtag", "Völker – Stichtag", "Völker", LvbDatum.STICHTAG, LvbDiagramm.BALKEN,
            "Bestand am Stichtag: Für jedes Volk gilt sein letzter Eintrag im Stockbuch bis einschließlich Stichtag; zählt, wenn dieser Eintrag den Status „aktiv“ hat. Ausgewiesen werden die Völker gesamt, die Zahl der beteiligten Imker (mit Freigabe „Völkerzahlen“) und der Durchschnitt Völker je Imker."),
        LvbStatTyp("voelker_klassen", "Völker – Größenklassen", "Völker", LvbDatum.KEINE, LvbDiagramm.QUER,
            "Imker gruppiert nach Betriebsgröße: Anzahl aktuell aktiver Völker je Imker (letzter Stockbuch-Eintrag je Volk mit Status „aktiv“), eingeteilt in Klassen von 0 bis 71+. Imker mit Freigabe, aber ohne aktive Völker, erscheinen in der Klasse „0“. Bezug ist immer der aktuelle Stand."),
        LvbStatTyp("voelker_jahresentwicklung", "Völker – Jahresentwicklung", "Völker", LvbDatum.KEINE, LvbDiagramm.BALKEN,
            "Summe der Völker je Jahresende der letzten fünf Jahre. Grundlage ist der monatliche Stand, der zum Dezember jeden Jahres festgehalten wird. Jahre ohne festgehaltenen Stand erscheinen als 0 – das bedeutet „keine Daten“, nicht „keine Völker“."),
        LvbStatTyp("staende_stichtag", "Stände – Stichtag", "Bienenstände", LvbDatum.STICHTAG, LvbDiagramm.BALKEN,
            "Bienenstände am Stichtag: verschiedene Stände, auf denen laut letztem Stockbuch-Eintrag bis zum Stichtag mindestens ein aktives Volk steht. Dazu die Zahl der beteiligten Imker (Freigabe „Standorte“) und der Durchschnitt Stände je Imker."),
        LvbStatTyp("staende_klassen", "Stände – Größenklassen", "Bienenstände", LvbDatum.KEINE, LvbDiagramm.QUER,
            "Imker gruppiert nach Anzahl ihrer Bienenstände mit aktuell aktiven Völkern (0, 1, 2, 3–5, 6–10, 11+). Bezug ist der aktuelle Stand; Imker mit Freigabe ohne aktive Stände zählen in „0“."),
        LvbStatTyp("staende_jahresentwicklung", "Stände – Jahresentwicklung", "Bienenstände", LvbDatum.KEINE, LvbDiagramm.BALKEN,
            "Summe der Bienenstände je Jahresende der letzten fünf Jahre, aus dem jeweils im Dezember festgehaltenen Monatsstand. Jahre ohne festgehaltenen Stand erscheinen als 0 (keine Daten)."),
        LvbStatTyp("imker", "Imker – Top 20 Völkerzahl", "Imker", LvbDatum.KEINE, LvbDiagramm.QUER,
            "Die 20 Imker mit den meisten Völkern, anonymisiert als „Imker 1“ bis „Imker 20“. Gezählt wird je Imker jedes Volk mit seinem letzten Stockbuch-Eintrag – unabhängig vom Status, aufgelöste Völker zählen daher mit. Nur Nutzer und Händler, keine Funktionskonten."),
        LvbStatTyp("rassen", "Rassenverteilung", "Imker", LvbDatum.KEINE, LvbDiagramm.RING,
            "Verteilung der Bienenrassen über alle Völker: je Volk die im letzten Stockbuch-Eintrag angegebene Rasse; ohne Angabe „Unbekannt“. Der Status des Volks wird nicht geprüft, aufgelöste Völker zählen mit. Freigabe „Rassenverteilung“ erforderlich."),
        LvbStatTyp("ernte", "Honigernte (je Imker)", "Ernte", LvbDatum.ZEITRAUM, LvbDiagramm.QUER,
            "Erntemenge in kg je Imker im gewählten Zeitraum (Summe aller Stockbuch-Einträge „Honigernte“). Imker werden anonym über die ersten zwei Ziffern ihrer Postleitzahl bezeichnet (z. B. „89xxx“), mehrere im selben Gebiet werden durchnummeriert. Freigabe „Erntemengen“ erforderlich."),
        LvbStatTyp("ernte_jahresvergleich", "Ernte – Jahresvergleich", "Ernte", LvbDatum.KEINE, LvbDiagramm.BALKEN,
            "Gesamte Erntemenge in kg je Kalenderjahr der letzten fünf Jahre aus den Stockbuch-Einträgen „Honigernte“ (Freigabe „Erntemengen“)."),
        LvbStatTyp("wasser", "Wassergehalte", "Ernte", LvbDatum.ZEITRAUM, LvbDiagramm.BALKEN,
            "Anzahl der Ernten im Zeitraum nach gemessenem Wassergehalt, in Klassen (≤ 15,0 % bis über 20 %). Nur Ernten mit eingetragenem Wassergehalt. Zur Einordnung: Die Honigverordnung erlaubt höchstens 20 %, der Deutsche Imkerbund für sein Echtheitszeichen höchstens 18 %."),
        LvbStatTyp("trachten", "Trachten & Honigsorten", "Ernte", LvbDatum.ZEITRAUM, LvbDiagramm.KREIS,
            "Ernten im Zeitraum nach Honigsorte. Die Sorte wird aus der Bemerkung zur Ernte abgeleitet (Stichwörter wie „Raps“, „Linde“, „Wald“, „Tanne“, „Akazie“, „Blüte“, „Heide“); passt kein Stichwort, zählt die Ernte als „Sonstiger“. Die Zuordnung ist damit nur so genau wie die Bemerkungen der Imker."),
        LvbStatTyp("varroa", "Varroabehandlungen", "Gesundheit", LvbDatum.ZEITRAUM, LvbDiagramm.KREIS,
            "Varroabehandlungen im Zeitraum nach eingesetztem Behandlungsmittel (Stockbuch-Einträge „Varroabehandlung“). Gezählt werden Einträge, nicht Völker – eine Behandlung mehrerer Völker kann mehrfach erscheinen. Ohne Mittelangabe „Unbekannt“."),
        LvbStatTyp("varroa_jahresvergleich", "Varroa – Jahresvergleich", "Gesundheit", LvbDatum.KEINE, LvbDiagramm.BALKEN,
            "Anzahl der Stockbuch-Einträge „Varroabehandlung“ je Kalenderjahr der letzten fünf Jahre (Freigabe „Varroa“)."),
        LvbStatTyp("winterverluste", "Winterverluste", "Gesundheit", LvbDatum.ZEITRAUM, LvbDiagramm.BALKEN,
            "Gemeldete Völkerverluste im Zeitraum nach angegebenem Verlustgrund, gezählt je Verlustmeldung (Freigabe „Völkerverluste“). Hinweis: Gibt es im gewählten Zeitraum keine Meldung, zeigt die Auswertung derzeit alle Meldungen ohne Zeitgrenze."),
        LvbStatTyp("winterverluste_jahresvergleich", "Verluste – Jahresvergleich", "Gesundheit", LvbDatum.KEINE, LvbDiagramm.BALKEN,
            "Anzahl gemeldeter Völkerverluste je Kalenderjahr der letzten fünf Jahre, nach Meldedatum (Freigabe „Völkerverluste“)."),
        LvbStatTyp("schwaerme", "Schwarmgeschehen", "Schwärme", LvbDatum.ZEITRAUM, LvbDiagramm.BALKEN,
            "Eingefangene Schwärme je Monat: Völker, die im Stockbuch als „gefangener Schwarm“ gekennzeichnet sind, nach Datum ihres letzten Eintrags (Freigabe „Schwarmgeschehen“). Hinweis: Gibt es im Zeitraum keine, zeigt die Auswertung derzeit alle Monate ohne Zeitgrenze."),
        LvbStatTyp("schwaerme_jahresvergleich", "Schwärme – Jahresvergleich", "Schwärme", LvbDatum.KEINE, LvbDiagramm.BALKEN,
            "Eingefangene Schwärme je Kalenderjahr der letzten fünf Jahre (Völker mit Kennzeichen „gefangener Schwarm“, nach Datum ihres letzten Stockbuch-Eintrags)."),
    )

    /** Landesverbände, für die der Nutzer berechtigt ist (Admins: alle). */
    suspend fun loadVerbaende(): List<LvbVerband> = try {
        val j = JSONObject(SmhApi.get("$BASE/list", timeoutMs = 10_000).body)
        val arr = j.optJSONArray("lvbs")
        if (!j.optBoolean("success") || arr == null) emptyList()
        else (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { LvbVerband(it.optInt("id"), it.optString("name")) } }
    } catch (_: Exception) { emptyList() }

    /** Statistik laden; Datumsangaben als „JJJJ-MM-TT“. Wirft bei Fehlern eine Exception mit Meldung. */
    suspend fun loadStatistik(type: String, von: String, bis: String, lvbAntragId: Int, stichtag: String = ""): LvbStatistik =
        parseStatistik(abfrage(type, von, bis, lvbAntragId, stichtag, details = false))

    /** Nur Admins: dieselbe Abfrage samt Einzeldaten. */
    suspend fun loadDetails(type: String, von: String, bis: String, lvbAntragId: Int, stichtag: String = ""): LvbStatDetails {
        val j = abfrage(type, von, bis, lvbAntragId, stichtag, details = true)
        val d = j.optJSONObject("details") ?: throw IllegalStateException("Einzeldaten nur für Admins.")
        fun strings(name: String) = d.optJSONArray(name).let { a -> (0 until (a?.length() ?: 0)).map { a!!.optString(it) } }
        val z = d.optJSONArray("zeilen")
        val ab = d.optJSONObject("abdeckung")
        return LvbStatDetails(
            spalten  = strings("spalten"),
            zeilen   = (0 until (z?.length() ?: 0)).map { i -> z!!.optJSONArray(i).let { r -> (0 until (r?.length() ?: 0)).map { r!!.optString(it) } } },
            hinweise = strings("hinweise"),
            freigabe = ab?.optString("freigabe"),
            imkerGesamt = ab?.optInt("imkerGesamt") ?: 0,
            mitFreigabe = ab?.optInt("mitFreigabe") ?: 0,
        )
    }

    private suspend fun abfrage(type: String, von: String, bis: String, lvbAntragId: Int, stichtag: String, details: Boolean): JSONObject {
        val fields = buildMap {
            put("type", type); put("von", von); put("bis", bis); put("lvbAntragId", lvbAntragId.toString())
            if (stichtag.isNotEmpty()) put("stichtag", stichtag)
            if (details) put("details", "1")
        }
        val r = SmhApi.postForm("$BASE/statistiken", fields, timeoutMs = 30_000)
        val j = try { JSONObject(r.body) } catch (_: Exception) { throw IllegalStateException("Server: ${r.body.take(200)}") }
        if (j.has("error")) throw IllegalStateException(j.optString("error"))
        return j
    }

    private fun parseStatistik(j: JSONObject): LvbStatistik {
        val la = j.optJSONArray("labels"); val va = j.optJSONArray("values")
        return LvbStatistik(
            labels = (0 until (la?.length() ?: 0)).map { la!!.optString(it) },
            values = (0 until (va?.length() ?: 0)).map { va!!.optDouble(it) },
            total  = j.optDouble("total"),
            unit   = j.optString("unit"),
            canInspect = j.optBoolean("canInspect"),
        )
    }

    /** Karte aller Bienenstände (HTML-Seite des Servers). */
    fun karteUrl(): String = "$BASE/karte"
}
