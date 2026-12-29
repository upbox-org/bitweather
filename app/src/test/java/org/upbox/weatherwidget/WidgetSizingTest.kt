// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSizingTest {

    @Test
    fun `portrait uses the narrower width and taller height from launcher union`() {
        val options = WidgetOptions(
            minWidthDp = 350,
            maxWidthDp = 500,
            minHeightDp = 130,
            maxHeightDp = 150,
        )
        assertEquals(350, WidgetSizing.widthDp(options, landscape = false))
        assertEquals(150, WidgetSizing.heightDp(options, landscape = false))
        val size = WidgetSizing.pixelSize(WidgetSizeDp(350f, 150f), density = 2.75f)
        assertEquals(963, size.widthPx) // 350 * 2.75 = 962.5 rounded
        assertEquals(413, size.heightPx) // 150 * 2.75 = 412.5 rounded
    }

    @Test
    fun `landscape uses the wider width and shorter height from launcher union`() {
        val options = WidgetOptions(
            minWidthDp = 350,
            maxWidthDp = 500,
            minHeightDp = 130,
            maxHeightDp = 150,
        )
        assertEquals(500, WidgetSizing.widthDp(options, landscape = true))
        assertEquals(130, WidgetSizing.heightDp(options, landscape = true))
        val size = WidgetSizing.pixelSize(WidgetSizeDp(500f, 130f), density = 2.75f)
        assertEquals(1375, size.widthPx)
        assertEquals(358, size.heightPx) // 357.5 rounded up
    }

    @Test
    fun `defaults apply when launcher reports zeros`() {
        val empty = WidgetOptions(0, 0, 0, 0)
        assertEquals(WidgetSizing.DEFAULT_WIDTH_DP, WidgetSizing.widthDp(empty, landscape = false))
        assertEquals(WidgetSizing.DEFAULT_HEIGHT_DP, WidgetSizing.heightDp(empty, landscape = false))
        val size = WidgetSizing.pixelSize(WidgetSizing.default(empty), density = 2.75f)
        assertEquals(688, size.widthPx)
        assertEquals(303, size.heightPx)
    }

    @Test
    fun `single profile min equals max yields same result in both orientations`() {
        val options = WidgetOptions(300, 300, 140, 140)
        assertEquals(300, WidgetSizing.widthDp(options, landscape = false))
        assertEquals(300, WidgetSizing.widthDp(options, landscape = true))
        assertEquals(140, WidgetSizing.heightDp(options, landscape = false))
        assertEquals(140, WidgetSizing.heightDp(options, landscape = true))
    }
}
