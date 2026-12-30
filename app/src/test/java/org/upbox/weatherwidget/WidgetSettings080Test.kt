// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.PressureUnit
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDatePattern
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.WidgetTimeFormat
import org.upbox.weatherwidget.data.WindUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetSettings080Test {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun prefs() = context.getSharedPreferences(
        SharedPrefsWeatherSettings.PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    @Before
    fun setUp() {
        prefs().edit().clear().commit()
    }

    @Test
    fun `reset display settings restores every display default and keeps data settings`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.BREEZY_ONLY
        settings.manualName = "München"
        settings.manualLat = 48.1372
        settings.manualLon = 11.5756
        settings.temperatureUnit = TemperatureUnit.FAHRENHEIT

        settings.widgetDetailEnabled = false
        settings.setWidgetSlot(0, DetailMetric.UV)
        settings.setWidgetSlot(1, DetailMetric.NONE)
        settings.widgetWindUnit = WindUnit.BEAUFORT
        settings.widgetTextSize = WidgetTextSize.LARGE
        settings.widgetTextColor = 0xFF123ABC.toInt()
        settings.widgetIconColorMode = IconColorMode.TEXT
        settings.widgetOutlineMode = OutlineMode.OFF
        settings.widgetClockRowEnabled = false
        settings.widgetDateRowEnabled = false
        settings.widgetForecastRowEnabled = false
        settings.widgetForecastDays = 3
        settings.widgetDateFormat = WidgetDateFormat.NUMERIC
        settings.widgetDateCustomPattern = "dd.mm.yyyy"
        settings.widgetTimeFormat = WidgetTimeFormat.HOUR_12
        settings.widgetPressureUnit = PressureUnit.MMHG
        settings.widgetClockTapTarget = "com.example.clock/.ClockActivity"
        settings.widgetDateTapTarget = "com.example.calendar/.CalendarActivity"

        assertTrue(settings.widgetDisplaySettings() != WidgetDisplaySettings.defaults())
        assertTrue(prefs().all.keys.any { it.startsWith("widget_") })

        settings.resetWidgetDisplaySettings()

        assertEquals(WidgetDisplaySettings.defaults(), settings.widgetDisplaySettings())
        assertTrue(
            "display preference keys remain: ${prefs().all.keys.filter { it.startsWith("widget_") }}",
            prefs().all.keys.none { it.startsWith("widget_") },
        )
        assertNull(settings.widgetClockTapTarget)
        assertNull(settings.widgetDateTapTarget)
        assertEquals(WidgetDisplaySettings.defaults(), SharedPrefsWeatherSettings(context).widgetDisplaySettings())

        // Non-display data settings survive the display reset.
        assertEquals(SourceMode.BREEZY_ONLY, settings.mode)
        assertEquals("München", settings.manualName)
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)
        assertEquals(TemperatureUnit.FAHRENHEIT, settings.temperatureUnit)
    }

    @Test
    fun `settings migration from 0_7_0 keeps every stored choice and defaults new settings`() {
        val customColor = 0xFF123ABC.toInt()
        prefs().edit()
            .putString("mode", "OPEN_METEO_ONLY")
            .putString("manual_lat", "48.1372")
            .putString("manual_lon", "11.5756")
            .putString("manual_name", "München")
            .putString("manual_admin_area", "Bavaria")
            .putString("manual_country", "Germany")
            .putBoolean("manual_place_migrated_v1", true)
            .putString("temperature_unit", "FAHRENHEIT")
            .putString("font_id", "micro5")
            .putBoolean("widget_detail_enabled", false)
            .putString("widget_slot_1", "uv")
            .putString("widget_slot_2", "none")
            .putString("widget_slot_3", "wind")
            .putString("widget_slot_4", "precip")
            .putString("widget_slot_5", "pressure")
            .putString("widget_wind_unit", "beaufort")
            .putString("widget_text_size", "large")
            .putInt("widget_text_color", customColor)
            .putString("widget_icon_color", "text")
            .putString("widget_outline", "off")
            .commit()

        val settings = SharedPrefsWeatherSettings(context)
        val display = settings.widgetDisplaySettings()

        assertEquals(SourceMode.OPEN_METEO_ONLY, settings.mode)
        assertEquals("München", settings.manualName)
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)
        assertEquals("Bavaria", settings.manualAdminArea)
        assertEquals("Germany", settings.manualCountry)
        assertEquals(TemperatureUnit.FAHRENHEIT, settings.temperatureUnit)
        assertEquals("micro5", settings.fontId)

        assertEquals(false, display.detailEnabled)
        assertEquals(
            listOf(
                DetailMetric.UV,
                DetailMetric.NONE,
                DetailMetric.WIND,
                DetailMetric.PRECIPITATION,
                DetailMetric.PRESSURE,
            ),
            display.slots,
        )
        assertEquals(WindUnit.BEAUFORT, display.windUnit)
        assertEquals(WidgetTextSize.LARGE, display.textSize)
        assertEquals(customColor, display.textColor)
        assertEquals(IconColorMode.TEXT, display.iconColorMode)
        assertEquals(OutlineMode.OFF, display.outlineMode)

        // New 0.8.0 settings are absent in 0.7.0 prefs and get today's defaults.
        assertTrue(display.clockRowEnabled)
        assertTrue(display.dateRowEnabled)
        assertTrue(display.forecastRowEnabled)
        assertEquals(5, display.forecastDays)
        assertEquals(WidgetDateFormat.WEEKDAY_DAY_MONTH, display.dateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, display.dateCustomPattern)
        assertEquals(WidgetTimeFormat.SYSTEM, display.timeFormat)
        assertEquals(PressureUnit.HPA, display.pressureUnit)
        assertNull(display.clockTapTarget)
        assertNull(display.dateTapTarget)
    }

    @Test
    fun `custom date pattern is stored validated falls back and is reset`() {
        val settings = SharedPrefsWeatherSettings(context)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, settings.widgetDateCustomPattern)

        settings.widgetDateFormat = WidgetDateFormat.CUSTOM
        settings.widgetDateCustomPattern = "dddd, dd. mmmm yyyy"
        assertEquals("dddd, dd. mmmm yyyy", settings.widgetDateCustomPattern)
        assertEquals("dddd, dd. mmmm yyyy", SharedPrefsWeatherSettings(context).widgetDateCustomPattern)
        val customDisplay = settings.widgetDisplaySettings()
        assertEquals(WidgetDateFormat.CUSTOM, customDisplay.dateFormat)
        assertEquals("dddd, dd. mmmm yyyy", customDisplay.dateCustomPattern)

        // Invalid input is not saved; the last valid pattern stays.
        settings.widgetDateCustomPattern = "dd.mm.yyyy h"
        assertEquals("dddd, dd. mmmm yyyy", settings.widgetDateCustomPattern)

        // An unknown or broken stored value falls back to the defaults.
        prefs().edit()
            .putString("widget_date_format", "bogus")
            .putString("widget_date_custom_pattern", "dd.mm.yyyy qqq")
            .commit()
        assertEquals(WidgetDateFormat.WEEKDAY_DAY_MONTH, settings.widgetDateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, settings.widgetDateCustomPattern)
        val fallback = settings.widgetDisplaySettings()
        assertEquals(WidgetDateFormat.WEEKDAY_DAY_MONTH, fallback.dateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, fallback.dateCustomPattern)

        // A stored custom format with a broken pattern keeps the default custom pattern.
        prefs().edit()
            .putString("widget_date_format", "custom")
            .putString("widget_date_custom_pattern", "")
            .commit()
        val brokenCustom = settings.widgetDisplaySettings()
        assertEquals(WidgetDateFormat.CUSTOM, brokenCustom.dateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, brokenCustom.dateCustomPattern)

        settings.resetWidgetDisplaySettings()
        assertEquals(WidgetDateFormat.WEEKDAY_DAY_MONTH, settings.widgetDateFormat)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, settings.widgetDateCustomPattern)
        assertTrue(prefs().all.keys.none { it == "widget_date_custom_pattern" })
    }


    @Test
    fun `settings from 0_8_2 survive the screen update`() {
        val customColor = 0xFF123ABC.toInt()
        prefs().edit()
            .putString("mode", "BREEZY_ONLY")
            .putString("manual_lat", "48.1372")
            .putString("manual_lon", "11.5756")
            .putString("manual_name", "München")
            .putString("manual_admin_area", "Bavaria")
            .putString("manual_country", "Germany")
            .putBoolean("manual_place_migrated_v1", true)
            .putString("last_error", "OPEN_METEO: Open-Meteo network error: offline")
            .putString("temperature_unit", "FAHRENHEIT")
            .putInt("opacity_percent", 65)
            .putString("font_id", "jersey15")
            .putBoolean("widget_detail_enabled", false)
            .putString("widget_slot_1", "uv")
            .putString("widget_slot_2", "none")
            .putString("widget_slot_3", "wind")
            .putString("widget_slot_4", "precip")
            .putString("widget_slot_5", "pressure")
            .putString("widget_wind_unit", "beaufort")
            .putString("widget_text_size", "large")
            .putInt("widget_text_color", customColor)
            .putString("widget_icon_color", "text")
            .putString("widget_outline", "shadow")
            .putBoolean("widget_clock_row_enabled", false)
            .putBoolean("widget_date_row_enabled", false)
            .putBoolean("widget_forecast_row_enabled", false)
            .putInt("widget_forecast_days", 4)
            .putString("widget_date_format", "numeric")
            .putString("widget_time_format", "12h")
            .putString("widget_pressure_unit", "mmhg")
            .putString("widget_clock_tap_target", "com.example.clock/.ClockActivity")
            .putString("widget_date_tap_target", "com.example.calendar/.CalendarActivity")
            .commit()

        val settings = SharedPrefsWeatherSettings(context)
        val display = settings.widgetDisplaySettings()

        assertEquals(SourceMode.BREEZY_ONLY, settings.mode)
        assertEquals("München", settings.manualName)
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)
        assertEquals("Bavaria", settings.manualAdminArea)
        assertEquals("Germany", settings.manualCountry)
        assertEquals(TemperatureUnit.FAHRENHEIT, settings.temperatureUnit)
        assertEquals("OPEN_METEO: Open-Meteo network error: offline", settings.lastError)
        assertEquals("jersey15", settings.fontId)
        assertTrue("legacy other place counts as chosen", settings.manualPlaceChosen)
        assertEquals(65, prefs().getInt("opacity_percent", -1))

        assertEquals(false, display.detailEnabled)
        assertEquals(
            listOf(
                DetailMetric.UV,
                DetailMetric.NONE,
                DetailMetric.WIND,
                DetailMetric.PRECIPITATION,
                DetailMetric.PRESSURE,
            ),
            display.slots,
        )
        assertEquals(WindUnit.BEAUFORT, display.windUnit)
        assertEquals(WidgetTextSize.LARGE, display.textSize)
        assertEquals(customColor, display.textColor)
        assertEquals(IconColorMode.TEXT, display.iconColorMode)
        assertEquals(OutlineMode.SHADOW, display.outlineMode)
        assertEquals(false, display.clockRowEnabled)
        assertEquals(false, display.dateRowEnabled)
        assertEquals(false, display.forecastRowEnabled)
        assertEquals(4, display.forecastDays)
        assertEquals(WidgetDateFormat.NUMERIC, display.dateFormat)
        assertEquals(WidgetTimeFormat.HOUR_12, display.timeFormat)
        assertEquals(PressureUnit.MMHG, display.pressureUnit)
        assertEquals("com.example.clock/.ClockActivity", display.clockTapTarget)
        assertEquals("com.example.calendar/.CalendarActivity", display.dateTapTarget)
    }

    @Test
    fun `defaults equal the documented look with the 0_8_2 outline default`() {
        val defaults = WidgetDisplaySettings.defaults()
        assertEquals(true, defaults.detailEnabled)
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
        assertEquals(WidgetColor.WHITE, defaults.textColor)
        assertEquals(IconColorMode.ORIGINAL, defaults.iconColorMode)
        assertEquals(OutlineMode.OUTLINE, defaults.outlineMode)
    }
}
