// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BuiltinIconPackTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun opaqueColours(bytes: ByteArray): Set<Int> {
        val header = PngRgbaDecoder.readHeader(bytes)
        val rgba = PngRgbaDecoder.decodeRgba(bytes, header)
        val colours = HashSet<Int>()
        for (index in 0 until header.width * header.height) {
            val offset = index * 4
            val r = rgba[offset].toInt() and 0xFF
            val g = rgba[offset + 1].toInt() and 0xFF
            val b = rgba[offset + 2].toInt() and 0xFF
            val a = rgba[offset + 3].toInt() and 0xFF
            assertTrue("alpha must be 0 or 255", a == 0 || a == 255)
            if (a == 255) colours += (r shl 16) or (g shl 8) or b
        }
        return colours
    }

    @Test
    fun `all four built-in packs validate with their author and licence`() {
        data class Expected(val name: String, val author: String, val license: String, val version: Int, val large: Int?)
        val expectedMetadata = mapOf(
            "default" to Expected("bitweather default", "upbox-org, based on art by Riclmbr", "GPL-3.0-or-later", 1, null),
            "mono" to Expected("bitweather mono", "upbox-org", "GPL-3.0-or-later", 1, null),
            "dark" to Expected("bitweather dark mono", "upbox-org", "GPL-3.0-or-later", 1, null),
            "syed" to Expected("Pixel icons, based on Syed Sarib", "upbox-org, based on art by Syed Sarib", "CC-BY-4.0", 2, 23),
        )
        assertEquals(listOf("default", "mono", "dark", "syed"), BuiltinIconPacks.ALL.map { it.id })
        for (builtin in BuiltinIconPacks.ALL) {
            val files = PackTestSupport.loadAssetPack(context, builtin.assetDir)
            assertTrue("assets missing for ${builtin.id}", files.isNotEmpty())
            val result = IconPackValidator.validate(files)
            assertTrue("${builtin.id}: ${result.issues}", result.valid)
            assertNotNull(result.metadata)
            val expected = expectedMetadata.getValue(builtin.id)
            assertEquals(expected.name, result.metadata!!.name)
            assertEquals(expected.author, result.metadata!!.author)
            assertEquals(expected.license, result.metadata!!.license)
            assertEquals(expected.version, result.metadata!!.version)
            assertEquals(expected.large, result.metadata!!.largeWeatherSize)
        }
    }

    @Test
    fun `mono and dark mono built-ins use exactly one opaque colour from the same shapes`() {
        val defaultFiles = PackTestSupport.loadAssetPack(context, "iconpack")
        val monoFiles = PackTestSupport.loadAssetPack(context, "iconpack-mono")
        val darkFiles = PackTestSupport.loadAssetPack(context, "iconpack-dark")
        assertEquals(defaultFiles.keys, monoFiles.keys)
        assertEquals(defaultFiles.keys, darkFiles.keys)

        var validated = 0
        for (path in monoFiles.keys.sorted()) {
            if (!path.endsWith(".png")) continue
            val defaultColours = opaqueColours(defaultFiles.getValue(path))
            assertTrue("$path default should be colour art", defaultColours.size > 1)
            val monoColours = opaqueColours(monoFiles.getValue(path))
            assertEquals("$path mono colours", setOf(0xFFFFFF), monoColours)
            val darkColours = opaqueColours(darkFiles.getValue(path))
            assertEquals("$path dark mono colours", setOf(0x0B1520), darkColours)

            // Mono and dark mono keep the same placeholder shapes; the colour pack has its own art.
            fun alphaMask(bytes: ByteArray): List<Int> {
                val header = PngRgbaDecoder.readHeader(bytes)
                val rgba = PngRgbaDecoder.decodeRgba(bytes, header)
                return (0 until header.width * header.height).map { index ->
                    rgba[index * 4 + 3].toInt() and 0xFF
                }
            }
            assertEquals("$path silhouette", alphaMask(monoFiles.getValue(path)), alphaMask(darkFiles.getValue(path)))
            validated++
        }
        assertEquals(39, validated)
    }
}
