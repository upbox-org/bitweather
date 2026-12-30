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
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetDateFormatLayoutTest {
    private val wednesday = Instant.parse("2026-12-30T10:05:00Z").toEpochMilli()
    private val berlin = ZoneId.of("Europe/Berlin")
    private val contexts = HashMap<String, Context>()

    private fun context(language: String): Context = contexts.getOrPut(language) {
        ScreenshotSupport.localizedContext(RuntimeEnvironment.getApplication(), language)
            .also { IconPackStore(it).selectBuiltin("default") }
    }

    private data class Size(val name: String, val width: Int, val height: Int, val density: Float)

    private val sizes = listOf(
        Size("4x2", 864, 420, 2.75f),
        Size("4x2 launcher", 796, 492, 2.75f),
        Size("4x2 narrow", 759, 420, 2.75f),
        Size("4x2 fallback", 688, 303, 2.75f),
        Size("4x2 small", 500, 220, 2.0f),
    )

    private val places = listOf(
        "Berlin",
        "Garmisch-Partenkirchen",
        "Llanfairpwllgwyngyll",
    )

    private fun state(
        language: String,
        fontId: String,
        display: WidgetDisplaySettings,
        place: String,
    ): WidgetRenderState {
        val context = context(language)
        return WidgetRenderState(
            snapshot = ScreenshotSupport.snapshot().copy(
                place = ScreenshotSupport.snapshot().place.copy(name = place),
            ),
            nowMillis = wednesday,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = display,
            font = FontCatalog.load(context).resolve(fontId),
            strings = WidgetStringsFactory.fromContext(context),
            locale = ScreenshotSupport.localeFor(language),
            zoneId = berlin,
            is24Hour = true,
            stale = false,
        )
    }

    @Test
    fun `long full and custom dates next to long places stay complete in all fonts and smaller widgets`() {
        val displays = listOf(
            WidgetDisplaySettings(dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC),
            WidgetDisplaySettings(dateFormat = WidgetDateFormat.SHORT_WEEKDAY_NUMERIC),
            WidgetDisplaySettings(
                dateFormat = WidgetDateFormat.CUSTOM,
                dateCustomPattern = "dddd, dd.mm.yyyy",
            ),
        )
        val problems = ArrayList<String>()
        var checked = 0
        for (fontId in listOf("press-start-2p", "micro5", "jersey15")) {
            for (size in sizes) {
                for (language in listOf("en", "de")) {
                    for (place in places) {
                        for (display in displays) {
                            val label = "$fontId ${size.name} $language $place ${display.dateFormat}"
                            val context = context(language)
                            val renderState = state(language, fontId, display, place)
                            val plan = WidgetBitmapRenderer.plan(
                                context,
                                renderState,
                                size.width,
                                size.height,
                                size.density,
                            )
                            checked++
                            if (plan.date.truncated || plan.date.text.contains("..")) {
                                problems += "$label: date cut off '${plan.date.text}'"
                            }
                            if (plan.placeTemp.text.isEmpty() ||
                                !plan.placeTemp.text.endsWith("4°")
                            ) {
                                problems += "$label: temperature missing '${plan.placeTemp.text}'"
                            }
                            if (plan.placeTemp.truncated || plan.placeTemp.text.contains("..")) {
                                problems += "$label: place cut off '${plan.placeTemp.text}'"
                            }
                            if (plan.date.bounds.overlaps(plan.placeTemp.bounds)) {
                                problems += "$label: date overlaps place"
                            }
                            val whole = RectI(0, 0, size.width, size.height)
                            if (!plan.row2.contains(plan.date.bounds) ||
                                !plan.row2.contains(plan.placeTemp.bounds)
                            ) {
                                problems += "$label: row2 bounds"
                            }
                            if (!whole.contains(plan.date.bounds) || !whole.contains(plan.placeTemp.bounds)) {
                                problems += "$label: bitmap bounds"
                            }
                            // The date is shortened before the text gets smaller than the
                            // existing readability minimum (5.1 dp digits).
                            val capCells = when (fontId) {
                                "press-start-2p" -> 7
                                "micro5" -> 5
                                else -> 15
                            }
                            val minMultiple = ((5.1f * size.density).roundToInt() + capCells - 1) / capCells
                            if (plan.date.multiple < minMultiple) {
                                problems += "$label: date ${plan.date.multiple} below minimum $minMultiple"
                            }
                        }
                    }
                }
            }
        }
        assertTrue(
            "${problems.size} long date problems in $checked cases:\n" +
                problems.take(20).joinToString("\n"),
            problems.isEmpty(),
        )
    }


    @Test
    fun `full weekday date with long place fits every font text size and dpi matrix`() {
        val sizesDp = linkedMapOf(
            "4x2 fallback" to (250f to 110f),
            "4x2 emulator" to (303.24f to 187.43f),
            "4x2 wide" to (314.18f to 152.73f),
            "4x2 narrow" to (276f to 152.73f),
            "5x2" to (392.73f to 152.73f),
            "5x3" to (392.73f to 229.09f),
        )
        val problems = ArrayList<String>()
        var checked = 0
        for (fontId in listOf("press-start-2p", "micro5", "jersey15")) {
            for ((sizeName, sizeDp) in sizesDp) {
                for (dpi in listOf(320, 420, 440, 480, 560)) {
                    val density = dpi / 160f
                    val width = (sizeDp.first * density).roundToInt()
                    val height = (sizeDp.second * density).roundToInt()
                    for (language in listOf("en", "de")) {
                        for (textSize in WidgetTextSize.entries) {
                            val label = "$fontId $sizeName ${dpi}dpi $language $textSize"
                            val context = context(language)
                            val renderState = state(
                                language,
                                fontId,
                                WidgetDisplaySettings(
                                    dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC,
                                    textSize = textSize,
                                ),
                                "Garmisch-Partenkirchen",
                            )
                            val plan = WidgetBitmapRenderer.plan(
                                context,
                                renderState,
                                width,
                                height,
                                density,
                            )
                            checked++
                            if (plan.date.truncated || plan.date.text.contains("..")) {
                                problems += "$label: date cut '${plan.date.text}'"
                            }
                            if (!plan.placeTemp.text.endsWith("4°")) {
                                problems += "$label: temp missing '${plan.placeTemp.text}'"
                            }
                            if (plan.placeTemp.truncated || plan.placeTemp.text.contains("..")) {
                                problems += "$label: place cut '${plan.placeTemp.text}'"
                            }
                            if (plan.date.bounds.overlaps(plan.placeTemp.bounds)) {
                                problems += "$label: overlap"
                            }
                            val capCells = when (fontId) {
                                "press-start-2p" -> 7
                                "micro5" -> 5
                                else -> 15
                            }
                            val minMultiple = ((5.1f * density).roundToInt() + capCells - 1) / capCells
                            if (plan.date.multiple < minMultiple) {
                                problems += "$label: date ${plan.date.multiple} below minimum $minMultiple"
                            }
                        }
                    }
                }
            }
        }
        assertTrue(
            "${problems.size} matrix problems in $checked cases:\n" +
                problems.take(30).joinToString("\n"),
            problems.isEmpty(),
        )
    }

    @Test
    fun `date shortening follows the documented order before going below the minimum`() {
        val context = context("en")
        val state = state(
            "en",
            "press-start-2p",
            WidgetDisplaySettings(dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC),
            "Berlin",
        )
        val candidates = listOf(
            "Wednesday, 30.12.2026",
            "Wed., 30.12.2026",
            "Wed., 30.12.26",
            "30.12.26",
        )
        // At the minimum text size, choose widths where each shorter candidate fits
        // while the one before it no longer does.
        val seen = LinkedHashSet<String>()
        for (width in 900 downTo 300 step 4) {
            val plan = WidgetBitmapRenderer.plan(context, state, width, 420, 2.75f)
            val text = plan.date.text
            assertTrue("unexpected date '$text' at width $width in $candidates", text in candidates)
            seen += text
            assertFalse("truncated date at width $width", plan.date.truncated)
            assertTrue("overlap at width $width", !plan.date.bounds.overlaps(plan.placeTemp.bounds))
            assertEquals("temperature pushed out at width $width", "Berlin 4°", plan.placeTemp.text)
            val index = candidates.indexOf(text)
            val minMultiple = ((5.1f * 2.75f).roundToInt() + 7 - 1) / 7
            if (index < candidates.lastIndex) {
                assertTrue("date went below minimum at width $width", plan.date.multiple >= minMultiple)
            }
        }
        assertEquals(candidates.toSet(), seen)
    }

    @Test
    fun `screen reader keeps the full selected date when the visible date is shortened`() {
        val context = context("en")
        val renderState = state(
            "en",
            "press-start-2p",
            WidgetDisplaySettings(dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC),
            "Garmisch-Partenkirchen",
        )
        val result = WidgetBitmapRenderer.render(context, renderState, 688, 303, 2.75f)
        assertEquals("Wednesday, 30.12.2026", result.dateText)
        assertTrue(
            "screen reader description should keep the full date: ${result.contentDescription}",
            result.contentDescription.contains("Wednesday, 30.12.2026"),
        )
        assertTrue(
            "fixture should force a shortened visible date, got '${result.plan.date.text}'",
            result.plan.date.text != result.dateText,
        )
    }
}
