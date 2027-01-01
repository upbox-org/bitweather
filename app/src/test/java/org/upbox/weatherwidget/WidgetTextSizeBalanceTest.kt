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
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Large balances its visible gaps against Standard and keeps its detail row
 * vertically centred; Compact may not step a row below the 7 dp readability
 * floor unless the row equals Standard. All numbers are measured on the
 * produced layout, not copied from the requested preferences.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetTextSizeBalanceTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val fonts = listOf(
        "press-start-2p", "micro5", "jersey15", "pixeloid-sans", "proggyclean",
        "monocraft", "scientifica", "tiny5", "ark-pixel-10",
    )
    private val capCells = mapOf(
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
    private val wednesday = Instant.parse("2026-12-30T10:05:00Z").toEpochMilli()
    private val berlin = ZoneId.of("Europe/Berlin")

    private data class Size(val name: String, val width: Int, val height: Int, val density: Float)

    private val sizes = listOf(
        Size("phone", 1029, 562, 2.8125f),
        Size("4x2", 864, 420, 2.75f),
        Size("5x2", 1080, 420, 2.75f),
        Size("5x3", 1080, 630, 2.75f),
        Size("4x1", 864, 210, 2.75f),
    )

    private fun snapshotForWednesdayAcrossMonth(): org.upbox.weatherwidget.data.WeatherSnapshot =
        ScreenshotSupport.snapshot().let { base ->
            val dates = listOf(
                "2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02",
                "2027-01-03", "2027-01-04", "2027-01-05",
            )
            base.copy(
                daily = base.daily.mapIndexed { index, day ->
                    Daily(dates[index], day.maxC, day.minC, day.condition)
                },
            )
        }

    private fun context(language: String): Context = ScreenshotSupport.localizedContext(context, language).also {
        IconPackStore(it).selectBuiltin("default")
    }

    private fun plan(
        fontId: String,
        size: Size,
        display: WidgetDisplaySettings,
        language: String = "de",
        place: String = "Berlin",
        nowMillis: Long = wednesday,
        snapshot: org.upbox.weatherwidget.data.WeatherSnapshot = snapshotForWednesdayAcrossMonth(),
    ): WidgetLayoutPlan {
        val localized = context(language)
        return WidgetBitmapRenderer.plan(
            context = localized,
            state = WidgetRenderState(
                snapshot = snapshot.copy(place = snapshot.place.copy(name = place)),
                nowMillis = nowMillis,
                temperatureUnit = TemperatureUnit.CELSIUS,
                display = display,
                font = FontCatalog.load(localized).resolve(fontId),
                strings = WidgetStringsFactory.fromContext(localized),
                locale = ScreenshotSupport.localeFor(language),
                zoneId = berlin,
                is24Hour = true,
                stale = false,
            ),
            widthPx = size.width,
            heightPx = size.height,
            density = size.density,
        )
    }

    private data class VisibleRow(val top: Int, val bottom: Int) {
        val height: Int get() = bottom - top
    }

    private fun bounds(list: List<RectI>): VisibleRow? {
        if (list.isEmpty()) return null
        return VisibleRow(list.minOf { it.top }, list.maxOf { it.bottom })
    }

    private fun visibleRows(plan: WidgetLayoutPlan): Map<String, VisibleRow> = linkedMapOf(
        "clock" to bounds(
            listOfNotNull(
                plan.clock.bounds.takeIf { plan.clock.text.isNotEmpty() },
                plan.stale?.bounds,
                plan.currentIcon?.bounds,
            ),
        )!!,
        "date" to bounds(listOf(plan.date.bounds, plan.placeTemp.bounds))!!,
        "detail" to bounds(
            plan.detailSlots.flatMap { listOfNotNull(it.text?.bounds, it.icon?.bounds) },
        )!!,
        "forecast" to bounds(
            plan.forecastColumns.flatMap { column ->
                listOfNotNull(column.label.bounds, column.temperature.bounds, column.icon?.bounds)
            },
        )!!,
    )

    private fun visibleGaps(plan: WidgetLayoutPlan): List<Int> {
        val rows = visibleRows(plan).values.toList()
        return rows.zipWithNext { upper, lower -> lower.top - upper.bottom }
    }

    private fun detailMultiple(plan: WidgetLayoutPlan): Int =
        plan.detailSlots.firstNotNullOfOrNull { it.text?.multiple } ?: 0

    private fun forecastMultiple(plan: WidgetLayoutPlan): Int =
        plan.forecastColumns.firstOrNull()?.label?.multiple ?: 0

    private fun forecastIcon(plan: WidgetLayoutPlan): Int =
        plan.forecastColumns.firstNotNullOfOrNull { it.icon?.scale } ?: 0

    private fun detailIcon(plan: WidgetLayoutPlan): Int =
        plan.detailSlots.firstNotNullOfOrNull { it.icon?.scale } ?: 0

    private fun rowSteps(plan: WidgetLayoutPlan): List<Int> = listOf(
        plan.clock.multiple,
        plan.date.multiple,
        detailMultiple(plan),
        forecastMultiple(plan),
    )

    private fun assertCompactRule(
        font: String,
        size: Size,
        compact: WidgetLayoutPlan,
        standard: WidgetLayoutPlan,
    ) {
        val cells = capCells.getValue(font)
        val rowsCompact = rowSteps(compact)
        val rowsStandard = rowSteps(standard)
        val names = listOf("clock", "date", "detail", "forecast")
        for (i in rowsCompact.indices) {
            val step = rowsCompact[i]
            val standardStep = rowsStandard[i]
            val label = "$font ${size.name} density ${size.density} Compact ${names[i]} step $step"
            assertTrue(
                "$label above Standard step $standardStep",
                step <= standardStep,
            )
            if (step < standardStep) {
                val cap = cells * step
                val minimum = 7f * size.density
                assertTrue(
                    "$label cap $cap px below 7 dp (${minimum} px), Standard $standardStep",
                    cap >= minimum,
                )
            }
        }
        if (rowsStandard[3] >= rowsStandard[2]) {
            assertTrue(
                "$font ${size.name} density ${size.density} Compact forecast " +
                    "${rowsCompact[3]} smaller than detail ${rowsCompact[2]} " +
                    "(Standard ${rowsStandard[3]}/${rowsStandard[2]})",
                rowsCompact[3] >= rowsCompact[2],
            )
        }
    }

    private fun assertNoOverlap(plan: WidgetLayoutPlan, label: String) {
        val whole = RectI(0, 0, plan.widthPx, plan.heightPx)
        val rows = listOfNotNull(plan.row1, plan.row2, plan.detailRow, plan.forecastRow)
        for (i in rows.indices) {
            assertTrue("$label row $i inside bitmap", whole.contains(rows[i]))
            for (j in i + 1 until rows.size) {
                assertFalse("$label rows overlap ${rows[i]} ${rows[j]}", rows[i].overlaps(rows[j]))
            }
        }
        assertTrue("$label clock in row1", plan.row1.contains(plan.clock.bounds))
        assertTrue("$label date in row2", plan.row2.contains(plan.date.bounds))
        assertTrue("$label place in row2", plan.row2.contains(plan.placeTemp.bounds))
        assertFalse("$label date/place overlap", plan.date.bounds.overlaps(plan.placeTemp.bounds))
        plan.detailRow?.let { row ->
            val detail = plan.detailSlots.flatMap { slot ->
                listOfNotNull(slot.text?.bounds, slot.icon?.bounds)
            }
            for (i in detail.indices) {
                assertTrue("$label detail in row", row.contains(detail[i]))
                for (j in i + 1 until detail.size) {
                    assertFalse("$label detail overlap", detail[i].overlaps(detail[j]))
                }
            }
        }
        plan.forecastColumns.forEach { column ->
            assertTrue("$label forecast label in column", column.bounds.contains(column.label.bounds))
            assertTrue("$label forecast temp in column", column.bounds.contains(column.temperature.bounds))
            column.icon?.let { assertTrue("$label forecast icon in column", column.bounds.contains(it.bounds)) }
            assertFalse("$label forecast label/temp overlap", column.label.bounds.overlaps(column.temperature.bounds))
        }
        plan.allTextPlacements.forEach { text ->
            assertTrue("$label text inside bitmap '${text.text}'", whole.contains(text.bounds))
            assertTrue("$label text multiple of nativePx", text.textPx == plan.nativePx * text.multiple)
            assertFalse("$label text truncated '${text.text}'", text.truncated)
        }
        plan.allIconPlacements.forEach { icon ->
            assertTrue("$label icon inside bitmap", whole.contains(icon.bounds))
        }
    }

    @Test
    fun `large balances every neighbouring gap and the detail row against standard`() {
        for (size in sizes) for (font in fonts) {
            val standard = plan(font, size, WidgetDisplaySettings(textSize = WidgetTextSize.STANDARD))
            val large = plan(font, size, WidgetDisplaySettings(textSize = WidgetTextSize.LARGE))
            assertNoOverlap(standard, "$font ${size.name} standard")
            assertNoOverlap(large, "$font ${size.name} large")
            val standardGaps = visibleGaps(standard)
            val largeGaps = visibleGaps(large)
            val label = "$font ${size.name}"
            assertTrue(
                "$label large gaps $largeGaps, standard gaps $standardGaps",
                largeGaps.min() * 3 >= standardGaps.min() * 2,
            )
            val standardRows = visibleRows(standard)
            val largeRows = visibleRows(large)
            val detailAbove = largeRows.getValue("detail").top - largeRows.getValue("date").bottom
            val detailBelow = largeRows.getValue("forecast").top - largeRows.getValue("detail").bottom
            val detailHeight = large.detailRow!!.height
            assertTrue(
                "$label detail gaps above $detailAbove below $detailBelow, row height $detailHeight",
                abs(detailAbove - detailBelow) * 10 <= detailHeight,
            )
            assertTrue("$label clock grows", large.clock.multiple > standard.clock.multiple)
            assertTrue("$label date not smaller", large.date.multiple >= standard.date.multiple)
            assertTrue("$label detail not smaller", detailMultiple(large) >= detailMultiple(standard))
            assertTrue("$label forecast not smaller", forecastMultiple(large) >= forecastMultiple(standard))
            assertTrue(
                "$label Large drops a detail value",
                large.detailVisibleSlots >= standard.detailVisibleSlots,
            )
        }
    }

    @Test
    fun `compact keeps every row at seven dp cap height unless equal to standard`() {
        // Jersey 15 on the real phone density: every row keeps 7 dp or Standard.
        val phone = sizes.first { it.name == "phone" }
        val jerseyCompact = plan("jersey15", phone, WidgetDisplaySettings(textSize = WidgetTextSize.COMPACT))
        val jerseyStandard = plan("jersey15", phone, WidgetDisplaySettings(textSize = WidgetTextSize.STANDARD))
        assertEquals(
            "Jersey 15 phone Compact steps",
            listOf(4, 2, 2, 2),
            rowSteps(jerseyCompact),
        )
        assertEquals(
            "Jersey 15 phone Compact forecast icon stays Standard",
            forecastIcon(jerseyStandard),
            forecastIcon(jerseyCompact),
        )
        assertCompactRule("jersey15", phone, jerseyCompact, jerseyStandard)

        for (size in sizes) for (font in fonts) {
            val standard = plan(font, size, WidgetDisplaySettings(textSize = WidgetTextSize.STANDARD))
            val compact = plan(font, size, WidgetDisplaySettings(textSize = WidgetTextSize.COMPACT))
            assertNoOverlap(compact, "$font ${size.name} compact")
            assertCompactRule(font, size, compact, standard)
            if (detailMultiple(compact) == detailMultiple(standard)) {
                assertEquals(
                    "$font ${size.name} detail icon follows equal detail text",
                    detailIcon(standard),
                    detailIcon(compact),
                )
            }
            if (forecastMultiple(compact) == forecastMultiple(standard)) {
                assertEquals(
                    "$font ${size.name} forecast icon follows equal forecast text",
                    forecastIcon(standard),
                    forecastIcon(compact),
                )
            }
        }
    }

    @Test
    fun `compact keeps seven dp on phone densities and forecast not below detail`() {
        val densities = listOf(2.55f, 2.625f, 2.75f, 2.8125f, 2.94f, 3.0f, 3.5f)
        for (density in densities) {
            val size = Size("phone", 1029, 562, density)
            for (font in fonts) {
                val standard = plan(font, size, WidgetDisplaySettings(textSize = WidgetTextSize.STANDARD))
                val compact = plan(font, size, WidgetDisplaySettings(textSize = WidgetTextSize.COMPACT))
                assertNoOverlap(compact, "$font ${size.name} density $density compact")
                assertCompactRule(font, size, compact, standard)
                if (forecastMultiple(compact) == forecastMultiple(standard)) {
                    assertEquals(
                        "$font density $density forecast icon follows equal forecast text",
                        forecastIcon(standard),
                        forecastIcon(compact),
                    )
                }
            }
        }
    }

    @Test
    fun `compact still differs from standard on the phone`() {
        val phone = sizes.first { it.name == "phone" }
        for (font in fonts) {
            val standard = plan(font, phone, WidgetDisplaySettings(textSize = WidgetTextSize.STANDARD))
            val compact = plan(font, phone, WidgetDisplaySettings(textSize = WidgetTextSize.COMPACT))
            assertTrue(
                "$font phone Compact clock ${compact.clock.multiple} < Standard ${standard.clock.multiple}",
                compact.clock.multiple < standard.clock.multiple,
            )
            assertTrue(
                "$font phone Compact date ${compact.date.multiple} < Standard ${standard.date.multiple}",
                compact.date.multiple < standard.date.multiple,
            )
        }
    }

    @Test
    fun `six date formats with short and long places stay complete in all fonts text sizes and two widgets`() {
        val widgets = listOf(sizes.first { it.name == "phone" }, sizes.first { it.name == "4x2" })
        val places = listOf("Berlin", "Garmisch-Partenkirchen")
        val snapshot = snapshotForWednesdayAcrossMonth()
        var checked = 0
        for (size in widgets) for (font in fonts) for (textSize in WidgetTextSize.entries) {
            for (format in WidgetDateFormat.entries) for (place in places) {
                val display = WidgetDisplaySettings(
                    textSize = textSize,
                    dateFormat = format,
                    dateCustomPattern = if (format == WidgetDateFormat.CUSTOM) "dd. mmm yyyy" else "",
                )
                val label = "$font ${size.name} $textSize $format $place"
                val plan = plan(
                    font,
                    size,
                    display,
                    place = place,
                    snapshot = snapshot,
                )
                checked++
                assertNoOverlap(plan, label)
                assertFalse("$label date truncated '${plan.date.text}'", plan.date.truncated)
                assertFalse("$label place truncated '${plan.placeTemp.text}'", plan.placeTemp.truncated)
                assertTrue(
                    "$label temperature visible '${plan.placeTemp.text}'",
                    plan.placeTemp.text.endsWith("4°"),
                )
                assertFalse("$label date/place overlap", plan.date.bounds.overlaps(plan.placeTemp.bounds))
            }
        }
        assertEquals(fonts.size * WidgetTextSize.entries.size * WidgetDateFormat.entries.size * places.size * widgets.size, checked)
    }
}
