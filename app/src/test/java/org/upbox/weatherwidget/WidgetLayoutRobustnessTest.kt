// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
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
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Extreme widget sizes must never lose the temperature or place rows outside
 * the bitmap. These tests inspect the placed text, icons and tap rectangles.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetLayoutRobustnessTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val fonts = listOf(
        "press-start-2p", "micro5", "jersey15", "pixeloid-sans", "proggyclean",
        "monocraft", "scientifica", "tiny5", "ark-pixel-10",
    )
    private val wednesday = Instant.parse("2026-12-30T09:05:00Z").toEpochMilli()
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun snapshot(locale: String): WeatherSnapshot {
        val localized = ScreenshotSupport.localizedContext(context, locale)
        IconPackStore(localized).selectBuiltin("default")
        return ScreenshotSupport.snapshot().let { base ->
            val dates = listOf(
                "2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02",
                "2027-01-03", "2027-01-04", "2027-01-05",
            )
            base.copy(daily = base.daily.mapIndexed { i, d -> Daily(dates[i], d.maxC, d.minC, d.condition) })
        }
    }

    private fun plan(
        fontId: String,
        textSize: WidgetTextSize,
        display: WidgetDisplaySettings,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        snapshot: WeatherSnapshot,
        language: String = "de",
        is24Hour: Boolean = true,
        stale: Boolean = false,
        temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    ): WidgetLayoutPlan {
        val localized = ScreenshotSupport.localizedContext(context, language)
        IconPackStore(localized).selectBuiltin("default")
        return WidgetBitmapRenderer.plan(
            context = localized,
            state = WidgetRenderState(
                snapshot = snapshot,
                nowMillis = wednesday,
                temperatureUnit = temperatureUnit,
                display = display,
                font = FontCatalog.load(localized).resolve(fontId),
                strings = WidgetStringsFactory.fromContext(localized),
                locale = ScreenshotSupport.localeFor(language),
                zoneId = berlin,
                is24Hour = is24Hour,
                stale = stale,
            ),
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
        )
    }

    @Test
    fun `temperature is never cut in smallest widgets and all formats`() {
        data class Case(val name: String, val width: Int, val height: Int, val density: Float)
        val cases = listOf(
            Case("180x90dp-2625", 473, 236, 2.625f),
            Case("180x90dp-275", 495, 248, 2.75f),
            Case("180x90dp-300", 540, 270, 3.0f),
            Case("250x110dp-275", 688, 303, 2.75f),
        )
        val units = listOf(
            Triple(TemperatureUnit.CELSIUS, -15.0, "-15°"),
            Triple(TemperatureUnit.FAHRENHEIT, -76.0, "-105°"),
        )
        val problems = ArrayList<String>()
        var checked = 0
        for (case in cases) {
            val caseName = case.name
            val width = case.width
            val height = case.height
            val density = case.density
            for (fontId in fonts) for (textSize in WidgetTextSize.entries) {
                for (format in WidgetDateFormat.entries) {
                    for ((unit, tempC, expectedTemp) in units) {
                        val base = snapshot("de")
                        val snap = base.copy(
                            place = base.place.copy(name = "Garmisch-Partenkirchen"),
                            current = base.current.copy(tempC = tempC),
                        )
                        val display = WidgetDisplaySettings(
                            textSize = textSize,
                            dateFormat = format,
                            dateCustomPattern = if (format == WidgetDateFormat.CUSTOM) "dd. mmm yyyy" else "",
                        )
                        val plan = plan(
                            fontId, textSize, display, width, height, density, snap,
                            language = "de", is24Hour = false, temperatureUnit = unit,
                        )
                        checked++
                        val label = "$caseName $fontId $textSize $format ${unit.name}"
                        val shown = plan.placeTemp.text
                        if (!shown.endsWith(expectedTemp)) {
                            problems += "$label: temperature lost, placeTemp='$shown' expected suffix '$expectedTemp'"
                        }
                        if (plan.date.bounds.overlaps(plan.placeTemp.bounds)) {
                            problems += "$label: date overlaps place/temperature"
                        }
                        if (!plan.row2.contains(plan.placeTemp.bounds)) {
                            problems += "$label: place/temperature outside row2"
                        }
                        if (plan.placeTemp.truncated && !shown.contains("..")) {
                            problems += "$label: marked truncated without shortened place: '$shown'"
                        }
                    }
                }
            }
        }
        assertTrue(
            "${problems.size} temperature problems in $checked cases:\n" +
                problems.take(20).joinToString("\n"),
            problems.isEmpty(),
        )
    }

    @Test
    fun `drawn content and tap zones stay inside the bitmap for every size and stale marker`() {
        val sizes = LinkedHashMap<String, Pair<Int, Int>>()
        for (cols in 1..5) for (rows in 1..5) {
            sizes["${cols}x${rows} cells"] = (
                (cols * 76f * 2.75f).roundToInt() to (rows * 94f * 2.75f).roundToInt()
                )
        }
        sizes["180x90 dp at 2625"] = 473 to 236
        sizes["180x90 dp at 275"] = 495 to 248
        sizes["180x90 dp at 300"] = 540 to 270
        sizes["300x45 dp at 275"] = 825 to 123
        sizes["very wide flat 2000x100"] = 2000 to 100
        sizes["very wide flat 2400x123"] = 2400 to 123
        sizes["very wide flat 1600x150"] = 1600 to 150
        sizes["flat 1200x123"] = 1200 to 123
        sizes["narrow flat 400x123"] = 400 to 123
        val snap = snapshot("en")
        val problems = ArrayList<String>()
        var checked = 0
        for ((sizeName, size) in sizes) for (fontId in fonts) {
            for (textSize in WidgetTextSize.entries) for (stale in listOf(false, true)) {
                val display = WidgetDisplaySettings(
                    textSize = textSize,
                    dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC,
                )
                val plan = plan(
                    fontId, textSize, display, size.first, size.second, 2.75f, snap,
                    language = "en", stale = stale,
                )
                val label = "$sizeName $fontId $textSize stale=$stale"
                checked++
                val whole = RectI(0, 0, plan.widthPx, plan.heightPx)
                fun inside(rect: RectI, what: String) {
                    if (!whole.contains(rect)) problems += "$label: $what $rect outside $whole"
                }
                inside(plan.row1, "clock row")
                inside(plan.row2, "date row")
                plan.detailRow?.let { inside(it, "detail row") }
                inside(plan.forecastRow, "forecast row")
                plan.allTextPlacements.forEach { text ->
                    if (text.text.isNotEmpty()) inside(text.bounds, "text '${text.text}'")
                }
                plan.allIconPlacements.forEach { icon -> inside(icon.bounds, "icon") }
                plan.forecastColumns.forEach { column -> inside(column.bounds, "forecast tap column") }
                if (plan.row1.overlaps(plan.row2) ||
                    plan.row2.overlaps(plan.forecastRow) ||
                    (plan.detailRow?.overlaps(plan.row2) == true) ||
                    (plan.detailRow?.overlaps(plan.forecastRow) == true)
                ) {
                    problems += "$label: row rectangles overlap"
                }
            }
        }
        assertTrue(
            "${problems.size} bounds problems in $checked cases:\n" +
                problems.take(25).joinToString("\n"),
            problems.isEmpty(),
        )
    }
}
