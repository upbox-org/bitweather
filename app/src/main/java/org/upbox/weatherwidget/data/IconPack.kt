// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.Inflater

/** Icon pack format constants shared by the validator, store and provider. */
object IconPackFormat {
    const val FORMAT = "bitweather-iconpack"
    const val VERSION = 1
    const val VERSION_LARGE = 2
    const val PACK_JSON = "pack.json"
    const val WEATHER_DIR = "weather"
    const val LARGE_WEATHER_DIR = "weather-large"
    const val METRIC_DIR = "metric"
    const val WEATHER_SIZE = 16
    const val METRIC_SIZE = 8
    const val LARGE_WEATHER_MIN_SIZE = 20
    const val LARGE_WEATHER_MAX_SIZE = 32
    const val MAX_COLOURS = 32
    const val MAX_PNG_BYTES = 4096 // must be strictly less than 4096
    const val MAX_FILE_BYTES = MAX_PNG_BYTES
    const val MAX_TEXT_BYTES = 65_536
    const val MAX_JSON_DEPTH = 16
    const val MAX_TEXT_CHARS = 60
    const val MAX_MESSAGE_CHARS = 80
    const val MAX_FILES = 1000

    val METRIC_NAMES: List<String> = listOf(
        "feels",
        "humidity",
        "precip",
        "pressure",
        "uv",
        "wind_n",
        "wind_ne",
        "wind_e",
        "wind_se",
        "wind_s",
        "wind_sw",
        "wind_w",
        "wind_nw",
    )

    private val OPTIONAL_ROOT_FILE = Regex("(?i)^(readme|licen[cs]e)(\\.(md|txt))?$")

    /** Required relative path -> expected square edge length in pixels (format v1). */
    val REQUIRED_FILES: Map<String, Int> = buildMap {
        put(PACK_JSON, 0)
        Condition.entries.forEach { condition ->
            put(weatherFile(condition, "day"), WEATHER_SIZE)
            put(weatherFile(condition, "night"), WEATHER_SIZE)
        }
        METRIC_NAMES.forEach { name ->
            put(metricFile(name), METRIC_SIZE)
        }
    }

    /** The 26 optional larger drawings of format v2. */
    val LARGE_WEATHER_FILES: Set<String> = Condition.entries.flatMap { condition ->
        listOf(largeWeatherFile(condition, "day"), largeWeatherFile(condition, "night"))
    }.toSet()

    fun weatherFile(condition: Condition, variant: String): String =
        "$WEATHER_DIR/${condition.name}_$variant.png"

    fun largeWeatherFile(condition: Condition, variant: String): String =
        "$LARGE_WEATHER_DIR/${condition.name}_$variant.png"

    fun metricFile(name: String): String = "$METRIC_DIR/$name.png"

    /**
     * Required paths of a format version and larger-icon size. Version 1 and
     * a missing or invalid larger size need the 39 v1 PNGs and pack.json.
     */
    fun requiredFiles(version: Int, largeWeatherSize: Int? = null): Map<String, Int> {
        if (version != VERSION_LARGE ||
            largeWeatherSize == null ||
            largeWeatherSize !in LARGE_WEATHER_MIN_SIZE..LARGE_WEATHER_MAX_SIZE
        ) {
            return REQUIRED_FILES
        }
        return buildMap {
            putAll(REQUIRED_FILES)
            LARGE_WEATHER_FILES.forEach { path -> put(path, largeWeatherSize) }
        }
    }

    /** Version 1 allowed paths: unchanged so v1 packs behave as before. */
    fun isAllowedPath(path: String): Boolean =
        path == PACK_JSON || path in REQUIRED_FILES || isOptionalRootFile(path)

    fun isAllowedPath(path: String, version: Int, largeWeatherSize: Int?): Boolean =
        path == PACK_JSON ||
            path in requiredFiles(version, largeWeatherSize) ||
            (version == VERSION_LARGE && path in LARGE_WEATHER_FILES) ||
            isOptionalRootFile(path)

    /** Version 1 PNG paths: unchanged for the provider contract v1. */
    fun isPngPath(path: String): Boolean = path in REQUIRED_FILES && path != PACK_JSON

    fun isPngPath(path: String, version: Int, largeWeatherSize: Int?): Boolean =
        path != PACK_JSON && path in requiredFiles(version, largeWeatherSize)

