// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.Condition

/**
 * Maps weather conditions to the placeholder drawables in drawable-nodpi.
 *
 * Forecast icons must always use the day variant; only the current-condition
 * icon may use a night variant, and only for CLEAR and PARTLY_CLOUDY.
 * Replacement instructions: docs/ICONS.md.
 */
object WeatherIcons {

    fun current(condition: Condition, isDay: Boolean): Int {
        if (!isDay) {
            when (condition) {
                Condition.CLEAR -> return R.drawable.ic_weather_clear_night
                Condition.PARTLY_CLOUDY -> return R.drawable.ic_weather_partly_cloudy_night
                else -> Unit
            }
        }
        return day(condition)
    }

    /** Forecast icons always use the day variant, even at night. */
    fun daily(condition: Condition): Int = day(condition)

    private fun day(condition: Condition): Int = when (condition) {
        Condition.CLEAR -> R.drawable.ic_weather_clear_day
        Condition.PARTLY_CLOUDY -> R.drawable.ic_weather_partly_cloudy_day
        Condition.CLOUDY -> R.drawable.ic_weather_cloudy_day
        Condition.FOG -> R.drawable.ic_weather_fog_day
        Condition.DRIZZLE -> R.drawable.ic_weather_drizzle_day
        Condition.RAIN -> R.drawable.ic_weather_rain_day
        Condition.HEAVY_RAIN -> R.drawable.ic_weather_heavy_rain_day
        Condition.SNOW -> R.drawable.ic_weather_snow_day
        Condition.SLEET -> R.drawable.ic_weather_sleet_day
        Condition.HAIL -> R.drawable.ic_weather_hail_day
        Condition.THUNDER -> R.drawable.ic_weather_thunder_day
        Condition.WIND -> R.drawable.ic_weather_wind_day
        Condition.UNKNOWN -> R.drawable.ic_weather_unknown_day
    }
}
