// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PixelScalingTest {

    @Test
    fun `integer scale picks the largest factor that fits and clamps to 1`() {
        assertEquals(4, PixelScaling.integerScale(16, 16, 64, 64))
        assertEquals(3, PixelScaling.integerScale(16, 16, 63, 200))
        assertEquals(2, PixelScaling.integerScale(8, 8, 23, 16))
        assertEquals(1, PixelScaling.integerScale(16, 16, 15, 15))
        assertEquals(1, PixelScaling.integerScale(0, 16, 64, 64))
        assertEquals(1, PixelScaling.integerScale(16, 16, 0, 0))
        assertEquals(3, PixelScaling.integerScale(16, 16, 200, 200, maxScale = 3))
    }

    @Test
    fun `nearest neighbour scaling duplicates every source pixel into equal blocks`() {
        val colors = intArrayOf(
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(),
            0xFF0000FF.toInt(), 0xFFFFFFFF.toInt(),
        )
        val scaled = PixelScaling.scaleNearestPixels(colors, width = 2, height = 2, scale = 3)
        assertEquals(36, scaled.size)
        for (y in 0 until 6) {
            for (x in 0 until 6) {
                val expected = colors[(y / 3) * 2 + (x / 3)]
                assertEquals("pixel ($x,$y)", expected, scaled[y * 6 + x])
            }
        }
    }

    @Test
    fun `scale one returns an unchanged copy`() {
        val colors = intArrayOf(1, 2, 3, 4)
        val scaled = PixelScaling.scaleNearestPixels(colors, 2, 2, 1)
        assertArrayEquals(colors, scaled)
        assertEquals(false, scaled === colors)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scale rejects invalid pixel array dimensions`() {
        PixelScaling.scaleNearestPixels(intArrayOf(1, 2), 2, 2, 2)
    }
}
