// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.upbox.weatherwidget.data.Condition

class WeatherIconsTest {

    private val dayIcons = mapOf(
        Condition.CLEAR to R.drawable.ic_weather_clear_day,
        Condition.PARTLY_CLOUDY to R.drawable.ic_weather_partly_cloudy_day,
        Condition.CLOUDY to R.drawable.ic_weather_cloudy_day,
        Condition.FOG to R.drawable.ic_weather_fog_day,
        Condition.DRIZZLE to R.drawable.ic_weather_drizzle_day,
        Condition.RAIN to R.drawable.ic_weather_rain_day,
        Condition.HEAVY_RAIN to R.drawable.ic_weather_heavy_rain_day,
        Condition.SNOW to R.drawable.ic_weather_snow_day,
        Condition.SLEET to R.drawable.ic_weather_sleet_day,
        Condition.HAIL to R.drawable.ic_weather_hail_day,
        Condition.THUNDER to R.drawable.ic_weather_thunder_day,
        Condition.WIND to R.drawable.ic_weather_wind_day,
        Condition.UNKNOWN to R.drawable.ic_weather_unknown_day,
    )

    @Test
    fun `every condition has a day icon`() {
        assertEquals(Condition.entries.size, dayIcons.size)
        Condition.entries.forEach { condition ->
            assertEquals(dayIcons.getValue(condition), WeatherIcons.daily(condition))
            assertEquals(dayIcons.getValue(condition), WeatherIcons.current(condition, isDay = true))
        }
    }

    @Test
    fun `only clear and partly cloudy have night current variants`() {
        Condition.entries.forEach { condition ->
            if (condition == Condition.CLEAR) {
                assertEquals(
                    R.drawable.ic_weather_clear_night,
                    WeatherIcons.current(condition, isDay = false),
                )
                assertNotEquals(
                    WeatherIcons.daily(condition),
                    WeatherIcons.current(condition, isDay = false),
                )
            } else if (condition == Condition.PARTLY_CLOUDY) {
                assertEquals(
                    R.drawable.ic_weather_partly_cloudy_night,
                    WeatherIcons.current(condition, isDay = false),
                )
            } else {
                assertEquals(
                    dayIcons.getValue(condition),
                    WeatherIcons.current(condition, isDay = false),
                )
            }
        }
    }
}