    /** True for any PNG path a pack could contain, used while reading a folder. */
    fun isPngPathForAnyVersion(path: String): Boolean =
        isPngPath(path) || path in LARGE_WEATHER_FILES

    fun isOptionalRootFile(path: String): Boolean =
        !path.contains('/') && OPTIONAL_ROOT_FILE.matches(path)

    fun shortenForMessage(value: String): String {
        val count = value.codePointCount(0, value.length)
        if (count <= MAX_MESSAGE_CHARS) return value
        val end = value.offsetByCodePoints(0, MAX_MESSAGE_CHARS)
        return value.substring(0, end) + "…"
    }

    fun isIgnoredName(name: String): Boolean {
        if (name.isEmpty() || name == "." || name == "..") return false
        if (name.startsWith(".")) return true
        return name.equals("Thumbs.db", ignoreCase = true) ||
            name.equals("desktop.ini", ignoreCase = true) ||
            name.equals("__MACOSX", ignoreCase = true)
    }

    fun isIgnoredPath(path: String): Boolean =
        path.isNotEmpty() && path.split('/').any(::isIgnoredName)
}

/** Bounded reads for files picked from a stranger's folder. */
internal object BoundedRead {
    data class Result(val bytes: ByteArray, val overflow: Boolean)

    fun read(input: InputStream, limit: Int, allowExactLimit: Boolean): Result {
        val output = ByteArrayOutputStream(minOf(limit, 8192))
        val buffer = ByteArray(8192)
        var total = 0
        while (total < limit) {
            val requested = minOf(buffer.size, limit - total)
            val count = input.read(buffer, 0, requested)
            if (count < 0) break
            if (count == 0) {
                val single = input.read()
                if (single < 0) break
                output.write(single)
                total++
                continue
            }
            output.write(buffer, 0, count)
            total += count
        }
        val overflow = when {
            total < limit -> false
            !allowExactLimit -> true
            else -> input.read() != -1
        }
        return Result(output.toByteArray(), overflow)
    }
}

data class IconPackMetadata(
    val name: String,
    val author: String,
    val license: String,
    val version: Int = IconPackFormat.VERSION,
    val largeWeatherSize: Int? = null,
)

data class IconPackIssue(
    val path: String,
    val rule: String,
    val message: String,
    val fix: String,
) {
    fun describe(): String =
        "${IconPackFormat.shortenForMessage(path)}: $message Fix: $fix"
}

data class IconPackValidation(
    val valid: Boolean,
    val issues: List<IconPackIssue>,
    val metadata: IconPackMetadata?,
)

internal class PngDecodeException(message: String) : Exception(message)

internal data class PngHeader(
    val width: Int,
    val height: Int,
    val bitDepth: Int,
    val colorType: Int,
    val interlace: Int,
)

/** Minimal pure-Kotlin PNG reader for 8-bit RGBA, non-interlaced PNGs. */
internal object PngRgbaDecoder {
    private val SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    private fun readIntBE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun hasSignature(bytes: ByteArray): Boolean {
        if (bytes.size < SIGNATURE.size) return false
        for (i in SIGNATURE.indices) {
            if (bytes[i] != SIGNATURE[i]) return false
        }
        return true
    }

    fun readHeader(bytes: ByteArray): PngHeader {
        if (!hasSignature(bytes) || bytes.size < 33) {
            throw PngDecodeException("file is not a valid PNG with a readable IHDR header.")
        }
        val length = readIntBE(bytes, 8)
        val type = String(bytes, 12, 4, Charsets.US_ASCII)
        if (length != 13 || type != "IHDR") {
            throw PngDecodeException("file is not a valid PNG with a readable IHDR header.")
        }
        val width = readIntBE(bytes, 16)
        val height = readIntBE(bytes, 20)
        val bitDepth = bytes[24].toInt() and 0xFF
        val colorType = bytes[25].toInt() and 0xFF
        val compression = bytes[26].toInt() and 0xFF
        val filterMethod = bytes[27].toInt() and 0xFF
        val interlace = bytes[28].toInt() and 0xFF
        if (compression != 0 || filterMethod != 0) {
            throw PngDecodeException("PNG header uses an unsupported compression or filter method.")
        }
        if (width <= 0 || height <= 0) {
            throw PngDecodeException("PNG header has invalid dimensions ${width}x${height}.")
        }
        return PngHeader(width, height, bitDepth, colorType, interlace)
    }

