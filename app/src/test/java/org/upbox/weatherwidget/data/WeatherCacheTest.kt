// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WeatherCacheTest {

    private fun snapshot() = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41),
        current = Current(2.9, Condition.RAIN, false),
        daily = (0 until 5).map { i ->
            Daily("2026-12-${15 + i}", 10.0 - i, 1.0 + i, Condition.CLOUDY)
        },
        updatedAt = 1_800_000_000_000L,
        source = WeatherSource.OPEN_METEO,
    )

    @Test
    fun `file cache persists and reads back snapshot JSON`() {
        val dir = Files.createTempDirectory("bitweather-cache-test").toFile()
        val file = File(dir, "weather_cache.json")
        val cache = FileWeatherCache(file)
        val expected = snapshot()

        assertNull(cache.read())
        cache.write(expected)
        assertEquals(expected, cache.read())
        dir.deleteRecursively()
    }

    @Test
    fun `corrupt cache file is ignored`() {
        val dir = Files.createTempDirectory("bitweather-cache-test").toFile()
        val file = File(dir, "weather_cache.json")
        file.writeText("{not valid json")
        val cache = FileWeatherCache(file)

        assertNull(cache.read())
        dir.deleteRecursively()
    }
}
