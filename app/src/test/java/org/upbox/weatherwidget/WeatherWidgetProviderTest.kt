// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.appwidget.AppWidgetManager
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import androidx.work.Configuration
import androidx.work.WorkManager
import org.upbox.weatherwidget.data.SourceMode
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-w393dp-h852dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WeatherWidgetProviderTest {

    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        SharedPrefsWeatherSettings(context).mode = SourceMode.BREEZY_ONLY
    }

    private fun snapshot(updatedAt: Long): WeatherSnapshot {
        val zone = ZoneId.of("Europe/Berlin")
        val start = LocalDate.of(2026, 12, 15).atTime(12, 0).atZone(zone).toLocalDate()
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
            updatedAt = updatedAt,
            source = WeatherSource.OPEN_METEO,
        )
    }

    @Test
    fun `provider renders bitmap clock date description and tap overlays`() {
        val now = System.currentTimeMillis()
        FileWeatherCache.forContext(context).write(snapshot(now - 60_000L))
        SharedPrefsWeatherSettings(context).apply {
            temperatureUnit = TemperatureUnit.CELSIUS
            opacityPercent = 100
        }

        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = Shadows.shadowOf(manager)
        val widgetId = shadowManager.createWidget(
            WeatherWidgetProvider::class.java,
            R.layout.widget_weather,
        )
        manager.updateAppWidgetOptions(
            widgetId,
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
            },
        )
        WeatherWidgetProvider.updateAllWidgets(context)

        val view = shadowManager.getViewFor(widgetId)
        assertNotNull(view)
        val root = view.findViewById<View>(R.id.widget_root)
        assertNotNull(root)
        // Centered scale-4 bitmap (576x288) in a 250x110dp box at 420dpi.
        assertEquals(40, root.paddingLeft)
        assertEquals(40, root.paddingRight)
        assertEquals(0, root.paddingTop)
        assertEquals(1, root.paddingBottom)

        val image = view.findViewById<ImageView>(R.id.weather_bitmap)
        val bitmap = (image.drawable as BitmapDrawable).bitmap
        assertEquals(576, bitmap.width)
        assertEquals(288, bitmap.height)
        val description = image.contentDescription?.toString().orEmpty()
        assertEquals(description, root.contentDescription?.toString())
        assertTrue(description.contains("Berlin"))
        assertTrue(description.contains("4°C"))
        assertTrue(description.contains("Heute clear"))
        assertTrue(!description.contains(context.getString(R.string.widget_content_description_stale)))

        val clock = view.findViewById<TextClock>(R.id.clock_time)
        assertEquals(20f * 4f, clock.textSize, 0.1f)
        assertEquals("HH:mm", clock.format24Hour?.toString())
        val date = view.findViewById<TextClock>(R.id.clock_date)
        assertEquals(10f * 4f, date.textSize, 0.1f)
        assertTrue(date.format24Hour.toString().contains("MMM"))

        listOf(
            R.id.tap_clock,
            R.id.tap_date,
            R.id.tap_weather_top,
            R.id.tap_weather_place,
            R.id.tap_weather_forecast,
        ).forEach { id ->
            val tap = view.findViewById<View>(id)
            assertNotNull(tap)
            assertTrue("tap view $id must be clickable", tap.isClickable)
            assertTrue("tap view $id must have a click listener", tap.hasOnClickListeners())
            assertTrue("tap view $id needs a content description", !tap.contentDescription.isNullOrBlank())
        }
        val tapClock = view.findViewById<View>(R.id.tap_clock)
        tapClock.performClick()
        val started = Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull(started)
    }

    @Test
    fun `stale cached snapshot stays visible with stale marker and description`() {
        val old = System.currentTimeMillis() - 4L * 60L * 60L * 1000L
        FileWeatherCache.forContext(context).write(snapshot(old))

        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = Shadows.shadowOf(manager)
        val widgetId = shadowManager.createWidget(
            WeatherWidgetProvider::class.java,
            R.layout.widget_weather,
        )
        manager.updateAppWidgetOptions(
            widgetId,
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
            },
        )
        WeatherWidgetProvider.updateAllWidgets(context)

        val view = shadowManager.getViewFor(widgetId)
        val image = view.findViewById<ImageView>(R.id.weather_bitmap)
        val bitmap = (image.drawable as BitmapDrawable).bitmap
        assertEquals(576, bitmap.width)
        val description = image.contentDescription?.toString().orEmpty()
        assertTrue(description.contains(context.getString(R.string.widget_content_description_stale)))
        assertTrue(description.contains("Berlin"))
    }

    @Test
    fun `fahrenheit setting changes provider description and text`() {
        FileWeatherCache.forContext(context).write(snapshot(System.currentTimeMillis() - 60_000L))
        SharedPrefsWeatherSettings(context).temperatureUnit = TemperatureUnit.FAHRENHEIT
        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = Shadows.shadowOf(manager)
        val widgetId = shadowManager.createWidget(
            WeatherWidgetProvider::class.java,
            R.layout.widget_weather,
        )
        WeatherWidgetProvider.updateAllWidgets(context)
        val view = shadowManager.getViewFor(widgetId)
        val image = view.findViewById<ImageView>(R.id.weather_bitmap)
        assertTrue(image.contentDescription.toString().contains("40°F"))
    }
}
