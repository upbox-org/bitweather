// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

class OpenMeteoParserTest {

    private fun resource(name: String): String {
        val stream = javaClass.getResourceAsStream("/$name")
        if (stream == null) {
            fail("Missing test resource $name")
            throw AssertionError("Missing test resource $name")
        }
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    @Test
    fun `parses recorded Berlin fixture`() {
        val now = Instant.parse("2026-12-15T02:00:00Z").toEpochMilli()
        val place = Place("Berlin", 52.52, 13.41)
        val snapshot = OpenMeteoParser.parse(
            resource("open_meteo_berlin.json"),
            place,
            now,
        )

        assertEquals(place, snapshot.place)
        assertEquals(WeatherSource.OPEN_METEO, snapshot.source)
        assertEquals(now, snapshot.updatedAt)
        assertEquals(2.9, snapshot.current.tempC, 0.0001)
        assertEquals(Condition.RAIN, snapshot.current.condition)
        assertFalse(snapshot.current.isDay)
        assertTrue(snapshot.daily.size >= 5)
        assertEquals(7, snapshot.daily.size)
        assertEquals("2026-12-15", snapshot.daily[0].date)
        assertEquals(10.2, snapshot.daily[0].maxC, 0.0001)
        assertEquals(1.6, snapshot.daily[0].minC, 0.0001)
        assertEquals(Condition.RAIN, snapshot.daily[0].condition)
        assertEquals("2026-12-16", snapshot.daily[1].date)
        assertEquals(Condition.CLOUDY, snapshot.daily[1].condition)
        assertEquals("2026-12-21", snapshot.daily[6].date)
        assertEquals(Condition.FOG, snapshot.daily[6].condition)
    }

    @Test
    fun `missing current data raises empty data error`() {
        val place = Place("Berlin", 52.52, 13.41)
        try {
            OpenMeteoParser.parse("""{"current":null,"daily":null}""", place, 0L)
            fail("expected EmptyDataException")
        } catch (e: EmptyDataException) {
            assertTrue(e.message!!.contains("current"))
        }
    }

    @Test
    fun `fewer than five daily entries raises empty data error`() {
        val json = """
            {
              "current":{"temperature_2m":2.0,"weather_code":0,"is_day":1},
              "daily":{
                "time":["2026-12-15","2026-12-16","2026-12-17","2026-12-18"],
                "temperature_2m_max":[5.0,5.0,5.0,5.0],
                "temperature_2m_min":[1.0,1.0,1.0,1.0],
                "weather_code":[0,0,0,0]
              }
            }
        """.trimIndent()
        try {
            OpenMeteoParser.parse(json, Place("Berlin", 52.52, 13.41), 0L)
            fail("expected EmptyDataException")
        } catch (e: EmptyDataException) {
            assertTrue(e.message!!.contains("daily"))
        }
    }

    @Test
    fun `mismatched daily arrays raise empty data error`() {
        val json = """
            {
              "current":{"temperature_2m":2.0,"weather_code":0,"is_day":1},
              "daily":{
                "time":["2026-12-15","2026-12-16","2026-12-17","2026-12-18","2026-12-19"],
                "temperature_2m_max":[5.0,5.0],
                "temperature_2m_min":[1.0,1.0,1.0,1.0,1.0],
                "weather_code":[0,0,0,0,0]
              }
            }
        """.trimIndent()
        try {
            OpenMeteoParser.parse(json, Place("Berlin", 52.52, 13.41), 0L)
            fail("expected EmptyDataException")
        } catch (e: EmptyDataException) {
            assertTrue(e.message!!.contains("mismatched"))
        }
    }

    @Test
    fun `buildUrl uses forecast endpoint with required parameters`() {
        val url = OpenMeteoSource.buildUrl(52.52, 13.41)
        assertEquals("https", url.scheme)
        assertEquals("api.open-meteo.com", url.host)
        assertEquals("/v1/forecast", url.encodedPath)
        assertEquals("52.52", url.queryParameter("latitude"))
        assertEquals("13.41", url.queryParameter("longitude"))
        assertEquals("temperature_2m,weather_code,is_day", url.queryParameter("current"))
        assertEquals(
            "temperature_2m_max,temperature_2m_min,weather_code",
            url.queryParameter("daily"),
        )
        assertEquals("auto", url.queryParameter("timezone"))
        assertEquals("8", url.queryParameter("forecast_days"))
    }

    @Test
    fun `forecast requests eight days`() {
        assertEquals(8, OpenMeteoSource.FORECAST_DAYS)
        assertEquals(
            "8",
            OpenMeteoSource.buildUrl(52.52, 13.41).queryParameter("forecast_days"),
        )
    }
}
