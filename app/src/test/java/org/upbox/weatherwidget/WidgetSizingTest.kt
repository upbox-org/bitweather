// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSizingTest {

    @Test
    fun `4x2 widget at 420dpi uses scale four of the native grid`() {
        val options = WidgetOptions(
            minWidthDp = 250,
            maxWidthDp = 250,
            minHeightDp = 110,
            maxHeightDp = 110,
        )
        val metrics = WidgetSizing.metrics(options, density = 2.625f)
        assertEquals(4, metrics.scale)
        assertEquals(576, metrics.widthPx)
        assertEquals(288, metrics.heightPx)
        // target 656x289: centered with one odd row at the bottom.
        assertEquals(40, metrics.padLeft)
        assertEquals(40, metrics.padRight)
        assertEquals(0, metrics.padTop)
        assertEquals(1, metrics.padBottom)
        val bytes = metrics.widthPx.toLong() * metrics.heightPx * 4L
        assertTrue(bytes <= WidgetSizing.MAX_BITMAP_BYTES)
    }

    @Test
    fun `uses the smaller positive bound of min and max options`() {
        val portraitLandscape = WidgetOptions(
            minWidthDp = 250,
            maxWidthDp = 380,
            minHeightDp = 110,
            maxHeightDp = 150,
        )
        assertEquals(250, WidgetSizing.effectiveWidthDp(portraitLandscape))
        assertEquals(110, WidgetSizing.effectiveHeightDp(portraitLandscape))
    }

    @Test
    fun `falls back to max options when min is missing and defaults when empty`() {
        val onlyMax = WidgetOptions(0, 300, 0, 140)
        assertEquals(300, WidgetSizing.effectiveWidthDp(onlyMax))
        assertEquals(140, WidgetSizing.effectiveHeightDp(onlyMax))
        val empty = WidgetOptions(0, 0, 0, 0)
        assertEquals(WidgetSizing.DEFAULT_WIDTH_DP, WidgetSizing.effectiveWidthDp(empty))
        assertEquals(WidgetSizing.DEFAULT_HEIGHT_DP, WidgetSizing.effectiveHeightDp(empty))
    }

    @Test
    fun `memory cap refuses scale five and huge widgets stay capped`() {
        assertEquals(4, WidgetSizing.maxScaleForMemory())
        val huge = WidgetOptions(2000, 3000, 1500, 2000)
        val metrics = WidgetSizing.metrics(huge, density = 3f)
        assertEquals(4, metrics.scale)
        assertTrue(metrics.widthPx.toLong() * metrics.heightPx * 4L <= WidgetSizing.MAX_BITMAP_BYTES)
        assertTrue(WidgetSizing.MAX_BITMAP_BYTES < 1024 * 1024)
    }

    @Test
    fun `small widget shrinks to scale one and never divides below one byte`() {
        val small = WidgetOptions(80, 80, 40, 40)
        val metrics = WidgetSizing.metrics(small, density = 1f)
        assertEquals(1, metrics.scale)
        assertEquals(144, metrics.widthPx)
        assertEquals(72, metrics.heightPx)
        assertEquals(0, metrics.padLeft)
        assertEquals(0, metrics.padTop)
    }

    @Test
    fun `invalid density falls back to one`() {
        val metrics = WidgetSizing.metrics(
            WidgetOptions(250, 250, 110, 110),
            density = 0f,
        )
        assertEquals(1, metrics.scale)
    }
}
