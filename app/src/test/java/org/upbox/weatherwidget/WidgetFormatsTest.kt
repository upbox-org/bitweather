// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.text.format.DateFormat
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.PressureUnit
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTimeFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetFormatsTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val instant = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun snapshot(): WeatherSnapshot {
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
                pressureHpa = 1013.25,
                uv = 2.6,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = PrecipWindow(
                probMax = 2,
                startsAt = "2026-12-17T15:00:00+01:00",
                endsAt = "2026-12-17T17:00:00+01:00",
                ongoing = false,
            ),
        )
    }

    private fun state(
        locale: Locale,
        display: WidgetDisplaySettings,
        systemIs24Hour: Boolean = true,
    ): WidgetRenderState = WidgetRenderState(
        snapshot = snapshot(),
        nowMillis = instant,
        temperatureUnit = TemperatureUnit.CELSIUS,
        display = display,
        font = FontCatalog.load(context).resolve(null),
        strings = WidgetStringsFactory.fromContext(context),
        locale = locale,
        zoneId = berlin,
        is24Hour = systemIs24Hour,
        stale = false,
    )

    @Test
    fun `date format choices use getBestDateTimePattern in English and German`() {
        val expected = mapOf(
            Locale.US to mapOf(
                WidgetDateFormat.WEEKDAY_DAY_MONTH to "Thu, Dec 17",
                WidgetDateFormat.DAY_MONTH to "Dec 17",
                WidgetDateFormat.NUMERIC to "12/17",
            ),
            Locale.GERMAN to mapOf(
                WidgetDateFormat.WEEKDAY_DAY_MONTH to "Do., 17. Dez.",
                WidgetDateFormat.DAY_MONTH to "17. Dez.",
                WidgetDateFormat.NUMERIC to "17.12.",
            ),
        )
        for ((locale, formats) in expected) {
            for ((format, text) in formats) {
                val pattern = DateFormat.getBestDateTimePattern(locale, format.skeleton)
                val actual = WidgetLabels.formatDate(instant, locale, pattern, berlin)
                assertEquals("$locale $format ($pattern)", text, actual)
            }
        }
    }


    @Test
    fun `new weekday numeric date formats use exact dots and locale independent order`() {
        val wednesday = Instant.parse("2026-12-30T10:05:00Z").toEpochMilli()
        val best: (Locale, String) -> String = { locale, skeleton ->
            DateFormat.getBestDateTimePattern(locale, skeleton)
        }
        assertEquals(
            "Wed., 30.12.2026",
            WidgetLabels.formatWidgetDate(
                wednesday, Locale.US, WidgetDateFormat.SHORT_WEEKDAY_NUMERIC, "", berlin, best,
            ),
        )
        assertEquals(
            "Mi., 30.12.2026",
            WidgetLabels.formatWidgetDate(
                wednesday, Locale.GERMAN, WidgetDateFormat.SHORT_WEEKDAY_NUMERIC, "", berlin, best,
            ),
        )
        assertEquals(
            "Wed., 30.12.2026",
            WidgetLabels.formatWidgetDate(
                wednesday, Locale.UK, WidgetDateFormat.SHORT_WEEKDAY_NUMERIC, "", berlin, best,
            ),
        )
        assertEquals(
            "mer., 30.12.2026",
            WidgetLabels.formatWidgetDate(
                wednesday, Locale.FRANCE, WidgetDateFormat.SHORT_WEEKDAY_NUMERIC, "", berlin, best,
            ),
        )
        assertEquals(
            "Wednesday, 30.12.2026",
            WidgetLabels.formatWidgetDate(
                wednesday, Locale.US, WidgetDateFormat.FULL_WEEKDAY_NUMERIC, "", berlin, best,
            ),
        )
        assertEquals(
            "Mittwoch, 30.12.2026",
            WidgetLabels.formatWidgetDate(
                wednesday, Locale.GERMAN, WidgetDateFormat.FULL_WEEKDAY_NUMERIC, "", berlin, best,
            ),
        )
    }

    @Test
    fun `renderer formats new choices and custom patterns and falls back on a broken custom value`() {
        val wednesday = Instant.parse("2026-12-30T10:05:00Z").toEpochMilli()
        val base = WidgetDisplaySettings.defaults()
        fun render(locale: Locale, display: WidgetDisplaySettings) = WidgetBitmapRenderer.render(
            context,
            state(locale, display).copy(nowMillis = wednesday),
            1080,
            420,
            2.75f,
        )
        assertEquals(
            "Wed., 30.12.2026",
            render(Locale.US, base.copy(dateFormat = WidgetDateFormat.SHORT_WEEKDAY_NUMERIC)).dateText,
        )
        assertEquals(
            "Mittwoch, 30.12.2026",
            render(Locale.GERMAN, base.copy(dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC)).dateText,
        )
        assertEquals(
            "30.12.2026",
            render(
                Locale.GERMAN,
                base.copy(
                    dateFormat = WidgetDateFormat.CUSTOM,
                    dateCustomPattern = "TT.MM.JJJJ",
                ),
            ).dateText,
        )
        assertEquals(
            "Mittwoch, 30. Dezember 2026",
            render(
                Locale.GERMAN,
                base.copy(
                    dateFormat = WidgetDateFormat.CUSTOM,
                    dateCustomPattern = "dddd, dd. mmmm yyyy",
                ),
            ).dateText,
        )
        assertEquals(
            "Mi., 30.12.2026",
            render(
                Locale.GERMAN,
                base.copy(
                    dateFormat = WidgetDateFormat.CUSTOM,
                    dateCustomPattern = "dd.mm.yyyy h",
                ),
            ).dateText,
        )
    }

    @Test
    fun `time format choices format 12 and 24 hours in English and German`() {
        val afternoon = mapOf(
            Locale.US to ("4:05 PM" to "16:05"),
            Locale.GERMAN to ("4:05 PM" to "16:05"),
        )
        for ((locale, pair) in afternoon) {
            assertEquals("$locale 12h", pair.first, WidgetLabels.formatClock(16, 5, locale, is24Hour = false))
            assertEquals("$locale 24h", pair.second, WidgetLabels.formatClock(16, 5, locale, is24Hour = true))
            assertEquals("$locale midnight 12h", "12:05 AM", WidgetLabels.formatClock(0, 5, locale, false))
            assertEquals("$locale noon 12h", "12:05 PM", WidgetLabels.formatClock(12, 5, locale, false))
            assertEquals("$locale midnight 24h", "00:05", WidgetLabels.formatClock(0, 5, locale, true))
        }
    }

    @Test
    fun `time format setting resolves system 12 hour and 24 hour`() {
        assertEquals(false, WidgetTimeFormat.SYSTEM.resolveIs24Hour(false))
        assertEquals(true, WidgetTimeFormat.SYSTEM.resolveIs24Hour(true))
        assertEquals(false, WidgetTimeFormat.HOUR_12.resolveIs24Hour(true))
        assertEquals(true, WidgetTimeFormat.HOUR_24.resolveIs24Hour(false))
    }

    @Test
    fun `renderer applies date time pressure and forecast day settings in both locales`() {
        val base = WidgetDisplaySettings.defaults()
        val us = Locale.US
        val de = Locale.GERMAN

        // System 24h keeps 24-hour output; explicit 12h forces AM/PM even when
        // the system preference is 24h, and explicit 24h forces 24-hour output.
        val us12 = WidgetBitmapRenderer.render(
            context,
            state(
                us,
                base.copy(
                    dateFormat = WidgetDateFormat.DAY_MONTH,
                    timeFormat = WidgetTimeFormat.HOUR_12,
                    pressureUnit = PressureUnit.MMHG,
                    forecastDays = 3,
                ),
                systemIs24Hour = true,
            ),
            1080,
            420,
            2.75f,
        )
        assertEquals("11:05 AM", us12.clockText)
        assertEquals("Dec 17", us12.dateText)
        assertEquals("760", us12.detailTexts.last())
        assertEquals(3, us12.forecastLabels.size)
        assertEquals(listOf("Today", "Fri", "Sat"), us12.forecastLabels)
        assertEquals(3, us12.plan.forecastColumns.size)

        val us24 = WidgetBitmapRenderer.render(
            context,
            state(
                us,
                base.copy(
                    dateFormat = WidgetDateFormat.NUMERIC,
                    timeFormat = WidgetTimeFormat.HOUR_24,
                ),
                systemIs24Hour = false,
            ),
            1080,
            420,
            2.75f,
        )
        assertEquals("11:05", us24.clockText)
        assertEquals("12/17", us24.dateText)
        assertEquals("1013", us24.detailTexts.last())
        assertEquals(5, us24.forecastLabels.size)

        val usSystem = WidgetBitmapRenderer.render(
            context,
            state(
                us,
                base.copy(timeFormat = WidgetTimeFormat.SYSTEM),
                systemIs24Hour = false,
            ),
            1080,
            420,
            2.75f,
        )
        assertEquals("11:05 AM", usSystem.clockText)

        val deRender = WidgetBitmapRenderer.render(
            context,
            state(
                de,
                base.copy(
                    dateFormat = WidgetDateFormat.DAY_MONTH,
                    timeFormat = WidgetTimeFormat.HOUR_24,
                    pressureUnit = PressureUnit.INHG,
                    forecastDays = 4,
                ),
                systemIs24Hour = false,
            ),
            1080,
            420,
            2.75f,
        )
        assertEquals("11:05", deRender.clockText)
        assertEquals("17. Dez.", deRender.dateText)
        assertEquals("29,92", deRender.detailTexts.last())
        assertEquals(4, deRender.forecastLabels.size)

        val de12 = WidgetBitmapRenderer.render(
            context,
            state(
                de,
                base.copy(
                    dateFormat = WidgetDateFormat.WEEKDAY_DAY_MONTH,
                    timeFormat = WidgetTimeFormat.HOUR_12,
                ),
                systemIs24Hour = true,
            ),
            1080,
            420,
            2.75f,
        )
        assertEquals("11:05 AM", de12.clockText)
        assertEquals("Do., 17. Dez.", de12.dateText)
    }
}
