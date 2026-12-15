// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/** Maps Breezy Weather weather-code ids to bitweather conditions. */
object BreezyMapping {

    fun condition(code: String?): Condition {
        return when (code?.trim()?.lowercase()) {
            "clear" -> Condition.CLEAR
            "partly_cloudy" -> Condition.PARTLY_CLOUDY
            "cloudy" -> Condition.CLOUDY
            "fog" -> Condition.FOG
            "haze" -> Condition.FOG
            "rain" -> Condition.RAIN
            "snow" -> Condition.SNOW
            "sleet" -> Condition.SLEET
            "hail" -> Condition.HAIL
            "thunder", "thunderstorm" -> Condition.THUNDER
            "wind" -> Condition.WIND
            else -> Condition.UNKNOWN
        }
    }
}
