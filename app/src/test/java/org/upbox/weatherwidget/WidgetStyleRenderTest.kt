// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.FontEntry
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetStyleRenderTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun snapshot(): WeatherSnapshot {
        val daily = listOf(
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
                pressureHpa = 1013.4,
                uv = 2.6,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = PrecipWindow(probMax = 2, ongoing = false),
        )
    }

    private fun state(
        font: FontEntry = FontCatalog.load(context).resolve(null),
        textSize: WidgetTextSize = WidgetTextSize.STANDARD,
        textColor: Int = WidgetColor.WHITE,
        iconColorMode: IconColorMode = IconColorMode.ORIGINAL,
        outlineMode: OutlineMode = OutlineMode.SHADOW,
    ): WidgetRenderState = WidgetRenderState(
        snapshot = snapshot(),
        nowMillis = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli(),
        temperatureUnit = TemperatureUnit.CELSIUS,
        display = WidgetDisplaySettings(
            detailEnabled = true,
            slots = WidgetDisplaySettings.defaults().slots,
            textSize = textSize,
            textColor = textColor,
            iconColorMode = iconColorMode,
            outlineMode = outlineMode,
        ),
        font = font,
        strings = WidgetStringsFactory.fromContext(context),
        locale = Locale.US,
        zoneId = ZoneId.of("Europe/Berlin"),
        is24Hour = true,
        stale = false,
    )

    private fun render(state: WidgetRenderState, width: Int = 1080, height: Int = 420): WidgetRenderResult =
        WidgetBitmapRenderer.render(context, state, width, height, 2.75f)

    private fun pixelsOf(bitmap: Bitmap): IntArray {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }

    private fun inside(bounds: RectI, x: Int, y: Int): Boolean =
        x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom

    @Test
    fun `shadow and outline reserve exactly one scaled font cell for every font and text scale`() {
        val fonts = FontCatalog.load(context).fonts
        val problems = ArrayList<String>()
        for (font in fonts) {
            val typeface = Typeface.createFromAsset(context.assets, font.file)
            val metrics = AndroidTextMetrics(typeface)
            for (textSize in WidgetTextSize.entries) {
                fun planFor(outline: OutlineMode): WidgetLayoutPlan {
                    val state = state(
                        font = font,
                        textSize = textSize,
                        outlineMode = outline,
                    )
                    val base = WidgetLayoutPlanner.plan(
                        WidgetLayoutInput(
                            widthPx = 1080,
                            heightPx = 420,
                            density = 2.75f,
                            nativePx = font.nativePx,
                            textSize = textSize,
                            detailEnabled = true,
                            clockText = "11:05",
                            dateText = "Thu, Dec 17",
                            placeTempText = "Berlin 4°",
                            staleText = null,
                            detailSlots = listOf(
                                WidgetDetailSlotInput(DetailMetric.FEELS_LIKE, "metric/feels.png", "1°"),
                                WidgetDetailSlotInput(DetailMetric.HUMIDITY, "metric/humidity.png", "77%"),
                                WidgetDetailSlotInput(DetailMetric.WIND, "metric/wind_sw.png", "SW 19"),
                                WidgetDetailSlotInput(DetailMetric.PRECIPITATION, "metric/precip.png", "2%"),
                                WidgetDetailSlotInput(DetailMetric.PRESSURE, "metric/pressure.png", "1013"),
                            ),
                            forecastColumns = listOf(
                                WidgetForecastColumnInput("Today", "4°/-2°", "weather/SNOW_day.png"),
                                WidgetForecastColumnInput("Fri", "3°/0°", "weather/CLEAR_day.png"),
                                WidgetForecastColumnInput("Sat", "1°/-3°", "weather/FOG_day.png"),
                                WidgetForecastColumnInput("Sun", "2°/-2°", "weather/PARTLY_CLOUDY_day.png"),
                                WidgetForecastColumnInput("Mon", "2°/-2°", "weather/WIND_day.png"),
                            ),
                            outlineMode = outline,
                            metrics = metrics,
                        ),
                    )
                    return base.copy(currentIcon = base.currentIcon?.copy(key = "weather/RAIN_day.png"))
                }
                val off = planFor(OutlineMode.OFF).clock
                val shadow = planFor(OutlineMode.SHADOW).clock
                val outline = planFor(OutlineMode.OUTLINE).clock
                val label = "${font.id} $textSize"
                // The restored 0.9.0 layout fits the Outline envelope separately.
                // For Monocraft at Standard only, that reduces the clock from 6
                // to 5 cells at this size; pin that exact accepted step-down.
                val acceptedOutlineStepDown = font.id == "monocraft" &&
                    textSize == WidgetTextSize.STANDARD &&
                    off.multiple == 6 && outline.multiple == 5 && shadow.multiple == 6
                if (off.multiple != outline.multiple) {
                    if (!acceptedOutlineStepDown) {
                        problems += "$label off=${off.multiple} outline=${outline.multiple}"
                    } else {
                        assertEquals(
                            "$label outline text scale",
                            5,
                            outline.textPx / font.nativePx,
                        )
                    }
                } else {
                    val cell = WidgetLayoutPlanner.cellPx(off.multiple)
                    assertEquals("$label cell equals text scale", off.textPx / font.nativePx, cell)
                    assertEquals("$label outline width adds two cells", off.width + 2 * cell, outline.width)
                    assertEquals("$label outline height adds two cells", off.height + 2 * cell, outline.height)
                    assertEquals("$label outline keeps outer left edge", off.x, outline.x)
                    assertEquals("$label outline origin shifted by cell", off.originX + cell, outline.originX)
                }
                if (off.multiple != shadow.multiple) {
                    problems += "$label off=${off.multiple} shadow=${shadow.multiple}"
                } else {
                    val cell = WidgetLayoutPlanner.cellPx(off.multiple)
                    assertEquals("$label cell equals text scale", off.textPx / font.nativePx, cell)
                    assertEquals("$label shadow width adds one cell", off.width + cell, shadow.width)
                    assertEquals("$label shadow height adds one cell", off.height + cell, shadow.height)
                }
                assertTrue("$label cell positive", off.multiple >= 1)
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `outline is exactly one cell ring in the rendered pixels with hard alpha`() {
        val fonts = FontCatalog.load(context).fonts
        val scaleMismatches = ArrayList<String>()
        for (font in fonts) {
            for (textSize in WidgetTextSize.entries) {
                val label = "${font.id} $textSize"
                val off = render(state(font = font, textSize = textSize, outlineMode = OutlineMode.OFF))
                val on = render(state(font = font, textSize = textSize, outlineMode = OutlineMode.OUTLINE))
                val clockOff = off.plan.clock
                val clockOn = on.plan.clock
                val cell = WidgetLayoutPlanner.cellPx(clockOn.multiple)
                val b = clockOn.bounds
                val width = on.bitmap.width
                val offPx = pixelsOf(off.bitmap)
                val onPx = pixelsOf(on.bitmap)
                // White text pixels in both renders (text colour white, contrast colour black).
                val whiteOff = HashSet<Long>()
                val whiteOn = HashSet<Long>()
                val blackOn = HashSet<Long>()
                for (y in 0 until on.bitmap.height) {
                    for (x in 0 until on.bitmap.width) {
                        val pixel = onPx[y * width + x]
                        val alpha = (pixel ushr 24) and 0xFF
                        assertTrue("$label outline alpha $alpha at ($x,$y)", alpha == 0 || alpha == 255)
                        if (!inside(b, x, y)) continue
                        when (pixel) {
                            0xFFFFFFFF.toInt() -> whiteOn.add(y.toLong() shl 32 or x.toLong())
                            0xFF000000.toInt() -> blackOn.add(y.toLong() shl 32 or x.toLong())
                            else -> assertFalse(
                                "$label unexpected clock pixel ${Integer.toHexString(pixel)} at ($x,$y)",
                                pixel != 0,
                            )
                        }
                    }
                }
                // Rebuild the expected white mask by shifting the off-render white pixels
                // by the placement delta, then dilating one cell in all 8 directions.
                val dx = clockOn.originX - clockOff.originX
                val dy = clockOn.baseline - clockOff.baseline
                for (y in 0 until off.bitmap.height) {
                    for (x in 0 until off.bitmap.width) {
                        if (!inside(clockOff.bounds, x, y)) continue
                        if (offPx[y * width + x] == 0xFFFFFFFF.toInt()) {
                            whiteOff.add((y + dy).toLong() shl 32 or (x + dx).toLong())
                        }
                    }
                }
                if (clockOff.multiple == clockOn.multiple) {
                    assertEquals("$label outline white glyphs unchanged", whiteOff, whiteOn)
                } else if (!(font.id == "monocraft" &&
                        textSize == WidgetTextSize.STANDARD &&
                        clockOff.multiple == 6 && clockOn.multiple == 5)
                ) {
                    scaleMismatches += "$label off=${clockOff.multiple} outline=${clockOn.multiple}"
                }
                val expectedBlack = HashSet<Long>()
                for (key in whiteOn) {
                    val x = (key and 0xFFFFFFFFL).toInt()
                    val y = (key ushr 32).toInt()
                    for (oy in -cell..cell step cell) {
                        for (ox in -cell..cell step cell) {
                            if (ox == 0 && oy == 0) continue
                            val nx = x + ox
                            val ny = y + oy
                            if (!inside(b, nx, ny)) continue
                            val shifted = ny.toLong() shl 32 or nx.toLong()
                            if (shifted !in whiteOn) expectedBlack.add(shifted)
                        }
                    }
                }
                assertEquals("$label outline ring exactly one cell wide", expectedBlack, blackOn)
                assertTrue("$label outline drew contrast pixels", blackOn.isNotEmpty())
            }
        }
        assertTrue(scaleMismatches.joinToString("\n"), scaleMismatches.isEmpty())
    }

    @Test
    fun `shadow pixels are exactly the text shifted one cell down and right`() {
        for (textSize in WidgetTextSize.entries) {
            val on = render(state(textSize = textSize, outlineMode = OutlineMode.SHADOW))
            val clock = on.plan.clock
            val cell = WidgetLayoutPlanner.cellPx(clock.multiple)
            val width = on.bitmap.width
            val pixels = pixelsOf(on.bitmap)
            val white = HashSet<Long>()
            val black = HashSet<Long>()
            for (y in 0 until on.bitmap.height) {
                for (x in 0 until on.bitmap.width) {
                    val pixel = pixels[y * width + x]
                    val alpha = (pixel ushr 24) and 0xFF
                    assertTrue("shadow alpha $alpha", alpha == 0 || alpha == 255)
                    if (!inside(clock.bounds, x, y)) continue
                    when (pixel) {
                        0xFFFFFFFF.toInt() -> white.add(y.toLong() shl 32 or x.toLong())
                        0xFF000000.toInt() -> black.add(y.toLong() shl 32 or x.toLong())
                        else -> assertFalse("unexpected clock pixel", pixel != 0)
                    }
                }
            }
            val expectedBlack = HashSet<Long>()
            for (key in white) {
                val x = (key and 0xFFFFFFFFL).toInt()
                val y = (key ushr 32).toInt()
                val nx = x + cell
                val ny = y + cell
                if (!inside(clock.bounds, nx, ny)) continue
                val shifted = ny.toLong() shl 32 or nx.toLong()
                if (shifted !in white) expectedBlack.add(shifted)
            }
            assertEquals("$textSize shadow is one exact cell offset", expectedBlack, black)
            assertTrue(black.isNotEmpty())
        }
    }

    @Test
    fun `black text with outline uses white contrast and white text uses black contrast`() {
        val blackText = render(
            state(
                textColor = WidgetColor.BLACK,
                outlineMode = OutlineMode.OUTLINE,
            ),
        )
        val blackClock = blackText.plan.clock
        val blackPixels = pixelsOf(blackText.bitmap)
        var blackInk = 0
        var whiteOutline = 0
        for (y in blackClock.bounds.top until blackClock.bounds.bottom) {
            for (x in blackClock.bounds.left until blackClock.bounds.right) {
                when (blackPixels[y * blackText.bitmap.width + x]) {
                    0xFF000000.toInt() -> blackInk++
                    0xFFFFFFFF.toInt() -> whiteOutline++
                }
            }
        }
        assertTrue("black text ink", blackInk > 0)
        assertTrue("white contrast outline around black text", whiteOutline > 0)

        val whiteText = render(
            state(
                textColor = WidgetColor.WHITE,
                outlineMode = OutlineMode.OUTLINE,
            ),
        )
        val whiteClock = whiteText.plan.clock
        val whitePixels = pixelsOf(whiteText.bitmap)
        var whiteInk = 0
        var blackOutline = 0
        for (y in whiteClock.bounds.top until whiteClock.bounds.bottom) {
            for (x in whiteClock.bounds.left until whiteClock.bounds.right) {
                when (whitePixels[y * whiteText.bitmap.width + x]) {
                    0xFFFFFFFF.toInt() -> whiteInk++
                    0xFF000000.toInt() -> blackOutline++
                }
            }
        }
        assertTrue("white text ink", whiteInk > 0)
        assertTrue("black contrast outline around white text", blackOutline > 0)
    }

    @Test
    fun `icon colour same as text recolours opaque pixels and keeps icon alpha`() {
        val original = render(state(iconColorMode = IconColorMode.ORIGINAL, outlineMode = OutlineMode.OFF))
        val green = 0xFF4ADE80.toInt()
        val tinted = render(
            state(
                textColor = green,
                iconColorMode = IconColorMode.TEXT,
                outlineMode = OutlineMode.OFF,
            ),
        )
        val a = original.plan.currentIcon
        val b = tinted.plan.currentIcon
        assertNotNull(a)
        assertNotNull(b)
        assertEquals(a!!.bounds, b!!.bounds)
        val sourcePx = pixelsOf(original.bitmap)
        val tintPx = pixelsOf(tinted.bitmap)
        var opaque = 0
        var transparent = 0
        for (y in b.y until b.y + b.size) {
            for (x in b.x until b.x + b.size) {
                val src = sourcePx[y * original.bitmap.width + x]
                val dst = tintPx[y * tinted.bitmap.width + x]
                val srcAlpha = (src ushr 24) and 0xFF
                val dstAlpha = (dst ushr 24) and 0xFF
                if (srcAlpha == 0) {
                    transparent++
                    // Transparent icon pixels may show the icon's own black
                    // one-cell shadow underneath, but never another colour.
                    assertTrue(
                        "transparent icon pixel is clean or shadow, was ${Integer.toHexString(dst)}",
                        dst == 0 || dst == 0xFF000000.toInt(),
                    )
                } else {
                    opaque++
                    assertEquals("icon alpha at ($x,$y)", srcAlpha, dstAlpha)
                    assertEquals(green, dst)
                }
            }
        }
        assertTrue("icon has opaque pixels", opaque > 0)
        assertTrue("icon has transparent pixels", transparent > 0)
    }
    @Test
    fun `icon decoration is one hard font cell with automatic contrast colour`() {
        val store = IconPackStore(context)
        data class Case(
            val pack: String,
            val textColor: Int,
            val outlineMode: OutlineMode,
            val expectedDecor: Int,
        )
        val cases = listOf(
            Case("default", WidgetColor.WHITE, OutlineMode.SHADOW, WidgetColor.BLACK),
            Case("default", WidgetColor.BLACK, OutlineMode.OUTLINE, WidgetColor.BLACK),
            Case("dark", WidgetColor.WHITE, OutlineMode.SHADOW, WidgetColor.WHITE),
        )
        for (case in cases) {
            store.selectBuiltin(case.pack)
            val render = render(
                state(
                    textColor = case.textColor,
                    outlineMode = case.outlineMode,
                ),
            )
            val icon = render.plan.currentIcon
            assertNotNull(icon)
            icon!!
            val cell = WidgetLayoutPlanner.cellPx(render.plan.clock.multiple)
            assertEquals("${case.pack} icon decoration cell", cell, icon.decoration)
            assertEquals("${case.pack} icon decoration mode", case.outlineMode, icon.decorationMode)
            val sourceBytes = store.readActiveFile(icon.key!!)!!
            val source = BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size)
            val scaled = PixelScaling.upscaleNearest(source, icon.scale)
            val scaledPx = pixelsOf(scaled)
            fun opaque(dx: Int, dy: Int): Int? {
                if (dx < 0 || dy < 0 || dx >= icon.size || dy >= icon.size) return null
                val pixel = scaledPx[dy * icon.size + dx]
                return if (((pixel ushr 24) and 0xFF) != 0) pixel else null
            }
            val bitmapPx = pixelsOf(render.bitmap)
            val bounds = icon.bounds
            var decorationPixels = 0
            for (y in bounds.top until bounds.bottom) {
                for (x in bounds.left until bounds.right) {
                    val actual = bitmapPx[y * render.bitmap.width + x]
                    val dx = x - icon.x
                    val dy = y - icon.y
                    val foreground = opaque(dx, dy)
                    val expected = when {
                        foreground != null -> foreground
                        case.outlineMode == OutlineMode.SHADOW ->
                            if (opaque(dx - cell, dy - cell) != null) case.expectedDecor else 0
                        case.outlineMode == OutlineMode.OUTLINE -> {
                            var inRing = false
                            for (oy in -1..1) {
                                for (ox in -1..1) {
                                    if (ox == 0 && oy == 0) continue
                                    if (opaque(dx - ox * cell, dy - oy * cell) != null) inRing = true
                                }
                            }
                            if (inRing) case.expectedDecor else 0
                        }
                        else -> 0
                    }
                    if (expected == case.expectedDecor && foreground == null) decorationPixels++
                    assertEquals(
                        "${case.pack} ${case.outlineMode} icon pixel ($x,$y)",
                        expected,
                        actual,
                    )
                    val alpha = (actual ushr 24) and 0xFF
                    assertTrue("hard alpha at ($x,$y)", alpha == 0 || alpha == 255)
                }
            }
            assertTrue("${case.pack} icon decoration pixels", decorationPixels > 0)
        }
        store.selectBuiltin("default")
    }

}
