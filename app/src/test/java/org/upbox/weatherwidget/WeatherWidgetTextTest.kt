// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de")
class WeatherWidgetTextTest {

    private val context = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = LocalDate.of(2026, 12, 15)
        .atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun snapshot(): WeatherSnapshot {
        val start = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(4.2, Condition.CLEAR, true),
            daily = listOf(
                Daily(start.toString(), 6.0, -1.0, Condition.CLEAR),
                Daily(start.plusDays(1).toString(), 5.0, -2.0, Condition.PARTLY_CLOUDY),
                Daily(start.plusDays(2).toString(), 4.0, -1.0, Condition.CLOUDY),
                Daily(start.plusDays(3).toString(), 3.0, 0.0, Condition.RAIN),
                Daily(start.plusDays(4).toString(), 1.0, -3.0, Condition.SNOW),
            ),
            updatedAt = now - 60_000L,
            source = WeatherSource.OPEN_METEO,
        )
    }

    @Test
    fun `german date label shows Heute then short weekday`() {
        val daily = snapshot().daily
        val today = WeatherWidgetText.today(now, zone)
        assertEquals("Heute", context.getString(R.string.widget_today))
        assertEquals(
            "Heute",
            WeatherWidgetText.dayLabel(context, daily[0], today, Locale.GERMAN),
        )
        assertEquals(
            "Mi.",
            WeatherWidgetText.dayLabel(context, daily[1], today, Locale.GERMAN),
        )
    }

    @Test
    fun `english weekday label is short english weekday`() {
        val daily = snapshot().daily
        val today = WeatherWidgetText.today(now, zone)
        assertEquals(
            "Wed",
            WeatherWidgetText.dayLabel(context, daily[1], today, Locale.ENGLISH),
        )
    }

    @Test
    fun `current line and range line switch units`() {
        val snap = snapshot()
        assertEquals("Berlin 4°", WeatherWidgetText.currentLine(snap, TemperatureUnit.CELSIUS, Locale.US))
        assertEquals("Berlin 40°", WeatherWidgetText.currentLine(snap, TemperatureUnit.FAHRENHEIT, Locale.US))
        assertEquals("6°/-1°", WeatherWidgetText.rangeLine(snap.daily[0], TemperatureUnit.CELSIUS, Locale.US))
        assertEquals("43°/30°", WeatherWidgetText.rangeLine(snap.daily[0], TemperatureUnit.FAHRENHEIT, Locale.US))
    }

    @Test
    fun `content description includes full weather text and stale marker`() {
        val snap = snapshot()
        val fresh = WeatherWidgetText.contentDescription(
            context, snap, stale = false, unit = TemperatureUnit.CELSIUS,
            nowMillis = now, locale = Locale.GERMAN, zoneId = zone,
        )
        assertTrue(fresh.contains("Berlin"))
        assertTrue(fresh.contains("clear"))
        assertTrue(fresh.contains("4°C"))
        assertTrue(fresh.contains("Heute clear, max 6°C, min -1°C"))
        assertTrue(fresh.contains("Mi. partly cloudy"))
        assertTrue(fresh.contains("Sa. snow"))
        assertTrue(!fresh.contains(context.getString(R.string.widget_content_description_stale)))

        val stale = WeatherWidgetText.contentDescription(
            context, snap, stale = true, unit = TemperatureUnit.FAHRENHEIT,
            nowMillis = now, locale = Locale.GERMAN, zoneId = zone,
        )
        assertTrue(stale.contains("40°F"))
        assertTrue(stale.contains(context.getString(R.string.widget_content_description_stale)))
    }

    @Test
    fun `empty snapshot description does not crash`() {
        val text = WeatherWidgetText.contentDescription(
            context, null, stale = false, unit = TemperatureUnit.CELSIUS,
            nowMillis = now, locale = Locale.GERMAN, zoneId = zone,
        )
        assertEquals(context.getString(R.string.widget_content_description_empty), text)
    }
}
