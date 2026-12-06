package de.sags_mit_honig.shared.verein

import io.ktor.http.encodeURLParameter
import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi

// ---------------------------------------------------------------------------
// Daten des Vereinsportals (Web-Dashboard) – nicht-blockierend über SmhApi, damit
// sie auch im Browser laufen. Gleiche Server-Endpunkte wie die Vereinsbildschirme der App.
// ---------------------------------------------------------------------------

data class PortalChat(
    val id: Int,
    val type: String,             // group | custom_group | direct
    val title: String,
    val lastMessage: String,
    val lastSenderName: String,
    val lastMessageAt: String,    // „JJJJ-MM-TT HH:MM:SS“
    val unreadCount: Int,
    val isSystemChat: Boolean,
    val otherUserId: Int = 0,     // nur bei Direktchats
    val pictureUrl: String? = null, // Profilbild (Direktchat) bzw. Gruppenbild; 404, wenn keins
) {
    val isMainGroup: Boolean get() = type == "group"
}

data class PortalDatei(val id: Int, val name: String, val sizeBytes: Long, val createdAt: String, val uploadedBy: String,
                       val canDelete: Boolean = false)
data class PortalOrdner(val id: Int, val name: String, val dateiCount: Int)
data class PortalDateien(
    val dateien: List<PortalDatei>, val ordner: List<PortalOrdner>,
    val canUpload: Boolean, val canCreateFolder: Boolean,
)

data class PortalTermin(
    val id: Int, val titel: String, val datum: String,  // „JJJJ-MM-TT“
    val vonUhrzeit: String?, val bisUhrzeit: String?, val ort: String,
    val bisDatum: String? = null,          // null = eintägig
    val beschreibung: String = "", val ortAdresse: String = "",
    val erstelltVon: String = "", val entwurf: Boolean = false,
    val zusagen: Int = 0, val absagen: Int = 0, val vielleicht: Int = 0,
    val anhaenge: List<String> = emptyList(),
) {
    /** Letzter Tag des Termins (bei eintägigen der Starttag). */
    val endDatum: String get() = bisDatum?.takeIf { it > datum } ?: datum
}

data class PortalKalender(val termine: List<PortalTermin>, val canCreate: Boolean)
data class PortalGeraet(val id: Int, val name: String)

data class PortalReservierung(val geraet: String, val userName: String, val von: String, val bis: String)

data class PortalUmfrage(
    val id: Int, val title: String, val question: String, val responseCount: Int,
    val createdAt: String, val lastVoteAt: String?,
    val creatorName: String = "", val canDelete: Boolean = false,
)

data class PortalUmfrageOption(val id: Int, val text: String, val voteCount: Int, val isMyVote: Boolean)
data class PortalUmfrageDetail(
    val id: Int, val title: String, val question: String, val allowMultiple: Boolean, val createdAt: String,
    val options: List<PortalUmfrageOption>, val totalVoters: Int, val hasVoted: Boolean,
)
/** Stimmübersicht: Option → Namen der Abstimmenden. */
data class PortalUmfrageVoters(val optionText: String, val voters: List<String>)

data class PortalMitglied(val userId: Int, val name: String, val email: String, val status: String, val createdAt: String)
data class PortalMitglieder(val members: List<PortalMitglied>, val pendingCount: Int)

/** Eintrag im vereinsübergreifenden Adressbuch (Nutzer mit Kontaktfreigabe). */
data class PortalKontakt(val userId: Int, val name: String, val imkerverein: String)
/** [kontakte] null = Adressbuch nicht verfügbar ([fehler] sagt warum). */
data class PortalAdressbuch(val kontakte: List<PortalKontakt>?, val fehler: String? = null)

object VereinPortalRepository {
    private val BASE = "${SmhConfig.BASE_URL}/smh-app/verein"

    private suspend fun json(url: String): JSONObject? = try {
        SmhApi.getText(url)?.takeIf { it.trimStart().startsWith("{") }?.let { JSONObject(it) }
    } catch (_: Exception) { null }

