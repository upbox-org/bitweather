// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceDisplayTest {

    @Test
    fun `human readable names are kept`() {
        assertEquals("Berlin", PlaceDisplay.displayName("Berlin", 52.52, 13.41))
        assertEquals("München", PlaceDisplay.displayName("  München ", 48.14, 11.58))
    }

    @Test
    fun `manual, blank and null names fall back to two decimal coordinates`() {
        assertEquals("52.52, 13.41", PlaceDisplay.displayName("Manual", 52.52, 13.41))
        assertEquals("52.52, 13.41", PlaceDisplay.displayName("manual", 52.52, 13.41))
        assertEquals("48.14, 11.58", PlaceDisplay.displayName("", 48.1372, 11.5756))
        assertEquals("48.14, 11.58", PlaceDisplay.displayName("   ", 48.1372, 11.5756))
        assertEquals("-1.50, -0.25", PlaceDisplay.displayName(null, -1.5, -0.25))
    }

    @Test
    fun `Breezy Weather placeholder and raw coordinates fall back to two decimal coordinates`() {
        assertEquals("52.46, 13.59", PlaceDisplay.displayName("Breezy Weather", 52.46438980102539, 13.591229438781738))
        assertEquals("48.14, 11.58", PlaceDisplay.displayName("48.1372, 11.5756", 48.1372, 11.5756))
    }
}
