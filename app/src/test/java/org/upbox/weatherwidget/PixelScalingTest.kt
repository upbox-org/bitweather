// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class PixelScalingTest {

    @Test
    fun `picks the largest integer factor that fits`() {
        assertEquals(4, PixelScaling.integerScale(50, 20, 200, 80))
    }

    @Test
    fun `height can be the limiting dimension`() {
        assertEquals(2, PixelScaling.integerScale(50, 20, 400, 50))
    }

    @Test
    fun `never returns less than one`() {
        assertEquals(1, PixelScaling.integerScale(500, 200, 100, 50))
    }

    @Test
    fun `honours the maximum scale`() {
        assertEquals(3, PixelScaling.integerScale(10, 10, 1000, 1000, maxScale = 3))
    }

    @Test
    fun `invalid dimensions fall back to one`() {
        assertEquals(1, PixelScaling.integerScale(0, 10, 100, 100))
        assertEquals(1, PixelScaling.integerScale(10, 10, 0, 100))
    }
}
