// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRowsTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val now = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()

    private val canonicalSizes = listOf(
        "4x2" to (864 to 420),
        "5x2" to (1080 to 420),
        "5x3" to (1080 to 630),
    )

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
                pressureHpa = 1013.4,
                uv = 2.6,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = PrecipWindow(probMax = 2, ongoing = false),
        )
    }

    private fun assertNoClipping(
        plan: WidgetLayoutPlan,
        fontNativePx: Int,
        label: String,
        clockRow: Boolean,
        dateRow: Boolean,
        detailRow: Boolean,
        forecastRow: Boolean,
    ) {
        val whole = RectI(0, 0, plan.widthPx, plan.heightPx)
        assertEquals("$label clock row flag", clockRow, plan.clockRowVisible)
        assertEquals("$label date row flag", dateRow, plan.dateRowVisible)
        assertEquals("$label detail row flag", detailRow, plan.detailRow != null)
        assertEquals("$label forecast row flag", forecastRow, plan.forecastRowVisible)

        if (clockRow) {
            assertTrue("$label row1 inside bitmap", whole.contains(plan.row1))
            assertTrue("$label clock inside row1", plan.row1.contains(plan.clock.bounds))
            assertTrue("$label clock not truncated", !plan.clock.truncated)
            plan.currentIcon?.let { assertTrue("$label icon inside row1", plan.row1.contains(it.bounds)) }
            plan.stale?.let { assertTrue("$label stale inside row1", plan.row1.contains(it.bounds)) }
            plan.currentIcon?.let {
                assertFalse("$label clock/icon overlap", plan.clock.bounds.overlaps(it.bounds))
            }
        } else {
            assertTrue("$label hidden clock text empty", plan.clock.text.isEmpty())
            assertNull("$label hidden clock icon", plan.currentIcon)
            if (dateRow || detailRow || forecastRow) {
                assertNull("$label hidden clock stale", plan.stale)
            } else {
                plan.stale?.let {
                    assertTrue("$label brand stale inside line", plan.row1.contains(it.bounds))
                }
            }
        }

        if (dateRow) {
            assertTrue("$label row2 inside bitmap", whole.contains(plan.row2))
            assertTrue("$label date inside row2", plan.row2.contains(plan.date.bounds))
            assertTrue("$label place inside row2", plan.row2.contains(plan.placeTemp.bounds))
            assertFalse("$label date/place overlap", plan.date.bounds.overlaps(plan.placeTemp.bounds))
            assertFalse("$label date truncated", plan.date.truncated)
            assertFalse("$label place truncated", plan.placeTemp.truncated)
        } else {
            assertTrue("$label hidden date empty", plan.date.text.isEmpty())
            assertTrue("$label hidden place empty", plan.placeTemp.text.isEmpty())
        }

        if (detailRow) {
            val row = plan.detailRow!!
            assertTrue("$label detail row inside bitmap", whole.contains(row))
            val detailBounds = plan.detailSlots.flatMap {
                listOfNotNull(it.text?.bounds, it.icon?.bounds)
            }
            for (i in detailBounds.indices) {
                assertTrue("$label detail inside row", row.contains(detailBounds[i]))
                for (j in i + 1 until detailBounds.size) {
                    assertFalse("$label detail overlap", detailBounds[i].overlaps(detailBounds[j]))
                }
            }
            plan.detailSlots.forEach { slot ->
                slot.text?.let {
                    assertFalse("$label detail truncated: ${it.text}", it.truncated)
                }
            }
        } else {
            assertTrue("$label hidden detail slots", plan.detailSlots.isEmpty())
            assertEquals("$label hidden detail count", 0, plan.detailVisibleSlots)
        }

        if (forecastRow) {
            assertTrue("$label forecast row inside bitmap", whole.contains(plan.forecastRow))
            assertEquals("$label forecast columns", 5, plan.forecastColumns.size)
            plan.forecastColumns.forEach { column ->
                assertTrue(
                    "$label forecast label in column",
                    column.bounds.contains(column.label.bounds),
                )
                assertTrue(
                    "$label forecast temp in column",
                    column.bounds.contains(column.temperature.bounds),
                )
                column.icon?.let {
                    assertTrue("$label forecast icon in column", column.bounds.contains(it.bounds))
                }
                assertFalse(
                    "$label forecast label/temp overlap",
                    column.label.bounds.overlaps(column.temperature.bounds),
                )
                column.icon?.let {
                    assertFalse("$label forecast label/icon overlap", column.label.bounds.overlaps(it.bounds))
                    assertFalse(
                        "$label forecast icon/temp overlap",
                        it.bounds.overlaps(column.temperature.bounds),
                    )
                }
                assertFalse("$label forecast label truncated", column.label.truncated)
                assertFalse("$label forecast temp truncated", column.temperature.truncated)
            }
        } else {
            assertTrue("$label hidden forecast columns", plan.forecastColumns.isEmpty())
        }

        if (!clockRow && !dateRow && !detailRow && !forecastRow) {
            val brand = plan.brand
            assertNotNull("$label brand line", brand)
            assertEquals("$label brand text", "bitweather", brand!!.text)
            assertFalse("$label brand clipped/truncated", brand.truncated)
            assertTrue("$label brand inside bitmap", whole.contains(brand.bounds))
        } else {
            assertNull("$label brand only when all rows off", plan.brand)
        }

        val visibleRows = buildList {
            if ((clockRow && plan.row1.height > 0) || plan.brand != null) add(plan.row1)
            if (dateRow) add(plan.row2)
            plan.detailRow?.let(::add)
            if (forecastRow) add(plan.forecastRow)
        }
        for (index in 0 until visibleRows.size - 1) {
            assertTrue(
                "$label rows are ordered and non-overlapping",
                visibleRows[index].bottom <= visibleRows[index + 1].top,
            )
        }
        if (visibleRows.size > 1) {
            val gaps = visibleRows.zipWithNext { upper, lower -> lower.top - upper.bottom }
            val expectedGap = gaps.first()
            gaps.forEachIndexed { index, gap ->
                assertEquals("$label equal visible row gap $index", expectedGap, gap)
            }
        }
        val visibleHeight = visibleRows.sumOf { it.height }
        if (plan.heightPx - visibleHeight > 0) {
            assertTrue(
                "$label first row does not touch top edge",
                visibleRows.first().top > 0,
            )
            assertTrue(
                "$label last row does not touch bottom edge",
                visibleRows.last().bottom < plan.heightPx,
            )
        }

        plan.allTextPlacements.forEach { text ->
            assertTrue("$label text inside bitmap (${text.text})", whole.contains(text.bounds))
            assertTrue("$label textPx multiple nativePx", text.textPx > 0 && text.textPx % fontNativePx == 0)
            assertEquals("$label text multiple", fontNativePx * text.multiple, text.textPx)
            assertTrue(
                "$label text baseline inside box",
                text.baseline > text.top && text.baseline <= text.bounds.bottom,
            )
            assertFalse("$label unexpected truncation: ${text.text}", text.truncated)
        }
        plan.allIconPlacements.forEach { icon ->
            assertTrue("$label icon inside bitmap", whole.contains(icon.bounds))
            assertEquals("$label icon size multiple of 8", 0, icon.size % 8)
        }
    }

    private fun assertCrispBitmap(
        bitmap: Bitmap,
        plan: WidgetLayoutPlan,
        label: String,
    ) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val visibleRows = buildList {
            if (plan.clockRowVisible || plan.brand != null) add(plan.row1)
            if (plan.dateRowVisible) add(plan.row2)
            plan.detailRow?.let(::add)
            if (plan.forecastRowVisible) add(plan.forecastRow)
        }
        fun insideVisible(x: Int, y: Int): Boolean = visibleRows.any { row ->
            x >= row.left && x < row.right && y >= row.top && y < row.bottom
        }
        var inked = 0
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = pixels[y * bitmap.width + x]
                val alpha = (pixel ushr 24) and 0xFF
                assertTrue(
                    "$label alpha $alpha at ($x,$y) is not 0 or 255",
                    alpha == 0 || alpha == 255,
                )
                if (alpha != 0) {
                    inked++
                    assertTrue("$label ink outside visible rows at ($x,$y)", insideVisible(x, y))
                }
            }
        }
        assertTrue("$label rendered no ink", inked > 0)
        // Every visible text placement with non-empty text must have real ink
        // inside its own box, proving nothing was clipped away.
        plan.allTextPlacements.forEach { placement ->
            if (placement.text.isEmpty()) return@forEach
            var ink = false
            for (y in placement.bounds.top until placement.bounds.bottom) {
                for (x in placement.bounds.left until placement.bounds.right) {
                    if (((pixels[y * bitmap.width + x] ushr 24) and 0xFF) != 0) {
                        ink = true
                        break
                    }
                }
                if (ink) break
            }
            assertTrue("$label no ink for '${placement.text}' in ${placement.bounds}", ink)
        }
    }

    @Test
    fun `planner output and pixels are crisp for every row combination at 4x2 5x2 and 5x3 with three fonts`() {
        val fonts = FontCatalog.load(context).fonts.associateBy { it.id }
        val selectedFonts = listOf(
            fonts.getValue("press-start-2p"),
            fonts.getValue("micro5"),
            fonts.getValue("jersey15"),
        )
        val englishLocale = Locale.US
        for (font in selectedFonts) {
            for (mask in 0 until 16) {
                val clockRow = mask and 1 != 0
                val dateRow = mask and 2 != 0
                val detailRow = mask and 4 != 0
                val forecastRow = mask and 8 != 0
                for ((sizeName, size) in canonicalSizes) {
                    val label = "${font.id} $sizeName rows=${if (clockRow) "c" else "-"}${if (dateRow) "d" else "-"}" +
                        "${if (detailRow) "D" else "-"}${if (forecastRow) "f" else "-"}"
                    val state = WidgetRenderState(
                        snapshot = snapshot(),
                        nowMillis = now,
                        temperatureUnit = TemperatureUnit.CELSIUS,
                        display = WidgetDisplaySettings(
                            detailEnabled = detailRow,
                            clockRowEnabled = clockRow,
                            dateRowEnabled = dateRow,
                            forecastRowEnabled = forecastRow,
                        ),
                        font = font,
                        strings = WidgetStringsFactory.fromContext(context),
                        locale = englishLocale,
                        zoneId = ZoneId.of("Europe/Berlin"),
                        is24Hour = true,
                        stale = false,
                    )
                    val render = WidgetBitmapRenderer.render(
                        context,
                        state,
                        size.first,
                        size.second,
                        2.75f,
                    )
                    assertNoClipping(
                        plan = render.plan,
                        fontNativePx = font.nativePx,
                        label = label,
                        clockRow = clockRow,
                        dateRow = dateRow,
                        detailRow = detailRow,
                        forecastRow = forecastRow,
                    )
                    assertCrispBitmap(render.bitmap, render.plan, label)
                }
            }
        }
    }

    @Test
    fun `all rows off shows bitweather line and stale marker logic in both languages`() {
        for (german in listOf(false, true)) {
            val locale = if (german) Locale.GERMAN else Locale.US
            val state = WidgetRenderState(
                snapshot = snapshot(),
                nowMillis = now,
                temperatureUnit = TemperatureUnit.CELSIUS,
                display = WidgetDisplaySettings(
                    detailEnabled = false,
                    clockRowEnabled = false,
                    dateRowEnabled = false,
                    forecastRowEnabled = false,
                ),
                font = FontCatalog.load(context).resolve(null),
                strings = WidgetStringsFactory.fromContext(context).copy(
                    stale = if (german) "veraltet" else "stale",
                ),
                locale = locale,
                zoneId = ZoneId.of("Europe/Berlin"),
                is24Hour = true,
                stale = false,
            )
            val fresh = WidgetBitmapRenderer.render(context, state, 864, 420, 2.75f)
            assertEquals("bitweather", fresh.plan.brand?.text)
            assertNull(fresh.plan.stale)
            assertNoClipping(fresh.plan, state.font.nativePx, "brand fresh de=$german", false, false, false, false)
            assertCrispBitmap(fresh.bitmap, fresh.plan, "brand fresh de=$german")

            val staleState = state.copy(stale = true)
            val stale = WidgetBitmapRenderer.render(context, staleState, 864, 420, 2.75f)
            assertEquals("bitweather", stale.plan.brand?.text)
            assertEquals(if (german) "veraltet" else "stale", stale.plan.stale?.text)
            assertFalse(stale.plan.brand!!.bounds.overlaps(stale.plan.stale!!.bounds))
            assertNoClipping(stale.plan, state.font.nativePx, "brand stale de=$german", false, false, false, false)
            assertCrispBitmap(stale.bitmap, stale.plan, "brand stale de=$german")
        }
    }

    @Test
    fun `forecast row with 3 4 or 5 columns fills width without clipping`() {
        for (days in 3..5) {
            val state = WidgetRenderState(
                snapshot = snapshot(),
                nowMillis = now,
                temperatureUnit = TemperatureUnit.CELSIUS,
                display = WidgetDisplaySettings(
                    forecastDays = days,
                    clockRowEnabled = false,
                    dateRowEnabled = false,
                    detailEnabled = false,
                    forecastRowEnabled = true,
                ),
                font = FontCatalog.load(context).resolve(null),
                strings = WidgetStringsFactory.fromContext(context),
                locale = Locale.US,
                zoneId = ZoneId.of("Europe/Berlin"),
                is24Hour = true,
                stale = false,
            )
            val render = WidgetBitmapRenderer.render(context, state, 1080, 420, 2.75f)
            assertEquals(days, render.plan.forecastColumns.size)
            assertEquals(days, render.forecastLabels.size)
            val row = render.plan.forecastRow
            assertEquals(row.left, render.plan.forecastColumns.first().bounds.left)
            assertEquals(row.right, render.plan.forecastColumns.last().bounds.right)
            for (i in 0 until days) {
                assertTrue(render.plan.forecastColumns[i].bounds.height == row.height)
                assertFalse(render.plan.forecastColumns[i].label.truncated)
                assertFalse(render.plan.forecastColumns[i].temperature.truncated)
            }
            assertCrispBitmap(render.bitmap, render.plan, "forecast $days days")
        }
    }
    @Test
    fun `micro5 line pitch is at least ink height plus one font cell at 4x2 5x2 and 5x3`() {
        val font = FontCatalog.load(context).resolve("micro5")
        val metrics = AndroidTextMetrics(Typeface.createFromAsset(context.assets, font.file))
        val strings = WidgetStringsFactory.fromContext(context)

        fun assertPitch(plan: WidgetLayoutPlan, label: String) {
            for (column in plan.forecastColumns) {
                val upper = column.label
                val lower = column.temperature
                if (upper.text.isEmpty() || lower.text.isEmpty()) continue
                val inkHeight = metrics.measure(upper.text, upper.textPx).let { it.ascent + it.descent }
                val cell = WidgetLayoutPlanner.cellPx(upper.multiple)
                val pitch = lower.baseline - upper.baseline
                assertTrue(
                    "$label column ${column.column} pitch $pitch >= ink $inkHeight + cell $cell",
                    pitch >= inkHeight + cell,
                )
            }
        }

        for ((sizeName, size) in canonicalSizes) {
            for (mask in 1 until 16) {
                if (mask and 8 == 0) continue
                val display = WidgetDisplaySettings(
                    detailEnabled = mask and 4 != 0,
                    clockRowEnabled = mask and 1 != 0,
                    dateRowEnabled = mask and 2 != 0,
                    forecastRowEnabled = true,
                )
                val state = WidgetRenderState(
                    snapshot = snapshot(),
                    nowMillis = now,
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    display = display,
                    font = font,
                    strings = strings,
                    locale = Locale.US,
                    zoneId = ZoneId.of("Europe/Berlin"),
                    is24Hour = true,
                    stale = false,
                )
                val render = WidgetBitmapRenderer.render(
                    context,
                    state,
                    size.first,
                    size.second,
                    2.75f,
                )
                assertPitch(render.plan, "micro5 $sizeName mask=$mask")
            }

            // Without an icon between the two lines the layout still keeps the
            // same minimum pitch instead of collapsing them together.
            val planNoIcons = WidgetLayoutPlanner.plan(
                WidgetLayoutInput(
                    widthPx = size.first,
                    heightPx = size.second,
                    density = 2.75f,
                    nativePx = font.nativePx,
                    textSize = WidgetTextSize.STANDARD,
                    detailEnabled = true,
                    clockText = "11:05",
                    dateText = "Thu, Dec 17",
                    placeTempText = "Berlin 4°",
                    staleText = null,
                    detailSlots = emptyList(),
                    forecastColumns = listOf(
                        WidgetForecastColumnInput("Today", "4°/-2°", null),
                        WidgetForecastColumnInput("Fri", "3°/0°", null),
                        WidgetForecastColumnInput("Sat", "1°/-3°", null),
                        WidgetForecastColumnInput("Sun", "2°/-2°", null),
                        WidgetForecastColumnInput("Mon", "2°/-2°", null),
                    ),
                    metrics = metrics,
                ),
            )
            assertPitch(planNoIcons, "micro5 $sizeName no icons")
        }
    }

}
