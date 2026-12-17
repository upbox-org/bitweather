// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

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
            assertTrue(
                "OFL text missing for ${font.id}",
                licenseText.uppercase().contains("SIL OPEN FONT LICENSE"),
            )
        }

        val pressStart = catalog.resolve(FontCatalog.DEFAULT_FONT_ID)
        assertEquals("Press Start 2P", pressStart.name)
        assertEquals("OFL-1.1", pressStart.license)
        assertEquals(125, pressStart.gridUnit)
        assertEquals(1000, pressStart.upm)
        assertEquals(8, pressStart.nativePx)
        assertTrue(pressStart.monospace)
        assertEquals(FontCatalog.DEFAULT_FONT_ID, catalog.resolve("unknown-id").id)
    }

    @Test
    fun `fonts json gridUnit upm nativePx and monospace match check script output`() {
        val root = repoRoot()
        val python = fontPython()
        val process = ProcessBuilder(python, "scripts/check_fonts.py")
            .directory(root)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertTrue("check_fonts.py timed out", process.waitFor(60, TimeUnit.SECONDS))
        assertNotNull(output)
        assertEquals("check_fonts.py failed:\n$output", 0, process.exitValue())
        assertTrue("expected PASS in check_fonts output:\n$output", output.trim().endsWith("PASS"))
    }

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "scripts/check_fonts.py").isFile) return dir
            dir = dir.parentFile
        }
        error("cannot locate repository root from ${System.getProperty("user.dir")}")
    }

    private fun fontPython(): String {
        val configured = System.getenv("BITWEATHER_FONT_PYTHON")
        if (!configured.isNullOrBlank()) return configured
        val venv = File(System.getProperty("user.home"), "tools/fonttools-venv/bin/python")
        return if (venv.canExecute()) venv.absolutePath else "python3"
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
