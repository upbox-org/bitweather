// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.TextClock
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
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
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Extra review preview: the whole inflated RemoteViews widget (weather bitmap
 * plus TextClock clock/date overlays) drawn by Robolectric native graphics.
 *
 * The clock/date text is pinned to the fixture values ("12:00", "Di., 15.
 * Dez.") after inflation so the review image matches the fixture date; the
 * live TextClock is not verifiable without a device/launcher.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-rDE-w393dp-h852dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FullWidgetPreviewTest {

    private val context = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Berlin")
    private val fixtureNow = LocalDate.of(2026, 12, 15).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.BREEZY_ONLY
            temperatureUnit = TemperatureUnit.CELSIUS
            opacityPercent = 100
        }
    }

    private fun snapshot(
        isDay: Boolean,
        condition: Condition,
        tempC: Double,
        stale: Boolean = false,
    ): WeatherSnapshot {
        val start = Instant.ofEpochMilli(fixtureNow).atZone(zone).toLocalDate()
        val updatedAt = System.currentTimeMillis() -
            if (stale) 4L * 60L * 60L * 1000L else 60_000L
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(tempC, condition, isDay),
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

    private fun screenshotsDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) {
                return File(dir, "docs/screenshots").apply { mkdirs() }
            }
            dir = dir.parentFile
        }
        error("repo root not found")
    }

    private fun renderAndSave(fileName: String, snapshot: WeatherSnapshot) {
        FileWeatherCache.forContext(context).write(snapshot)
        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = Shadows.shadowOf(manager)
        val widgetId = shadowManager.createWidget(WeatherWidgetProvider::class.java, R.layout.widget_weather)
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
        val width = (250 * 2.625f).toInt().let { if (it % 2 == 0) it else it + 1 }
        val height = (110 * 2.625f).toInt()
        val widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        view.measure(widthSpec, heightSpec)
        view.layout(0, 0, width, height)
        // Pin TextClock text to the fixture values for a deterministic review image.
        view.findViewById<TextClock>(R.id.clock_time).text = "12:00"
        view.findViewById<TextClock>(R.id.clock_date).text = "Di., 15. Dez."
        view.measure(widthSpec, heightSpec)
        view.layout(0, 0, width, height)
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.parseColor("#0B1520"))
        view.draw(canvas)
        val file = File(screenshotsDir(), fileName)
        file.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        out.recycle()
        assertTrue(file.isFile && file.length() > 0)
    }

    @Test
    fun `renders full widget previews for review`() {
        renderAndSave("full_widget_sunny_day.png", snapshot(true, Condition.CLEAR, 4.2))
        renderAndSave("full_widget_rain.png", snapshot(true, Condition.RAIN, 8.4))
        renderAndSave("full_widget_snow.png", snapshot(true, Condition.SNOW, -2.3))
        renderAndSave("full_widget_clear_night.png", snapshot(false, Condition.CLEAR, -1.4))
        renderAndSave("full_widget_rain_stale.png", snapshot(true, Condition.RAIN, 8.4, stale = true))
    }
}
