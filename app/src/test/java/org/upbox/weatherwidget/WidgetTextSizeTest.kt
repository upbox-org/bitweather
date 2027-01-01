// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import kotlin.math.roundToInt

/**
 * The three text size settings must visibly change the text, not only the
 * small detail icons. Compact shrinks the named rows, Large grows every row it
 * can with the free height, and the smallest widgets report when Large has no
 * room for a larger step.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetTextSizeTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val fonts = listOf(
        "press-start-2p", "micro5", "jersey15", "pixeloid-sans", "proggyclean",
        "monocraft", "scientifica", "tiny5", "ark-pixel-10",
    )

    /** Tall launcher-size widget from the existing screenshot tests (5x2 launcher). */
    private val tallWidth = 1003
    private val tallHeight = 492
    private val tallDensity = 2.75f

    private fun plan(
        fontId: String,
        textSize: WidgetTextSize,
        width: Int = tallWidth,
        height: Int = tallHeight,
        density: Float = tallDensity,
        outline: org.upbox.weatherwidget.data.OutlineMode = org.upbox.weatherwidget.data.OutlineMode.OUTLINE,
    ): WidgetLayoutPlan {
        val localized = ScreenshotSupport.localizedContext(context, "en")
        IconPackStore(localized).selectBuiltin("default")
        return WidgetBitmapRenderer.plan(
            context = localized,
            state = WidgetRenderState(
                snapshot = ScreenshotSupport.snapshot(),
                nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
                temperatureUnit = TemperatureUnit.CELSIUS,
                display = WidgetDisplaySettings(textSize = textSize, outlineMode = outline),
                font = FontCatalog.load(localized).resolve(fontId),
                strings = WidgetStringsFactory.fromContext(localized),
                locale = ScreenshotSupport.localeFor("en"),
                zoneId = ScreenshotSupport.FIXED_ZONE,
                is24Hour = true,
                stale = false,
            ),
            widthPx = width,
            heightPx = height,
            density = density,
        )
    }

    private fun detailMultiple(plan: WidgetLayoutPlan): Int =
        plan.detailSlots.firstNotNullOfOrNull { it.text?.multiple } ?: 0

    private fun forecastMultiple(plan: WidgetLayoutPlan): Int =
        plan.forecastColumns.firstOrNull()?.label?.multiple ?: 0

    private fun detailIcon(plan: WidgetLayoutPlan): Int =
        plan.detailSlots.firstNotNullOfOrNull { it.icon?.scale } ?: 0

    private fun forecastIcon(plan: WidgetLayoutPlan): Int =
        plan.forecastColumns.firstNotNullOfOrNull { it.icon?.scale } ?: 0

    private fun assertNoClipping(plan: WidgetLayoutPlan, font: String, label: String) {
        val whole = RectI(0, 0, plan.widthPx, plan.heightPx)
        assertTrue("$label rows inside bitmap", whole.contains(plan.row1))
        assertTrue("$label row2 inside bitmap", whole.contains(plan.row2))
        plan.detailRow?.let { assertTrue("$label detail row inside bitmap", whole.contains(it)) }
        assertTrue("$label forecast row inside bitmap", whole.contains(plan.forecastRow))
        plan.allTextPlacements.forEach { text ->
            assertTrue("$label text $text inside bitmap", whole.contains(text.bounds))
            assertTrue("$label text multiple of nativePx", text.textPx == plan.nativePx * text.multiple)
            assertFalse("$label unexpected truncation ${text.text}", text.truncated)
        }
        plan.allIconPlacements.forEach { icon ->
            assertTrue("$label icon inside bitmap", whole.contains(icon.bounds))
        }
        val rows = listOfNotNull(plan.row1, plan.row2, plan.detailRow, plan.forecastRow)
        for (i in rows.indices) {
            for (j in i + 1 until rows.size) {
                assertFalse("$label rows overlap ${rows[i]} ${rows[j]}", rows[i].overlaps(rows[j]))
            }
        }
        assertTrue("$label clock in row1", plan.row1.contains(plan.clock.bounds))
        assertTrue("$label date in row2", plan.row2.contains(plan.date.bounds))
        assertTrue("$label place in row2", plan.row2.contains(plan.placeTemp.bounds))
        assertFalse("$label date/place overlap", plan.date.bounds.overlaps(plan.placeTemp.bounds))
        plan.detailRow?.let { row ->
            val bounds = plan.detailSlots.flatMap { listOfNotNull(it.text?.bounds, it.icon?.bounds) }
            for (i in bounds.indices) {
                assertTrue("$label detail inside row", row.contains(bounds[i]))
                for (j in i + 1 until bounds.size) {
                    assertFalse("$label detail overlap", bounds[i].overlaps(bounds[j]))
                }
            }
        }
        plan.forecastColumns.forEach { column ->
            assertTrue("$label forecast label in column", column.bounds.contains(column.label.bounds))
            assertTrue("$label forecast temp in column", column.bounds.contains(column.temperature.bounds))
            column.icon?.let { assertTrue("$label forecast icon in column", column.bounds.contains(it.bounds)) }
            assertFalse("$label forecast label/temp overlap", column.label.bounds.overlaps(column.temperature.bounds))
        }
        assertFalse("$label valid font", font.isEmpty())
    }

    @Test
    fun `tall launcher widget text sizes change the text and the small icons follow it`() {
        val capCells = mapOf(
            "press-start-2p" to 7,
            "micro5" to 5,
            "jersey15" to 15,
            "pixeloid-sans" to 7,
            "proggyclean" to 8,
            "monocraft" to 14,
            "scientifica" to 7,
            "tiny5" to 5,
            "ark-pixel-10" to 7,
        )
        val plans = fonts.associateWith { font ->
            WidgetTextSize.entries.associateWith { size ->
                plan(font, size)
            }
        }
        val minCap = (WidgetDetailRowPlanner.MIN_CAP_HEIGHT_DP * tallDensity).roundToInt()
        for (font in fonts) {
            val compact = plans.getValue(font).getValue(WidgetTextSize.COMPACT)
            val standard = plans.getValue(font).getValue(WidgetTextSize.STANDARD)
            val large = plans.getValue(font).getValue(WidgetTextSize.LARGE)
            for ((name, plan) in listOf("compact" to compact, "standard" to standard, "large" to large)) {
                assertNoClipping(plan, font, "$font $name tall")
                val cap = capCells.getValue(font) * detailMultiple(plan)
                assertTrue("$font $name detail cap $cap >= $minCap", cap >= minCap)
            }
            val label = font
            assertTrue(
                "$label compact clock ${compact.clock.multiple} < ${standard.clock.multiple}",
                compact.clock.multiple < standard.clock.multiple,
            )
            assertTrue("$label compact date", compact.date.multiple < standard.date.multiple)
            assertTrue(
                "$label compact forecast ${forecastMultiple(compact)} <= standard ${forecastMultiple(standard)}",
                forecastMultiple(compact) <= forecastMultiple(standard),
            )
            assertTrue("$label large clock", large.clock.multiple > standard.clock.multiple)
            assertTrue("$label large date not smaller", large.date.multiple >= standard.date.multiple)
            assertTrue("$label large detail not smaller", detailMultiple(large) >= detailMultiple(standard))
            assertTrue(
                "$label large forecast not smaller",
                forecastMultiple(large) >= forecastMultiple(standard),
            )
            // Monocraft is a wide monospace face: on this 5x2 tall widget the
            // date, detail and forecast rows are all at their width limit.
            if (font != "monocraft") {
                assertTrue(
                    "$label large must grow another row too: standard ${standard.clock.multiple}/" +
                        "${standard.date.multiple}/${detailMultiple(standard)}/${forecastMultiple(standard)} " +
                        "large ${large.clock.multiple}/${large.date.multiple}/" +
                        "${detailMultiple(large)}/${forecastMultiple(large)}",
                    large.date.multiple > standard.date.multiple ||
                        detailMultiple(large) > detailMultiple(standard) ||
                        forecastMultiple(large) > forecastMultiple(standard),
                )
            } else {
                assertTrue(
                    "$label large grows the clock and keeps the other rows",
                    large.clock.multiple > standard.clock.multiple &&
                        large.date.multiple >= standard.date.multiple &&
                        detailMultiple(large) >= detailMultiple(standard) &&
                        forecastMultiple(large) >= forecastMultiple(standard),
                )
            }

            val rows = listOf(
                "clock" to listOf(compact.clock.multiple, standard.clock.multiple, large.clock.multiple),
                "date" to listOf(compact.date.multiple, standard.date.multiple, large.date.multiple),
                "forecast" to listOf(forecastMultiple(compact), forecastMultiple(standard), forecastMultiple(large)),
            )
            assertTrue(
                "$label at least one row must differ in all three settings: $rows",
                rows.count { (_, values) -> values.toSet().size == 3 } >= 1,
            )
        }
        for (font in fonts) {
            val compact = plans.getValue(font).getValue(WidgetTextSize.COMPACT)
            val standard = plans.getValue(font).getValue(WidgetTextSize.STANDARD)
            val large = plans.getValue(font).getValue(WidgetTextSize.LARGE)
            val label = font
            assertTrue("$label compact detail icon <= standard", detailIcon(compact) <= detailIcon(standard))
            assertTrue("$label standard detail icon <= large", detailIcon(standard) <= detailIcon(large))
            assertTrue("$label compact forecast icon <= standard", forecastIcon(compact) <= forecastIcon(standard))
            assertTrue("$label standard forecast icon <= large", forecastIcon(standard) <= forecastIcon(large))
            if (detailMultiple(compact) == detailMultiple(standard)) {
                assertEquals("$label detail icon follows equal text", detailIcon(compact), detailIcon(standard))
            }
            if (forecastMultiple(compact) == forecastMultiple(standard)) {
                assertEquals("$label forecast icon follows equal text", forecastIcon(compact), forecastIcon(standard))
            }
        }
    }

    @Test
    fun `smallest valid widget keeps readable sizes and documents the large exception`() {
        // Minimum resize size 180x90 dp at 2.75 density: 495x248 px.
        for (font in fonts) {
            val compact = plan(font, WidgetTextSize.COMPACT, width = 495, height = 248, density = 2.75f)
            val standard = plan(font, WidgetTextSize.STANDARD, width = 495, height = 248, density = 2.75f)
            val large = plan(font, WidgetTextSize.LARGE, width = 495, height = 248, density = 2.75f)
            for ((name, plan) in listOf("compact" to compact, "standard" to standard, "large" to large)) {
                assertNoClipping(plan, font, "$font $name 495x248")
            }
            assertTrue(
                "$font large must not drop values",
                large.detailVisibleSlots >= standard.detailVisibleSlots,
            )
            val rowsStandard = listOf(
                standard.clock.multiple,
                standard.date.multiple,
                detailMultiple(standard),
                forecastMultiple(standard),
            )
            val rowsLarge = listOf(
                large.clock.multiple,
                large.date.multiple,
                detailMultiple(large),
                forecastMultiple(large),
            )
            if (font == "press-start-2p" || font == "jersey15" || font == "proggyclean") {
                assertEquals(
                    "$font at 495x248 documents that Large has no larger step",
                    rowsStandard,
                    rowsLarge,
                )
            } else {
                assertTrue(
                    "$font at 495x248 Large grows at least one row: $rowsStandard -> $rowsLarge",
                    rowsLarge.zip(rowsStandard).any { (largeStep, standardStep) -> largeStep > standardStep },
                )
            }
        }
    }

    @Test
    fun `settings preview knows when large cannot grow`() {
        val localized = ScreenshotSupport.localizedContext(context, "en")
        IconPackStore(localized).selectBuiltin("default")
        for (fontId in fonts) {
            val font = FontCatalog.load(localized).resolve(fontId)
            val state = WidgetRenderState(
                snapshot = ScreenshotSupport.snapshot(),
                nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
                temperatureUnit = TemperatureUnit.CELSIUS,
                display = WidgetDisplaySettings(textSize = WidgetTextSize.LARGE),
                font = font,
                strings = WidgetStringsFactory.fromContext(localized),
                locale = ScreenshotSupport.localeFor("en"),
                zoneId = ScreenshotSupport.FIXED_ZONE,
                is24Hour = true,
                stale = false,
            )
            val tiny = WidgetPreviewRenderer.render(
                context = localized,
                snapshot = state.snapshot,
                display = state.display,
                font = font,
                temperatureUnit = TemperatureUnit.CELSIUS,
                widthPx = 180,
                heightPx = 90,
                density = 2.75f,
                locale = state.locale,
                is24Hour = true,
                nowMillis = state.nowMillis,
            )
            assertTrue("$font tiny preview says Large cannot grow", tiny.largeMatchesStandard)
            val tall = WidgetPreviewRenderer.render(
                context = localized,
                snapshot = state.snapshot,
                display = state.display,
                font = font,
                temperatureUnit = TemperatureUnit.CELSIUS,
                widthPx = tallWidth,
                heightPx = tallHeight,
                density = tallDensity,
                locale = state.locale,
                is24Hour = true,
                nowMillis = state.nowMillis,
            )
            assertFalse("$font tall preview says Large grows", tall.largeMatchesStandard)
        }
    }
}
