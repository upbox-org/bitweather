// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextColorPreset

class WidgetColorTest {

    @Test
    fun `hex parser accepts RRGGBB with or without hash and forces opaque alpha`() {
        assertEquals(0xFFFFFFFF.toInt(), WidgetColor.parseHex("#FFFFFF"))
        assertEquals(0xFFFFFFFF.toInt(), WidgetColor.parseHex("ffffff"))
        assertEquals(0xFFFFD166.toInt(), WidgetColor.parseHex("  #FFD166  "))
        assertEquals(0xFF0B1520.toInt(), WidgetColor.parseHex("#0b1520"))
        assertEquals("#FFD166", WidgetColor.toHex(0x00FFD166))
    }

    @Test
    fun `hex parser rejects invalid lengths characters and alpha forms`() {
        val invalid = listOf(
            "",
            "   ",
            "#",
            "#FFF",
            "FFFFFFF",
            "#FFFFFFFF",
            "##FFFFFF",
            "#GGGGGG",
            "#12345Z",
            "0xFF0000",
            "#12 456",
        )
        invalid.forEach { input ->
            assertNull("expected rejection for '$input'", WidgetColor.parseHex(input))
        }
    }

    @Test
    fun `text colour presets cover white black amber green cyan and pink`() {
        assertEquals(
            listOf("white", "black", "amber", "green", "cyan", "pink"),
            WidgetTextColorPreset.entries.map { it.key },
        )
        WidgetTextColorPreset.entries.forEach { preset ->
            assertEquals(0xFF, (preset.argb ushr 24) and 0xFF)
        }
        assertEquals(0xFFFFFFFF.toInt(), WidgetTextColorPreset.WHITE.argb)
        assertEquals(0xFF000000.toInt(), WidgetTextColorPreset.BLACK.argb)
        assertEquals(0xFFFFD166.toInt(), WidgetTextColorPreset.AMBER.argb)
        assertEquals(0xFF4ADE80.toInt(), WidgetTextColorPreset.GREEN.argb)
        assertEquals(0xFF22D3EE.toInt(), WidgetTextColorPreset.CYAN.argb)
        assertEquals(0xFFF472B6.toInt(), WidgetTextColorPreset.PINK.argb)
    }

    @Test
    fun `contrast colour is white for black text and black for white text`() {
        assertEquals(WidgetColor.WHITE, WidgetColor.contrastColor(WidgetColor.BLACK))
        assertEquals(WidgetColor.BLACK, WidgetColor.contrastColor(WidgetColor.WHITE))
        assertEquals(0.0, WidgetColor.relativeLuminance(WidgetColor.BLACK), 1e-9)
        assertEquals(1.0, WidgetColor.relativeLuminance(WidgetColor.WHITE), 1e-9)
        // The chosen contrast colour is never the same as the text colour.
        WidgetTextColorPreset.entries.forEach { preset ->
            val contrast = WidgetColor.contrastColor(preset.argb)
            assertTrue(contrast == WidgetColor.WHITE || contrast == WidgetColor.BLACK)
            assertTrue(contrast != WidgetColor.opaque(preset.argb))
        }
    }

    @Test
    fun `recolouring keeps every alpha value and recolours non-transparent pixels`() {
        val input = intArrayOf(
            0x00000000,
            0x80FF0000.toInt(),
            0xFFFFFFFF.toInt(),
            0x00123456,
        )
        val target = 0xFF112233.toInt()
        val output = PixelScaling.recolourOpaquePixels(input, target)
        assertEquals(input.size, output.size)
        for (index in input.indices) {
            val inputAlpha = (input[index] ushr 24) and 0xFF
            val outputAlpha = (output[index] ushr 24) and 0xFF
            assertEquals("alpha at $index", inputAlpha, outputAlpha)
            if (inputAlpha == 0) {
                assertEquals("transparent at $index", 0, output[index])
            } else {
                assertEquals("recoloured RGB at $index", 0x00112233, output[index] and 0x00FFFFFF)
            }
        }
        assertEquals(0xFF112233.toInt(), output[2])
        assertEquals(0x80112233.toInt(), output[1])
    }

    @Test
    fun `display settings default and persisted style values survive unknown keys`() {
        val defaults = WidgetDisplaySettings.defaults()
        assertEquals(WidgetColor.WHITE, defaults.textColor)
        assertEquals(IconColorMode.ORIGINAL, defaults.iconColorMode)
        assertEquals(OutlineMode.OUTLINE, defaults.outlineMode)

        val stored = WidgetDisplaySettings.fromStored(
            detailEnabled = true,
            slotKeys = listOf(null, null, null, null, null),
            windUnitKey = null,
            textSizeKey = null,
            textColor = 0x00112233,
            iconColorKey = "text",
            outlineModeKey = "outline",
        )
        assertEquals(0xFF112233.toInt(), stored.textColor)
        assertEquals(IconColorMode.TEXT, stored.iconColorMode)
        assertEquals(OutlineMode.OUTLINE, stored.outlineMode)

        val fallback = WidgetDisplaySettings.fromStored(
            detailEnabled = false,
            slotKeys = emptyList(),
            windUnitKey = "bogus",
            textSizeKey = "bogus",
            textColor = null,
            iconColorKey = "bogus",
            outlineModeKey = "bogus",
        )
        assertEquals(WidgetColor.WHITE, fallback.textColor)
        assertEquals(IconColorMode.ORIGINAL, fallback.iconColorMode)
        assertEquals(OutlineMode.OUTLINE, fallback.outlineMode)
        assertEquals(OutlineMode.OFF, OutlineMode.fromKey("off"))
        assertEquals(OutlineMode.SHADOW, OutlineMode.fromKey("shadow"))
        assertEquals(OutlineMode.OUTLINE, OutlineMode.fromKey("outline"))
    }
}
