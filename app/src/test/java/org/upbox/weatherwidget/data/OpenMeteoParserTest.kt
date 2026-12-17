// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        assertNull(snapshot.current.feelsLikeC)
        assertNull(snapshot.current.humidity)
        assertNull(snapshot.current.windSpeedKmh)
        assertNull(snapshot.current.windDirDeg)
        assertNull(snapshot.current.pressureHpa)
        assertNull(snapshot.current.uv)
        assertNull(snapshot.precip)
    }

    @Test
    fun `parses extra current values and precipitation window`() {
        val now = Instant.parse("2026-12-17T11:30:00Z").toEpochMilli()
        val hourlyStart = Instant.parse("2026-12-16T23:00:00Z").epochSecond
        val hourlyTime = (0 until 24).joinToString(",") { (hourlyStart + it * 3600L).toString() }
        val precipitation = (0 until 24).joinToString(",") { index ->
            when (index) {
                15 -> "0.4"
                16 -> "0.2"
                else -> "0.0"
            }
        }
        val probability = (0 until 24).joinToString(",") { index ->
            when (index) {
                15 -> "40"
                16 -> "60"
                else -> "5"
            }
        }
        val day0 = Instant.parse("2026-12-14T23:00:00Z").epochSecond
        val dailyTime = (0 until 6).joinToString(",") { (day0 + it * 86400L).toString() }
        val json = """
            {
              "timezone":"Europe/Berlin",
              "current":{
                "time":${hourlyStart + 3 * 3600},
                "temperature_2m":4.1,
                "weather_code":3,
                "is_day":0,
                "apparent_temperature":0.9,
                "relative_humidity_2m":89,
                "wind_speed_10m":10.8,
                "wind_direction_10m":195,
                "pressure_msl":1015.4,
                "uv_index":0.0
              },
              "daily":{
                "time":[$dailyTime],
                "temperature_2m_max":[5.0,6.0,5.0,4.0,3.0,2.0],
                "temperature_2m_min":[1.0,1.0,0.0,-1.0,-2.0,-2.0],
                "weather_code":[3,3,61,61,45,0]
              },
              "hourly":{
                "time":[$hourlyTime],
                "precipitation":[$precipitation],
                "precipitation_probability":[$probability]
              }
            }
        """.trimIndent()
        val snapshot = OpenMeteoParser.parse(json, Place("Berlin", 52.52, 13.41), now)

        assertEquals(0.9, snapshot.current.feelsLikeC!!, 0.0001)
        assertEquals(89.0, snapshot.current.humidity!!, 0.0001)
        assertEquals(10.8, snapshot.current.windSpeedKmh!!, 0.0001)
        assertEquals(195.0, snapshot.current.windDirDeg!!, 0.0001)
        assertEquals(1015.4, snapshot.current.pressureHpa!!, 0.0001)
        assertEquals(0.0, snapshot.current.uv!!, 0.0001)
        assertEquals("2026-12-15", snapshot.daily[0].date)
        assertEquals("2026-12-20", snapshot.daily[5].date)

        val precip = snapshot.precip!!
        assertEquals(60, precip.probMax)
        assertEquals("2026-12-17T15:00:00+01:00", precip.startsAt)
        assertEquals("2026-12-17T17:00:00+01:00", precip.endsAt)
        assertFalse(precip.ongoing)
    }

    @Test
    fun `missing precipitation probability omits probMax`() {
        val now = Instant.parse("2026-12-17T11:30:00Z").toEpochMilli()
        val hourlyStart = Instant.parse("2026-12-16T23:00:00Z").epochSecond
        val hourlyTime = (0 until 24).joinToString(",") { (hourlyStart + it * 3600L).toString() }
        val precipitation = (0 until 24).joinToString(",") { if (it == 15) "0.3" else "0.0" }
        val probability = (0 until 24).joinToString(",") { "null" }
        val json = """
            {
              "timezone":"Europe/Berlin",
              "current":{"temperature_2m":4.1,"weather_code":3,"is_day":0},
              "daily":{
                "time":["2026-12-15","2026-12-16","2026-12-17","2026-12-18","2026-12-19"],
                "temperature_2m_max":[5.0,5.0,5.0,5.0,5.0],
                "temperature_2m_min":[1.0,1.0,1.0,1.0,1.0],
                "weather_code":[3,3,3,3,3]
              },
              "hourly":{
                "time":[$hourlyTime],
                "precipitation":[$precipitation],
                "precipitation_probability":[$probability]
              }
            }
        """.trimIndent()
        val snapshot = OpenMeteoParser.parse(json, Place("Berlin", 52.52, 13.41), now)
        val precip = snapshot.precip!!
        assertNull(precip.probMax)
        assertEquals("2026-12-17T15:00:00+01:00", precip.startsAt)
        assertEquals("2026-12-17T16:00:00+01:00", precip.endsAt)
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
        assertEquals(
            "temperature_2m,weather_code,is_day,apparent_temperature," +
                "relative_humidity_2m,wind_speed_10m,wind_direction_10m," +
                "pressure_msl,uv_index",
            url.queryParameter("current"),
        )
        assertEquals(
            "temperature_2m_max,temperature_2m_min,weather_code",
            url.queryParameter("daily"),
        )
        assertEquals("precipitation,precipitation_probability", url.queryParameter("hourly"))
        assertEquals("kmh", url.queryParameter("wind_speed_unit"))
        assertEquals("auto", url.queryParameter("timezone"))
        assertEquals("unixtime", url.queryParameter("timeformat"))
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
