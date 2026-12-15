// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WeatherBitmapRendererTest {

    private val context = RuntimeEnvironment.getApplication()
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = LocalDate.of(2026, 12, 15)
        .atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun snapshot(
        condition: Condition = Condition.CLEAR,
        isDay: Boolean = true,
        dailyConditions: List<Condition> = listOf(
            Condition.CLEAR,
            Condition.PARTLY_CLOUDY,
            Condition.CLOUDY,
            Condition.RAIN,
            Condition.SNOW,
        ),
    ): WeatherSnapshot {
        val start = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(4.2, condition, isDay),
            daily = dailyConditions.mapIndexed { i, c ->
                Daily(start.plusDays(i.toLong()).toString(), 6.0 - i, -1.0 - i, c)
            },
            updatedAt = now - 60_000L,
            source = WeatherSource.OPEN_METEO,
        )
    }

    private fun state(
        snapshot: WeatherSnapshot? = snapshot(),
        stale: Boolean = false,
        unit: TemperatureUnit = TemperatureUnit.CELSIUS,
        opacity: Int = 100,
    ) = WeatherRenderState(
        snapshot = snapshot,
        stale = stale,
        temperatureUnit = unit,
        opacityPercent = opacity,
        nowMillis = now,
        locale = Locale.GERMAN,
        zoneId = zone,
    )

    private fun nonTransparentPixels(bitmap: android.graphics.Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                if (Color.alpha(bitmap.getPixel(x, y)) != 0) count++
            }
        }
        return count
    }

    @Test
    fun `renders transparent upscaled bitmap with integer nearest neighbour`() {
        val scale = 4
        val bitmap = WeatherBitmapRenderer.render(context, state(), scale)
        assertEquals(144 * scale, bitmap.width)
        assertEquals(72 * scale, bitmap.height)
        assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
        // Native low-res pixel blocks become exact scale x scale squares.
        val native = WeatherBitmapRenderer.renderNative(context, state())
        var checked = 0
        for (y in 0 until native.height) {
            for (x in 0 until native.width) {
                val color = native.getPixel(x, y)
                if (Color.alpha(color) != 0) {
                    val upscaled = bitmap.getPixel(x * scale + scale - 1, y * scale + scale - 1)
                    assertEquals("pixel ($x,$y) colour must be preserved", color, upscaled)
                    checked++
                }
            }
        }
        assertTrue("expected visible pixels", checked > 100)
        native.recycle()
        bitmap.recycle()
    }

    @Test
    fun `only current icon changes between day and night when forecast is day`() {
        val day = WeatherBitmapRenderer.renderNative(context, state(snapshot(isDay = true)))
        val night = WeatherBitmapRenderer.renderNative(context, state(snapshot(isDay = false)))

        // Current icon occupies x 126..141, y 5..20 on the native grid.
        assertNotEquals(
            0,
            nonTransparentPixels(day, 126, 5, 142, 21),
        )
        var diffInCurrentIcon = 0
        for (y in 5 until 21) {
            for (x in 126 until 142) {
                if (day.getPixel(x, y) != night.getPixel(x, y)) diffInCurrentIcon++
            }
        }
        assertTrue("current icon should change", diffInCurrentIcon > 0)

        // Forecast row (y 41..71) must be identical: forecast icons stay day.
        var diffInForecast = 0
        for (y in 41 until 72) {
            for (x in 0 until 144) {
                if (day.getPixel(x, y) != night.getPixel(x, y)) diffInForecast++
            }
        }
        assertEquals(0, diffInForecast)
        day.recycle()
        night.recycle()
    }

    @Test
    fun `stale marker adds visible pixels near top right without empty widget`() {
        val fresh = WeatherBitmapRenderer.renderNative(context, state(stale = false))
        val stale = WeatherBitmapRenderer.renderNative(context, state(stale = true))
        var diffMarker = 0
        for (y in 0 until 26) {
            for (x in 98 until 126) {
                if (fresh.getPixel(x, y) != stale.getPixel(x, y)) diffMarker++
            }
        }
        assertTrue("stale marker must be drawn", diffMarker > 0)
        assertTrue(nonTransparentPixels(stale, 0, 0, 144, 72) > 100)
        fresh.recycle()
        stale.recycle()
    }

    @Test
    fun `null snapshot still renders a non empty placeholder`() {
        val bitmap = WeatherBitmapRenderer.render(context, state(snapshot = null), 2)
        assertEquals(288, bitmap.width)
        assertTrue(nonTransparentPixels(bitmap, 0, 0, bitmap.width, bitmap.height) > 100)
        bitmap.recycle()
    }

    @Test
    fun `opacity scales alpha and fahrenheit changes rendered text`() {
        val full = WeatherBitmapRenderer.render(context, state(opacity = 100), 2)
        val half = WeatherBitmapRenderer.render(context, state(opacity = 50), 2)
        var maxAlpha = 0
        for (y in 0 until half.height step 3) {
            for (x in 0 until half.width step 3) {
                maxAlpha = maxOf(maxAlpha, Color.alpha(half.getPixel(x, y)))
            }
        }
        assertTrue(maxAlpha in 1..130)
        assertTrue(Color.alpha(full.getPixel(0, 0)) == 0)
        full.recycle()
        half.recycle()

        val celsius = WeatherBitmapRenderer.renderNative(
            context,
            state(unit = TemperatureUnit.CELSIUS),
        )
        val fahrenheit = WeatherBitmapRenderer.renderNative(
            context,
            state(unit = TemperatureUnit.FAHRENHEIT),
        )
        var diff = 0
        for (y in 26 until 41) {
            for (x in 80 until 144) {
                if (celsius.getPixel(x, y) != fahrenheit.getPixel(x, y)) diff++
            }
        }
        assertTrue("temperature text should change with unit", diff > 0)
        celsius.recycle()
        fahrenheit.recycle()
    }

    @Test
    fun `renderer clamps scale to the memory cap`() {
        val bitmap = WeatherBitmapRenderer.render(context, state(), scale = 99)
        assertEquals(4, bitmap.width / WeatherBitmapRenderer.NATIVE_WIDTH)
        assertTrue(bitmap.width.toLong() * bitmap.height * 4L <= WidgetSizing.MAX_BITMAP_BYTES)
        bitmap.recycle()
    }
}
