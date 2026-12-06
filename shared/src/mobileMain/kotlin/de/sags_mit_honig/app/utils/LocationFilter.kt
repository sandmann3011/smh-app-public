package de.sags_mit_honig.app.utils

import io.ktor.http.encodeURLParameter

data class LocationFilter(
    val plz: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val radiusKm: Int = 25,
) {
    val isActive: Boolean get() = plz.isNotEmpty() || (lat != null && lng != null)

    fun toQueryParams(): String {
        if (!isActive) return ""
        return buildString {
            append("?radiusKm=$radiusKm")
            if (lat != null && lng != null) {
                append("&userLat=$lat&userLng=$lng")
            } else if (plz.isNotEmpty()) {
                append("&userPlz=${plz.encodeURLParameter()}")
            }
        }
    }
}
