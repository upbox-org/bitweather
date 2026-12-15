// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class BreezyParserTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val nowMillis = Instant.parse("2026-12-15T10:15:00Z").toEpochMilli()
    private val refreshMillis = Instant.parse("2026-12-15T09:50:00Z").toEpochMilli()
    private val nearestHourMillis = Instant.parse("2026-12-15T10:00:00Z").toEpochMilli()

    private fun sampleJson(
        days: Int = 6,
        includeCurrent: Boolean = true,
    ): String {
        val daily = (0 until days).joinToString(",") { index ->
            val date = LocalDate.of(2026, 12, 15).plusDays(index.toLong())
                .atStartOfDay(zone).toInstant().toEpochMilli()
            val code = if (index == 0) "rain" else "cloudy"
            """
            {
              "date": $date,
              "day": {"weatherCode": "$code", "temperature": {"temperature": {"value": ${12.0 - index}, "unit": "c"}}},
              "night": {"weatherCode": "fog", "temperature": {"temperature": {"value": ${4.0 + index}, "unit": "c"}}}
            }
            """.trimIndent()
        }
        val hourly = listOf(
            Instant.parse("2026-12-15T09:00:00Z").toEpochMilli() to true,
            nearestHourMillis to false,
            Instant.parse("2026-12-15T11:00:00Z").toEpochMilli() to true,
        ).joinToString(",") { (date, daylight) ->
            """{"date": $date, "isDaylight": $daylight, "weatherCode": "rain"}"""
        }
        val current = if (includeCurrent) {
            """{"weatherCode":"rain","temperature":{"temperature":{"value":12.5,"unit":"c"}}}"""
        } else {
            "null"
        }
        return """
            {
              "refreshTime": $refreshMillis,
              "unknownField": "ignored",
              "current": $current,
              "daily": [$daily],
              "hourly": [$hourly]
            }
        """.trimIndent()
    }

    @Test
    fun `parses provider JSON into snapshot`() {
        val place = Place("Berlin", 52.52, 13.41)
        val snapshot = BreezyParser.parse(
            sampleJson(),
            place,
            "Europe/Berlin",
            nowMillis,
        )

        assertEquals(place, snapshot.place)
        assertEquals(WeatherSource.BREEZY, snapshot.source)
        assertEquals(refreshMillis, snapshot.updatedAt)
        assertEquals(12.5, snapshot.current.tempC, 0.0001)
        assertEquals(Condition.RAIN, snapshot.current.condition)
        assertFalse(snapshot.current.isDay)
        assertEquals(6, snapshot.daily.size)
        assertEquals("2026-12-15", snapshot.daily[0].date)
        assertEquals(12.0, snapshot.daily[0].maxC, 0.0001)
        assertEquals(4.0, snapshot.daily[0].minC, 0.0001)
        assertEquals(Condition.RAIN, snapshot.daily[0].condition)
        assertEquals("2026-12-16", snapshot.daily[1].date)
        assertEquals(11.0, snapshot.daily[1].maxC, 0.0001)
        assertEquals(5.0, snapshot.daily[1].minC, 0.0001)
        assertEquals(Condition.CLOUDY, snapshot.daily[1].condition)
    }

    @Test
    fun `gzip round trip matches provider blob format`() {
        val json = sampleJson()
        val compressed = Gzip.compress(json)
        assertEquals(json, Gzip.decompress(compressed))
    }

    @Test
    fun `fahrenheit values are converted to celsius`() {
        val json = """
            {
              "refreshTime": 1000,
              "current": {"weatherCode":"clear","temperature":{"temperature":{"value":50.0,"unit":"f"}}},
              "daily": [
                {"date": 1, "day": {"weatherCode":"clear","temperature":{"temperature":{"value":50.0,"unit":"f"}}}},
                {"date": 2, "day": {"weatherCode":"clear","temperature":{"temperature":{"value":50.0,"unit":"f"}}}},
                {"date": 3, "day": {"weatherCode":"clear","temperature":{"temperature":{"value":50.0,"unit":"f"}}}},
                {"date": 4, "day": {"weatherCode":"clear","temperature":{"temperature":{"value":50.0,"unit":"f"}}}},
                {"date": 5, "day": {"weatherCode":"clear","temperature":{"temperature":{"value":50.0,"unit":"f"}}}}
              ]
            }
        """.trimIndent()
        val snapshot = BreezyParser.parse(json, Place("X", 1.0, 2.0), "UTC", 9999L)
        assertEquals(10.0, snapshot.current.tempC, 0.0001)
        assertEquals(10.0, snapshot.daily[0].maxC, 0.0001)
        assertTrue(snapshot.current.isDay)
    }

    @Test
    fun `missing current data raises empty data error`() {
        try {
            BreezyParser.parse(
                sampleJson(includeCurrent = false),
                Place("Berlin", 52.52, 13.41),
                "Europe/Berlin",
                nowMillis,
            )
            fail("expected EmptyDataException")
        } catch (e: EmptyDataException) {
            assertTrue(e.message!!.contains("current"))
        }
    }

    @Test
    fun `fewer than five daily entries raises empty data error`() {
        try {
            BreezyParser.parse(
                sampleJson(days = 4),
                Place("Berlin", 52.52, 13.41),
                "Europe/Berlin",
                nowMillis,
            )
            fail("expected EmptyDataException")
        } catch (e: EmptyDataException) {
            assertTrue(e.message!!.contains("daily"))
        }
    }

    @Test
    fun `missing day code falls back to night code`() {
        val json = sampleJson().replace("\"day\": {\"weatherCode\": \"rain\",", "\"day\": {")
        val snapshot = BreezyParser.parse(
            json,
            Place("Berlin", 52.52, 13.41),
            "Europe/Berlin",
            nowMillis,
        )
        assertEquals(Condition.FOG, snapshot.daily[0].condition)
    }
}
