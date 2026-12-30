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
import java.util.Locale
import java.util.TimeZone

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
        assertNull(snapshot.current.feelsLikeC)
        assertNull(snapshot.current.humidity)
        assertNull(snapshot.current.windSpeedKmh)
        assertNull(snapshot.current.windDirDeg)
        assertNull(snapshot.current.pressureHpa)
        assertNull(snapshot.current.uv)
        assertNull(snapshot.precip)
    }

    private fun richJson(
        feelsLikeField: String = "\"sourceFeelsLike\":{\"value\":10.0,\"unit\":\"c\"},\"computedApparent\":{\"value\":11.0,\"unit\":\"c\"}",
        windDegree: Double = 270.0,
        windSpeed: Double = 18.0,
        windUnit: String = "kph",
    ): String {
        val daily = (0 until 5).joinToString(",") { index ->
            val date = LocalDate.of(2026, 12, 15).plusDays(index.toLong())
                .atStartOfDay(zone).toInstant().toEpochMilli()
            """{"date": $date, "day": {"weatherCode": "rain", "temperature": {"temperature": {"value": 10.0, "unit": "c"}}}}"""
        }
        val baseHour = Instant.parse("2026-12-15T10:00:00Z").toEpochMilli()
        val hourly = (0 until 24).joinToString(",") { offset ->
            val precipitation = when (offset) {
                4 -> 0.4
                5 -> 0.2
                else -> 0.0
            }
            val probability = when (offset) {
                4 -> 30
                5 -> 60
                else -> 5
            }
            """{
              "date": ${baseHour + offset * 3_600_000L},
              "isDaylight": true,
              "weatherCode": "rain",
              "precipitation": {"total": {"value": $precipitation, "unit": "mm"}},
              "precipitationProbability": {"total": {"value": $probability, "unit": "percent"}}
            }""".trimIndent()
        }
        return """
            {
              "refreshTime": $refreshMillis,
              "current": {
                "weatherCode": "rain",
                "temperature": {
                  "temperature": {"value": 12.5, "unit": "c"},
                  $feelsLikeField
                },
                "wind": {
                  "degree": $windDegree,
                  "speed": {"value": $windSpeed, "unit": "$windUnit"}
                },
                "uV": {"value": 2.5, "unit": "uvi"},
                "relativeHumidity": {"value": 78.0, "unit": "percent"},
                "pressure": {"value": 1005.5, "unit": "hpa"}
              },
              "daily": [$daily],
              "hourly": [$hourly]
            }
        """.trimIndent()
    }

    @Test
    fun `maps extra current values and precipitation window`() {
        val snapshot = BreezyParser.parse(
            richJson(),
            Place("Berlin", 52.52, 13.41),
            "Europe/Berlin",
            nowMillis,
        )
        assertEquals(10.0, snapshot.current.feelsLikeC!!, 0.0001)
        assertEquals(78.0, snapshot.current.humidity!!, 0.0001)
        assertEquals(18.0, snapshot.current.windSpeedKmh!!, 0.0001)
        assertEquals(270.0, snapshot.current.windDirDeg!!, 0.0001)
        assertEquals(1005.5, snapshot.current.pressureHpa!!, 0.0001)
        assertEquals(2.5, snapshot.current.uv!!, 0.0001)

        val precip = snapshot.precip!!
        assertFalse(precip.ongoing)
        assertEquals("2026-12-15T15:00:00+01:00", precip.startsAt)
        assertEquals("2026-12-15T17:00:00+01:00", precip.endsAt)
        assertEquals(60, precip.probMax)
    }

    @Test
    fun `current hour precipitation chance comes through Breezy parser`() {
        val utc = ZoneId.of("UTC")
        val midnight = LocalDate.of(2026, 12, 21).atStartOfDay(utc)
        val daily = (0L until 5L).joinToString(",") {
            val date = midnight.plusDays(it).toInstant().toEpochMilli()
            """{"date": $date, "day": {"temperature": {"temperature": {"value": 1.0, "unit": "c"}}}}"""
        }
        val hourly = (0L until 24L).joinToString(",") { hour ->
            val date = midnight.plusHours(hour).toInstant().toEpochMilli()
            val probability = when (hour) {
                11L -> 40
                21L -> 95
                else -> 10
            }
            """{"date": $date, "precipitation": {"total": {"value": 0.5, "unit": "mm"}}, "precipitationProbability": {"total": {"value": $probability, "unit": "percent"}}}"""
        }
        val json = """{"current":{"temperature":{"temperature":{"value":1.0,"unit":"c"}}},""" +
            """"daily":[$daily],"hourly":[$hourly]}"""
        val now = midnight.plusMinutes(11 * 60 + 20).toInstant().toEpochMilli()
        val snapshot = BreezyParser.parse(json, Place("Berlin", 52.52, 13.41), "UTC", now)
        val state = PrecipitationState.of(snapshot.precip, now, utc)
        assertEquals(
            "40% now",
            PrecipitationWording(TestPrecipitationStrings.EN, is24Hour = true, Locale.US)
                .describe(state).text,
        )
    }

    @Test
    fun `falls back to computed apparent and omits variable wind direction`() {
        val snapshot = BreezyParser.parse(
            richJson(
                feelsLikeField = "\"computedApparent\":{\"value\":11.0,\"unit\":\"c\"}",
                windDegree = -1.0,
                windSpeed = 5.0,
                windUnit = "mps",
            ),
            Place("Berlin", 52.52, 13.41),
            "Europe/Berlin",
            nowMillis,
        )
        assertEquals(11.0, snapshot.current.feelsLikeC!!, 0.0001)
        assertNull(snapshot.current.windDirDeg)
        assertEquals(18.0, snapshot.current.windSpeedKmh!!, 0.0001)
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

    @Test
    fun `time zone unknown to the phone falls back to the zone of the phone`() {
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        try {
            val midnight = LocalDate.of(2026, 12, 21).atStartOfDay(ZoneId.of("Europe/Berlin"))
            val daily = (0L until 5L).joinToString(",") {
                val date = midnight.plusDays(it).toInstant().toEpochMilli()
                """{"date": $date, "day": {"temperature": {"temperature": {"value": 1.0, "unit": "c"}}}}"""
            }
            val json = """{"current":{"temperature":{"temperature":{"value":1.0,"unit":"c"}}},"daily":[$daily]}"""
            val now = midnight.toInstant().toEpochMilli()
            for (unknown in listOf("Europe/Newname", "")) {
                val snapshot = BreezyParser.parse(json, Place("Berlin", 52.52, 13.41), unknown, now)
                assertEquals("2026-12-21", snapshot.daily.first().date)
                assertEquals(
                    2,
                    BreezyForecastResolver.indexForDate(
                        BreezyForecastResolver.parseRawDailyDates(json), "2026-12-23", unknown,
                    ),
                )
            }
            // A zone the phone knows still wins over the phone's own.
            assertEquals(
                "2026-12-20",
                BreezyParser.parse(json, Place("X", 0.0, 0.0), "UTC", now).daily.first().date,
            )
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    /** Rain only in the hour stamped 14:00 UTC, seen at 11:20 UTC; [sources] as Breezy sends it. */
    private fun rainStamped14(sources: String?, locationId: String? = "CURRENT_POSITION"): PrecipWindow {
        val midnight = LocalDate.of(2026, 12, 21).atStartOfDay(ZoneId.of("UTC"))
        val daily = (0L until 5L).joinToString(",") {
            val date = midnight.plusDays(it).toInstant().toEpochMilli()
            """{"date": $date, "day": {"temperature": {"temperature": {"value": 1.0, "unit": "c"}}}}"""
        }
        val hourly = (0L until 24L).joinToString(",") {
            val date = midnight.plusHours(it).toInstant().toEpochMilli()
            val rain = if (it == 14L) 0.6 else 0.0
            """{"date": $date, "precipitation": {"total": {"value": $rain, "unit": "mm"}}}"""
        }
        val sourcesField = sources?.let { ""","sources": $it""" }.orEmpty()
        val json = """{"current":{"temperature":{"temperature":{"value":1.0,"unit":"c"}}},""" +
            """"daily":[$daily],"hourly":[$hourly]$sourcesField}"""
        val now = midnight.plusMinutes(11 * 60 + 20).toInstant().toEpochMilli()
        return BreezyParser.parse(
            json, Place("Berlin", 52.52, 13.41), "UTC", now, locationId = locationId,
        ).precip!!
    }

    private fun source(feature: String, text: String) =
        """"$feature": {"type": "Vorhersage", "text": "$text", "links": {"x": "https://example.org/"}}"""

    @Test
    fun `sources that stamp the end of the hour are shifted to its start`() {
        for (text in listOf(
            "Open-Meteo (CC BY 4.0)",
            "Bright Sky, Data basis: Deutscher Wetterdienst. Daten bearbeitet durch Breezy Weather",
            "SMHI (Creative commons Erkännande 4.0 SE)",
            "GeoSphere Austria (Creative Commons Attribution 4.0)",
        )) {
            val rain = rainStamped14("{${source("forecast", text)}}")
            assertEquals(text, "2026-12-21T13:00:00Z", rain.startsAt)
            assertEquals(text, "2026-12-21T14:00:00Z", rain.endsAt)
        }
    }

    @Test
    fun `hours of every other source stay as Breezy sends them`() {
        val others = listOf(
            null,
            "null",
            "{}",
            """{"forecast": {"type": "Forecast", "text": null, "links": null}}""",
            "{${source("forecast", "MET Norway (NLOD / CC BY 4.0)")}}",
            // Only the forecast source delivers the hours.
            "{${source("forecast", "MET Norway (NLOD / CC BY 4.0)")},${source("current", "Open-Meteo (CC BY 4.0)")}}",
        )
        for (sources in others) {
            assertEquals("$sources", "2026-12-21T14:00:00Z", rainStamped14(sources).startsAt)
        }
    }

    @Test
    fun `source id of the place wins over the attribution`() {
        val unknown = "{${source("forecast", "Something new")}}"
        for (id in listOf("openmeteo", "brightsky", "smhi", "geosphereat")) {
            assertEquals(id, "2026-12-21T13:00:00Z", rainStamped14(unknown, "52.520000&13.410000&$id").startsAt)
            assertEquals(id, "2026-12-21T13:00:00Z", rainStamped14(null, "52.520000&13.410000&$id").startsAt)
        }
        val openMeteo = "{${source("forecast", "Open-Meteo (CC BY 4.0)")}}"
        for (id in listOf("metno", "nws", "accu", "")) {
            assertEquals(id, "2026-12-21T14:00:00Z", rainStamped14(openMeteo, "52.520000&13.410000&$id").startsAt)
        }
    }

    /** [stamps] in UTC hours of 21 December with their rain, null where the service leaves out the zero. */
    private fun rain(locationId: String, nowHour: Double, stamps: Map<Int, Double?>): PrecipWindow {
        val midnight = Instant.parse("2026-12-21T00:00:00Z").toEpochMilli()
        val daily = (0 until 5).joinToString(",") {
            """{"date": ${midnight + it * 86_400_000L}, "day": {"temperature": {"temperature": {"value": 1.0, "unit": "c"}}}}"""
        }
        val hourly = stamps.entries.joinToString(",") { (hour, mm) ->
            val total = mm?.let { """{"value": $it, "unit": "mm"}""" }
            """{"date": ${midnight + hour * 3_600_000L}, "precipitation": {"total": $total}}"""
        }
        val json = """{"current":{"temperature":{"temperature":{"value":1.0,"unit":"c"}}},"daily":[$daily],"hourly":[$hourly]}"""
        val now = midnight + (nowHour * 3_600_000L).toLong()
        return BreezyParser.parse(json, Place("X", 0.0, 0.0), "UTC", now, locationId = locationId).precip!!
    }

    @Test
    fun `OpenWeather values cover the three hours before their stamp`() {
        val stamps = mapOf(15 to 0.9, 18 to 2.0, 21 to null, 24 to null, 27 to null)
        val rain = rain("52.520000&13.410000&openweather", 13.2, stamps)
        assertTrue(rain.ongoing)
        assertEquals("2026-12-21T18:00:00Z", rain.endsAt)
        val before = rain("52.520000&13.410000&openweather", 13.2, stamps + (15 to null))
        assertFalse(before.ongoing)
        assertEquals("2026-12-21T15:00:00Z", before.startsAt)
        assertEquals("2026-12-21T18:00:00Z", before.endsAt)
    }

    @Test
    fun `three hour steps of a service without proof continue from their stamp`() {
        val rain = rain("52.520000&13.410000&other", 13.2, mapOf(12 to 0.9, 15 to 2.0, 18 to 0.0, 21 to 0.0))
        assertTrue(rain.ongoing)
        assertEquals("2026-12-21T18:00:00Z", rain.endsAt)
    }
}
