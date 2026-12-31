// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.WidgetTextSize

class WidgetLayoutTest {

    private fun input(
        width: Int,
        height: Int,
        textSize: WidgetTextSize,
        german: Boolean = false,
        detailEnabled: Boolean = true,
        stale: Boolean = false,
    ): WidgetLayoutInput {
        val staleText = when {
            !stale -> null
            german -> "veraltet"
            else -> "stale"
        }
        return WidgetLayoutInput(
            widthPx = width,
            heightPx = height,
            density = 2.75f,
            nativePx = 8,
            textSize = textSize,
            detailEnabled = detailEnabled,
            clockText = "09:05",
            dateText = if (german) "Do., 17. Dez." else "Thu, 17 Dec",
            placeTempText = "Berlin 5°",
            staleText = staleText,
            detailSlots = listOf(
                WidgetDetailSlotInput(DetailMetric.FEELS_LIKE, "metric/feels.png", "2°"),
                WidgetDetailSlotInput(DetailMetric.HUMIDITY, "metric/humidity.png", "77%"),
                WidgetDetailSlotInput(DetailMetric.WIND, "metric/wind_sw.png", "SW 19"),
                WidgetDetailSlotInput(DetailMetric.PRECIPITATION, "metric/precip.png", "2%"),
                WidgetDetailSlotInput(DetailMetric.PRESSURE, "metric/pressure.png", "1013"),
            ),
            forecastColumns = listOf(
                WidgetForecastColumnInput(
                    if (german) "Heute" else "Today",
                    "6°/-1°",
                    "weather/RAIN_day.png",
                ),
                WidgetForecastColumnInput(if (german) "Fr." else "Fri", "5°/-2°", "weather/CLOUDY_day.png"),
                WidgetForecastColumnInput(if (german) "Sa." else "Sat", "4°/-1°", "weather/SNOW_day.png"),
                WidgetForecastColumnInput(if (german) "So." else "Sun", "3°/0°", "weather/CLEAR_day.png"),
                WidgetForecastColumnInput(if (german) "Mo." else "Mon", "1°/-3°", "weather/FOG_day.png"),
            ),
        )
    }

    private val canonicalSizes = listOf(
        "4x2" to (864 to 420),
        "5x2" to (1080 to 420),
        "5x3" to (1080 to 630),
    )

    private fun assertNoClipping(plan: WidgetLayoutPlan, label: String) {
        with(plan) {
            val whole = RectI(0, 0, widthPx, heightPx)
            assertTrue("$label row1 inside bitmap", whole.contains(row1))
            assertTrue("$label row2 inside bitmap", whole.contains(row2))
            detailRow?.let { assertTrue("$label detail row inside bitmap", whole.contains(it)) }
            assertTrue("$label forecast row inside bitmap", whole.contains(forecastRow))

            assertTrue("$label clock inside row1", row1.contains(clock.bounds))
            stale?.let { assertTrue("$label stale inside row1", row1.contains(it.bounds)) }
            currentIcon?.let { assertTrue("$label current icon inside row1", row1.contains(it.bounds)) }
            assertTrue("$label date inside row2", row2.contains(date.bounds))
            assertTrue("$label place inside row2", row2.contains(placeTemp.bounds))
            detailRow?.let { row ->
                detailSlots.forEach { slot ->
                    slot.text?.let { assertTrue("$label detail text inside row", row.contains(it.bounds)) }
                    slot.icon?.let { assertTrue("$label detail icon inside row", row.contains(it.bounds)) }
                }
            }
            forecastColumns.forEach { column ->
                assertTrue("$label forecast label inside row", forecastRow.contains(column.label.bounds))
                assertTrue("$label forecast temp inside row", forecastRow.contains(column.temperature.bounds))
                column.icon?.let { assertTrue("$label forecast icon inside row", forecastRow.contains(it.bounds)) }
                assertFalse(
                    "$label forecast label/temp overlap",
                    column.label.bounds.overlaps(column.temperature.bounds),
                )
                column.icon?.let { icon ->
                    assertFalse("$label forecast label/icon overlap", column.label.bounds.overlaps(icon.bounds))
                    assertFalse(
                        "$label forecast icon/temp overlap",
                        icon.bounds.overlaps(column.temperature.bounds),
                    )
                }
            }
            assertFalse("$label clock/date overlap", clock.bounds.overlaps(date.bounds))
            stale?.let {
                assertFalse("$label clock/stale overlap", clock.bounds.overlaps(it.bounds))
                currentIcon?.let { icon ->
                    assertFalse("$label stale/icon overlap", it.bounds.overlaps(icon.bounds))
                }
            }
            currentIcon?.let {
                assertFalse("$label clock/current icon overlap", clock.bounds.overlaps(it.bounds))
            }
            assertFalse("$label date/place overlap", date.bounds.overlaps(placeTemp.bounds))
            val detailBounds = detailSlots.flatMap { listOfNotNull(it.text?.bounds, it.icon?.bounds) }
            for (i in detailBounds.indices) {
                for (j in i + 1 until detailBounds.size) {
                    assertFalse("$label detail slot overlap", detailBounds[i].overlaps(detailBounds[j]))
                }
            }

            allTextPlacements.forEach { text ->
                assertTrue("$label text starts inside bitmap", text.bounds.left >= 0 && text.bounds.top >= 0)
                assertTrue(
                    "$label text ends inside bitmap (${text.text})",
                    text.bounds.right <= widthPx && text.bounds.bottom <= heightPx,
                )
                assertEquals("$label text multiple of nativePx", 0, text.textPx % nativePx)
                assertEquals("$label baseline is top + textPx", text.top + text.textPx, text.baseline)
                assertFalse("$label unexpected truncation: ${text.text}", text.truncated)
            }
            currentIcon?.let {
                assertEquals(0, it.size % 16)
                assertTrue(it.bounds.right <= widthPx && it.bounds.bottom <= heightPx)
            }
            allIconPlacements.forEach { icon ->
                assertTrue("$label icon inside bitmap", whole.contains(icon.bounds))
            }
            detailSlots.forEach { slot ->
                slot.icon?.let { icon ->
                    assertEquals("$label metric icon multiple of 8", 0, icon.size % 8)
                    assertTrue("$label metric icon scale", icon.scale in 1..3)
                }
                slot.text?.let { text ->
                    assertTrue("$label detail text inside bitmap", whole.contains(text.bounds))
                }
            }
            forecastColumns.forEach { column ->
                column.icon?.let { icon ->
                    assertEquals("$label forecast icon multiple of 16", 0, icon.size % 16)
                    assertTrue("$label forecast icon scale", icon.scale in 1..4)
                }
            }
        }
    }

