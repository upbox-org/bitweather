// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.WindUnit
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

class WidgetContentTest {

    private val englishDirections = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    private val germanDirections = listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW")

    private fun snapshot(
        feelsLike: Double? = 1.2,
        humidity: Double? = 77.4,
        windSpeed: Double? = 18.6,
        windDir: Double? = 225.0,
        pressure: Double? = 1013.4,
        uv: Double? = 2.6,
        precip: PrecipWindow? = PrecipWindow(probMax = 2, ongoing = false),
    ): WeatherSnapshot {
        val daily = listOf(
            Daily("2026-12-15", 5.0, -1.0, Condition.CLOUDY),
            Daily("2026-12-16", 6.0, -1.0, Condition.RAIN),
            Daily("2026-12-17", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-18", 3.0, 0.0, Condition.CLEAR),
            Daily("2026-12-19", 1.0, -3.0, Condition.FOG),
            Daily("2026-12-20", 2.0, -2.0, Condition.PARTLY_CLOUDY),
            Daily("2026-12-21", 2.0, -2.0, Condition.WIND),
        )
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(
                tempC = 4.2,
                condition = Condition.RAIN,
                isDay = false,
                feelsLikeC = feelsLike,
                humidity = humidity,
                windSpeedKmh = windSpeed,
                windDirDeg = windDir,
                pressureHpa = pressure,
                uv = uv,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = precip,
        )
    }

    @Test
    fun `detail settings defaults are four fixed metrics plus optional pressure`() {
        val defaults = WidgetDisplaySettings.defaults()
        assertTrue(defaults.detailEnabled)
        assertEquals(
            listOf(
                DetailMetric.FEELS_LIKE,
                DetailMetric.HUMIDITY,
                DetailMetric.WIND,
                DetailMetric.PRECIPITATION,
                DetailMetric.PRESSURE,
            ),
            defaults.slots,
        )
        assertEquals(WindUnit.KMH, defaults.windUnit)
        assertEquals(WidgetTextSize.STANDARD, defaults.textSize)
        assertEquals(4, WidgetDisplaySettings.FIXED_SLOT_COUNT)
        assertEquals(5, WidgetDisplaySettings.SLOT_COUNT)
        assertEquals(DetailMetric.PRESSURE, defaults.slot(4))
        assertEquals(DetailMetric.NONE, defaults.slot(99))

        val fromUnknown = WidgetDisplaySettings.fromStored(
            detailEnabled = false,
            slotKeys = listOf("uv", "bogus", "none"),
            windUnitKey = "knots",
            textSizeKey = "huge",
        )
        assertEquals(
            listOf(
                DetailMetric.UV,
                DetailMetric.HUMIDITY,
                DetailMetric.NONE,
                DetailMetric.PRECIPITATION,
                DetailMetric.PRESSURE,
            ),
            fromUnknown.slots,
        )
        assertEquals(WindUnit.KMH, fromUnknown.windUnit)
        assertEquals(WidgetTextSize.STANDARD, fromUnknown.textSize)
        assertFalse(fromUnknown.detailEnabled)
    }

    @Test
    fun `compass sectors map borders to the next sector clockwise`() {
        assertEquals(CompassSector.N, WidgetDetail.compassSector(0.0))
        assertEquals(CompassSector.N, WidgetDetail.compassSector(22.4))
        assertEquals(CompassSector.NE, WidgetDetail.compassSector(22.5))
        assertEquals(CompassSector.E, WidgetDetail.compassSector(90.0))
        assertEquals(CompassSector.SW, WidgetDetail.compassSector(225.0))
        assertEquals(CompassSector.NW, WidgetDetail.compassSector(337.4))
        assertEquals(CompassSector.N, WidgetDetail.compassSector(337.5))
        assertEquals(CompassSector.N, WidgetDetail.compassSector(360.0))
        assertEquals(CompassSector.N, WidgetDetail.compassSector(-22.5))
        assertEquals(CompassSector.NE, WidgetDetail.compassSector(-337.5))
    }

    @Test
    fun `beaufort thresholds and wind text cover kmh beaufort and locales`() {
        assertEquals(0, WidgetDetail.beaufort(0.9))
        assertEquals(1, WidgetDetail.beaufort(1.0))
        assertEquals(2, WidgetDetail.beaufort(11.9))
        assertEquals(3, WidgetDetail.beaufort(12.0))
        assertEquals(4, WidgetDetail.beaufort(20.0))
        assertEquals(12, WidgetDetail.beaufort(200.0))
        assertEquals(0, WidgetDetail.beaufort(-3.0))
        assertEquals(19, WidgetDetail.windSpeedValue(18.6, WindUnit.KMH))
        assertEquals(3, WidgetDetail.windSpeedValue(18.6, WindUnit.BEAUFORT))

        assertEquals(
            "SW 19",
            WidgetDetail.windText(225.0, 18.6, WindUnit.KMH, englishDirections),
        )
        assertEquals(
            "SW 3",
            WidgetDetail.windText(225.0, 18.6, WindUnit.BEAUFORT, englishDirections),
        )
        assertEquals(
            "NO 3",
            WidgetDetail.windText(45.0, 12.0, WindUnit.BEAUFORT, germanDirections),
        )
        assertEquals(
            "O 12",
            WidgetDetail.windText(90.0, 12.4, WindUnit.KMH, germanDirections),
        )
        assertEquals("--", WidgetDetail.windText(null, 12.0, WindUnit.KMH, englishDirections))
        assertEquals("--", WidgetDetail.windText(90.0, null, WindUnit.KMH, englishDirections))
    }

    private fun at(local: String): Long =
        OffsetDateTime.parse(local).toInstant().toEpochMilli()

    @Test
    fun `precipitation text covers probability times ongoing and missing window`() {
        val before = at("2026-12-17T14:00:00+01:00")
        val atStart = at("2026-12-17T15:00:00+01:00")
        val afterStart = at("2026-12-17T15:30:00+01:00")
        val atEnd = at("2026-12-17T17:00:00+01:00")
        val afterEnd = at("2026-12-17T18:00:00+01:00")
        val dry = PrecipWindow(probMax = 2, startsAt = null, endsAt = null, ongoing = false)
        assertEquals("2%", WidgetDetail.precipitationText(dry, before, is24Hour = true))
        assertEquals("--", WidgetDetail.precipitationText(null, before, is24Hour = true))
        assertEquals(
            "--",
            WidgetDetail.precipitationText(
                PrecipWindow(probMax = null, startsAt = null, endsAt = null, ongoing = false),
                before,
                is24Hour = true,
            ),
        )
        val later = PrecipWindow(
            probMax = 60,
            startsAt = "2026-12-17T15:00:00+01:00",
            endsAt = "2026-12-17T17:00:00+01:00",
            ongoing = false,
        )
        assertEquals("60% 15-17", WidgetDetail.precipitationText(later, before, is24Hour = true))
        assertEquals(
            "60% 3-5 PM",
            WidgetDetail.precipitationText(
                later,
                before,
                is24Hour = false,
                locale = Locale.US,
            ),
        )
        // Start has passed while the end is still ahead: show as ongoing.
        assertEquals("60% -17", WidgetDetail.precipitationText(later, atStart, is24Hour = true))
        assertEquals("60% -17", WidgetDetail.precipitationText(later, afterStart, is24Hour = true))
        assertEquals(
            "60% -5 PM",
            WidgetDetail.precipitationText(
                later,
                afterStart,
                is24Hour = false,
                locale = Locale.US,
            ),
        )
        // End has passed: hide both times but keep the probability.
        assertEquals("60%", WidgetDetail.precipitationText(later, atEnd, is24Hour = true))
        assertEquals("60%", WidgetDetail.precipitationText(later, afterEnd, is24Hour = true))
        assertEquals(
            "60%",
            WidgetDetail.precipitationText(later, afterEnd, is24Hour = false),
        )
        val ongoing = PrecipWindow(
            probMax = 60,
            startsAt = null,
            endsAt = "2026-12-17T17:00:00+01:00",
            ongoing = true,
        )
        assertEquals("60% -17", WidgetDetail.precipitationText(ongoing, before, is24Hour = true))
        assertEquals(
            "60% -5 PM",
            WidgetDetail.precipitationText(
                ongoing,
                before,
                is24Hour = false,
                locale = Locale.US,
            ),
        )
        assertEquals("60%", WidgetDetail.precipitationText(ongoing, afterEnd, is24Hour = true))
        val openEndedStarted = PrecipWindow(
            probMax = 40,
            startsAt = "2026-12-17T15:00:00+01:00",
            endsAt = null,
            ongoing = false,
        )
        assertEquals(
            "40%",
            WidgetDetail.precipitationText(openEndedStarted, afterStart, is24Hour = true),
        )
        assertEquals(
            "40% 15-",
            WidgetDetail.precipitationText(openEndedStarted, before, is24Hour = true),
        )
        val noProbability = later.copy(probMax = null)
        assertEquals("--", WidgetDetail.precipitationText(noProbability, afterEnd, is24Hour = true))
    }

    @Test
    fun `detail contents format feels like with degree and all slots`() {
        val settings = WidgetDisplaySettings(
            slots = listOf(
                DetailMetric.FEELS_LIKE,
                DetailMetric.HUMIDITY,
                DetailMetric.WIND,
                DetailMetric.PRECIPITATION,
                DetailMetric.PRESSURE,
            ),
            windUnit = WindUnit.KMH,
        )
        val contents = WidgetDetail.contents(
            snapshot = snapshot(),
            settings = settings,
            temperatureUnit = TemperatureUnit.CELSIUS,
            directionLabels = englishDirections,
            is24Hour = true,
            nowMillis = at("2026-12-17T10:00:00+01:00"),
            locale = Locale.US,
        )
        assertEquals(listOf("1°", "77%", "SW 19", "2%", "1013"), contents.map { it.text })
        assertEquals(
            listOf("feels", "humidity", "wind_sw", "precip", "pressure"),
            contents.map { it.iconName },
        )

        val fahrenheit = WidgetDetail.contents(
            snapshot = snapshot(feelsLike = 1.0, uv = 2.6),
            settings = WidgetDisplaySettings(
                slots = listOf(
                    DetailMetric.FEELS_LIKE,
                    DetailMetric.UV,
                    DetailMetric.NONE,
                    DetailMetric.NONE,
                    DetailMetric.NONE,
                ),
                windUnit = WindUnit.BEAUFORT,
            ),
            temperatureUnit = TemperatureUnit.FAHRENHEIT,
            directionLabels = germanDirections,
            is24Hour = true,
            nowMillis = at("2026-12-17T10:00:00+01:00"),
            locale = Locale.GERMAN,
        )
        assertEquals("34°", fahrenheit[0].text)
        assertEquals("3", fahrenheit[1].text)
        assertEquals("", fahrenheit[2].text)
        assertNull(fahrenheit[2].iconName)
    }

    @Test
    fun `missing current values and null snapshot use placeholders`() {
        val missing = WidgetDetail.contents(
            snapshot = snapshot(
                feelsLike = null,
                humidity = null,
                windSpeed = null,
                windDir = null,
                pressure = null,
                uv = null,
                precip = null,
            ),
            settings = WidgetDisplaySettings(),
            temperatureUnit = TemperatureUnit.CELSIUS,
            directionLabels = englishDirections,
            is24Hour = true,
            nowMillis = at("2026-12-17T10:00:00+01:00"),
        )
        assertEquals(listOf("--", "--", "--", "--", "--"), missing.map { it.text })
        assertEquals(listOf("feels", "humidity", null, "precip", "pressure"), missing.map { it.iconName })

        val empty = WidgetDetail.contents(
            snapshot = null,
            settings = WidgetDisplaySettings(),
            temperatureUnit = TemperatureUnit.CELSIUS,
            directionLabels = englishDirections,
            is24Hour = true,
            nowMillis = at("2026-12-17T10:00:00+01:00"),
        )
        assertEquals(listOf("--", "--", "--", "--", "--"), empty.map { it.text })
        assertTrue(empty.all { it.iconName == null })
    }

    @Test
    fun `labels localize clock date weekday and temperature in German and English`() {
        val berlin = ZoneId.of("Europe/Berlin")
        val instant = java.time.Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val today = LocalDate.of(2026, 12, 17)
        val de = Locale.forLanguageTag("de-DE")
        val us = Locale.forLanguageTag("en-US")
        val gb = Locale.forLanguageTag("en-GB")

        assertEquals("Do., 17. Dez.", WidgetLabels.formatDate(instant, de, "EEE, d. MMM", berlin))
        assertEquals("Thu, 17 Dec", WidgetLabels.formatDate(instant, gb, "EEE, d MMM", berlin))
        assertEquals("Thu, Dec 17", WidgetLabels.formatDate(instant, us, "EEE, MMM d", berlin))
        assertEquals("Heute", WidgetLabels.dayLabel("2026-12-17", today, de, "Heute"))
        assertEquals("Fr.", WidgetLabels.dayLabel("2026-12-18", today, de, "Heute"))
        assertEquals("Today", WidgetLabels.dayLabel("2026-12-17", today, us, "Today"))
        assertEquals("Fri", WidgetLabels.dayLabel("2026-12-18", today, us, "Today"))
        assertEquals("--", WidgetLabels.dayLabel("bad-date", today, us, "Today"))

        assertEquals("04:05", WidgetLabels.formatClock(4, 5, de, is24Hour = true))
        assertEquals("04:05", WidgetLabels.formatClock(4, 5, us, is24Hour = true))
        assertEquals("4:05 AM", WidgetLabels.formatClock(4, 5, us, is24Hour = false))
        assertEquals("4:05 PM", WidgetLabels.formatClock(16, 5, us, is24Hour = false))
        assertEquals("12:00 AM", WidgetLabels.formatClock(0, 0, us, is24Hour = false))
        assertEquals("12:00 PM", WidgetLabels.formatClock(12, 0, us, is24Hour = false))

        assertEquals(
            "Berlin 4°",
            WidgetLabels.currentLine(" Berlin ", 4.2, TemperatureUnit.CELSIUS, Locale.GERMAN),
        )
        assertEquals(
            "Berlin 40°",
            WidgetLabels.currentLine("Berlin", 4.2, TemperatureUnit.FAHRENHEIT, Locale.US),
        )
        assertEquals(
            "6°/-1°",
            WidgetLabels.tempRange(6.0, -1.0, TemperatureUnit.CELSIUS, Locale.US),
        )
        assertEquals(
            "-- 4°",
            WidgetLabels.currentLine("  ", 4.2, TemperatureUnit.CELSIUS, Locale.US),
        )
    }

    @Test
    fun `forecast skips past dates and passes snapshot dates to Breezy taps`() {
        val daily = snapshot().daily
        val today = LocalDate.of(2026, 12, 17)
        val slots = WidgetForecast.slots(daily, today)
        assertEquals(5, slots.size)
        assertEquals(
            listOf("2026-12-17", "2026-12-18", "2026-12-19", "2026-12-20", "2026-12-21"),
            slots.map { it?.date?.toString() },
        )

        val targets = BreezyForecastIntents.targets(daily, today)
        assertEquals(listOf(0, 1, 2, 3, 4), targets.map { it?.column })
        assertEquals(
            listOf("2026-12-17", "2026-12-18", "2026-12-19", "2026-12-20", "2026-12-21"),
            targets.map { it?.date },
        )
        assertEquals(
            BreezyForecastTarget(1, "2026-12-18"),
            BreezyForecastIntents.targetForColumn(daily, today, 1),
        )
        assertNull(BreezyForecastIntents.targetForColumn(daily, today, 5))
        assertNull(BreezyForecastIntents.targetForColumn(daily, today, -1))

        val few = daily.take(3)
        val partial = BreezyForecastIntents.targets(few, today)
        assertEquals(listOf("2026-12-17", null, null, null, null), partial.map { it?.date })
        assertEquals(
            List(5) { null },
            BreezyForecastIntents.targets(daily, LocalDate.of(2027, 1, 1)),
        )
    }

    @Test
    fun `Breezy intents use package specific action index extra and distinct codes`() {
        assertEquals(
            "org.breezyweather.ACTION_SHOW_DAILY_FORECAST",
            BreezyForecastIntents.actionFor("org.breezyweather"),
        )
        assertEquals(
            "org.breezyweather.debug.ACTION_SHOW_DAILY_FORECAST",
            BreezyForecastIntents.actionFor("org.breezyweather.debug"),
        )
        assertEquals("DAILY_INDEX", BreezyForecastIntents.KEY_DAILY_INDEX)
        assertEquals(
            "org.breezyweather",
            BreezyForecastIntents.resolvePackage { true },
        )
        assertEquals(
            "org.breezyweather",
            BreezyForecastIntents.resolvePackage {
                it == "org.breezyweather" || it == "org.breezyweather.debug"
            },
        )
        assertEquals(
            "org.breezyweather.debug",
            BreezyForecastIntents.resolvePackage { it == "org.breezyweather.debug" },
        )
        assertNull(BreezyForecastIntents.resolvePackage { false })
        assertNull(BreezyForecastIntents.resolvePackage { it == "org.example.other" })
        val codes = (0 until 5).map(BreezyForecastIntents::requestCodeForColumn)
        assertEquals(5, codes.toSet().size)
        assertFalse(codes.contains(BreezyForecastIntents.requestCodeForColumn(0) + 5))
    }
}
