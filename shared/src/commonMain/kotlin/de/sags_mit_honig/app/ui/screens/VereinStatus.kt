package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.app.utils.VereinInfo
import de.sags_mit_honig.shared.SmhConfig
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi

/**
 * Ruft /verein/mein-status ab und setzt Mitgliedschaft, Vereinszugang, Vereinsname und
 * Vorstandsstatus in [UserSessionState] (Android, iOS und Web).
 */
suspend fun refreshVereinStatus() {
    try {
        val raw = SmhApi.getText("${SmhConfig.BASE_URL}/smh-app/verein/mein-status") ?: return
        if (!raw.trimStart().startsWith("{")) return
        val json = JSONObject(raw)
        // isVereinsMitglied: true wenn mindestens ein active-Beitritt vorhanden
        val beitrittMap = json.optJSONObject("beitrittMap")
        val hasActive = beitrittMap?.keys()?.asSequence()
            ?.any { beitrittMap.optString(it) == "active" } == true
        UserSessionState.isVereinsMitglied = hasActive
        val vName = json.optString("vereinName", "")
        val vId   = json.optInt("vereinAntragId", 0)
        if (vName.isNotBlank()) UserSessionState.vereinName     = vName
        if (vId > 0)            UserSessionState.vereinAntragId = vId
        UserSessionState.vereinKommunikation = json.optBoolean("vereinKommunikation", false)
        UserSessionState.isVorstand          = json.optBoolean("isVorstand", false)
        if (json.has("hasVereinsZugang")) {
            UserSessionState.hasVereinsZugang = json.optBoolean("hasVereinsZugang", false)
        }
        val arr = json.optJSONArray("alleVereine")
        if (arr != null) {
            UserSessionState.alleVereine = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                VereinInfo(
                    id            = o.optInt("id"),
                    name          = o.optString("name"),
                    kommunikation = o.optBoolean("kommunikation"),
                )
            }
        }
    } catch (_: Exception) {}
}
