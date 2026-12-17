// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Old consumers written against contract v1 only know the original keys.
 * These tests parse both the pre-0.5 snapshot (without additive keys) and a
 * 0.5 snapshot (with additive keys) using the v1 shape and unknown-key
 * tolerance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProviderSnapshotCompatibilityTest {

    @Serializable
    private data class V1Snapshot(
        val version: Int,
        val place: String,
        val updatedAt: String,
        val stale: Boolean,
        val source: String,
        val unit: String,
        val current: V1Current,
        val daily: List<V1Daily>,
        val font: V1Font,
    )

    @Serializable
    private data class V1Current(
        val temp: Int,
        val condition: String,
        val isDay: Boolean,
    )

    @Serializable
    private data class V1Daily(
        val date: String,
        val max: Int,
        val min: Int,
        val condition: String,
    )

    @Serializable
    private data class V1Font(
        val nativePx: Int,
    )

    private val v1Parser = Json { ignoreUnknownKeys = true }

    private val snapshotWithoutNewKeys = """
        {"version":1,"place":"Berlin","updatedAt":"2026-12-15T11:00:00Z","stale":false,"source":"open-meteo","unit":"C","current":{"temp":4,"condition":"CLOUDY","isDay":false},"daily":[{"date":"2026-12-15","max":6,"min":-1,"condition":"CLEAR"},{"date":"2026-12-16","max":5,"min":-2,"condition":"CLOUDY"},{"date":"2026-12-17","max":4,"min":-1,"condition":"CLOUDY"},{"date":"2026-12-18","max":3,"min":0,"condition":"RAIN"},{"date":"2026-12-19","max":1,"min":-3,"condition":"SNOW"}],"font":{"nativePx":8}}
    """.trimIndent()

    private fun baseSnapshot(): WeatherSnapshot {
        val daily = (15..19).map { day ->
            Daily("2026-12-$day", 6.0, -1.0, Condition.CLEAR)
        }
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(
                tempC = 4.2,
                condition = Condition.CLOUDY,
                isDay = false,
                feelsLikeC = 1.0,
                humidity = 80.0,
                windSpeedKmh = 12.0,
                windDirDeg = 195.0,
                pressureHpa = 1015.4,
                uv = 1.2,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = PrecipWindow(
                probMax = 60,
                startsAt = null,
                endsAt = null,
                ongoing = false,
            ),
        )
    }

    @Test
    fun `v1 parser parses a snapshot without the new keys`() {
        val parsed = v1Parser.decodeFromString<V1Snapshot>(snapshotWithoutNewKeys)
        assertEquals(1, parsed.version)
        assertEquals("Berlin", parsed.place)
        assertEquals("open-meteo", parsed.source)
        assertEquals("C", parsed.unit)
        assertEquals(4, parsed.current.temp)
        assertEquals("CLOUDY", parsed.current.condition)
        assertFalse(parsed.current.isDay)
        assertEquals(5, parsed.daily.size)
        assertEquals(8, parsed.font.nativePx)
    }

    @Test
    fun `v1 parser still parses a snapshot with additive keys`() {
        val encoded = WeatherDataJson.encode(
            baseSnapshot(),
            TemperatureUnit.CELSIUS,
            1_800_000_100_000L,
        )
        val parsed = v1Parser.decodeFromString<V1Snapshot>(encoded)
        assertEquals(1, parsed.version)
        assertEquals("Berlin", parsed.place)
        assertEquals("open-meteo", parsed.source)
        assertEquals(4, parsed.current.temp)
        assertEquals("CLOUDY", parsed.current.condition)
        assertEquals(5, parsed.daily.size)
        assertEquals(8, parsed.font.nativePx)
    }
}