    private fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name).ifBlank { null }

    private inline fun <T> JSONArray?.mapObjects(block: (JSONObject) -> T): List<T> =
        (0 until (this?.length() ?: 0)).mapNotNull { i -> this!!.optJSONObject(i)?.let(block) }

    /** Chats: Hauptgruppe zuerst, dann ungelesene, dann neueste (wie in der App). */
    suspend fun loadChats(): List<PortalChat> {
        val j = json(BASE + "/chat") ?: return emptyList()
        return j.optJSONArray("chats").mapObjects {
            PortalChat(
                id             = it.optInt("id"),
                type           = it.optString("type"),
                title          = it.optString("title"),
                lastMessage    = it.optString("lastMessage"),
                lastSenderName = it.optString("lastSenderName"),
                lastMessageAt  = it.optString("lastMessageAt"),
                unreadCount    = it.optInt("unreadCount"),
                isSystemChat   = it.optBoolean("isSystemChat"),
                otherUserId    = it.optInt("otherUserId"),
                pictureUrl     = when {
                    it.optString("type") == "direct" && it.optInt("otherUserId") > 0 ->
                        "${SmhConfig.BASE_URL}/smh-app/profilePicture?userId=${it.optInt("otherUserId")}"
                    else -> it.str("pictureUrl")?.let { raw -> SmhConfig.BASE_URL + raw.removePrefix("/index.php") }
                },
            )
        }.sortedWith(
            compareByDescending<PortalChat> { it.isMainGroup }
                .thenByDescending { it.unreadCount > 0 }
                .thenByDescending { it.lastMessageAt }
        )
    }

    /** [type]: „gemeinsam“ oder „vorstand“; [ordnerId] null = oberste Ebene (mit Ordnerliste). */
    suspend fun loadDateien(type: String, ordnerId: Int? = null): PortalDateien {
        val url = "$BASE/dateien?type=$type" + (ordnerId?.let { "&ordnerId=$it" } ?: "")
        val j = json(url) ?: return PortalDateien(emptyList(), emptyList(), false, false)
        return PortalDateien(
            dateien = j.optJSONArray("dateien").mapObjects {
                PortalDatei(it.optInt("id"), it.optString("name"), it.optLong("sizeBytes"),
                    it.optString("createdAt"), it.optString("uploadedBy").trim(), it.optBoolean("canDelete"))
            },
            ordner = j.optJSONArray("ordner").mapObjects { PortalOrdner(it.optInt("id"), it.optString("name"), it.optInt("dateiCount")) },
            canUpload       = j.optBoolean("canUpload"),
            canCreateFolder = j.optBoolean("canCreateFolder"),
        )
    }

    /** Datei löschen (der Server protokolliert das); liefert null bei Erfolg, sonst den Fehlertext. */
    suspend fun deleteDatei(id: Int): String? = try {
        val body = JSONObject().put("action", "delete").put("dateiId", id)
        val j = JSONObject(SmhApi.postJson("$BASE/dateien", body.toString(), timeoutMs = 12_000).body)
        if (j.optBoolean("success")) null else j.str("error") ?: "Datei konnte nicht gelöscht werden"
    } catch (_: Exception) { "Keine Verbindung zum Server" }

    /** Neuer Ordner; liefert null bei Erfolg, sonst den Fehlertext. */
    suspend fun createOrdner(type: String, name: String): String? = try {
        val body = JSONObject().put("action", "createFolder").put("type", type).put("name", name)
        val j = JSONObject(SmhApi.postJson("$BASE/dateien", body.toString(), timeoutMs = 12_000).body)
        if (j.optBoolean("success")) null else j.str("error") ?: "Ordner konnte nicht angelegt werden"
    } catch (_: Exception) { "Keine Verbindung zum Server" }

    /** Lädt eine Datei in den Bereich [type] („gemeinsam“/„vorstand“) hoch; true bei Erfolg. */
    suspend fun uploadDatei(type: String, fileName: String, bytes: ByteArray, ordnerId: Int? = null): Boolean = try {
        val resp = SmhApi.postMultipart(
            url       = "$BASE/dateien",
            fields    = buildMap { put("type", type); ordnerId?.let { put("ordnerId", it.toString()) } },
            fileField = "file",
            fileName  = fileName.ifBlank { "datei" },
            mimeType  = "application/octet-stream",
            fileBytes = bytes,
            timeoutMs = 60_000,
        )
        JSONObject(resp.body).optBoolean("success", false)
    } catch (_: Exception) { false }

    /** Mitglieder eines Gruppenchats (Name, ist Ersteller); null = nicht verfügbar. */
    suspend fun loadChatMitglieder(chatId: Int): List<Pair<String, Boolean>>? {
        val j = json("$BASE/chat/group/members?chatId=$chatId")?.takeIf { it.optBoolean("success") } ?: return null
        return j.optJSONArray("members").mapObjects { it.optString("name") to it.optBoolean("isCreator") }
    }

    /** Anhang an einen Chat hochladen (Dateien sind wie in der App nicht Ende-zu-Ende verschlüsselt). */
    suspend fun uploadChatDatei(chatId: Int, fileName: String, bytes: ByteArray): Boolean = try {
        val resp = SmhApi.postMultipart(
            url       = "$BASE/chat/upload",
            fields    = mapOf("chatId" to chatId.toString()),
            fileField = "file",
            fileName  = fileName.ifBlank { "datei" },
            mimeType  = "application/octet-stream",
            fileBytes = bytes,
            timeoutMs = 60_000,
        )
        JSONObject(resp.body).optBoolean("success", false)
    } catch (_: Exception) { false }

    /** Adresse eines Chat-Anhangs. */
    fun chatDateiUrl(messageId: Int): String = "$BASE/chat/file?messageId=$messageId"

    /** Adresse zum Öffnen/Herunterladen einer Vereinsdatei. */
    fun dateiUrl(id: Int): String = "$BASE/dateien/serve?id=$id"

    suspend fun loadTermine(year: Int, month: Int): PortalKalender {
        val j = json("$BASE/kalender?year=$year&month=$month") ?: return PortalKalender(emptyList(), false)
        return PortalKalender(
            termine = j.optJSONArray("events").mapObjects {
                PortalTermin(it.optInt("id"), it.optString("titel"), it.optString("vonDatum"),
                    it.str("vonUhrzeit"), it.str("bisUhrzeit"), it.optString("ortName"),
                    bisDatum = it.str("bisDatum"), beschreibung = it.optString("beschreibung"),
                    ortAdresse = it.optString("ortAdresse"), erstelltVon = it.optString("createdByName"),
                    entwurf = it.optString("status") == "draft",
                    zusagen = it.optInt("rsvpJa"), absagen = it.optInt("rsvpNein"), vielleicht = it.optInt("rsvpVielleicht"),
                    anhaenge = it.optJSONArray("anhaenge").let { a -> (0 until (a?.length() ?: 0)).mapNotNull { i -> a?.opt(i)?.toString() } },
                )
            },
            canCreate = j.optBoolean("canCreate"),
        )
    }

    /** Neuer Termin (veröffentlicht); [datum] „JJJJ-MM-TT“. Liefert null bei Erfolg, sonst den Fehlertext. */
    suspend fun createTermin(
        titel: String, beschreibung: String, datum: String,
        vonUhrzeit: String?, bisUhrzeit: String?, ort: String,
    ): String? = try {
        val body = JSONObject().put("titel", titel).put("beschreibung", beschreibung)
            .put("vonDatum", datum).put("status", "live")
        vonUhrzeit?.let { body.put("vonUhrzeit", it) }
        bisUhrzeit?.let { body.put("bisUhrzeit", it) }
        if (ort.isNotBlank()) body.put("ortName", ort)
        val j = JSONObject(SmhApi.postJson("$BASE/kalender", body.toString(), timeoutMs = 15_000).body)
        if (j.optBoolean("success")) null else j.str("error") ?: "Termin konnte nicht angelegt werden"
    } catch (e: Exception) { "Keine Verbindung zum Server" }

    suspend fun loadGeraete(): List<PortalGeraet> =
        json("$BASE/geraete")?.optJSONArray("geraete").mapObjects { PortalGeraet(it.optInt("id"), it.optString("name")) }

    /** Gerät reservieren; Datumsangaben „JJJJ-MM-TT“. Liefert null bei Erfolg, sonst den Fehlertext. */
    suspend fun reservieren(geraetId: Int, von: String, bis: String, notiz: String): String? = try {
        val body = JSONObject().put("geraetId", geraetId).put("vonDatum", von).put("bisDatum", bis).put("notiz", notiz)
        val j = JSONObject(SmhApi.postJson("$BASE/geraete/reservierungen", body.toString(), timeoutMs = 15_000).body)
        if (j.optBoolean("success")) null else j.str("error") ?: "Reservierung fehlgeschlagen"
    } catch (e: Exception) { "Keine Verbindung zum Server" }

    /** Alle Gerätereservierungen des Vereins (über alle Geräte). */
    suspend fun loadReservierungen(): List<PortalReservierung> {
        val geraete = json("$BASE/geraete")?.optJSONArray("geraete").mapObjects { it.optInt("id") to it.optString("name") }
        return geraete.flatMap { (id, name) ->
            json("$BASE/geraete/reservierungen?geraetId=$id")?.optJSONArray("reservierungen").mapObjects {
                PortalReservierung(name, it.optString("userName"), it.optString("von"), it.optString("bis"))
            }
        }
    }

    suspend fun loadUmfragen(): List<PortalUmfrage> {
        val j = json("$BASE/umfragen") ?: return emptyList()
        return j.optJSONArray("umfragen").mapObjects {
            PortalUmfrage(it.optInt("id"), it.optString("title"), it.optString("question"),
                it.optInt("responseCount"), it.optString("createdAt"), it.str("lastVoteAt"),
                it.optString("creatorName"), it.optBoolean("canDelete"))
        }
    }

    suspend fun loadUmfrageDetail(id: Int): PortalUmfrageDetail? {
        val j = json("$BASE/umfragen/detail?id=$id")?.takeIf { it.optBoolean("success") } ?: return null
        return PortalUmfrageDetail(
            id = j.optInt("id"), title = j.optString("title"), question = j.optString("question"),
            allowMultiple = j.optBoolean("allowMultiple"), createdAt = j.optString("createdAt"),
            options = j.optJSONArray("options").mapObjects {
                PortalUmfrageOption(it.optInt("id"), it.optString("optionText"), it.optInt("voteCount"), it.optBoolean("isMyVote"))
            },
            totalVoters = j.optInt("totalVoters"), hasVoted = j.optBoolean("hasVoted"),
        )
    }

    suspend fun abstimmen(umfrageId: Int, optionIds: List<Int>): Boolean = try {
        val body = JSONObject().put("umfrageId", umfrageId).put("optionIds", JSONArray(optionIds))
        JSONObject(SmhApi.postJson("$BASE/umfragen/vote", body.toString(), timeoutMs = 12_000).body).optBoolean("success")
    } catch (_: Exception) { false }

    /** Neue Umfrage; liefert null bei Erfolg, sonst den Fehlertext. */
    suspend fun createUmfrage(title: String, question: String, options: List<String>, allowMultiple: Boolean): String? = try {
        val body = JSONObject().put("title", title).put("question", question)
            .put("options", JSONArray(options)).put("allowMultiple", allowMultiple)
        val j = JSONObject(SmhApi.postJson("$BASE/umfragen", body.toString(), timeoutMs = 12_000).body)
        if (j.optBoolean("success")) null else j.str("error") ?: "Umfrage konnte nicht angelegt werden"
    } catch (_: Exception) { "Keine Verbindung zum Server" }

    suspend fun deleteUmfrage(umfrageId: Int): Boolean = try {
        JSONObject(SmhApi.postJson("$BASE/umfragen/delete", JSONObject().put("umfrageId", umfrageId).toString()).body)
            .optBoolean("success")
    } catch (_: Exception) { false }

    suspend fun loadUmfrageVoters(umfrageId: Int): List<PortalUmfrageVoters>? {
        val j = json("$BASE/umfragen/voters?id=$umfrageId")?.takeIf { it.optBoolean("success") } ?: return null
        return j.optJSONArray("options").mapObjects { o ->
            PortalUmfrageVoters(o.optString("optionText"), o.optJSONArray("voters").mapObjects { it.optString("name") })
        }
    }

    /** Druckbare Stimmübersicht (HTML) – öffnet sich im Browser, dort drucken. */
    fun umfrageDruckUrl(umfrageId: Int): String = "$BASE/umfragen/voters?id=$umfrageId&format=html"

    /** Mitglieder ohne das Vereinskonto selbst (id -1). */
    suspend fun loadMitglieder(): PortalMitglieder {
        val j = json("$BASE/mitglieder") ?: return PortalMitglieder(emptyList(), 0)
        val members = j.optJSONArray("members").mapObjects {
            if (it.optInt("id") < 0) null
            else PortalMitglied(it.optInt("userId"), it.optString("name"), it.optString("email"),
                it.optString("status"), it.optString("createdAt"))
        }.filterNotNull()
        return PortalMitglieder(members, j.optJSONArray("pending")?.length() ?: 0)
    }

    // ── Neue Chats ──────────────────────────────────────────────────────────

    /** Direktchat mit [otherUserId] öffnen oder anlegen; liefert die Chat-ID. */
    suspend fun startDirectChat(otherUserId: Int): Int? = try {
        val r = SmhApi.postJson("$BASE/chat/new", JSONObject().put("otherUserId", otherUserId).toString(), timeoutMs = 12_000)
        JSONObject(r.body).let { if (it.optBoolean("success")) it.optInt("chatId").takeIf { id -> id > 0 } else null }
    } catch (_: Exception) { null }

    /** Eigene Gruppe mit den gewählten Mitgliedern anlegen; liefert die Chat-ID. */
    suspend fun createGroup(name: String, memberUserIds: List<Int>): Int? = try {
        val body = JSONObject().put("name", name).put("memberUserIds", JSONArray().also { a -> memberUserIds.forEach { a.put(it) } })
        val r = SmhApi.postJson("$BASE/chat/group/new", body.toString(), timeoutMs = 12_000)
        JSONObject(r.body).let { if (it.optBoolean("success")) it.optInt("chatId").takeIf { id -> id > 0 } else null }
    } catch (_: Exception) { null }

    /** Adressbuch (nur mit Vereinsfunktion), optional nach [suche] gefiltert. */
    suspend fun loadAdressbuch(suche: String = ""): PortalAdressbuch = try {
        val q = suche.trim().let { if (it.isEmpty()) "" else "?q=" + it.encodeURLParameter() }
        val r = SmhApi.get("${SmhConfig.BASE_URL}/smh-app/user/adressbuch$q", timeoutMs = 10_000)
        val j = if (r.code == 403) null else JSONObject(r.body)
        when {
            j == null -> PortalAdressbuch(null, "Adressbuch nicht verfügbar.")
            !j.isNull("error") -> PortalAdressbuch(null,
                j.optString("error").let { if (it.contains("Vereinsfunktion")) "Adressbuch nicht verfügbar." else it })
            else -> PortalAdressbuch(j.optJSONArray("entries").mapObjects {
                PortalKontakt(it.optInt("userId"), it.optString("name").trim(), it.optString("imkerverein"))
            })
        }
    } catch (_: Exception) { PortalAdressbuch(null, "Keine Verbindung zum Server") }

    /** Einladung per E-Mail; liefert null bei Erfolg, sonst den Fehlertext. */
    suspend fun einladen(email: String): String? = try {
        val r = SmhApi.postJson("$BASE/einladen", JSONObject().put("email", email).toString(), timeoutMs = 15_000)
        val j = JSONObject(r.body)
        if (j.optBoolean("success")) null else j.str("error") ?: "Einladung fehlgeschlagen"
    } catch (e: Exception) { "Keine Verbindung zum Server" }
}
