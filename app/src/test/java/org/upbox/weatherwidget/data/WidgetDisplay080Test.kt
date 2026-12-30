// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.upbox.weatherwidget.BreezyForecastIntents
import org.upbox.weatherwidget.TestPrecipitationStrings
import org.upbox.weatherwidget.WidgetDetail
import org.upbox.weatherwidget.WidgetForecast
import java.time.LocalDate
import java.util.Locale
import java.time.ZoneId

class WidgetDisplay080Test {

    private fun snapshot(pressureHpa: Double? = 1013.25): WeatherSnapshot {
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
                feelsLikeC = 1.2,
                humidity = 77.4,
                windSpeedKmh = 18.6,
                windDirDeg = 225.0,
                pressureHpa = pressureHpa,
                uv = 2.6,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = PrecipWindow(probMax = 2, ongoing = false),
        )
    }

    @Test
    fun `new display settings default to the 0_7_0 look`() {
        val defaults = WidgetDisplaySettings.defaults()
        assertTrue(defaults.clockRowEnabled)
        assertTrue(defaults.dateRowEnabled)
        assertTrue(defaults.forecastRowEnabled)
        assertTrue(defaults.detailEnabled)
        assertEquals(5, defaults.forecastDays)
        assertEquals(WidgetDateFormat.WEEKDAY_DAY_MONTH, defaults.dateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, defaults.dateCustomPattern)
        assertEquals(WidgetTimeFormat.SYSTEM, defaults.timeFormat)
        assertEquals(PressureUnit.HPA, defaults.pressureUnit)
        assertNull(defaults.clockTapTarget)
        assertNull(defaults.dateTapTarget)
        assertTrue(defaults.allRowsEnabled())
    }

    @Test
    fun `fromStored parses new settings and falls back on invalid values`() {
        val stored = WidgetDisplaySettings.fromStored(
            detailEnabled = true,
            slotKeys = listOf(null, null, null, null, null),
            windUnitKey = "bogus",
            textSizeKey = "bogus",
            clockRowEnabled = false,
            dateRowEnabled = false,
            forecastRowEnabled = false,
            forecastDays = 4,
            dateFormatKey = "numeric",
            timeFormatKey = "24h",
            pressureUnitKey = "mmhg",
            clockTapTarget = " com.example.clock/.ClockActivity ",
            dateTapTarget = "  ",
        )
        assertFalse(stored.clockRowEnabled)
        assertFalse(stored.dateRowEnabled)
        assertFalse(stored.forecastRowEnabled)
        assertFalse(stored.allRowsEnabled())
        assertEquals(4, stored.forecastDays)
        assertEquals(WidgetDateFormat.NUMERIC, stored.dateFormat)
        assertEquals(WidgetTimeFormat.HOUR_24, stored.timeFormat)
        assertEquals(PressureUnit.MMHG, stored.pressureUnit)
        assertEquals("com.example.clock/.ClockActivity", stored.clockTapTarget)
        assertNull(stored.dateTapTarget)

        val invalid = WidgetDisplaySettings.fromStored(
            detailEnabled = true,
            slotKeys = listOf(null, null, null, null, null),
            windUnitKey = null,
            textSizeKey = null,
            forecastDays = 9,
            dateFormatKey = "bogus",
            timeFormatKey = "bogus",
            pressureUnitKey = "bogus",
        )
        assertEquals(5, invalid.forecastDays)
        assertEquals(WidgetDateFormat.WEEKDAY_DAY_MONTH, invalid.dateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, invalid.dateCustomPattern)
        assertEquals(WidgetTimeFormat.SYSTEM, invalid.timeFormat)

        val custom = WidgetDisplaySettings.fromStored(
            detailEnabled = true,
            slotKeys = listOf(null, null, null, null, null),
            windUnitKey = null,
            textSizeKey = null,
            dateFormatKey = "custom",
            dateCustomPattern = "dddd, dd. mmmm yyyy",
            locale = Locale.GERMAN,
        )
        assertEquals(WidgetDateFormat.CUSTOM, custom.dateFormat)
        assertEquals("dddd, dd. mmmm yyyy", custom.dateCustomPattern)

        val brokenCustom = WidgetDisplaySettings.fromStored(
            detailEnabled = true,
            slotKeys = listOf(null, null, null, null, null),
            windUnitKey = null,
            textSizeKey = null,
            dateFormatKey = "custom",
            dateCustomPattern = "TT.MM.JJJJ h",
            locale = Locale.GERMAN,
        )
        assertEquals(WidgetDateFormat.CUSTOM, brokenCustom.dateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, brokenCustom.dateCustomPattern)

        val germanTokens = WidgetDisplaySettings.fromStored(
            detailEnabled = true,
            slotKeys = listOf(null, null, null, null, null),
            windUnitKey = null,
            textSizeKey = null,
            dateFormatKey = "custom",
            dateCustomPattern = "TT.MM.JJJJ",
            locale = Locale.GERMAN,
        )
        assertEquals("TT.MM.JJJJ", germanTokens.dateCustomPattern)
        assertEquals(PressureUnit.HPA, invalid.pressureUnit)
    }

    @Test
    fun `forecast length only accepts 3 4 or 5 days`() {
        assertEquals(3, WidgetForecastLength.normalize(3))
        assertEquals(4, WidgetForecastLength.normalize(4))
        assertEquals(5, WidgetForecastLength.normalize(5))
        assertEquals(5, WidgetForecastLength.normalize(1))
        assertEquals(5, WidgetForecastLength.normalize(6))
    }

    @Test
    fun `pressure conversion is one pure function with known values`() {
        assertEquals(1013.25, PressureUnit.HPA.convertFromHpa(1013.25), 1e-9)
        assertEquals(29.921, PressureUnit.INHG.convertFromHpa(1013.25), 0.001)
        assertEquals(760.0, PressureUnit.MMHG.convertFromHpa(1013.25), 0.001)

        assertEquals(1.0, PressureUnit.INHG.convertFromHpa(33.8638866667), 0.0001)
        assertEquals(1.0, PressureUnit.MMHG.convertFromHpa(1.33322387415), 0.0001)
        assertEquals(0.0, PressureUnit.INHG.convertFromHpa(0.0), 1e-9)
        assertEquals(0.0, PressureUnit.MMHG.convertFromHpa(0.0), 1e-9)

        assertEquals("1013", PressureUnit.HPA.formatFromHpa(1013.25, Locale.US))
        assertEquals("29.92", PressureUnit.INHG.formatFromHpa(1013.25, Locale.US))
        assertEquals("29,92", PressureUnit.INHG.formatFromHpa(1013.25, Locale.GERMANY))
        assertEquals("760", PressureUnit.MMHG.formatFromHpa(1013.25, Locale.GERMANY))
    }

    @Test
    fun `detail pressure slot uses the selected unit while temperature and wind keep working`() {
        fun contents(
            pressureUnit: PressureUnit,
            temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
            windUnit: WindUnit = WindUnit.KMH,
        ) = WidgetDetail.contents(
            snapshot = snapshot(),
            settings = WidgetDisplaySettings(
                slots = listOf(
                    DetailMetric.FEELS_LIKE,
                    DetailMetric.HUMIDITY,
                    DetailMetric.WIND,
                    DetailMetric.PRECIPITATION,
                    DetailMetric.PRESSURE,
                ),
                windUnit = windUnit,
                pressureUnit = pressureUnit,
            ),
            temperatureUnit = temperatureUnit,
            directionLabels = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW"),
            is24Hour = true,
            nowMillis = 1_800_000_000_000L,
            zoneId = ZoneId.of("Europe/Berlin"),
            precipitationStrings = TestPrecipitationStrings.EN,
            locale = Locale.US,
        ).map { it.text }

        assertEquals(listOf("1°", "77%", "SW 19", "2%", "1013"), contents(PressureUnit.HPA))
        assertEquals(listOf("1°", "77%", "SW 19", "2%", "29.92"), contents(PressureUnit.INHG))
        assertEquals(listOf("1°", "77%", "SW 19", "2%", "760"), contents(PressureUnit.MMHG))
        assertEquals(
            listOf("34°", "77%", "SW 3", "2%", "760"),
            contents(
                pressureUnit = PressureUnit.MMHG,
                temperatureUnit = TemperatureUnit.FAHRENHEIT,
                windUnit = WindUnit.BEAUFORT,
            ),
        )
    }

    @Test
    fun `forecast slots honour 3 4 and 5 days while skipping past days`() {
        val daily = snapshot().daily
        val today = LocalDate.of(2026, 12, 17)

        val three = WidgetForecast.slots(daily, today, 3)
        assertEquals(listOf("2026-12-17", "2026-12-18", "2026-12-19"), three.map { it?.date?.toString() })

        val four = WidgetForecast.slots(daily, today, 4)
        assertEquals("2026-12-20", four.last()?.date?.toString())

        val five = WidgetForecast.slots(daily, today, 5)
        assertEquals("2026-12-21", five.last()?.date?.toString())

        val targets = BreezyForecastIntents.targets(daily, today, 3)
        assertEquals(listOf("2026-12-17", "2026-12-18", "2026-12-19"), targets.map { it?.date })
        assertNull(BreezyForecastIntents.targetForColumn(daily, today, 3, 3))
    }
}
