// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.upbox.weatherwidget.PrecipitationState
import org.upbox.weatherwidget.PrecipitationWording
import org.upbox.weatherwidget.TestPrecipitationStrings
import java.io.File
import java.nio.file.Files
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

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
    fun `legacy cached snapshot without additive fields still loads`() {
        val dir = Files.createTempDirectory("bitweather-cache-test").toFile()
        val file = File(dir, "weather_cache.json")
        file.writeText(
            """
            {"place":{"name":"Berlin","lat":52.52,"lon":13.41},"current":{"tempC":2.9,"condition":"RAIN","isDay":false},"daily":[{"date":"2026-12-15","maxC":10.0,"minC":1.0,"condition":"CLOUDY"},{"date":"2026-12-16","maxC":9.0,"minC":2.0,"condition":"CLOUDY"},{"date":"2026-12-17","maxC":8.0,"minC":3.0,"condition":"CLOUDY"},{"date":"2026-12-18","maxC":7.0,"minC":4.0,"condition":"CLOUDY"},{"date":"2026-12-19","maxC":6.0,"minC":5.0,"condition":"CLOUDY"}],"updatedAt":1800000000000,"source":"OPEN_METEO"}
            """.trimIndent(),
        )
        val cache = FileWeatherCache(file)
        val loaded = cache.read()!!
        assertEquals(2.9, loaded.current.tempC, 0.0001)
        assertNull(loaded.current.feelsLikeC)
        assertNull(loaded.current.humidity)
        assertNull(loaded.current.windSpeedKmh)
        assertNull(loaded.current.windDirDeg)
        assertNull(loaded.current.pressureHpa)
        assertNull(loaded.current.uv)
        assertNull(loaded.precip)
        dir.deleteRecursively()
    }

    @Test
    fun `file cache persists slot probabilities`() {
        val dir = Files.createTempDirectory("bitweather-cache-test").toFile()
        val file = File(dir, "weather_cache.json")
        val cache = FileWeatherCache(file)
        val expected = snapshot().copy(
            precip = PrecipWindow(
                probMax = 60,
                ongoing = true,
                runProbMax = 95,
                validUntil = "2026-12-21T09:00:00+01:00",
                slotProbabilities = listOf(40, null, 0, 55, null, null, null, null, null, 95, null, null),
            ),
        )
        cache.write(expected)
        assertEquals(expected, cache.read())
        dir.deleteRecursively()
    }

    @Test
    fun `old cached precipitation window without slot chances loads and shows now`() {
        val dir = Files.createTempDirectory("bitweather-cache-test").toFile()
        val file = File(dir, "weather_cache.json")
        file.writeText(
            """
            {"place":{"name":"Berlin","lat":52.52,"lon":13.41},"current":{"tempC":2.9,"condition":"RAIN","isDay":false},"daily":[{"date":"2026-12-15","maxC":10.0,"minC":1.0,"condition":"CLOUDY"},{"date":"2026-12-16","maxC":9.0,"minC":2.0,"condition":"CLOUDY"},{"date":"2026-12-17","maxC":8.0,"minC":3.0,"condition":"CLOUDY"},{"date":"2026-12-18","maxC":7.0,"minC":4.0,"condition":"CLOUDY"},{"date":"2026-12-19","maxC":6.0,"minC":5.0,"condition":"CLOUDY"}],"updatedAt":1800000000000,"source":"OPEN_METEO","precip":{"probMax":60,"startsAt":null,"endsAt":null,"ongoing":true,"runProbMax":95,"validUntil":"2026-12-21T09:00:00+01:00"}}
            """.trimIndent(),
        )
        val loaded = FileWeatherCache(file).read()!!
        val precip = loaded.precip!!
        assertEquals(95, precip.runProbMax)
        assertEquals("2026-12-21T09:00:00+01:00", precip.validUntil)
        assertNull(precip.slotProbabilities)
        val nowMillis = OffsetDateTime.parse("2026-12-20T21:02:00+01:00")
            .toInstant().toEpochMilli()
        val state = PrecipitationState.of(precip, nowMillis, ZoneId.of("Europe/Berlin"))
        assertNull(state.chance)
        assertEquals(
            "now",
            PrecipitationWording(TestPrecipitationStrings.EN, is24Hour = true, Locale.US)
                .describe(state).text,
        )
        dir.deleteRecursively()
    }

    @Test
    fun `legacy Breezy Weather cache name is sanitized on load`() {
        val dir = Files.createTempDirectory("bitweather-cache-test").toFile()
        val file = File(dir, "weather_cache.json")
        file.writeText(
            """
            {"place":{"name":"Breezy Weather","lat":50.941278,"lon":6.958281,"adminArea":null,"country":null},"current":{"tempC":2.9,"condition":"RAIN","isDay":false},"daily":[{"date":"2026-12-15","maxC":10.0,"minC":1.0,"condition":"CLOUDY"},{"date":"2026-12-16","maxC":9.0,"minC":2.0,"condition":"CLOUDY"},{"date":"2026-12-17","maxC":8.0,"minC":3.0,"condition":"CLOUDY"},{"date":"2026-12-18","maxC":7.0,"minC":4.0,"condition":"CLOUDY"},{"date":"2026-12-19","maxC":6.0,"minC":5.0,"condition":"CLOUDY"}],"updatedAt":1800000000000,"source":"BREEZY"}
            """.trimIndent(),
        )
        val loaded = FileWeatherCache(file).read()!!
        assertEquals("50.94, 6.96", loaded.place.name)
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
