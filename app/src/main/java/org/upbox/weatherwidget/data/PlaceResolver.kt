// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Location name fields read from one Breezy Weather `locations` cursor row. */
data class BreezyPlaceNames(
    val customName: String? = null,
    val city: String? = null,
    val district: String? = null,
    val admin4: String? = null,
    val admin3: String? = null,
    val admin2: String? = null,
    val admin1: String? = null,
    val country: String? = null,
)

/**
 * Deterministic, pure-Kotlin place resolution shared by providers and caches.
 *
 * Resolution order: Breezy custom name, city, district, admin4, admin3,
 * admin2, admin1, country; nearby previous cached place; nearby configured
 * app place; formatted coordinates. Placeholder names such as "Breezy
 * Weather", "Manual", blank names and raw coordinates are never accepted as
 * place names.
 */
object PlaceResolver {
    const val NEARBY_RADIUS_KM = 10.0
    private const val EARTH_RADIUS_KM = 6371.0

    fun resolve(
        lat: Double,
        lon: Double,
        names: BreezyPlaceNames = BreezyPlaceNames(),
        cachedPlace: Place? = null,
        configuredPlace: Place? = null,
    ): Place {
        val adminArea = firstValidName(
            names.admin1,
            names.admin2,
            names.admin3,
            names.admin4,
        )
        val country = firstValidName(names.country)
        val name = firstValidName(
            names.customName,
            names.city,
            names.district,
            names.admin4,
            names.admin3,
            names.admin2,
            names.admin1,
            names.country,
        )
            ?: nearbyValidName(cachedPlace, lat, lon)
            ?: nearbyValidName(configuredPlace, lat, lon)
            ?: PlaceDisplay.coordinates(lat, lon)
        return Place(
            name = name,
            lat = lat,
            lon = lon,
            adminArea = adminArea,
            country = country,
        )
    }

    /** Replaces legacy or placeholder names with two-decimal coordinates. */
    fun sanitizePlace(place: Place): Place {
        val name = PlaceDisplay.displayName(place.name, place.lat, place.lon)
        return if (name == place.name) place else place.copy(name = name)
    }

    fun sanitizeSnapshot(snapshot: WeatherSnapshot): WeatherSnapshot {
        val place = sanitizePlace(snapshot.place)
        return if (place == snapshot.place) snapshot else snapshot.copy(place = place)
    }

    /**
     * True for a real position. Breezy lists a place at exactly 0/0 until it has found
     * the phone. This is the only place for that rule: [BreezyProviderAccess] applies it
     * to Breezy's list and [SharedPrefsWeatherSettings] to the remembered Breezy place.
     */
    fun isLocated(lat: Double, lon: Double): Boolean =
        lat in -90.0..90.0 && lon in -180.0..180.0 && (lat != 0.0 || lon != 0.0)

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = radians(lat2 - lat1)
        val dLon = radians(lon2 - lon1)
        val a = sin(dLat / 2.0).pow(2) +
            cos(radians(lat1)) * cos(radians(lat2)) * sin(dLon / 2.0).pow(2)
        return 2.0 * EARTH_RADIUS_KM * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    private fun nearbyValidName(place: Place?, lat: Double, lon: Double): String? {
        if (place == null) return null
        val name = place.name.trim()
        if (!PlaceDisplay.isValidName(name)) return null
        val distance = distanceKm(lat, lon, place.lat, place.lon)
        if (!distance.isFinite() || distance > NEARBY_RADIUS_KM) return null
        return name
    }

    private fun firstValidName(vararg candidates: String?): String? {
        return candidates.firstOrNull { PlaceDisplay.isValidName(it) }?.trim()
    }

    private fun radians(degrees: Double): Double = degrees * PI / 180.0
}
