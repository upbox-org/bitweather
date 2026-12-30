// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import org.junit.Assert.assertEquals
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
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackInstallResult
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.TestPng
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.PackTestSupport
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetIconOutlineTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun snapshot(): WeatherSnapshot = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41),
        current = Current(
            tempC = 4.2,
            condition = Condition.RAIN,
            isDay = false,
            feelsLikeC = 1.2,
            humidity = 77.4,
            windSpeedKmh = 18.6,
            windDirDeg = 225.0,
            pressureHpa = 1013.4,
            uv = 2.6,
        ),
        daily = listOf(
            Daily("2026-12-17", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-18", 3.0, 0.0, Condition.CLEAR),
            Daily("2026-12-19", 1.0, -3.0, Condition.FOG),
            Daily("2026-12-20", 2.0, -2.0, Condition.PARTLY_CLOUDY),
            Daily("2026-12-21", 2.0, -2.0, Condition.WIND),
        ),
        updatedAt = 1_800_000_000_000L,
        source = WeatherSource.OPEN_METEO,
        precip = PrecipWindow(probMax = 2, ongoing = false),
    )

    private fun render(textSize: WidgetTextSize, width: Int = 864, height: Int = 420, density: Float = 2.75f): WidgetRenderResult {
        val state = WidgetRenderState(
            snapshot = snapshot(),
            nowMillis = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli(),
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = WidgetDisplaySettings(
                detailEnabled = true,
                slots = WidgetDisplaySettings.defaults().slots,
                textSize = textSize,
                textColor = 0xFFFFFFFF.toInt(),
                outlineMode = OutlineMode.OUTLINE,
            ),
            font = FontCatalog.load(context).resolve("micro5"),
            strings = WidgetStringsFactory.fromContext(context),
            locale = Locale.US,
            zoneId = ZoneId.of("Europe/Berlin"),
            is24Hour = true,
            stale = false,
        )
        return WidgetBitmapRenderer.render(context, state, width, height, density)
    }

    private fun pixelsOf(bitmap: Bitmap): IntArray {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }

    /** Every weather icon is one vertical white line, one source pixel wide. */
    private fun linePack(): MutableMap<String, ByteArray> {
        val files = PackTestSupport.loadAssetPack(context)
        val line = TestPng.rgba(16, 16) { x, y ->
            if (x == 7 && y in 2..13) intArrayOf(255, 255, 255, 255) else intArrayOf(0, 0, 0, 0)
        }
        for (path in files.keys.filter { it.startsWith("weather/") }) files[path] = line
        files["pack.json"] = PackTestSupport.packJson("Line Pack")
        return files
    }

    @Test
    fun `thin icon at scale 3 and decoration 4 has a filled outline with no gap`() {
        val store = IconPackStore(context)
        assertTrue(store.install(linePack()) is IconPackInstallResult.Success)
        try {
            val result = render(WidgetTextSize.LARGE)
            val icon = result.plan.forecastColumns.first().icon!!
            assertEquals(OutlineMode.OUTLINE, icon.decorationMode)
            assertEquals(3, icon.scale)
            assertEquals(4, icon.decoration)
            val width = result.bitmap.width
            val pixels = pixelsOf(result.bitmap)
            val ink = HashSet<Long>()
            for (y in icon.y until icon.y + icon.size) {
                for (x in icon.x until icon.x + icon.size) {
                    if (pixels[y * width + x] == 0xFFFFFFFF.toInt()) {
                        ink.add((y.toLong() shl 32) or x.toLong())
                    }
                }
            }
            assertEquals("scaled one-pixel line has 3 x 36 pixels", 108, ink.size)
            val bounds = icon.bounds
            for (y in bounds.top until bounds.bottom) {
                for (x in bounds.left until bounds.right) {
                    val pixel = pixels[y * width + x]
                    val key = (y.toLong() shl 32) or x.toLong()
                    if (key in ink) {
                        assertEquals("ink at ($x,$y)", 0xFFFFFFFF.toInt(), pixel)
                        continue
                    }
                    var distance = Int.MAX_VALUE
                    for (packed in ink) {
                        val ix = (packed and 0xFFFFFFFFL).toInt()
                        val iy = (packed ushr 32).toInt()
                        distance = minOf(distance, max(abs(x - ix), abs(y - iy)))
                    }
                    if (distance <= icon.decoration) {
                        assertEquals("outline pixel at ($x,$y) distance $distance", 0xFF000000.toInt(), pixel)
                    } else {
                        assertEquals("pixel outside distance 4 at ($x,$y) distance $distance", 0, pixel)
                    }
                }
            }
        } finally {
            store.resetToDefault()
        }
    }

    @Test
    fun `outline with scale at least cell is identical to the old drawing`() {
        val store = IconPackStore(context)
        assertTrue(store.install(linePack()) is IconPackInstallResult.Success)
        try {
            for ((textSize, expectedScale, expectedCell) in listOf(
                Triple(WidgetTextSize.STANDARD, 6, 6),
                Triple(WidgetTextSize.COMPACT, 6, 5),
            )) {
                val result = render(textSize)
                val icon = result.plan.currentIcon!!
                assertEquals(OutlineMode.OUTLINE, icon.decorationMode)
                assertEquals("$textSize scale", expectedScale, icon.scale)
                assertEquals("$textSize cell", expectedCell, icon.decoration)
                assertTrue(icon.scale >= icon.decoration)
                val width = result.bitmap.width
                val pixels = pixelsOf(result.bitmap)
                val ink = HashSet<Long>()
                for (y in icon.y until icon.y + icon.size) {
                    for (x in icon.x until icon.x + icon.size) {
                        if (pixels[y * width + x] == 0xFFFFFFFF.toInt()) {
                            ink.add((y.toLong() shl 32) or x.toLong())
                        }
                    }
                }
                assertTrue(ink.isNotEmpty())
                val cell = icon.decoration
                val outline = HashSet<Long>()
                for (packed in ink) {
                    val x = (packed and 0xFFFFFFFFL).toInt()
                    val y = (packed ushr 32).toInt()
                    for (dy in -cell..cell step cell) {
                        for (dx in -cell..cell step cell) {
                            if (dx == 0 && dy == 0) continue
                            val nx = x + dx
                            val ny = y + dy
                            val key = (ny.toLong() shl 32) or nx.toLong()
                            if (key !in ink) outline.add(key)
                        }
                    }
                }
                val bounds = icon.bounds
                for (y in bounds.top until bounds.bottom) {
                    for (x in bounds.left until bounds.right) {
                        val key = (y.toLong() shl 32) or x.toLong()
                        val expected = when {
                            key in ink -> 0xFFFFFFFF.toInt()
                            key in outline -> 0xFF000000.toInt()
                            else -> 0
                        }
                        assertEquals("$textSize pixel at ($x,$y)", expected, pixels[y * width + x])
                    }
                }
            }
        } finally {
            store.resetToDefault()
        }
    }
}
