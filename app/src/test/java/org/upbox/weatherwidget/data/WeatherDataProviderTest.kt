// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.app.Application
import android.os.ParcelFileDescriptor
import androidx.work.Data
import androidx.work.WorkerParameters
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WeatherDataProviderTest {

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var provider: WeatherDataProvider

    @Before
    fun setUp() {
        provider = Robolectric.setupContentProvider(
            WeatherDataProvider::class.java,
            WeatherDataContract.AUTHORITY,
        )
        Shadows.shadowOf(context as Application)
            .denyPermissions(WeatherDataContract.PERMISSION_READ_WEATHER)
    }

    private fun grantPermission() {
        Shadows.shadowOf(context as Application)
            .grantPermissions(WeatherDataContract.PERMISSION_READ_WEATHER)
    }

    private fun snapshot(
        updatedAt: Long = System.currentTimeMillis() - 60_000L,
        source: WeatherSource = WeatherSource.OPEN_METEO,
    ): WeatherSnapshot {
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(4.2, Condition.CLOUDY, false),
            daily = listOf(
                Daily("2026-12-15", 6.0, -1.0, Condition.CLEAR),
                Daily("2026-12-16", 5.0, -2.0, Condition.PARTLY_CLOUDY),
                Daily("2026-12-17", 4.0, -1.0, Condition.CLOUDY),
                Daily("2026-12-18", 3.0, 0.0, Condition.RAIN),
                Daily("2026-12-19", 1.0, -3.0, Condition.SNOW),
                Daily("2026-12-20", 2.0, -2.0, Condition.FOG),
            ),
            updatedAt = updatedAt,
            source = source,
        )
    }

    private fun readAll(pfd: ParcelFileDescriptor): ByteArray {
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    @Test
    fun `provider without permission throws SecurityException`() {
        FileWeatherCache.forContext(context).write(snapshot())

        try {
            context.contentResolver.query(
                WeatherDataContract.SNAPSHOT_URI,
                null,
                null,
                null,
                null,
            )
            fail("query without permission must throw SecurityException")
        } catch (_: SecurityException) {
            // expected
        }

        try {
            provider.openFile(WeatherDataContract.FONT_URI, "r")
            fail("openFile without permission must throw SecurityException")
        } catch (_: SecurityException) {
            // expected
        }
    }

    @Test
    fun `snapshot JSON parses and matches contract including unit conversion`() {
        grantPermission()
        val updatedAt = 1_800_000_000_000L
        FileWeatherCache.forContext(context).write(snapshot(updatedAt = updatedAt))
        SharedPrefsWeatherSettings(context).apply {
            temperatureUnit = TemperatureUnit.FAHRENHEIT
        }

        val cursor = context.contentResolver.query(
            WeatherDataContract.SNAPSHOT_URI,
            null,
            null,
            null,
            null,
        )
        assertNotNull(cursor)
        cursor!!.use {
            assertEquals(1, it.count)
            assertEquals(listOf("json"), it.columnNames.toList())
            assertTrue(it.moveToFirst())
            val jsonText = it.getString(it.getColumnIndexOrThrow("json"))
            val root = Json.parseToJsonElement(jsonText).jsonObject
            assertEquals(
                setOf(
                    "version",
                    "place",
                    "updatedAt",
                    "stale",
                    "source",
                    "unit",
                    "current",
                    "daily",
                    "font",
                ),
                root.keys,
            )
            assertEquals(1, root.getValue("version").jsonPrimitive.int)
            assertEquals("Berlin", root.getValue("place").jsonPrimitive.content)
            assertEquals(
                Instant.ofEpochMilli(updatedAt),
                Instant.parse(root.getValue("updatedAt").jsonPrimitive.content),
            )
            assertFalse(root.getValue("stale").jsonPrimitive.boolean)
            assertEquals("open-meteo", root.getValue("source").jsonPrimitive.content)
            assertEquals("F", root.getValue("unit").jsonPrimitive.content)

            val current = root.getValue("current").jsonObject
            assertEquals(setOf("temp", "condition", "isDay"), current.keys)
            assertEquals(40, current.getValue("temp").jsonPrimitive.int)
            assertEquals("CLOUDY", current.getValue("condition").jsonPrimitive.content)
            assertFalse(current.getValue("isDay").jsonPrimitive.boolean)

            val daily = root.getValue("daily").jsonArray
            assertTrue(daily.size >= 5)
            val first = daily[0].jsonObject
            assertEquals(setOf("date", "max", "min", "condition"), first.keys)
            assertEquals("2026-12-15", first.getValue("date").jsonPrimitive.content)
            assertEquals(43, first.getValue("max").jsonPrimitive.int)
            assertEquals(30, first.getValue("min").jsonPrimitive.int)
            assertEquals("CLEAR", first.getValue("condition").jsonPrimitive.content)

            val font = root.getValue("font").jsonObject
            assertEquals(setOf("nativePx", "id", "monospace"), font.keys)
            assertEquals(8, font.getValue("nativePx").jsonPrimitive.int)
            assertEquals("press-start-2p", font.getValue("id").jsonPrimitive.content)
            assertTrue(font.getValue("monospace").jsonPrimitive.boolean)
        }
    }

    @Test
    fun `snapshot JSON serializes additive current keys and precipitation window`() {
        grantPermission()
        val base = snapshot(updatedAt = 1_800_000_000_000L)
        val rich = base.copy(
            current = Current(
                tempC = 4.2,
                condition = Condition.RAIN,
                isDay = true,
                feelsLikeC = 1.0,
                humidity = 78.4,
                windSpeedKmh = 18.04,
                windDirDeg = 270.0,
                pressureHpa = 1005.56,
                uv = 2.54,
            ),
            precip = PrecipWindow(
                probMax = 60,
                startsAt = "2026-12-17T15:00:00+01:00",
                endsAt = "2026-12-17T17:00:00+01:00",
                ongoing = false,
                runProbMax = 50,
                validUntil = "2026-12-17T21:00:00+01:00",
                slotProbabilities = listOf(10, 60, null, 20, 0, 30, 40, 50, 15, 25, 35, 45),
            ),
        )
        FileWeatherCache.forContext(context).write(rich)
        SharedPrefsWeatherSettings(context).temperatureUnit = TemperatureUnit.FAHRENHEIT

        val cursor = context.contentResolver.query(
            WeatherDataContract.SNAPSHOT_URI,
            null,
            null,
            null,
            null,
        )!!
        cursor.use {
            assertTrue(it.moveToFirst())
            val root = Json.parseToJsonElement(
                it.getString(it.getColumnIndexOrThrow("json")),
            ).jsonObject
            assertEquals(
                setOf(
                    "version",
                    "place",
                    "updatedAt",
                    "stale",
                    "source",
                    "unit",
                    "current",
                    "precip",
                    "daily",
                    "font",
                ),
                root.keys,
            )
            val current = root.getValue("current").jsonObject
            assertEquals(
                setOf(
                    "temp",
                    "condition",
                    "isDay",
                    "feelsLike",
                    "humidity",
                    "windSpeed",
                    "windDir",
                    "pressure",
                    "uv",
                ),
                current.keys,
            )
            assertEquals("F", root.getValue("unit").jsonPrimitive.content)
            assertEquals(34, current.getValue("feelsLike").jsonPrimitive.int)
            assertEquals(78, current.getValue("humidity").jsonPrimitive.int)
            assertEquals(18.0, current.getValue("windSpeed").jsonPrimitive.double, 0.0001)
            assertEquals(270, current.getValue("windDir").jsonPrimitive.int)
            assertEquals(1005.6, current.getValue("pressure").jsonPrimitive.double, 0.0001)
            assertEquals(2.5, current.getValue("uv").jsonPrimitive.double, 0.0001)

            val precip = root.getValue("precip").jsonObject
            assertEquals(setOf("probMax", "startsAt", "endsAt", "ongoing"), precip.keys)
            assertEquals(60, precip.getValue("probMax").jsonPrimitive.int)
            assertEquals(
                "2026-12-17T15:00:00+01:00",
                precip.getValue("startsAt").jsonPrimitive.content,
            )
            assertEquals(
                "2026-12-17T17:00:00+01:00",
                precip.getValue("endsAt").jsonPrimitive.content,
            )
            assertFalse(precip.getValue("ongoing").jsonPrimitive.boolean)
        }
    }

    @Test
    fun `precip omits probMax when unknown and keeps null startsAt endsAt`() {
        grantPermission()
        val base = snapshot(updatedAt = 1_800_000_000_000L)
        FileWeatherCache.forContext(context).write(
            base.copy(
                precip = PrecipWindow(
                    probMax = null,
                    startsAt = null,
                    endsAt = null,
                    ongoing = false,
                ),
            ),
        )
        SharedPrefsWeatherSettings(context).temperatureUnit = TemperatureUnit.CELSIUS

        val cursor = context.contentResolver.query(
            WeatherDataContract.SNAPSHOT_URI,
            null,
            null,
            null,
            null,
        )!!
        cursor.use {
            assertTrue(it.moveToFirst())
            val root = Json.parseToJsonElement(
                it.getString(it.getColumnIndexOrThrow("json")),
            ).jsonObject
            val precip = root.getValue("precip").jsonObject
            assertEquals(setOf("startsAt", "endsAt", "ongoing"), precip.keys)
            assertTrue(precip.getValue("startsAt") is JsonNull)
            assertTrue(precip.getValue("endsAt") is JsonNull)
            assertFalse(precip.getValue("ongoing").jsonPrimitive.boolean)
        }
    }

    @Test
    fun `snapshot JSON uses breezy source and Celsius values`() {
        grantPermission()
        FileWeatherCache.forContext(context).write(snapshot(source = WeatherSource.BREEZY))
        SharedPrefsWeatherSettings(context).temperatureUnit = TemperatureUnit.CELSIUS

        val cursor = context.contentResolver.query(
            WeatherDataContract.SNAPSHOT_URI,
            arrayOf("json"),
            null,
            null,
            null,
        )!!
        cursor.use {
            assertTrue(it.moveToFirst())
            val root = Json.parseToJsonElement(
                it.getString(it.getColumnIndexOrThrow("json")),
            ).jsonObject
            assertEquals("breezy", root.getValue("source").jsonPrimitive.content)
            assertEquals("C", root.getValue("unit").jsonPrimitive.content)
            assertEquals(4, root.getValue("current").jsonObject.getValue("temp").jsonPrimitive.int)
        }
    }

    @Test
    fun `empty cursor when no data yet`() {
        grantPermission()
        File(context.filesDir, FileWeatherCache.FILE_NAME).delete()

        val cursor = context.contentResolver.query(
            WeatherDataContract.SNAPSHOT_URI,
            null,
            null,
            null,
            null,
        )
        assertNotNull(cursor)
        cursor!!.use {
            assertEquals(0, it.count)
            assertEquals(listOf("json"), it.columnNames.toList())
        }
    }

    @Test
    fun `font and every icon URI open through openFile`() {
        grantPermission()

        val fontBytes = readAll(provider.openFile(WeatherDataContract.FONT_URI, "r"))
        assertTrue(fontBytes.size > 1000)
        val activeFont = FontCatalog.load(context).resolve(
            SharedPrefsWeatherSettings(context).fontId,
        )
        val expectedFont = context.assets.open(activeFont.file).use { it.readBytes() }
        assertTrue(fontBytes.contentEquals(expectedFont))
        assertEquals("font/ttf", context.contentResolver.getType(WeatherDataContract.FONT_URI))

        Condition.entries.forEach { condition ->
            listOf(WeatherDataContract.VARIANT_DAY, WeatherDataContract.VARIANT_NIGHT).forEach { variant ->
                assertPng(WeatherDataContract.iconUri(condition, variant), expectedSize = 16)
            }
        }

        WeatherDataContract.METRIC_NAMES.forEach { name ->
            assertPng(WeatherDataContract.metricIconUri(name), expectedSize = 8)
        }
    }

    private fun assertPng(uri: android.net.Uri, expectedSize: Int) {
        val bytes = readAll(provider.openFile(uri, "r"))
        assertTrue("empty icon $uri", bytes.isNotEmpty())
        assertEquals(
            listOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
            bytes.take(8).map { it.toInt() and 0xFF },
        )
        assertEquals("IHDR", String(bytes, 12, 4, Charsets.US_ASCII))
        val width = ((bytes[16].toInt() and 0xFF) shl 24) or
            ((bytes[17].toInt() and 0xFF) shl 16) or
            ((bytes[18].toInt() and 0xFF) shl 8) or
            (bytes[19].toInt() and 0xFF)
        val height = ((bytes[20].toInt() and 0xFF) shl 24) or
            ((bytes[21].toInt() and 0xFF) shl 16) or
            ((bytes[22].toInt() and 0xFF) shl 8) or
            (bytes[23].toInt() and 0xFF)
        assertEquals("icon width $uri", expectedSize, width)
        assertEquals("icon height $uri", expectedSize, height)
        assertEquals("image/png", context.contentResolver.getType(uri))
        val streamed = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertTrue(bytes.contentEquals(streamed))
    }

    @Test
    fun `unknown icon condition or variant fails`() {
        grantPermission()
        try {
            provider.openFile(
                android.net.Uri.parse(
                    "content://${WeatherDataContract.AUTHORITY}/v1/icon/NOPE/day",
                ),
                "r",
            )
            fail("unknown condition must fail")
        } catch (_: java.io.FileNotFoundException) {
            // expected
        }
        try {
            provider.openFile(
                WeatherDataContract.iconUri(Condition.CLEAR, "noon"),
                "r",
            )
            fail("unknown variant must fail")
        } catch (_: java.io.FileNotFoundException) {
            // expected
        }
        try {
            provider.openFile(
                WeatherDataContract.metricIconUri("nope"),
                "r",
            )
            fail("unknown metric icon must fail")
        } catch (_: java.io.FileNotFoundException) {
            // expected
        }
    }

    @Test
    fun `notifyChange fires on v1 base after a refresh`() {
        grantPermission()
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.BREEZY_ONLY
        val shadowResolver = Shadows.shadowOf(context.contentResolver) as ShadowContentResolver
        val before = shadowResolver.notifiedUris.size

        val constructor = WorkerParameters::class.java.declaredConstructors.single()
        val params = constructor.newInstance(
            UUID.randomUUID(),
            Data.EMPTY,
            emptySet<String>(),
            WorkerParameters.RuntimeExtras(),
            0,
            0,
            Executors.newSingleThreadExecutor(),
            EmptyCoroutineContext,
            null,
            null,
            null,
            null,
        ) as WorkerParameters
        RefreshWorker(context, params).doWork()

        val notified = shadowResolver.notifiedUris.drop(before)
        val matching = notified.filter { it.uri == WeatherDataContract.BASE_URI }
        assertTrue("expected notifyChange on ${WeatherDataContract.BASE_URI}, got $notified", matching.isNotEmpty())
        assertTrue(matching.all { it.observer == null })
        assertTrue(matching.all { (it.flags and 2) == 0 })
    }

    @Test
    fun `notifyChange fires after a settings change`() {
        grantPermission()
        SharedPrefsWeatherSettings(context).temperatureUnit = TemperatureUnit.CELSIUS
        val shadowResolver = Shadows.shadowOf(context.contentResolver) as ShadowContentResolver
        val before = shadowResolver.notifiedUris.size

        SharedPrefsWeatherSettings(context).temperatureUnit = TemperatureUnit.FAHRENHEIT

        val notified = shadowResolver.notifiedUris.drop(before)
        assertTrue(notified.any { it.uri == WeatherDataContract.BASE_URI })
    }

    @Test
    fun `font selection falls back to the checked default and notifies on change`() {
        grantPermission()
        val settings = SharedPrefsWeatherSettings(context)
        settings.fontId = "not-in-the-list"
        FileWeatherCache.forContext(context).write(snapshot(updatedAt = 1_800_000_000_000L))

        val cursor = context.contentResolver.query(
            WeatherDataContract.SNAPSHOT_URI,
            null,
            null,
            null,
            null,
        )!!
        cursor.use {
            assertTrue(it.moveToFirst())
            val root = Json.parseToJsonElement(
                it.getString(it.getColumnIndexOrThrow("json")),
            ).jsonObject
            val font = root.getValue("font").jsonObject
            assertEquals("press-start-2p", font.getValue("id").jsonPrimitive.content)
            assertEquals(8, font.getValue("nativePx").jsonPrimitive.int)
            assertTrue(font.getValue("monospace").jsonPrimitive.boolean)
        }
        val assetFont = FontCatalog.load(context).resolve(null)
        val fontBytes = readAll(provider.openFile(WeatherDataContract.FONT_URI, "r"))
        val expectedFont = context.assets.open(assetFont.file).use { it.readBytes() }
        assertTrue(fontBytes.contentEquals(expectedFont))

        val shadowResolver = Shadows.shadowOf(context.contentResolver) as ShadowContentResolver
        val before = shadowResolver.notifiedUris.size
        SharedPrefsWeatherSettings(context).fontId = "press-start-2p"
        val notified = shadowResolver.notifiedUris.drop(before)
        assertTrue(notified.any { it.uri == WeatherDataContract.BASE_URI })
    }

    @Test
    fun `active checked font id nativePx monospace and TTF follow the selection`() {
        grantPermission()
        FileWeatherCache.forContext(context).write(snapshot(updatedAt = 1_800_000_000_000L))
        val settings = SharedPrefsWeatherSettings(context)
        val catalog = FontCatalog.load(context)
        val expected = mapOf(
            "micro5" to Triple(11, false, "Micro 5"),
            "jersey15" to Triple(27, false, "Jersey 15"),
            "press-start-2p" to Triple(8, true, "Press Start 2P"),
            "pixeloid-sans" to Triple(9, false, "Pixeloid Sans"),
            "proggyclean" to Triple(16, true, "ProggyClean"),
            "monocraft" to Triple(18, true, "Monocraft"),
            "scientifica" to Triple(11, true, "Scientifica"),
            "tiny5" to Triple(8, false, "Tiny5"),
            "ark-pixel-10" to Triple(10, false, "Ark Pixel 10"),
        )
        try {
            for ((fontId, values) in expected) {
                settings.fontId = fontId
                val font = catalog.resolve(fontId)
                assertEquals(values.first, font.nativePx)
                assertEquals(values.second, font.monospace)
                assertEquals(values.third, font.name)
                val cursor = context.contentResolver.query(
                    WeatherDataContract.SNAPSHOT_URI,
                    null,
                    null,
                    null,
                    null,
                )!!
                cursor.use {
                    assertTrue(it.moveToFirst())
                    val root = Json.parseToJsonElement(
                        it.getString(it.getColumnIndexOrThrow("json")),
                    ).jsonObject
                    val fontJson = root.getValue("font").jsonObject
                    assertEquals(setOf("nativePx", "id", "monospace"), fontJson.keys)
                    assertEquals(fontId, fontJson.getValue("id").jsonPrimitive.content)
                    assertEquals(values.first, fontJson.getValue("nativePx").jsonPrimitive.int)
                    assertEquals(values.second, fontJson.getValue("monospace").jsonPrimitive.boolean)
                }
                val fontBytes = readAll(provider.openFile(WeatherDataContract.FONT_URI, "r"))
                val assetBytes = context.assets.open(font.file).use { it.readBytes() }
                assertTrue(fontBytes.contentEquals(assetBytes))
                assertTrue(fontBytes.size > 1000)
                assertEquals("font/ttf", context.contentResolver.getType(WeatherDataContract.FONT_URI))
            }
        } finally {
            settings.fontId = "press-start-2p"
        }
    }
}
