package de.sags_mit_honig.app.utils

import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLParameter
import kotlin.math.*

/** PLZ → (Breite, Länge) über OpenStreetMap Nominatim; null bei Fehler/unbekannt. */
suspend fun geocodePlzToCoords(plz: String): Pair<Double, Double>? =
    try {
        val url = "https://nominatim.openstreetmap.org/search?postalcode=${plz.encodeURLParameter()}&country=DE&format=json&limit=1"
        val body = SmhHttp.detached { SmhHttp.client.get(url) {
            header(HttpHeaders.UserAgent, "sags-mit-honig.de app")
        } }.bodyAsText()
        val arr = JSONArray(body)
        if (arr.length() == 0) null
        else arr.getJSONObject(0).let { Pair(it.getDouble("lat"), it.getDouble("lon")) }
    } catch (_: Exception) { null }

private fun toRadians(deg: Double) = deg * PI / 180.0

fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val R = 6371.0
    val dLat = toRadians(lat2 - lat1)
    val dLng = toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) + cos(toRadians(lat1)) * cos(toRadians(lat2)) * sin(dLng / 2).pow(2)
    return R * 2 * atan2(sqrt(a), sqrt(1 - a))
}
