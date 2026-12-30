// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.upbox.weatherwidget.PrecipitationState
import org.upbox.weatherwidget.PrecipitationWording
import org.upbox.weatherwidget.TestPrecipitationStrings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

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
        // The values stamped 15:00 and 16:00 cover 14:00 to 16:00.
        assertEquals("2026-12-17T14:00:00+01:00", precip.startsAt)
        assertEquals("2026-12-17T16:00:00+01:00", precip.endsAt)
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
        assertEquals("2026-12-17T14:00:00+01:00", precip.startsAt)
        assertEquals("2026-12-17T15:00:00+01:00", precip.endsAt)
    }

    /**
     * Open-Meteo's answer for the days from [firstDay] on, all starting at midnight
     * of the one offset it uses for the whole answer, and hours from [firstDay] on.
     */
    private fun answer(
        firstDay: String,
        timezone: String,
        offsetSeconds: Int?,
        days: Int = 8,
        rainStamps: Set<String> = emptySet(),
        wetAt: ((Long) -> Boolean)? = null,
        probabilityAt: ((Long) -> Int)? = null,
    ): String {
        val start = LocalDate.parse(firstDay)
            .atStartOfDay(ZoneOffset.ofTotalSeconds(offsetSeconds ?: 0)).toEpochSecond()
        val hours = List(days * 24) { start + it * 3600L }
        val rain = rainStamps.map { Instant.parse(it).epochSecond }
        assertTrue("stamps in the list", hours.containsAll(rain))
        fun list(value: (Int) -> Any) = (0 until days).joinToString(",") { value(it).toString() }
        return """
            {
              "timezone":"$timezone",
              ${offsetSeconds?.let { "\"utc_offset_seconds\":$it," }.orEmpty()}
              "current":{"temperature_2m":4.1,"weather_code":3,"is_day":1},
              "daily":{
                "time":[${list { start + it * 86_400L }}],
                "temperature_2m_max":[${list { it }}],
                "temperature_2m_min":[${list { it }}],
                "weather_code":[${list { 3 }}]
              },
              "hourly":{
                "time":[${hours.joinToString(",")}],
                "precipitation":[${hours.joinToString(",") { if (wetAt?.invoke(it) ?: (it in rain)) "0.5" else "0.0" }}],
                "precipitation_probability":[${hours.joinToString(",") { (probabilityAt?.invoke(it) ?: if (it in rain) 70 else 5).toString() }}]
              }
            }
        """.trimIndent()
    }

    private fun parse(json: String, now: String): WeatherSnapshot =
        OpenMeteoParser.parse(json, Place("Berlin", 52.52, 13.41), Instant.parse(now).toEpochMilli())

    private fun berlinRain(now: String, vararg stamps: String): PrecipWindow =
        parse(answer("2026-12-21", "Europe/Berlin", 3600, rainStamps = stamps.toSet()), now).precip!!

    @Test
    fun `rain stamped 22 falls from 21 to 22`() {
        val before = berlinRain("2026-12-21T19:30:00Z", "2026-12-21T21:00:00Z")
        assertFalse(before.ongoing)
        assertEquals("2026-12-21T21:00:00+01:00", before.startsAt)
        assertEquals("2026-12-21T22:00:00+01:00", before.endsAt)
        assertEquals(70, before.probMax)

        val during = berlinRain("2026-12-21T20:30:00Z", "2026-12-21T21:00:00Z")
        assertTrue(during.ongoing)
        assertEquals("2026-12-21T22:00:00+01:00", during.endsAt)

        val after = berlinRain("2026-12-21T21:00:00Z", "2026-12-21T21:00:00Z")
        assertFalse(after.ongoing)
        assertNull(after.startsAt)
        assertEquals(5, after.probMax)
    }

    @Test
    fun `first stamp of the list belongs to the day before and the second to midnight`() {
        val first = berlinRain("2026-12-20T23:10:00Z", "2026-12-20T23:00:00Z")
        assertFalse(first.ongoing)
        assertNull(first.startsAt)
        val second = berlinRain("2026-12-20T23:10:00Z", "2026-12-21T00:00:00Z")
        assertTrue(second.ongoing)
        assertEquals("2026-12-21T01:00:00+01:00", second.endsAt)
    }

    @Test
    fun `current hour precipitation chance comes through Open-Meteo parser`() {
        val currentStamp = Instant.parse("2026-12-21T21:00:00Z").epochSecond
        val laterStamp = Instant.parse("2026-12-22T07:00:00Z").epochSecond
        val json = answer(
            "2026-12-21", "Europe/Berlin", 3600,
            wetAt = { true },
            probabilityAt = { stamp ->
                when (stamp) {
                    currentStamp -> 40
                    laterStamp -> 95
                    else -> 10
                }
            },
        )
        val now = Instant.parse("2026-12-21T20:30:00Z").toEpochMilli()
        val snapshot = parse(json, "2026-12-21T20:30:00Z")
        val state = PrecipitationState.of(snapshot.precip, now, ZoneId.of("Europe/Berlin"))
        assertEquals(
            "40% now",
            PrecipitationWording(TestPrecipitationStrings.EN, is24Hour = true, Locale.US)
                .describe(state).text,
        )
    }

    @Test
    fun `rain in the repeated hour of the time change keeps its own offset`() {
        // 25 October: 02:00 to 03:00 happens twice; the stamps are the ends of the two hours.
        val json = answer(
            "2026-10-24", "Europe/Berlin", 7200,
            rainStamps = setOf("2026-10-25T01:00:00Z", "2026-10-25T02:00:00Z"),
        )
        val both = parse(json, "2026-10-24T22:10:00Z").precip!!
        assertEquals("2026-10-25T02:00:00+02:00", both.startsAt)
        assertEquals("2026-10-25T03:00:00+01:00", both.endsAt)
    }

    @Test
    fun `days across the end of summer time keep their dates`() {
        val snapshot = parse(answer("2026-10-22", "Europe/Berlin", 7200), "2026-10-22T08:00:00Z")
        assertEquals(
            (22..29).map { "2026-10-$it" },
            snapshot.daily.map { it.date },
        )
        assertEquals(4.0, snapshot.daily.single { it.date == "2026-10-26" }.maxC, 0.0)
    }

    @Test
    fun `days across the start of summer time keep their dates`() {
        val snapshot = parse(answer("2026-03-26", "Europe/Berlin", 3600, days = 6), "2026-03-26T08:00:00Z")
        assertEquals((26..31).map { "2026-03-$it" }, snapshot.daily.map { it.date })
    }

    @Test
    fun `time zone unknown to the phone uses the offset for days and hours`() {
        val json = answer("2026-12-21", "Europe/Newname", 7200, rainStamps = setOf("2026-12-21T12:00:00Z"))
        val snapshot = parse(json, "2026-12-21T08:10:00Z")
        assertEquals("2026-12-21", snapshot.daily.first().date)
        assertEquals("2026-12-21T13:00:00+02:00", snapshot.precip!!.startsAt)
    }

    @Test
    fun `missing offset falls back to the time zone name`() {
        val day0 = Instant.parse("2026-12-20T23:00:00Z").epochSecond
        val json = answer("2026-12-21", "Europe/Berlin", null)
        val shifted = Regex("\"time\":\\[\\d+(,\\d+){7}\\]").replaceFirst(
            json, "\"time\":[" + (0 until 8).joinToString(",") { (day0 + it * 86_400L).toString() } + "]",
        )
        assertEquals("2026-12-21", parse(shifted, "2026-12-21T08:00:00Z").daily.first().date)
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
