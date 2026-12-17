// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IconPackValidatorTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun defaultPack(): MutableMap<String, ByteArray> =
        PackTestSupport.loadAssetPack(context)

    @Test
    fun `valid default pack passes`() {
        val result = IconPackValidator.validate(defaultPack())
        assertTrue("expected no issues, got ${result.issues}", result.valid)
        assertTrue(result.issues.isEmpty())
        assertNotNull(result.metadata)
        assertTrue(result.metadata!!.name.isNotBlank())
        assertTrue(result.metadata!!.license.isNotBlank())
    }

    @Test
    fun `missing file is reported`() {
        val files = defaultPack()
        files.remove("weather/RAIN_day.png")
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.singleOrNull { it.path == "weather/RAIN_day.png" }
        assertNotNull(issue)
        assertTrue(issue!!.rule == "files")
        assertTrue(issue.message.contains("missing"))
        assertTrue(issue.fix.isNotBlank())
    }

    @Test
    fun `wrong size is reported`() {
        val files = defaultPack()
        files["weather/CLEAR_day.png"] = files.getValue("metric/feels.png")
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.singleOrNull {
            it.path == "weather/CLEAR_day.png" && it.rule == "dimensions"
        }
        assertNotNull(issue)
        assertTrue(issue!!.message.contains("8x8"))
        assertTrue(issue.message.contains("16x16"))
        assertTrue(issue.fix.isNotBlank())
    }

    @Test
    fun `antialiased alpha is reported`() {
        val files = defaultPack()
        files["weather/RAIN_day.png"] = TestPng.rgba(16, 16) { x, y ->
            if (x == 0 && y == 0) intArrayOf(10, 20, 30, 128) else intArrayOf(0, 0, 0, 0)
        }
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.singleOrNull {
            it.path == "weather/RAIN_day.png" && it.rule == "alpha"
        }
        assertNotNull(issue)
        assertTrue(issue!!.message.contains("semi-transparent"))
        assertTrue(issue.message.contains("alpha 128"))
        assertTrue(issue.fix.contains("anti-aliasing"))
    }

    @Test
    fun `too many colours is reported`() {
        val files = defaultPack()
        files["weather/RAIN_day.png"] = TestPng.rgba(16, 16) { x, y ->
            val index = y * 16 + x
            if (index < 33) {
                intArrayOf(index, index * 2, index * 3, 255)
            } else {
                intArrayOf(0, 0, 0, 0)
            }
        }
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.singleOrNull {
            it.path == "weather/RAIN_day.png" && it.rule == "colours"
        }
        assertNotNull(issue)
        assertTrue(issue!!.message.contains("33"))
        assertTrue(issue.message.contains("32"))
        assertTrue(issue.fix.isNotBlank())
    }

    @Test
    fun `missing license and unexpected files are reported`() {
        val files = defaultPack()
        files["pack.json"] = """{"format":"bitweather-iconpack","version":1,"name":"x","author":"y"}"""
            .toByteArray()
        files["weather/extra.png"] = TestPng.solid(16, 16, 255, 0, 0)
        files["install.sh"] = "echo hi".toByteArray()
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        assertTrue(result.issues.any { it.rule == "pack.json" && it.message.contains("license") })
        assertTrue(result.issues.any { it.path == "install.sh" && it.rule == "files" })
        assertTrue(result.issues.any { it.path == "weather/extra.png" && it.rule == "files" })
    }
}