    fun findDamagedChunkCrc(bytes: ByteArray): String? {
        if (!hasSignature(bytes)) return null
        val crc = CRC32()
        var pos = 8
        while (pos + 12 <= bytes.size) {
            val length = readIntBE(bytes, pos)
            if (length < 0 || pos + 12L + length > bytes.size.toLong()) return null
            val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            val dataStart = pos + 8
            crc.reset()
            crc.update(bytes, pos + 4, 4 + length)
            val stored = readIntBE(bytes, dataStart + length).toLong() and 0xFFFFFFFFL
            if (crc.value != stored) return type
            pos = dataStart + length + 4
            if (type == "IEND") break
        }
        return null
    }

    fun decodeRgba(bytes: ByteArray, header: PngHeader): ByteArray {
        if (header.bitDepth != 8 || header.colorType != 6 || header.interlace != 0) {
            throw PngDecodeException("PNG is not an 8-bit RGBA non-interlaced image.")
        }
        if (header.width.toLong() * header.height.toLong() > 1_048_576L) {
            throw PngDecodeException(
                "PNG is ${header.width}x${header.height}, too large to inspect; " +
                    "export it at the required size.",
            )
        }
        val idat = ByteArrayOutputStream()
        var pos = 8
        var sawIhdr = false
        var sawIend = false
        while (pos + 12 <= bytes.size) {
            val length = readIntBE(bytes, pos)
            if (length < 0 || pos + 12L + length > bytes.size.toLong()) {
                throw PngDecodeException("PNG chunk data is truncated.")
            }
            val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            val dataStart = pos + 8
            if (type == "IHDR") {
                sawIhdr = true
            } else if (type == "IDAT") {
                idat.write(bytes, dataStart, length)
            } else if (type == "IEND") {
                sawIend = true
                break
            }
            pos = dataStart + length + 4
        }
        if (!sawIhdr || !sawIend || idat.size() == 0) {
            throw PngDecodeException("PNG is missing IHDR, IDAT or IEND chunks.")
        }

        val stride = header.width * 4
        val expected = header.height * (stride + 1)
        val raw = ByteArray(expected)
        val inflater = Inflater()
        try {
            inflater.setInput(idat.toByteArray())
            var total = 0
            while (total < expected && !inflater.finished()) {
                val count = inflater.inflate(raw, total, expected - total)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        throw PngDecodeException("PNG image data is truncated or cannot be decompressed.")
                    }
                    break
                }
                total += count
            }
            if (total != expected) {
                throw PngDecodeException(
                    "PNG image data has the wrong size after decompression.",
                )
            }
        } catch (e: PngDecodeException) {
            throw e
        } catch (e: Exception) {
            throw PngDecodeException("PNG image data cannot be decompressed (${e.message}).")
        } finally {
            inflater.end()
        }

        val output = ByteArray(header.width * header.height * 4)
        var previous = ByteArray(stride)
        for (y in 0 until header.height) {
            val rowStart = y * (stride + 1)
            val filter = raw[rowStart].toInt() and 0xFF
            val row = ByteArray(stride)
            for (x in 0 until stride) {
                val filtered = raw[rowStart + 1 + x].toInt() and 0xFF
                val left = if (x >= 4) row[x - 4].toInt() and 0xFF else 0
                val up = previous[x].toInt() and 0xFF
                val upLeft = if (x >= 4) previous[x - 4].toInt() and 0xFF else 0
                val value = when (filter) {
                    0 -> filtered
                    1 -> filtered + left
                    2 -> filtered + up
                    3 -> filtered + ((left + up) ushr 1)
                    4 -> filtered + paeth(left, up, upLeft)
                    else -> throw PngDecodeException("PNG uses unknown row filter $filter.")
                }
                row[x] = value.toByte()
            }
            System.arraycopy(row, 0, output, y * stride, stride)
            previous = row
        }
        return output
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }
}

/**
 * Validates an icon pack against format v1. Pure Kotlin, no Android types, so
 * it runs identically in the app and in JVM unit tests. The Python script
 * scripts/validate_iconpack.py implements the same rules.
 */
