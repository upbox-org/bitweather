// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.Serializable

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
)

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
