// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.Serializable
import java.util.Locale

/** bitweather's own weather condition vocabulary, independent of providers. */
@Serializable
enum class Condition {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    FOG,
    DRIZZLE,
    RAIN,
    HEAVY_RAIN,
    SNOW,
    SLEET,
    HAIL,
    THUNDER,
    WIND,
    UNKNOWN,
}

@Serializable
data class Place(
    val name: String,
    val lat: Double,
    val lon: Double,
    val adminArea: String? = null,
    val country: String? = null,
)

/** Human-readable place naming with a coordinate fallback (never placeholders or "Manual"). */
object PlaceDisplay {
    const val LEGACY_MANUAL_NAME = "Manual"
    const val LEGACY_BREEZY_NAME = "Breezy Weather"
    private val RAW_COORDINATES = Regex("""^-?\d+(?:\.\d+)?\s*,\s*-?\d+(?:\.\d+)?$""")

    fun isValidName(name: String?): Boolean {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        if (trimmed.equals(LEGACY_MANUAL_NAME, ignoreCase = true)) return false
        if (trimmed.equals(LEGACY_BREEZY_NAME, ignoreCase = true)) return false
        if (RAW_COORDINATES.matches(trimmed)) return false
        return true
    }

    fun displayName(name: String?, lat: Double, lon: Double): String {
        val trimmed = name?.trim().orEmpty()
        if (isValidName(trimmed)) return trimmed
        return coordinates(lat, lon)
    }

    fun displayName(place: Place): String = displayName(place.name, place.lat, place.lon)

    fun coordinates(lat: Double, lon: Double): String {
        return String.format(Locale.US, "%.2f, %.2f", lat, lon)
    }
}

@Serializable
data class Current(
    val tempC: Double,
    val condition: Condition,
    val isDay: Boolean,
    /** Apparent temperature ("feels like") in Celsius; omitted when unknown. */
    val feelsLikeC: Double? = null,
    /** Relative humidity in percent (0..100). */
    val humidity: Double? = null,
    /** Wind speed in km/h. */
    val windSpeedKmh: Double? = null,
    /** Direction the wind comes FROM, in degrees (0..360). */
    val windDirDeg: Double? = null,
    /** Sea-level pressure in hPa. */
    val pressureHpa: Double? = null,
    /** UV index. */
    val uv: Double? = null,
)

@Serializable
data class Daily(
    val date: String,
    val maxC: Double,
    val minC: Double,
    val condition: Condition,
)

@Serializable
enum class WeatherSource {
    BREEZY,
    OPEN_METEO,
}

@Serializable
data class WeatherSnapshot(
    val place: Place,
    val current: Current,
    val daily: List<Daily>,
    val updatedAt: Long,
    val source: WeatherSource,
    /** Next-12-hour precipitation window; omitted/absent when the source has no hourly precipitation. */
    val precip: PrecipWindow? = null,
)
