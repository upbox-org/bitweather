// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import java.io.File
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.PackTestSupport
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.TestPng
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.screenshot.ScreenshotSupport

/** Rule tests for the larger weather drawings of icon pack format v2. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetLargeIconsTest {
    private class Size(val name: String, val width: Int, val height: Int, val density: Float, val font: String)

    private class Look(val condition: Condition, val isDay: Boolean = true)

    private val context: Context = RuntimeEnvironment.getApplication()
    private val localized = ScreenshotSupport.localizedContext(context, "en")
    private val fonts = FontCatalog.load(localized)
    private val strings = WidgetStringsFactory.fromContext(localized)
    private val today = "default"
    private val fresh = "syed"

    @Before
    fun clearStore() {
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "iconpacks").deleteRecursively()
    }

    @After
    fun cleanStore() {
        File(context.filesDir, "iconpacks").deleteRecursively()
    }

    private fun weather(current: Look, days: List<Condition>): WeatherSnapshot {
        val base = ScreenshotSupport.snapshot()
        return base.copy(
            current = base.current.copy(condition = current.condition, isDay = current.isDay),
            daily = days.mapIndexed { index, condition ->
                Daily("2026-12-${20 + index}", 7.0 - index, 4.0 - index, condition)
            },
        )
    }

    private fun state(snapshot: WeatherSnapshot, font: String, display: WidgetDisplaySettings) = WidgetRenderState(
        snapshot = snapshot,
        nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
        temperatureUnit = TemperatureUnit.CELSIUS,
        display = display,
        font = fonts.resolve(font),
        strings = strings,
        locale = ScreenshotSupport.localeFor("en"),
        zoneId = ScreenshotSupport.FIXED_ZONE,
        is24Hour = true,
        stale = false,
    )

    private fun select(pack: String) = assertTrue(IconPackStore(localized).selectBuiltin(pack))

    @Test
    fun `factor stays close to the box of the 16x16 icon`() {
        assertEquals(
            listOf(0, 0, 2, 3, 3, 4),
            (1..6).map { WidgetLargeIcons.factor(box = 16 * it, size = 23) },
        )
    }

    /** No real size is that tight with 23 pixels, so the plan is made tight by hand. */
    @Test
    fun `without room the 16x16 drawing stays`() {
        val size = Size("2 px per dp", 628, 420, 2f, "press-start-2p")
        val snapshot = weather(Look(Condition.RAIN), List(5) { Condition.SNOW })
        select(today)
        val real = WidgetBitmapRenderer.plan(
            localized, state(snapshot, size.font, WidgetDisplaySettings.defaults()), size.width, size.height, size.density,
        )
        val plan = real.copy(currentIcon = real.currentIcon!!.let { it.copy(x = it.x + it.size - 64, size = 64, scale = 4) })
        assertEquals(listOf(64, 64), listOf(plan.currentIcon!!.size, plan.forecastColumns[0].icon!!.size))
        fun sizes(tight: WidgetLayoutPlan) = WidgetLargeIcons.apply(tight, 23) { "large" }
            .let { listOf(it.currentIcon!!.size, it.forecastColumns[0].icon!!.size) }
        assertEquals(listOf(69, 69), sizes(plan))
        assertEquals(listOf(69, 64), sizes(plan.copy(heightPx = plan.forecastRow.bottom + 1)))
        assertEquals(listOf(64, 69), sizes(plan.copy(row2 = plan.row2.copy(top = plan.currentIcon!!.bounds.bottom + 1))))
    }

    /** Same texts at most 3 px away, same detail row and no overlap in every size, and a list of the factors that occur. */
    @Test
    fun `the pack changes weather icons only`() {
        val cells = listOf(
            250f to 110f, 303.24f to 187.43f, 314.18f to 152.73f, 276f to 152.73f,
            392.73f to 152.73f, 392.73f to 229.09f, 372f to 190f, 372f to 285f,
        ) + listOf(180f, 250f, 372f).flatMap { width -> (100..300 step 20).map { width to it.toFloat() } }
        val snapshot = weather(Look(Condition.RAIN), List(5) { Condition.SNOW })
        val seen = sortedMapOf<String, Int>()
        for (font in listOf("press-start-2p", "micro5", "jersey15")) for (text in WidgetTextSize.entries) {
            val state = state(snapshot, font, WidgetDisplaySettings.defaults().copy(textSize = text))
            for ((w, h) in cells) for (dpi in listOf(320, 440, 480)) {
                val density = dpi / 160f
                fun plan(pack: String): WidgetLayoutPlan {
                    select(pack)
                    return WidgetBitmapRenderer.plan(
                        localized, state, (w * density).roundToInt(), (h * density).roundToInt(), density,
                    )
                }
                val old = plan(today)
                val new = plan(fresh)
                val name = "$font $text ${w}x$h $dpi"
                assertEquals(name, old.allTextPlacements.map { it.text to it.textPx }, new.allTextPlacements.map { it.text to it.textPx })
                assertEquals(name, old.detailSlots.map { it.text }, new.detailSlots.map { it.text })
                assertEquals(name, old.allTextPlacements.map { it.x }, new.allTextPlacements.map { it.x })
                old.allTextPlacements.zip(new.allTextPlacements).forEach { (before, after) ->
                    val moved = kotlin.math.abs(after.top - before.top)
                    assertTrue("$name: '${before.text}' moved by $moved px", moved <= 3)
                }
                assertEquals(name, old.allIconPlacements.size, new.allIconPlacements.size)
                new.allIconPlacements.forEach {
                    val b = it.bounds
                    val inside = b.left >= 0 && b.top >= 0 && b.right <= new.widthPx && b.bottom <= new.heightPx
                    assertTrue("$name: $b outside", inside)
                }
                val boxes = new.allTextPlacements.map { it.bounds } + new.allIconPlacements.map { it.bounds }
                for (i in boxes.indices) for (j in 0 until i) {
                    assertFalse("$name: ${boxes[i]} over ${boxes[j]}", boxes[i].overlaps(boxes[j]))
                }
                fun count(place: String, a: WidgetIconPlacement?, b: WidgetIconPlacement?) {
                    val key = "$place\t16x${a?.scale} = ${a?.size} px\t${b?.let { it.size / it.scale }}x${b?.scale} = ${b?.size} px"
                    seen[key] = (seen[key] ?: 0) + 1
                }
                count("current", old.currentIcon, new.currentIcon)
                count("forecast", old.forecastColumns.first().icon, new.forecastColumns.first().icon)
                count("detail", old.detailSlots.first().icon, new.detailSlots.first().icon)
            }
        }
        println(seen.entries.joinToString("\n") { "${it.key}\t${it.value}" })
    }

    private fun installManualPack(transform: (File) -> Unit = {}) {
        val custom = File(context.filesDir, "iconpacks/custom")
        val files = PackTestSupport.loadAssetPack(context, "iconpack-syed")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        transform(custom)
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("active", "custom").commit()
    }

    @Test
    fun `a damaged larger file falls back to the 16x16 drawing`() {
        val size = Size("4x2", 864, 420, 2.75f, "press-start-2p")
        val snapshot = weather(Look(Condition.RAIN), List(5) { Condition.SNOW })
        val state = state(snapshot, size.font, WidgetDisplaySettings.defaults())
        fun plan(): WidgetLayoutPlan =
            WidgetBitmapRenderer.plan(localized, state, size.width, size.height, size.density)

        select(today)
        val small = plan()
        val smallCurrent = small.currentIcon!!.size
        val smallForecast = small.forecastColumns.first().icon!!.size
        val largeForecast = WidgetLargeIcons.factor(smallForecast, 23).let { if (it > 0) it * 23 else smallForecast }

        installManualPack()
        val clean = plan()
        assertEquals(
            WidgetLargeIcons.factor(smallCurrent, 23).let { if (it > 0) it * 23 else smallCurrent },
            clean.currentIcon!!.size,
        )
        assertEquals(largeForecast, clean.forecastColumns.first().icon!!.size)

        installManualPack { File(it, "weather-large/RAIN_day.png").writeBytes(byteArrayOf(1, 2, 3)) }
        val damagedCurrent = plan()
        assertEquals(smallCurrent, damagedCurrent.currentIcon!!.size)
        assertEquals(largeForecast, damagedCurrent.forecastColumns.first().icon!!.size)

        installManualPack { File(it, "weather-large/SNOW_day.png").writeBytes(byteArrayOf(1, 2, 3)) }
        val damagedForecast = plan()
        assertEquals(
            WidgetLargeIcons.factor(smallCurrent, 23).let { if (it > 0) it * 23 else smallCurrent },
            damagedForecast.currentIcon!!.size,
        )
        assertEquals(
            "all forecast days fall back together",
            smallForecast,
            damagedForecast.forecastColumns.first().icon!!.size,
        )
    }

    @Test
    fun `stale mark next to the current icon keeps 16x16`() {
        val size = Size("2 px per dp", 628, 420, 2f, "press-start-2p")
        val snapshot = weather(Look(Condition.RAIN), List(5) { Condition.SNOW })
        select(today)
        val real = WidgetBitmapRenderer.plan(
            localized, state(snapshot, size.font, WidgetDisplaySettings.defaults()), size.width, size.height, size.density,
        )
        val plan = real.copy(currentIcon = real.currentIcon!!.let { it.copy(x = it.x + it.size - 64, size = 64, scale = 4) })
        val large = WidgetLargeIcons.apply(plan, 23) { "large" }.currentIcon!!
        assertEquals(69, large.size)
        val stale = plan.clock.copy(text = "stale", x = large.bounds.left - 20, width = 20)
        val guarded = WidgetLargeIcons.apply(plan.copy(stale = stale), 23) { "large" }
        assertEquals(64, guarded.currentIcon!!.size)
    }

    @Test
    fun `forecast changes all days together or none when only some drawings are there`() {
        val size = Size("4x2", 864, 420, 2.75f, "press-start-2p")
        val snapshot = weather(
            Look(Condition.RAIN),
            listOf(Condition.CLEAR, Condition.RAIN, Condition.SNOW, Condition.FOG, Condition.CLOUDY),
        )
        select(today)
        val plan = WidgetBitmapRenderer.plan(
            localized, state(snapshot, size.font, WidgetDisplaySettings.defaults()), size.width, size.height, size.density,
        )
        val before = plan.forecastColumns.mapNotNull { it.icon }
        assertTrue(before.isNotEmpty())
        assertTrue(WidgetLargeIcons.factor(before.first().size, 23) > 0)
        val some = WidgetLargeIcons.apply(plan, 23) { key ->
            if (key == "weather/SNOW_day.png") null else "large"
        }
        val after = some.forecastColumns.mapNotNull { it.icon }
        assertEquals(before.map { it.size }, after.map { it.size })
        assertEquals(before.map { it.key }, after.map { it.key })
    }

    @Test
    fun `narrow forecast column keeps 16x16 even with enough height`() {
        val size = Size("4x2", 864, 420, 2.75f, "press-start-2p")
        val snapshot = weather(Look(Condition.RAIN), List(5) { Condition.SNOW })
        select(today)
        val real = WidgetBitmapRenderer.plan(
            localized, state(snapshot, size.font, WidgetDisplaySettings.defaults()), size.width, size.height, size.density,
        )
        val plan = real.copy(
            heightPx = real.heightPx + 200,
            forecastColumns = real.forecastColumns.map { column ->
                column.copy(icon = column.icon?.copy(size = 64, scale = 4))
            },
        )
        assertEquals(69, WidgetLargeIcons.apply(plan, 23) { "large" }.forecastColumns.first().icon!!.size)
        val icon = plan.forecastColumns.first().icon!!
        val outline = icon.bounds.width - icon.size
        val largeWidth = 3 * 23 + outline
        val narrow = plan.copy(
            forecastColumns = plan.forecastColumns.mapIndexed { index, column ->
                if (index == 0) {
                    column.copy(bounds = column.bounds.copy(right = column.bounds.left + largeWidth))
                } else {
                    column
                }
            },
        )
        val guarded = WidgetLargeIcons.apply(narrow, 23) { "large" }
        assertEquals(
            plan.forecastColumns.mapNotNull { it.icon }.map { it.size },
            guarded.forecastColumns.mapNotNull { it.icon }.map { it.size },
        )
    }

    @Test
    fun `a larger file of the wrong size falls back to the 16x16 drawing`() {
        val size = Size("4x2", 864, 420, 2.75f, "press-start-2p")
        val snapshot = weather(Look(Condition.RAIN), List(5) { Condition.SNOW })
        val state = state(snapshot, size.font, WidgetDisplaySettings.defaults())
        fun plan(): WidgetLayoutPlan =
            WidgetBitmapRenderer.plan(localized, state, size.width, size.height, size.density)
        select(today)
        val small = plan()
        val smallCurrent = small.currentIcon!!.size
        val largeForecast = WidgetLargeIcons.factor(small.forecastColumns.first().icon!!.size, 23)
            .let { if (it > 0) it * 23 else small.forecastColumns.first().icon!!.size }

        installManualPack { File(it, "weather-large/RAIN_day.png").writeBytes(TestPng.solid(22, 22, 10, 20, 30)) }
        val wrongCurrent = plan()
        assertEquals(smallCurrent, wrongCurrent.currentIcon!!.size)
        assertEquals(largeForecast, wrongCurrent.forecastColumns.first().icon!!.size)

        installManualPack { File(it, "weather-large/SNOW_day.png").writeBytes(TestPng.solid(22, 22, 10, 20, 30)) }
        val wrongForecast = plan()
        assertEquals(small.forecastColumns.first().icon!!.size, wrongForecast.forecastColumns.first().icon!!.size)
    }
}
