// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RuntimeEnvironment
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Renders the four review fixtures with Robolectric's native graphics and
 * writes PNGs to docs/screenshots/. The widget bitmap itself is transparent;
 * the committed review PNGs are composited on the app's dark background so
 * white text is readable in any image viewer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-rDE-w393dp-h852dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WeatherWidgetSnapshotTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val now = LocalDate.of(2026, 12, 15)
        .atTime(12, 0)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()
    private val locale = Locale.GERMAN

    private fun fixture(
        place: String,
        tempC: Double,
        condition: Condition,
        isDay: Boolean,
        days: List<Triple<Condition, Double, Double>>,
    ): WeatherSnapshot {
        val daily = days.mapIndexed { index, (cond, max, min) ->
            Daily(
                date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(index.toLong()).toString(),
                maxC = max,
                minC = min,
                condition = cond,
            )
        }
        return WeatherSnapshot(
            place = Place(place, 52.52, 13.41),
            current = Current(tempC, condition, isDay),
            daily = daily,
            updatedAt = now - 10 * 60 * 1000L,
            source = WeatherSource.OPEN_METEO,
        )
    }

    private fun renderFixture(
        snapshot: WeatherSnapshot,
        stale: Boolean = false,
        unit: TemperatureUnit = TemperatureUnit.CELSIUS,
    ): Bitmap {
        val context = RuntimeEnvironment.getApplication()
        return WeatherBitmapRenderer.render(
            context = context,
            state = WeatherRenderState(
                snapshot = snapshot,
                stale = stale,
                temperatureUnit = unit,
                opacityPercent = 100,
                nowMillis = now,
                locale = locale,
                zoneId = zone,
            ),
            scale = 4,
        )
    }

    private fun docScreenshotsDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) {
                return File(dir, "docs/screenshots").apply { mkdirs() }
            }
            dir = dir.parentFile
        }
        error("Could not locate repository root from ${System.getProperty("user.dir")}")
    }

    private fun saveReviewPng(bitmap: Bitmap, name: String) {
        val composite = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composite)
        canvas.drawColor(Color.parseColor("#0B1520"))
        canvas.drawBitmap(bitmap, 0f, 0f, Paint().apply { isAntiAlias = false; isFilterBitmap = false })
        val file = File(docScreenshotsDir(), name)
        file.outputStream().use { out ->
            composite.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        composite.recycle()
        assertTrue("snapshot not written: ${file.path}", file.isFile && file.length() > 0)
    }

    @Test
    fun `renders review snapshots for sunny day rain snow and clear night`() {
        val sunny = fixture(
            place = "Berlin",
            tempC = 4.2,
            condition = Condition.CLEAR,
            isDay = true,
            days = listOf(
                Triple(Condition.CLEAR, 6.0, -1.0),
                Triple(Condition.PARTLY_CLOUDY, 5.0, -2.0),
                Triple(Condition.CLOUDY, 4.0, -1.0),
                Triple(Condition.RAIN, 3.0, 0.0),
                Triple(Condition.SNOW, 1.0, -3.0),
            ),
        )
        val rain = fixture(
            place = "Hamburg",
            tempC = 8.4,
            condition = Condition.RAIN,
            isDay = true,
            days = listOf(
                Triple(Condition.RAIN, 9.0, 5.0),
                Triple(Condition.HEAVY_RAIN, 8.0, 4.0),
                Triple(Condition.DRIZZLE, 7.0, 4.0),
                Triple(Condition.CLOUDY, 8.0, 3.0),
                Triple(Condition.PARTLY_CLOUDY, 9.0, 2.0),
            ),
        )
        val snow = fixture(
            place = "München",
            tempC = -2.3,
            condition = Condition.SNOW,
            isDay = true,
            days = listOf(
                Triple(Condition.SNOW, 0.0, -5.0),
                Triple(Condition.SNOW, 1.0, -4.0),
                Triple(Condition.SLEET, 2.0, -2.0),
                Triple(Condition.CLOUDY, 2.0, -3.0),
                Triple(Condition.CLEAR, -1.0, -7.0),
            ),
        )
        val clearNight = fixture(
            place = "Berlin",
            tempC = -1.4,
            condition = Condition.CLEAR,
            isDay = false,
            days = listOf(
                Triple(Condition.CLEAR, 3.0, -2.0),
                Triple(Condition.PARTLY_CLOUDY, 4.0, -1.0),
                Triple(Condition.CLOUDY, 5.0, 0.0),
                Triple(Condition.RAIN, 4.0, 1.0),
                Triple(Condition.SNOW, 2.0, -2.0),
            ),
        )

        val sunnyBitmap = renderFixture(sunny)
        assertEquals(WeatherBitmapRenderer.NATIVE_WIDTH * 4, sunnyBitmap.width)
        assertEquals(WeatherBitmapRenderer.NATIVE_HEIGHT * 4, sunnyBitmap.height)
        // Transparent background: the top-left corner of the actual widget bitmap is clear.
        assertEquals(0, Color.alpha(sunnyBitmap.getPixel(0, 0)))

        saveReviewPng(sunnyBitmap, "weather_sunny_day.png")
        saveReviewPng(renderFixture(rain), "weather_rain.png")
        saveReviewPng(renderFixture(snow), "weather_snow.png")
        saveReviewPng(renderFixture(clearNight), "weather_clear_night.png")
        saveReviewPng(renderFixture(rain, stale = true), "weather_stale_marker.png")

        sunnyBitmap.recycle()
    }
}
