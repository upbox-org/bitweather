// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class WidgetVariantsTest {
    private val unknown = WidgetOptions(0, 0, 0, 0)

    @Test
    fun `listed sizes win and are not repeated`() {
        val upright = WidgetSizeDp(303.2381f, 287.2381f)
        val wide = WidgetSizeDp(512f, 171.80952f)
        val options = WidgetOptions(303, 512, 171, 287)
        assertEquals(listOf(upright, wide), WidgetVariants.reported(options, listOf(upright, upright, wide, wide)))
        assertEquals(listOf(upright, wide), WidgetVariants.reported(options, listOf(wide, upright)))
        assertEquals(listOf(upright), WidgetVariants.reported(unknown, listOf(upright)))
    }

    @Test
    fun `useless entries are ignored`() {
        val junk = listOf(WidgetSizeDp(0f, 0f), WidgetSizeDp(-5f, 100f), WidgetSizeDp(Float.NaN, 100f))
        assertEquals(emptyList<WidgetSizeDp>(), WidgetVariants.reported(unknown, junk))
        assertEquals(
            listOf(WidgetSizeDp(382f, 187f), WidgetSizeDp(640f, 110f)),
            WidgetVariants.reported(WidgetOptions(382, 640, 110, 187), junk),
        )
        assertEquals(8, WidgetVariants.reported(unknown, List(40) { WidgetSizeDp(100f + 9 * it, 90f) }).size)
    }

    @Test
    fun `real sizes are drawn exactly`() {
        val cells = listOf(WidgetSizeDp(382f, 187f), WidgetSizeDp(640f, 110f))
        for ((width, height) in listOf(411f to 914f, 914f to 411f)) {
            assertEquals(cells.map { WidgetVariant(it) }, WidgetVariants.fit(cells, width, height))
        }
    }

    @Test
    fun `all drawings together stay below the limit on every display`() {
        val displays = listOf(
            Triple(320f, 480f, 1f), Triple(360f, 640f, 2f), Triple(411.4f, 914.3f, 2.625f),
            Triple(914.3f, 411.4f, 2.625f), Triple(480f, 1040f, 3f), Triple(673f, 841f, 2.625f),
            Triple(1280f, 800f, 2f),
        )
        val reported = listOf(
            listOf(WidgetSizeDp(1000f, 1000f)),
            listOf(WidgetSizeDp(100_000f, 1f), WidgetSizeDp(1f, 100_000f)),
            listOf(WidgetSizeDp(382f, 780f), WidgetSizeDp(860f, 330f)),
            List(8) { WidgetSizeDp(300f + 50 * it, 900f - 50 * it) },
        )
        for ((width, height, density) in displays) for (cells in reported) {
            val variants = WidgetVariants.fit(cells, width, height)
            assertEquals(cells, variants.map { it.cell })
            val bytes = variants.sumOf {
                4L * ceil(it.drawing.width * density).toLong() * ceil(it.drawing.height * density).toLong()
            }
            val limit = 6.0 * (width * density) * (height * density)
            assertTrue("$width x $height, $cells: $bytes of $limit", bytes < limit)
        }
    }
}
