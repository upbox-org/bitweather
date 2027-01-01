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

    private fun packJsonWith(field: String, rawJsonValue: String): ByteArray {
        val base = linkedMapOf(
            "format" to "\"bitweather-iconpack\"",
            "version" to "1",
            "name" to "\"Test\"",
            "author" to "\"Author\"",
            "license" to "\"MIT\"",
        )
        base[field] = rawJsonValue
        return base.entries.joinToString(prefix = "{", postfix = "}", separator = ",") {
            "\"${it.key}\":${it.value}"
        }.toByteArray(Charsets.UTF_8)
    }

    @Test
    fun `text fields are at most 60 code points and have no line breaks or controls`() {
        val fields = listOf("name", "author", "license")
        for (field in fields) {
            val atLimit = defaultPack().also {
                it["pack.json"] = packJsonWith(field, "\"${"A".repeat(60)}\"")
            }
            assertTrue("$field with 60 characters should pass: ${IconPackValidator.validate(atLimit).issues}",
                IconPackValidator.validate(atLimit).valid)

            val tooLong = defaultPack().also {
                it["pack.json"] = packJsonWith(field, "\"${"A".repeat(61)}\"")
            }
            val lengthResult = IconPackValidator.validate(tooLong)
            assertFalse("$field with 61 characters should fail", lengthResult.valid)
            val lengthIssue = lengthResult.issues.firstOrNull {
                it.rule == "pack.json" && it.message.contains(field) && it.message.contains("60")
            }
            assertNotNull("expected length issue for $field, got ${lengthResult.issues}", lengthIssue)
            assertTrue(lengthIssue!!.message.contains("61"))
            assertTrue(lengthIssue.fix.contains("60"))

            val newline = defaultPack().also {
                it["pack.json"] = packJsonWith(field, "\"Line\\nBreak\"")
            }
            val newlineResult = IconPackValidator.validate(newline)
            assertFalse("$field with a line break should fail", newlineResult.valid)
            assertTrue(newlineResult.issues.any {
                it.rule == "pack.json" && it.message.contains(field) &&
                    it.message.contains("line break")
            })

            val tab = defaultPack().also {
                it["pack.json"] = packJsonWith(field, "\"Tab\\tHere\"")
            }
            val tabResult = IconPackValidator.validate(tab)
            assertFalse("$field with a tab should fail", tabResult.valid)
            assertTrue(tabResult.issues.any {
                it.rule == "pack.json" && it.message.contains(field) &&
                    it.message.contains("control")
            })
        }

        val emojiAtLimit = defaultPack().also {
            it["pack.json"] = packJsonWith("name", "\"${"😀".repeat(60)}\"")
        }
        assertTrue("60 emoji are 60 code points: ${IconPackValidator.validate(emojiAtLimit).issues}",
            IconPackValidator.validate(emojiAtLimit).valid)
        val emojiTooLong = defaultPack().also {
            it["pack.json"] = packJsonWith("name", "\"${"😀".repeat(61)}\"")
        }
        val emojiResult = IconPackValidator.validate(emojiTooLong)
        assertFalse(emojiResult.valid)
        assertTrue(emojiResult.issues.any {
            it.rule == "pack.json" && it.message.contains("61")
        })
    }

    private fun nestedPackJson(arrayDepth: Int): ByteArray {
        val nest = "[".repeat(arrayDepth) + "0" + "]".repeat(arrayDepth)
        return """{"format":"bitweather-iconpack","version":1,"name":"N","author":"A","license":"MIT","extra":$nest}"""
            .toByteArray(Charsets.UTF_8)
    }

    @Test
    fun `deeply nested json is refused before parsing`() {
        val huge = defaultPack().also {
            it["pack.json"] = "[".repeat(200_000).toByteArray(Charsets.UTF_8)
        }
        assertFalse(IconPackValidator.validate(huge).valid)

        val deep = defaultPack().also {
            it["pack.json"] = "[".repeat(1000).toByteArray(Charsets.UTF_8)
        }
        val deepResult = IconPackValidator.validate(deep)
        assertFalse(deepResult.valid)
        val deepIssue = deepResult.issues.singleOrNull { it.rule == "pack.json" }
        assertNotNull(deepIssue)
        assertTrue(deepIssue!!.message.contains("nested too deeply"))
        assertTrue(deepIssue.message.contains("16"))
        assertTrue(deepIssue.fix.isNotBlank())

        val allowed = defaultPack().also { it["pack.json"] = nestedPackJson(15) }
        assertTrue(
            "16 levels including the root object should pass: " +
                IconPackValidator.validate(allowed).issues,
            IconPackValidator.validate(allowed).valid,
        )
        val refused = defaultPack().also { it["pack.json"] = nestedPackJson(16) }
        val refusedResult = IconPackValidator.validate(refused)
        assertFalse(refusedResult.valid)
        assertTrue(refusedResult.issues.any {
            it.rule == "pack.json" && it.message.contains("16")
        })
    }

    @Test
    fun `utf8 byte order mark at the start of pack json is accepted`() {
        val files = defaultPack()
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        files["pack.json"] = bom + files.getValue("pack.json")
        val result = IconPackValidator.validate(files)
        assertTrue("BOM pack.json should pass: ${result.issues}", result.valid)
        assertNotNull(result.metadata)
        assertEquals("bitweather default", result.metadata!!.name)
    }

    @Test
    fun `png at 4096 bytes and oversized text files are refused with limits`() {
        val pngFiles = defaultPack()
        val original = pngFiles.getValue("weather/RAIN_day.png")
        pngFiles["weather/RAIN_day.png"] = original + ByteArray(4096 - original.size)
        val pngResult = IconPackValidator.validate(pngFiles)
        assertFalse(pngResult.valid)
        val pngIssue = pngResult.issues.singleOrNull { it.path == "weather/RAIN_day.png" }
        assertNotNull(pngIssue)
        assertEquals("file-size", pngIssue!!.rule)
        assertTrue(pngIssue.message.contains("4096"))
        assertTrue(pngIssue.fix.isNotBlank())

        val bigJson = defaultPack()
        bigJson["pack.json"] = ByteArray(65537) { ' '.code.toByte() }
        val jsonResult = IconPackValidator.validate(bigJson)
        assertFalse(jsonResult.valid)
        val jsonIssue = jsonResult.issues.singleOrNull { it.path == "pack.json" }
        assertNotNull(jsonIssue)
        assertTrue(jsonIssue!!.message.contains("65536"))
        assertTrue(jsonIssue.fix.isNotBlank())

        val bigReadme = defaultPack()
        bigReadme["README"] = ByteArray(65537) { 'x'.code.toByte() }
        val readmeResult = IconPackValidator.validate(bigReadme)
        assertFalse(readmeResult.valid)
        val readmeIssue = readmeResult.issues.singleOrNull { it.path == "README" }
        assertNotNull(readmeIssue)
        assertEquals("file-size", readmeIssue!!.rule)
        assertTrue(readmeIssue.message.contains("65536"))
        assertTrue(readmeIssue.fix.isNotBlank())

        val exactReadme = defaultPack()
        exactReadme["README"] = ByteArray(65536) { 'x'.code.toByte() }
        assertTrue(
            "65536-byte README should pass: ${IconPackValidator.validate(exactReadme).issues}",
            IconPackValidator.validate(exactReadme).valid,
        )
    }

    @Test
    fun `damaged crc in any png chunk is refused`() {
        for (chunk in listOf("IHDR", "IDAT", "IEND")) {
            val files = defaultPack()
            files["weather/RAIN_day.png"] =
                TestPng.corruptChunkCrc(files.getValue("weather/RAIN_day.png"), chunk)
            val result = IconPackValidator.validate(files)
            assertFalse("damaged $chunk CRC should fail", result.valid)
            val issue = result.issues.singleOrNull {
                it.path == "weather/RAIN_day.png" && it.rule == "crc"
            }
            assertNotNull("expected crc issue for $chunk, got ${result.issues}", issue)
            assertTrue(issue!!.message.contains(chunk))
            assertTrue(issue.message.contains("CRC"))
            assertTrue(issue.fix.isNotBlank())
        }
        assertTrue(IconPackValidator.validate(defaultPack()).valid)
    }

    @Test
    fun `completely transparent icons are refused`() {
        val files = defaultPack()
        files["weather/RAIN_day.png"] = TestPng.solid(16, 16, 0, 0, 0, 0)
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.singleOrNull {
            it.path == "weather/RAIN_day.png" && it.rule == "visible"
        }
        assertNotNull(issue)
        assertTrue(issue!!.message.contains("completely transparent"))
        assertTrue(issue.fix.isNotBlank())

        val emptyPack = defaultPack()
        for (path in emptyPack.keys.toList()) {
            if (!path.endsWith(".png")) continue
            val size = if (path.startsWith("weather/")) 16 else 8
            emptyPack[path] = TestPng.solid(size, size, 0, 0, 0, 0)
        }
        val emptyResult = IconPackValidator.validate(emptyPack)
        assertFalse(emptyResult.valid)
        assertEquals(39, emptyResult.issues.count { it.rule == "visible" })
    }

    @Test
    fun `usual readme and licence names are accepted only in the root`() {
        val names = listOf(
            "readme", "README", "ReadMe.md", "README.MD", "readme.txt",
            "license", "LICENSE", "License.md", "LICENSE.TXT",
            "licence", "LICENCE", "Licence.md", "licence.txt",
        )
        for (name in names) {
            val files = defaultPack()
            files[name] = "text".toByteArray()
            val result = IconPackValidator.validate(files)
            assertTrue("$name should be accepted: ${result.issues}", result.valid)
        }
        for (bad in listOf("docs/readme.md", "weather/LICENSE", "README.pdf", "LICENSE.rst")) {
            val files = defaultPack()
            files[bad] = "text".toByteArray()
            val result = IconPackValidator.validate(files)
            assertFalse("$bad should be refused", result.valid)
            assertTrue(result.issues.any { it.path == bad && it.rule == "files" })
        }
        val bigLower = defaultPack()
        bigLower["licence.txt"] = ByteArray(65537) { 'x'.code.toByte() }
        val bigResult = IconPackValidator.validate(bigLower)
        assertFalse(bigResult.valid)
        assertTrue(bigResult.issues.any { it.path == "licence.txt" && it.rule == "file-size" })
    }

    @Test
    fun `computer files are ignored`() {
        val ignored = listOf(
            ".DS_Store",
            ".nomedia",
            "weather/._CLEAR_day.png",
            "Thumbs.db",
            "desktop.ini",
            "__MACOSX/__MACOSX/._CLEAR_day.png",
        )
        for (path in ignored) {
            val files = defaultPack()
            files[path] = "x".toByteArray()
            val result = IconPackValidator.validate(files)
            assertTrue("$path should be ignored: ${result.issues}", result.valid)
        }
    }

    @Test
    fun `invalid json gives a plain message and usual causes as fix`() {
        val broken = listOf(
            """{"format":"bitweather-iconpack","version":1,"name":"N","author":"A","license":"MIT",}""",
            """{"format":"bitweather-iconpack","version":1,"name":"N","author":"A","license":"MIT}""",
            "{// comment\n\"format\":\"bitweather-iconpack\"}",
        )
        for (text in broken) {
            val files = defaultPack()
            files["pack.json"] = text.toByteArray()
            val result = IconPackValidator.validate(files)
            assertFalse(result.valid)
            val issue = result.issues.singleOrNull { it.rule == "pack.json" }
            assertNotNull(issue)
            assertEquals("pack.json is not valid JSON.", issue!!.message)
            assertTrue(issue.fix.contains("comma"))
            assertTrue(issue.fix.contains("quotation mark"))
            assertTrue(issue.fix.contains("comment"))
            assertFalse(issue.message.contains("allowTrailingComma"))
            assertFalse(issue.message.contains("Json"))
        }
    }

    @Test
    fun `long values in messages are shortened with an ellipsis`() {
        val files = defaultPack()
        files["pack.json"] = packJsonWith("format", "\"${"A".repeat(200)}\"")
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.singleOrNull { it.message.startsWith("format is ") }
        assertNotNull(issue)
        assertTrue(issue!!.message.contains("A".repeat(80) + "…"))
        assertFalse(issue.message.contains("A".repeat(81)))
        assertEquals("x".repeat(80), IconPackFormat.shortenForMessage("x".repeat(80)))
        assertEquals("x".repeat(80) + "…", IconPackFormat.shortenForMessage("x".repeat(200)))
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

    private fun v2Pack(
        size: Int = 23,
        rawJson: String = "{\"format\":\"bitweather-iconpack\",\"version\":2," +
            "\"name\":\"Test\",\"author\":\"Author\",\"license\":\"CC-BY-4.0\"," +
            "\"largeWeatherSize\":$size}",
    ): MutableMap<String, ByteArray> {
        val files = defaultPack()
        files["pack.json"] = rawJson.toByteArray(Charsets.UTF_8)
        for (path in IconPackFormat.LARGE_WEATHER_FILES) {
            files[path] = TestPng.solid(size, size, 10, 20, 30)
        }
        return files
    }

    @Test
    fun `version 2 packs with larger weather drawings are valid at 20 23 and 32`() {
        assertTrue(IconPackValidator.validate(defaultPack()).valid)
        assertEquals(1, IconPackValidator.validate(defaultPack()).metadata!!.version)
        assertEquals(null, IconPackValidator.validate(defaultPack()).metadata!!.largeWeatherSize)
        for (size in listOf(20, 23, 32)) {
            val result = IconPackValidator.validate(v2Pack(size))
            assertTrue("size $size: ${result.issues}", result.valid)
            assertEquals(2, result.metadata!!.version)
            assertEquals(size, result.metadata!!.largeWeatherSize)
        }
    }

    @Test
    fun `version 2 large size must be an integer from 20 to 32`() {
        for (size in listOf(19, 33)) {
            val result = IconPackValidator.validate(v2Pack(size))
            assertFalse(result.valid)
            val issue = result.issues.singleOrNull { it.rule == "pack.json" }
            assertNotNull(issue)
            assertEquals(
                "largeWeatherSize is $size (expected an integer from 20 to 32).",
                issue!!.message,
            )
        }
        val missing = v2Pack(rawJson = """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT"}""")
        val missingIssue = IconPackValidator.validate(missing).issues.singleOrNull { it.rule == "pack.json" }
        assertEquals("largeWeatherSize is missing or not an integer.", missingIssue!!.message)
        val asString = v2Pack(rawJson = """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT","largeWeatherSize":"23"}""")
        val stringIssue = IconPackValidator.validate(asString).issues.singleOrNull { it.rule == "pack.json" }
        assertEquals("largeWeatherSize is missing or not an integer.", stringIssue!!.message)
    }

    @Test
    fun `version 2 requires all larger files and checks their size and alpha`() {
        val missing = v2Pack()
        missing.remove("weather-large/CLEAR_day.png")
        val missingResult = IconPackValidator.validate(missing)
        assertFalse(missingResult.valid)
        val missingIssue = missingResult.issues.singleOrNull { it.path == "weather-large/CLEAR_day.png" }
        assertNotNull(missingIssue)
        assertEquals("required file is missing.", missingIssue!!.message)
        assertTrue(missingIssue.fix.contains("It must be 23x23 RGBA PNG with hard alpha."))

        val wrongSize = v2Pack()
        wrongSize["weather-large/RAIN_day.png"] = TestPng.solid(22, 22, 10, 20, 30)
        val sizeResult = IconPackValidator.validate(wrongSize)
        val sizeIssue = sizeResult.issues.singleOrNull { it.path == "weather-large/RAIN_day.png" }
        assertNotNull(sizeIssue)
        assertEquals("image is 22x22, expected exactly 23x23.", sizeIssue!!.message)

        val soft = v2Pack()
        soft["weather-large/SNOW_day.png"] = TestPng.rgba(23, 23) { x, y ->
            if (x == 0 && y == 0) intArrayOf(10, 20, 30, 128) else intArrayOf(0, 0, 0, 0)
        }
        val softResult = IconPackValidator.validate(soft)
        val softIssue = softResult.issues.singleOrNull { it.path == "weather-large/SNOW_day.png" }
        assertNotNull(softIssue)
        assertEquals(
            "has 1 semi-transparent pixel(s), first at (0, 0) with alpha 128; " +
                "alpha must be only 0 or 255 (no anti-aliasing).",
            softIssue!!.message,
        )

        val damaged = v2Pack()
        damaged["weather-large/CLOUDY_day.png"] = TestPng.corruptChunkCrc(
            damaged.getValue("weather-large/CLOUDY_day.png"),
            "IHDR",
        )
        val damagedIssue = IconPackValidator.validate(damaged).issues
            .singleOrNull { it.path == "weather-large/CLOUDY_day.png" }
        assertNotNull(damagedIssue)
        assertEquals("PNG chunk IHDR has a damaged CRC checksum.", damagedIssue!!.message)

        val oversized = v2Pack()
        val png = oversized.getValue("weather-large/WIND_day.png")
        oversized["weather-large/WIND_day.png"] = png + ByteArray(4096 - png.size)
        val oversizedIssue = IconPackValidator.validate(oversized).issues
            .singleOrNull { it.path == "weather-large/WIND_day.png" }
        assertNotNull(oversizedIssue)
        assertEquals(
            "file is 4096 bytes, which is not under 4 KB (4096 bytes).",
            oversizedIssue!!.message,
        )
    }

    @Test
    fun `version 1 refuses weather-large files and unknown versions`() {
        val files = defaultPack()
        files["weather-large/CLEAR_day.png"] = TestPng.solid(23, 23, 10, 20, 30)
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.singleOrNull { it.path == "weather-large/CLEAR_day.png" }
        assertNotNull(issue)
        assertEquals("unexpected file in icon pack.", issue!!.message)

        val v3 = defaultPack().also {
            it["pack.json"] = packJsonWith("version", "3")
        }
        val v3Result = IconPackValidator.validate(v3)
        val v3Issue = v3Result.issues.singleOrNull { it.rule == "pack.json" }
        assertEquals("version is 3 (expected integer 1 or 2).", v3Issue!!.message)
    }

    @Test
    fun `pack json problems come first and unknown version does not flag weather-large files`() {
        val malformed = v2Pack(rawJson = """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT",}""")
        val malformedResult = IconPackValidator.validate(malformed)
        assertFalse(malformedResult.valid)
        assertEquals("pack.json", malformedResult.issues.first().rule)
        assertTrue(malformedResult.issues.first().message.contains("not valid JSON"))
        assertTrue(malformedResult.issues.none { it.message == "unexpected file in icon pack." })

        val v3 = v2Pack(rawJson = """{"format":"bitweather-iconpack","version":3,"name":"N","author":"A","license":"MIT","largeWeatherSize":23}""")
        val v3Result = IconPackValidator.validate(v3)
        assertEquals("pack.json", v3Result.issues.first().rule)
        assertEquals("version is 3 (expected integer 1 or 2).", v3Result.issues.first().message)
        assertTrue(v3Result.issues.none { it.message == "unexpected file in icon pack." })

        val v2String = v2Pack(rawJson = """{"format":"bitweather-iconpack","version":"2","name":"N","author":"A","license":"MIT","largeWeatherSize":23}""")
        val v2StringResult = IconPackValidator.validate(v2String)
        assertEquals("pack.json", v2StringResult.issues.first().rule)
        assertEquals("version is missing or not an integer.", v2StringResult.issues.first().message)
        assertTrue(v2StringResult.issues.none { it.message == "unexpected file in icon pack." })

        val v1WithLarge = defaultPack().also {
            it["pack.json"] = packJsonWith("version", "1")
            for (path in IconPackFormat.LARGE_WEATHER_FILES) it[path] = TestPng.solid(23, 23, 10, 20, 30)
        }
        val v1Result = IconPackValidator.validate(v1WithLarge)
        assertTrue(v1Result.issues.none { it.rule == "pack.json" })
        assertTrue(v1Result.issues.any { it.path == "weather-large/CLEAR_day.png" && it.message == "unexpected file in icon pack." })
    }

    @Test
    fun `pack json problems come first with more than ten other problems after them`() {
        val files = defaultPack()
        for (path in listOf(
            "weather/CLEAR_day.png",
            "weather/CLEAR_night.png",
            "weather/PARTLY_CLOUDY_day.png",
            "weather/PARTLY_CLOUDY_night.png",
            "weather/CLOUDY_day.png",
            "weather/CLOUDY_night.png",
            "weather/RAIN_day.png",
            "weather/RAIN_night.png",
            "weather/SNOW_day.png",
            "weather/SNOW_night.png",
            "metric/humidity.png",
            "metric/pressure.png",
        )) {
            files.remove(path)
        }
        files["pack.json"] = """{"format":"bitweather-iconpack","version":1,"name":"N","author":"A","license":"MIT",}""".toByteArray(Charsets.UTF_8)
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        assertEquals(13, result.issues.size)
        val first = result.issues.first()
        assertEquals("pack.json", first.rule)
        assertEquals("pack.json is not valid JSON.", first.message)
        assertTrue(result.issues.drop(1).size > 10)
    }

    @Test
    fun `version and large size reject leading zeros plus and long digit strings with the same message`() {
        val cases = listOf(
            """{"format":"bitweather-iconpack","version":01,"name":"N","author":"A","license":"MIT"}""" to
                "version is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":+1,"name":"N","author":"A","license":"MIT"}""" to
                "version is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":023,"name":"N","author":"A","license":"MIT"}""" to
                "version is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":+23,"name":"N","author":"A","license":"MIT"}""" to
                "version is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":02,"name":"N","author":"A","license":"MIT"}""" to
                "version is missing or not an integer.",
            "{\"format\":\"bitweather-iconpack\",\"version\":" + "9".repeat(5000) + ",\"name\":\"N\",\"author\":\"A\",\"license\":\"MIT\"}" to
                "version is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT","largeWeatherSize":01}""" to
                "largeWeatherSize is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT","largeWeatherSize":+1}""" to
                "largeWeatherSize is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT","largeWeatherSize":023}""" to
                "largeWeatherSize is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT","largeWeatherSize":+23}""" to
                "largeWeatherSize is missing or not an integer.",
            """{"format":"bitweather-iconpack","version":2,"name":"N","author":"A","license":"MIT","largeWeatherSize":02}""" to
                "largeWeatherSize is missing or not an integer.",
            "{\"format\":\"bitweather-iconpack\",\"version\":2,\"name\":\"N\",\"author\":\"A\",\"license\":\"MIT\",\"largeWeatherSize\":" + "9".repeat(5000) + "}" to
                "largeWeatherSize is missing or not an integer.",
        )
        for ((raw, expected) in cases) {
            val result = IconPackValidator.validate(v2Pack(rawJson = raw))
            assertFalse("should be refused: ${raw.take(80)}", result.valid)
            val first = result.issues.first()
            assertEquals("pack.json", first.rule)
            assertEquals(expected, first.message)
        }
    }

    @Test
    fun `invalid utf8 in pack json is refused without changing old installed packs`() {
        val prefix = "{\"format\":\"bitweather-iconpack\",\"version\":1,\"name\":\"Old".toByteArray()
        val suffix = "Pack\",\"author\":\"A\",\"license\":\"MIT\"}".toByteArray()
        val bytes = prefix + byteArrayOf(0xFF.toByte()) + suffix
        val files = defaultPack().also { it["pack.json"] = bytes }
        val result = IconPackValidator.validate(files)
        assertFalse(result.valid)
        val issue = result.issues.first()
        assertEquals("pack.json", issue.rule)
        assertEquals("pack.json is not valid UTF-8 JSON.", issue.message)

        val installed = IconPackValidator.validateInstalledPackJson(bytes).first
        assertNotNull("a pack accepted by 0.9.0 must stay readable")
        assertTrue(installed!!.name.contains('\uFFFD'))
    }
}
