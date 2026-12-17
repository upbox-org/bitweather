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

/** Human-readable place naming with a coordinate fallback (never "Manual"). */
object PlaceDisplay {
    const val LEGACY_MANUAL_NAME = "Manual"

    fun displayName(name: String?, lat: Double, lon: Double): String {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isNotEmpty() && !trimmed.equals(LEGACY_MANUAL_NAME, ignoreCase = true)) {
            return trimmed
        }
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
)
