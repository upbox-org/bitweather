// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FontCatalogTest {

    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `fonts json lists only checked fonts and matches bundled TTF and OFL files`() {
        val catalog = FontCatalog.load(context)
        assertEquals("press-start-2p", catalog.defaultId)
        assertTrue(catalog.fonts.isNotEmpty())
        assertFalse(catalog.fonts.any { it.id == "silkscreen" || it.id == "vt323" || it.id == "pixelify-sans" })

        catalog.fonts.forEach { font ->
            assertEquals("press-start-2p", catalog.resolve(null).id)
            assertTrue(font.gridUnit > 1)
            assertTrue(font.upm > 0)
            assertTrue(font.nativePx > 1)
            assertEquals(font.upm, font.gridUnit * font.nativePx)
            assertTrue(
                "licence must be OFL or OSI: ${font.id}",
                font.license == "OFL-1.1" || font.license in OSI_LICENSES,
            )
            val fontPath = File(font.file)
            val licensePath = File(font.licenseFile)
            assertEquals(
                "OFL text must sit next to the font file for ${font.id}",
                fontPath.parent,
                licensePath.parent,
            )
            val fontBytes = context.assets.open(font.file).use { it.readBytes() }
            assertTrue("empty TTF for ${font.id}", fontBytes.size > 1000)
            val licenseText = context.assets.open(font.licenseFile)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            if (font.license == "MIT") {
                assertTrue(
                    "MIT text missing for ${font.id}",
                    licenseText.contains("Permission is hereby granted, free of charge"),
                )
            } else {
                assertTrue(
                    "OFL text missing for ${font.id}",
                    licenseText.uppercase().contains("SIL OPEN FONT LICENSE"),
                )
            }
        }

        val pressStart = catalog.resolve(FontCatalog.DEFAULT_FONT_ID)
        assertEquals("Press Start 2P", pressStart.name)
        assertEquals("OFL-1.1", pressStart.license)
        assertEquals(125, pressStart.gridUnit)
        assertEquals(1000, pressStart.upm)
        assertEquals(8, pressStart.nativePx)
        assertTrue(pressStart.monospace)
        assertEquals(FontCatalog.DEFAULT_FONT_ID, catalog.resolve("unknown-id").id)
        assertEquals(FontCatalog.DEFAULT_FONT_ID, catalog.resolve("").id)
        assertEquals(FontCatalog.DEFAULT_FONT_ID, catalog.resolve(null).id)

        val micro5 = catalog.resolve("micro5")
        assertEquals("Micro 5", micro5.name)
        assertEquals("OFL-1.1", micro5.license)
        assertEquals(150, micro5.gridUnit)
        assertEquals(1650, micro5.upm)
        assertEquals(11, micro5.nativePx)
        assertFalse(micro5.monospace)

        val jersey15 = catalog.resolve("jersey15")
        assertEquals("Jersey 15", jersey15.name)
        assertEquals("OFL-1.1", jersey15.license)
        assertEquals(50, jersey15.gridUnit)
        assertEquals(1350, jersey15.upm)
        assertEquals(27, jersey15.nativePx)
        assertFalse(jersey15.monospace)

        val expected = listOf(
            listOf("pixeloid-sans", "Pixeloid Sans", "OFL-1.1", "204", "1836", "9", "false"),
            listOf("proggyclean", "ProggyClean", "MIT", "128", "2048", "16", "true"),
            listOf("monocraft", "Monocraft", "OFL-1.1", "60", "1080", "18", "true"),
            listOf("scientifica", "Scientifica", "OFL-1.1", "100", "1100", "11", "true"),
            listOf("tiny5", "Tiny5", "OFL-1.1", "128", "1024", "8", "false"),
            listOf("ark-pixel-10", "Ark Pixel 10", "OFL-1.1", "100", "1000", "10", "false"),
        )
        for (row in expected) {
            val font = catalog.resolve(row[0])
            assertEquals(row[1], font.name)
            assertEquals(row[2], font.license)
            assertEquals(row[3].toInt(), font.gridUnit)
            assertEquals(row[4].toInt(), font.upm)
            assertEquals(row[5].toInt(), font.nativePx)
            assertEquals(row[6].toBoolean(), font.monospace)
        }

        assertEquals(
            listOf(
                "press-start-2p", "micro5", "jersey15", "pixeloid-sans", "proggyclean",
                "monocraft", "scientifica", "tiny5", "ark-pixel-10",
            ),
            catalog.fonts.map { it.id },
        )
    }

    @Test
    fun `unknown and missing stored font falls back to the default`() {
        val catalog = FontCatalog.load(context)
        val settings = SharedPrefsWeatherSettings(context)
        for (stored in listOf("unknown-font", "pixeloid")) {
            settings.fontId = stored
            assertEquals(stored, settings.fontId)
            assertEquals("press-start-2p", catalog.resolve(settings.fontId).id)
            assertEquals("Press Start 2P", catalog.resolve(settings.fontId).name)
        }
        settings.fontId = ""
        assertEquals("press-start-2p", settings.fontId)
        assertEquals("press-start-2p", catalog.resolve(settings.fontId).id)
    }

    companion object {
        private val OSI_LICENSES = setOf(
            "Apache-2.0",
            "BSD-2-Clause",
            "BSD-3-Clause",
            "GPL-3.0-or-later",
            "ISC",
            "MIT",
            "MPL-2.0",
            "Zlib",
        )
    }
}
