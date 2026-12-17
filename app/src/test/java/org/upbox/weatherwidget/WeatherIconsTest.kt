// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.upbox.weatherwidget.data.Condition

class WeatherIconsTest {

    @Test
    fun `every condition has a day icon file`() {
        Condition.entries.forEach { condition ->
            assertEquals("weather/${condition.name}_day.png", WeatherIcons.dailyFile(condition))
            assertEquals(
                "weather/${condition.name}_day.png",
                WeatherIcons.currentFile(condition, isDay = true),
            )
        }
    }

    @Test
    fun `only clear and partly cloudy use the night file for current conditions`() {
        Condition.entries.forEach { condition ->
            if (condition == Condition.CLEAR || condition == Condition.PARTLY_CLOUDY) {
                assertEquals(
                    "weather/${condition.name}_night.png",
                    WeatherIcons.currentFile(condition, isDay = false),
                )
                assertNotEquals(
                    WeatherIcons.dailyFile(condition),
                    WeatherIcons.currentFile(condition, isDay = false),
                )
            } else {
                assertEquals(
                    "weather/${condition.name}_day.png",
                    WeatherIcons.currentFile(condition, isDay = false),
                )
            }
        }
    }
}