    @Test
    fun `zero clipping at 4x2 5x2 and 5x3 for compact standard and large in both locales`() {
        for ((name, size) in canonicalSizes) {
            for (textSize in WidgetTextSize.entries) {
                for (german in listOf(false, true)) {
                    for (detailEnabled in listOf(true, false)) {
                        for (stale in listOf(false, true)) {
                            val label = "$name $textSize de=$german detail=$detailEnabled stale=$stale"
                            val plan = WidgetLayoutPlanner.plan(
                                input(size.first, size.second, textSize, german, detailEnabled, stale),
                            )
                            assertNoClipping(plan, label)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `standard detail row is 24 px with 24 px metric icons on 4x2 5x2 and 5x3`() {
        for ((name, size) in canonicalSizes) {
            val plan = WidgetLayoutPlanner.plan(input(size.first, size.second, WidgetTextSize.STANDARD))
            val texts = plan.detailSlots.mapNotNull { it.text }
            val icons = plan.detailSlots.mapNotNull { it.icon }
            assertEquals("$name detail slots", 5, plan.detailVisibleSlots)
            assertTrue("$name detail text exists", texts.isNotEmpty())
            assertTrue("$name detail text is 3x nativePx", texts.all { it.textPx == 24 })
            assertTrue("$name detail icons are 24 px", icons.all { it.size == 24 })
            assertTrue("$name detail icons scale 3", icons.all { it.scale == 3 })
        }
    }

    @Test
    fun `detail row steps down to 2x only on narrow widgets`() {
        val standardWide = WidgetLayoutPlanner.plan(input(864, 420, WidgetTextSize.STANDARD))
        assertEquals(24, standardWide.detailSlots.firstNotNullOf { it.text }.textPx)

        val medium = WidgetLayoutPlanner.plan(input(688, 303, WidgetTextSize.STANDARD))
        assertEquals(4, medium.detailVisibleSlots)
        assertEquals(24, medium.detailSlots.firstNotNullOf { it.text }.textPx)
        assertEquals(24, medium.detailSlots.firstNotNullOf { it.icon }.size)

        val narrow = WidgetLayoutPlanner.plan(input(495, 248, WidgetTextSize.STANDARD))
        assertEquals(4, narrow.detailVisibleSlots)
        assertEquals(16, narrow.detailSlots.firstNotNullOf { it.text }.textPx)
        assertEquals(24, narrow.detailSlots.firstNotNullOf { it.icon }.size)
    }

    @Test
    fun `compact standard and large produce distinct integer scales`() {
        val width = 1080
        val height = 630
        val compact = WidgetLayoutPlanner.plan(input(width, height, WidgetTextSize.COMPACT))
        val standard = WidgetLayoutPlanner.plan(input(width, height, WidgetTextSize.STANDARD))
        val large = WidgetLayoutPlanner.plan(input(width, height, WidgetTextSize.LARGE))

        assertEquals(40, compact.clock.textPx)
        assertEquals(24, compact.date.textPx)
        assertEquals(24, compact.detailSlots.firstNotNullOf { it.text }.textPx)
        assertEquals(24, compact.detailSlots.firstNotNullOf { it.icon }.size)
        assertEquals(24, compact.forecastColumns.first().label.textPx)

        assertEquals(48, standard.clock.textPx)
        assertEquals(32, standard.date.textPx)
        assertEquals(24, standard.detailSlots.firstNotNullOf { it.text }.textPx)
        assertEquals(24, standard.detailSlots.firstNotNullOf { it.icon }.size)
        assertEquals(24, standard.forecastColumns.first().label.textPx)

        assertEquals(64, large.clock.textPx)
        assertEquals(40, large.date.textPx)
        assertEquals(32, large.detailSlots.firstNotNullOf { it.text }.textPx)
        assertEquals(24, large.detailSlots.firstNotNullOf { it.icon }.size)
        assertEquals(32, large.forecastColumns.first().label.textPx)
        assertEquals(5, large.detailVisibleSlots)

        assertTrue(compact.clock.textPx < standard.clock.textPx)
        assertTrue(standard.clock.textPx < large.clock.textPx)
        assertTrue(compact.date.textPx < standard.date.textPx)
        assertTrue(compact.detailSlots.firstNotNullOf { it.text }.textPx <=
            standard.detailSlots.firstNotNullOf { it.text }.textPx)
        assertTrue(standard.detailSlots.firstNotNullOf { it.text }.textPx <
            large.detailSlots.firstNotNullOf { it.text }.textPx)
    }

    @Test
    fun `narrow widget still renders without clipping`() {
        for (textSize in WidgetTextSize.entries) {
            for (german in listOf(false, true)) {
                val plan = WidgetLayoutPlanner.plan(input(495, 248, textSize, german, true, true))
                assertNoClipping(plan, "narrow $textSize de=$german")
            }
        }
    }

    @Test
    fun `disabling detail row removes it and gives forecast more height`() {
        val withDetail = WidgetLayoutPlanner.plan(input(864, 420, WidgetTextSize.STANDARD))
        val withoutDetail = WidgetLayoutPlanner.plan(
            input(864, 420, WidgetTextSize.STANDARD, detailEnabled = false),
        )
        assertNotNull(withDetail.detailRow)
        assertNull(withoutDetail.detailRow)
        assertTrue(withoutDetail.detailSlots.isEmpty())
        assertEquals(0, withoutDetail.detailVisibleSlots)
        // The removed detail row returns its height to the equal gaps, so
        // the forecast row gets more breathing room below the date row.
        val withDetailGap = withDetail.detailRow!!.top - withDetail.row2.bottom
        val withoutDetailGap = withoutDetail.forecastRow.top - withoutDetail.row2.bottom
        assertTrue(withoutDetailGap > withDetailGap)
        assertNoClipping(withoutDetail, "detail row off")
    }

    @Test
    fun `stale marker appears only when stale text is provided`() {
        val fresh = WidgetLayoutPlanner.plan(input(864, 420, WidgetTextSize.STANDARD, stale = false))
        val stale = WidgetLayoutPlanner.plan(input(864, 420, WidgetTextSize.STANDARD, stale = true))
        assertNull(fresh.stale)
        assertNotNull(stale.stale)
        assertEquals("stale", stale.stale!!.text)
        assertTrue(stale.clock.bounds.right < stale.stale!!.bounds.left)
        assertTrue(stale.stale!!.bounds.right < stale.currentIcon!!.bounds.left)
    }

    @Test
    fun `placeholder columns render -- without icon and without clipping`() {
        val base = input(864, 420, WidgetTextSize.STANDARD)
        val plan = WidgetLayoutPlanner.plan(
            base.copy(
                forecastColumns = listOf(
                    WidgetForecastColumnInput("Today", "6°/-1°", "weather/RAIN_day.png"),
                    WidgetForecastColumnInput("--", "--", null),
                    WidgetForecastColumnInput("--", "--", null),
                    WidgetForecastColumnInput("--", "--", null),
                    WidgetForecastColumnInput("--", "--", null),
                ),
            ),
        )
        assertNoClipping(plan, "placeholders")
        plan.forecastColumns.drop(1).forEach { column ->
            assertEquals("--", column.label.text)
            assertEquals("--", column.temperature.text)
            assertNull(column.icon)
        }
    }
}