object IconPackValidator {
    private val SPDX_ID = Regex("^[A-Za-z0-9][A-Za-z0-9.+-]*$")
    private val STRICT_INTEGER = Regex("-?(0|[1-9][0-9]*)")
    private val json = Json { ignoreUnknownKeys = true }
    private val FORBIDDEN_TEXT_TYPES = setOf(
        Character.CONTROL.toInt(),
        Character.LINE_SEPARATOR.toInt(),
        Character.PARAGRAPH_SEPARATOR.toInt(),
        Character.SURROGATE.toInt(),
    )

    private fun jsonExceedsMaxDepth(text: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (ch in text) {
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{', '[' -> {
                    depth++
                    if (depth > IconPackFormat.MAX_JSON_DEPTH) return true
                }
                '}', ']' -> if (depth > 0) depth--
            }
        }
        return false
    }

    private fun containsForbiddenTextCharacter(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            if (Character.getType(codePoint) in FORBIDDEN_TEXT_TYPES) return true
            index += Character.charCount(codePoint)
        }
        return false
    }

    fun validate(files: Map<String, ByteArray>): IconPackValidation =
        validate(files, emptySet())

    internal data class PackJsonInfo(
        val metadata: IconPackMetadata?,
        val issues: List<IconPackIssue>,
        val version: Int,
        val largeWeatherSize: Int?,
        val versionReadable: Boolean,
    )

    internal fun validate(
        files: Map<String, ByteArray>,
        oversized: Set<String>,
    ): IconPackValidation {
        val issues = mutableListOf<IconPackIssue>()
        val packBytes = files[IconPackFormat.PACK_JSON]
        val packOversized = IconPackFormat.PACK_JSON in oversized
        val packInfo = when {
            packBytes == null -> null
            packOversized -> PackJsonInfo(
                metadata = null,
                issues = listOf(oversizedTextIssue(IconPackFormat.PACK_JSON)),
                version = IconPackFormat.VERSION,
                largeWeatherSize = null,
                versionReadable = false,
            )
            else -> parsePackJson(packBytes)
        }
        packInfo?.let { issues += it.issues }
        val version = packInfo?.version ?: IconPackFormat.VERSION
        val largeSize = packInfo?.largeWeatherSize
        val versionReadable = packInfo?.versionReadable ?: false
        val required = IconPackFormat.requiredFiles(version, largeSize)
        val allowed = { path: String ->
            IconPackFormat.isAllowedPath(path, version, largeSize) ||
                (!versionReadable && path.startsWith("${IconPackFormat.LARGE_WEATHER_DIR}/"))
        }

        files.keys.sorted().forEach { path ->
            if (IconPackFormat.isIgnoredPath(path)) return@forEach
            if (!allowed(path)) {
                issues += IconPackIssue(
                    path = path,
                    rule = "files",
                    message = "unexpected file in icon pack.",
                    fix = "remove it; an icon pack may contain only pack.json, the " +
                        "required weather/ and metric/ PNGs, optional weather-large/ " +
                        "PNGs in version 2, and optional README/LICENSE files " +
                        "(pure data, no code or extra assets).",
                )
            }
        }

        required.keys.sorted().forEach { path ->
            if (path !in files) {
                val expectedSize = required.getValue(path)
                issues += IconPackIssue(
                    path = path,
                    rule = "files",
                    message = "required file is missing.",
                    fix = "add $path in the required format." +
                        if (expectedSize == 0) {
                            ""
                        } else {
                            " It must be ${expectedSize}x$expectedSize RGBA PNG with hard alpha."
                        },
                )
            }
        }

        files.keys.sorted().forEach { path ->
            if (IconPackFormat.isIgnoredPath(path)) return@forEach
            if (!IconPackFormat.isOptionalRootFile(path)) return@forEach
            if (path in oversized || files.getValue(path).size > IconPackFormat.MAX_TEXT_BYTES) {
                issues += oversizedTextIssue(path)
            }
        }

        required.forEach { (path, expectedSize) ->
            if (path == IconPackFormat.PACK_JSON) return@forEach
            val bytes = files[path] ?: return@forEach
            if (path in oversized || bytes.size >= IconPackFormat.MAX_PNG_BYTES) {
                issues += oversizedPngIssue(path, if (path in oversized) null else bytes.size)
                return@forEach
            }
            validatePng(path, bytes, expectedSize, issues)
        }

        return IconPackValidation(
            valid = issues.isEmpty(),
            issues = issues,
            metadata = packInfo?.metadata,
        )
    }

    private fun oversizedPngIssue(path: String, knownSize: Int?): IconPackIssue =
        IconPackIssue(
            path = path,
            rule = "file-size",
            message = if (knownSize != null) {
                "file is $knownSize bytes, which is not under 4 KB (4096 bytes)."
            } else {
                "file is at least 4096 bytes, which is not under 4 KB (4096 bytes)."
            },
            fix = "reduce the palette/details or re-export the PNG without extra " +
                "metadata so the file is at most 4095 bytes.",
        )

    internal fun oversizedPackJsonIssue(): IconPackIssue = oversizedTextIssue(IconPackFormat.PACK_JSON)

    private fun oversizedTextIssue(path: String): IconPackIssue =
        if (path == IconPackFormat.PACK_JSON) {
            IconPackIssue(
                path = path,
                rule = "pack.json",
                message = "pack.json is larger than the limit of 65536 bytes (64 KB).",
                fix = "shorten pack.json to a small JSON object with the keys format, " +
                    "version, name, author and license, plus largeWeatherSize for version 2.",
            )
        } else {
            IconPackIssue(
                path = path,
                rule = "file-size",
                message = "file is larger than the limit of 65536 bytes (64 KB).",
                fix = "shorten it or remove it; a readme or licence file only needs " +
                    "the short text.",
            )
        }

    fun validatePackJson(bytes: ByteArray): Pair<IconPackMetadata?, List<IconPackIssue>> {
        val info = parsePackJson(bytes)
        return info.metadata to info.issues
    }

    /** Reading an already installed pack stays compatible with what 0.9.0 accepted. */
    internal fun validateInstalledPackJson(bytes: ByteArray): Pair<IconPackMetadata?, List<IconPackIssue>> {
        val info = parsePackJson(bytes, lenient = true)
        return info.metadata to info.issues
    }

    private fun parsePackJson(bytes: ByteArray, lenient: Boolean = false): PackJsonInfo {
        val issues = mutableListOf<IconPackIssue>()
        val path = IconPackFormat.PACK_JSON
        fun fail(message: String, fix: String) {
            issues += IconPackIssue(path, "pack.json", message, fix)
        }
        fun failed(
            version: Int = IconPackFormat.VERSION,
            largeSize: Int? = null,
            versionReadable: Boolean = false,
        ) = PackJsonInfo(null, issues, version, largeSize, versionReadable)

        if (bytes.size > IconPackFormat.MAX_TEXT_BYTES) {
            issues += oversizedTextIssue(path)
            return failed()
        }
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            3
        } else {
            0
        }
        val text = if (lenient) {
            String(bytes, offset, bytes.size - offset, Charsets.UTF_8)
        } else {
            try {
                val decoder = Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
            } catch (e: CharacterCodingException) {
                fail(
                    "pack.json is not valid UTF-8 JSON.",
                    "write pack.json as a UTF-8 JSON object with the keys format, " +
                        "version, name, author and license, plus largeWeatherSize for version 2.",
                )
                return failed()
            }
        }
        if (jsonExceedsMaxDepth(text)) {
            fail(
                "pack.json is nested too deeply (more than " +
                    "${IconPackFormat.MAX_JSON_DEPTH} levels).",
                "keep pack.json flat with only the keys format, version, name, author " +
                    "and license, plus largeWeatherSize for version 2.",
            )
            return failed()
        }
        val element = try {
            json.parseToJsonElement(text)
        } catch (e: Exception) {
            fail(
                "pack.json is not valid JSON.",
                "check the usual causes: a comma after the last entry, a missing " +
                    "quotation mark, or a comment. A valid pack.json needs its keys in " +
                    "double quotes.",
            )
            return failed()
        }
        if (element !is JsonObject) {
            fail(
                "pack.json must contain a JSON object at the top level.",
                "use { \"format\": \"bitweather-iconpack\", \"version\": 1, " +
                    "\"name\": \"...\", \"author\": \"...\", \"license\": \"MIT\" }.",
            )
            return failed()
        }

        val format = element["format"]
        if (format !is JsonPrimitive || !format.isString || format.content != IconPackFormat.FORMAT) {
            val actual = (format as? JsonPrimitive)?.content
            fail(
                if (actual == null) {
                    "format is missing."
                } else {
                    "format is \"${IconPackFormat.shortenForMessage(actual)}\" " +
                        "(expected \"${IconPackFormat.FORMAT}\")."
                },
                "set \"format\" to \"${IconPackFormat.FORMAT}\".",
            )
        }

        fun intField(name: String): Int? {
            val raw = (element[name] as? JsonPrimitive)
                ?.takeIf { !it.isString }
                ?.content
                ?: return null
            if (lenient) return raw.toIntOrNull()
            if (raw.length > 10 || !STRICT_INTEGER.matches(raw)) return null
            return raw.toIntOrNull()
        }

        val versionValue = intField("version")
        val versionValid = versionValue == IconPackFormat.VERSION ||
            versionValue == IconPackFormat.VERSION_LARGE
        if (!versionValid) {
            fail(
                if (versionValue == null) {
                    "version is missing or not an integer."
                } else {
                    "version is $versionValue (expected integer 1 or 2)."
                },
                "set \"version\" to the integer 1 (not a string), or 2 for a pack " +
                    "with larger weather icons.",
            )
        }
        val effectiveVersion =
            if (versionValue == IconPackFormat.VERSION_LARGE) {
                IconPackFormat.VERSION_LARGE
            } else {
                IconPackFormat.VERSION
            }

        var largeSize: Int? = null
        if (versionValue == IconPackFormat.VERSION_LARGE) {
            val largeValue = intField("largeWeatherSize")
            when {
                largeValue == null -> fail(
                    "largeWeatherSize is missing or not an integer.",
                    "for version 2 add \"largeWeatherSize\" as an integer from 20 to 32, " +
                        "for example 23; a pack without larger weather icons uses version 1.",
                )
                largeValue !in IconPackFormat.LARGE_WEATHER_MIN_SIZE..
                    IconPackFormat.LARGE_WEATHER_MAX_SIZE -> fail(
                    "largeWeatherSize is $largeValue (expected an integer from 20 to 32).",
                    "set \"largeWeatherSize\" to the edge length of the square PNGs in " +
                        "weather-large/, from 20 to 32.",
                )
                else -> largeSize = largeValue
            }
        }

        fun stringField(key: String, checkSpdx: Boolean = false): String? {
            val value = element[key]
            val rawValue = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            val textValue = rawValue?.trim()
            if (rawValue == null || textValue.isNullOrEmpty()) {
                fail(
                    "$key is missing or empty.",
                    "add a non-empty string \"$key\" to pack.json.",
                )
                return null
            }
            var textOk = true
            if (containsForbiddenTextCharacter(rawValue)) {
                fail(
                    "$key contains a line break or control character.",
                    "write \"$key\" on one line without tabs or other control characters.",
                )
                textOk = false
            }
            val codePoints = textValue.codePointCount(0, textValue.length)
            if (codePoints > IconPackFormat.MAX_TEXT_CHARS) {
                fail(
                    "$key has $codePoints characters; the maximum is " +
                        "${IconPackFormat.MAX_TEXT_CHARS}.",
                    "shorten \"$key\" to at most ${IconPackFormat.MAX_TEXT_CHARS} characters.",
                )
                textOk = false
            }
            if (!textOk) return null
            if (checkSpdx && SPDX_ID.matches(textValue).not()) {
                fail(
                    "license \"${IconPackFormat.shortenForMessage(textValue)}\" is not a " +
                        "single SPDX identifier.",
                    "use one SPDX id without spaces, for example \"GPL-3.0-or-later\", " +
                        "\"MIT\" or \"CC-BY-4.0\".",
                )
                return null
            }
            return textValue
        }

        val name = stringField("name")
        val author = stringField("author")
        val license = stringField("license", checkSpdx = true)

        if (issues.isNotEmpty()) {
            return failed(
                effectiveVersion,
                largeSize,
                versionReadable = versionValid,
            )
        }
        return PackJsonInfo(
            metadata = IconPackMetadata(
                name = name!!,
                author = author!!,
                license = license!!,
                version = effectiveVersion,
                largeWeatherSize = largeSize,
            ),
            issues = issues,
            version = effectiveVersion,
            largeWeatherSize = largeSize,
            versionReadable = versionValid,
        )
    }

    private fun validatePng(
        path: String,
        bytes: ByteArray,
        expectedSize: Int,
        issues: MutableList<IconPackIssue>,
    ) {
        fun fail(rule: String, message: String, fix: String) {
            issues += IconPackIssue(path, rule, message, fix)
        }

        if (bytes.size >= IconPackFormat.MAX_PNG_BYTES) {
            issues += oversizedPngIssue(path, bytes.size)
            return
        }

        val header = try {
            PngRgbaDecoder.readHeader(bytes)
        } catch (e: PngDecodeException) {
            fail(
                "format",
                e.message ?: "file is not a valid PNG.",
                "export it as an 8-bit RGBA, non-interlaced PNG.",
            )
            return
        }

        val formatOk = header.bitDepth == 8 &&
            header.colorType == 6 &&
            header.interlace == 0
        if (!formatOk) {
            fail(
                "format",
                "PNG header has bit depth ${header.bitDepth}, colour type " +
                    "${header.colorType} and interlace ${header.interlace}; an icon pack " +
                    "requires 8-bit RGBA (colour type 6) and non-interlaced.",
                "export as an 8-bit RGBA PNG with transparency and disable interlacing.",
            )
        }

        if (header.width != expectedSize || header.height != expectedSize) {
            fail(
                "dimensions",
                "image is ${header.width}x${header.height}, expected exactly " +
                    "${expectedSize}x$expectedSize.",
                "resize/export the image at exactly ${expectedSize}x$expectedSize pixels.",
            )
        }

        val damagedChunk = PngRgbaDecoder.findDamagedChunkCrc(bytes)
        if (damagedChunk != null) {
            fail(
                "crc",
                "PNG chunk $damagedChunk has a damaged CRC checksum.",
                "re-export the PNG from your editor; the file is damaged.",
            )
            return
        }

        if (!formatOk) return
        val rgba = try {
            PngRgbaDecoder.decodeRgba(bytes, header)
        } catch (e: PngDecodeException) {
            fail(
                "format",
                e.message ?: "PNG cannot be decoded.",
                "re-export the icon as a standard 8-bit RGBA PNG.",
            )
            return
        }

        var semiTransparentCount = 0
        var opaquePixelCount = 0
        var firstX = 0
        var firstY = 0
        var firstAlpha = 0
        val opaqueColours = HashSet<Int>()
        for (index in 0 until header.width * header.height) {
            val offset = index * 4
            val r = rgba[offset].toInt() and 0xFF
            val g = rgba[offset + 1].toInt() and 0xFF
            val b = rgba[offset + 2].toInt() and 0xFF
            val a = rgba[offset + 3].toInt() and 0xFF
            if (a != 0 && a != 255) {
                if (semiTransparentCount == 0) {
                    firstX = index % header.width
                    firstY = index / header.width
                    firstAlpha = a
                }
                semiTransparentCount++
            } else if (a == 255) {
                opaquePixelCount++
                opaqueColours += (r shl 16) or (g shl 8) or b
            }
        }
        if (semiTransparentCount > 0) {
            fail(
                "alpha",
                "has $semiTransparentCount semi-transparent pixel(s), first at " +
                    "($firstX, $firstY) with alpha $firstAlpha; alpha must be only 0 or " +
                    "255 (no anti-aliasing).",
                "disable anti-aliasing in the editor, remove soft shadows/glow, and " +
                    "re-export with hard 0/255 alpha edges.",
            )
        }
        if (semiTransparentCount == 0 && opaquePixelCount == 0) {
            fail(
                "visible",
                "image is completely transparent; it has no visible pixels.",
                "draw the icon with at least one opaque pixel (alpha 255).",
            )
        }
        if (opaqueColours.size > IconPackFormat.MAX_COLOURS) {
            fail(
                "colours",
                "uses ${opaqueColours.size} distinct opaque colours, more than the " +
                    "maximum of ${IconPackFormat.MAX_COLOURS}.",
                "reduce the palette to at most ${IconPackFormat.MAX_COLOURS} colours " +
                    "(for example by quantising manually or recolouring) and re-export.",
            )
        }
    }
}
