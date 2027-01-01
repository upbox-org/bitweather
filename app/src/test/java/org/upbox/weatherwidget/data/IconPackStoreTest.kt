// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import android.os.ParcelFileDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.io.ByteArrayInputStream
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IconPackStoreTest {

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var provider: WeatherDataProvider
    private lateinit var store: IconPackStore

    @Before
    fun setUp() {
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "iconpacks").deleteRecursively()
        File(context.cacheDir, "provider-assets").deleteRecursively()
        provider = Robolectric.setupContentProvider(
            WeatherDataProvider::class.java,
            WeatherDataContract.AUTHORITY,
        )
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions(WeatherDataContract.PERMISSION_READ_WEATHER)
        store = IconPackStore(context)
    }

    private fun readAll(pfd: ParcelFileDescriptor): ByteArray {
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    private fun customPack(name: String = "Test Pack"): MutableMap<String, ByteArray> {
        val files = PackTestSupport.loadAssetPack(context)
        files["weather/RAIN_day.png"] = files.getValue("weather/SNOW_day.png")
        files["pack.json"] = PackTestSupport.packJson(name)
        return files
    }

    @Test
    fun `installing valid custom pack updates provider and notifies`() {
        val files = customPack()
        val swapped = files.getValue("weather/RAIN_day.png")
        val shadowResolver = Shadows.shadowOf(context.contentResolver) as ShadowContentResolver
        val before = shadowResolver.notifiedUris.size

        val result = store.install(files)

        assertTrue("install failed: $result", result is IconPackInstallResult.Success)
        assertEquals("Test Pack", (result as IconPackInstallResult.Success).metadata.name)
        assertTrue(store.isCustomActive())
        assertEquals("Test Pack", store.activeMetadata()?.name)

        val served = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(served.contentEquals(swapped))
        val servedMetric = readAll(
            provider.openFile(WeatherDataContract.metricIconUri("feels"), "r"),
        )
        assertTrue(servedMetric.contentEquals(files.getValue("metric/feels.png")))

        val notified = shadowResolver.notifiedUris.drop(before)
        assertTrue(
            "expected notifyChange on ${WeatherDataContract.BASE_URI}, got $notified",
            notified.any { it.uri == WeatherDataContract.BASE_URI },
        )
    }

    @Test
    fun `failed install keeps the previous custom pack active`() {
        assertTrue(store.install(customPack("Previous Pack")) is IconPackInstallResult.Success)
        val previousBytes = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )

        val broken = PackTestSupport.loadAssetPack(context)
        broken.remove("weather/RAIN_day.png")
        val result = store.install(broken)

        assertTrue(result is IconPackInstallResult.Failure)
        assertTrue((result as IconPackInstallResult.Failure).issues.any {
            it.path == "weather/RAIN_day.png"
        })
        assertTrue(store.isCustomActive())
        assertEquals("Previous Pack", store.activeMetadata()?.name)
        val after = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(after.contentEquals(previousBytes))
    }

    @Test
    fun `failed install on default keeps default active`() {
        val defaultRain = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        val broken = PackTestSupport.loadAssetPack(context)
        broken["weather/RAIN_day.png"] = TestPng.rgba(16, 16) { _, _ ->
            intArrayOf(255, 0, 0, 128)
        }
        val result = store.install(broken)
        assertTrue(result is IconPackInstallResult.Failure)
        assertFalse(store.isCustomActive())
        assertEquals("bitweather default", store.activeMetadata()?.name)
        val after = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(after.contentEquals(defaultRain))
    }

    @Test
    fun `reset to default restores default icons and notifies`() {
        assertTrue(store.install(customPack("Custom Pack")) is IconPackInstallResult.Success)
        val defaultRain = PackTestSupport.loadAssetPack(context).getValue("weather/RAIN_day.png")
        val shadowResolver = Shadows.shadowOf(context.contentResolver) as ShadowContentResolver
        val before = shadowResolver.notifiedUris.size

        store.resetToDefault()

        assertFalse(store.isCustomActive())
        assertEquals("bitweather default", store.activeMetadata()?.name)
        val served = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(served.contentEquals(defaultRain))
        assertTrue(
            shadowResolver.notifiedUris.drop(before)
                .any { it.uri == WeatherDataContract.BASE_URI },
        )
    }

    @Test
    fun `built-in packs are selectable next to the installed user pack`() {
        assertTrue(store.install(customPack("Installed Pack")) is IconPackInstallResult.Success)
        assertTrue(store.hasInstalledPack())
        assertEquals("Installed Pack", store.activeMetadata()?.name)

        assertTrue(store.selectBuiltin("mono"))
        assertEquals("mono", store.activeSelection())
        assertEquals("bitweather mono", store.activeMetadata()?.name)
        assertEquals("built-in mono metadata", "bitweather mono", store.builtinMetadata("mono")?.name)
        assertTrue(store.hasInstalledPack())
        assertFalse(store.isCustomActive())
        val monoRain = context.assets.open("iconpack-mono/weather/RAIN_day.png")
            .use { it.readBytes() }
        val servedMono = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(servedMono.contentEquals(monoRain))

        val shadowResolver = Shadows.shadowOf(context.contentResolver) as ShadowContentResolver
        val before = shadowResolver.notifiedUris.size
        assertTrue(store.selectBuiltin("dark"))
        assertEquals("dark", store.activeSelection())
        assertEquals("bitweather dark mono", store.activeMetadata()?.name)
        val darkFeels = context.assets.open("iconpack-dark/metric/feels.png")
            .use { it.readBytes() }
        val servedDark = readAll(provider.openFile(WeatherDataContract.metricIconUri("feels"), "r"))
        assertTrue(servedDark.contentEquals(darkFeels))
        assertTrue(
            shadowResolver.notifiedUris.drop(before).any { it.uri == WeatherDataContract.BASE_URI },
        )

        assertTrue(store.selectInstalled())
        assertEquals("custom", store.activeSelection())
        assertEquals("Installed Pack", store.activeMetadata()?.name)
        assertTrue(store.isCustomActive())
        val customRain = File(context.filesDir, "iconpacks/custom/weather/RAIN_day.png").readBytes()
        val servedCustom = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(servedCustom.contentEquals(customRain))
    }

    @Test
    fun `usual readme and licence names are installed into storage`() {
        val files = customPack("Readme Pack")
        files["readme.md"] = "Read me".toByteArray()
        files["Licence.txt"] = "Licence text".toByteArray()
        assertTrue(store.install(files) is IconPackInstallResult.Success)
        assertEquals(
            "Read me",
            File(context.filesDir, "iconpacks/custom/readme.md").readText(),
        )
        assertEquals(
            "Licence text",
            File(context.filesDir, "iconpacks/custom/Licence.txt").readText(),
        )
    }

    @Test
    fun `endless licence stream is stopped at the text limit`() {
        val tree = FakePackTree.fromAssetPack(context)
        val endless = EndlessInputStream()
        tree.file("LICENSE", { endless })
        val result = store.installFromTree(tree.install(context))
        assertTrue(result is IconPackInstallResult.Failure)
        val issue = (result as IconPackInstallResult.Failure).issues.singleOrNull {
            it.path == "LICENSE"
        }
        assertNotNull(issue)
        assertEquals("file-size", issue!!.rule)
        assertTrue(issue.message.contains("65536"))
        assertTrue(issue.fix.isNotBlank())
        assertTrue("read ${endless.bytesRead} bytes", endless.bytesRead <= 65537)
        assertFalse(store.isCustomActive())
    }

    @Test
    fun `endless png stream is stopped at 4096 bytes`() {
        val tree = FakePackTree.fromAssetPack(context)
        val endless = EndlessInputStream()
        tree.file("weather/CLEAR_day.png", { endless })
        val result = store.installFromTree(tree.install(context))
        assertTrue(result is IconPackInstallResult.Failure)
        val issue = (result as IconPackInstallResult.Failure).issues.singleOrNull {
            it.path == "weather/CLEAR_day.png"
        }
        assertNotNull(issue)
        assertEquals("file-size", issue!!.rule)
        assertTrue(issue.message.contains("4096"))
        assertTrue(issue.fix.isNotBlank())
        assertTrue("read ${endless.bytesRead} bytes", endless.bytesRead <= 4096)
        assertFalse(store.isCustomActive())
    }

    @Test
    fun `computer files are ignored, never opened, never copied and folders are not entered`() {
        val tree = FakePackTree.fromAssetPack(context)
        var opened = 0
        val ignoredFiles = listOf(
            ".DS_Store",
            ".nomedia",
            "weather/._CLEAR_day.png",
            "Thumbs.db",
            "desktop.ini",
            "__MACOSX/._CLEAR_day.png",
        )
        for (path in ignoredFiles) {
            tree.file(path, {
                opened++
                throw AssertionError("ignored file $path was opened")
            })
        }
        val result = store.installFromTree(tree.install(context))
        assertTrue("install should pass with ignored files: $result", result is IconPackInstallResult.Success)
        assertEquals(0, opened)
        assertFalse("must not descend into __MACOSX", tree.queries.any { it.contains("__MACOSX") })
        val custom = File(context.filesDir, "iconpacks/custom")
        for (path in ignoredFiles) {
            assertFalse("$path was copied", File(custom, path).exists())
        }
    }

    @Test
    fun `folder without pack json reports one problem and does not walk subfolders`() {
        val tree = FakePackTree()
        for ((path, bytes) in PackTestSupport.loadAssetPack(context)) {
            tree.file("My pack/$path", bytes)
        }
        val result = store.installFromTree(tree.install(context))
        assertTrue(result is IconPackInstallResult.Failure)
        val issues = (result as IconPackInstallResult.Failure).issues
        assertEquals(1, issues.size)
        assertEquals("wrong-folder", issues.single().rule)
        assertEquals(
            "This folder has no pack.json. Choose the folder that contains pack.json directly.",
            issues.single().message,
        )
        assertEquals(listOf("root"), tree.queries)
    }

    @Test
    fun `empty folder and folder with 900 photos report the wrong folder`() {
        val empty = FakePackTree()
        val emptyResult = store.installFromTree(empty.install(context))
        val emptyIssue = (emptyResult as IconPackInstallResult.Failure).issues.single()
        assertEquals("wrong-folder", emptyIssue.rule)
        assertEquals(listOf("root"), empty.queries)

        val photos = FakePackTree()
        for (index in 0 until 900) {
            photos.file("IMG_${"%04d".format(index)}.jpg", "x".toByteArray())
        }
        val photoResult = store.installFromTree(photos.install(context))
        val photoIssue = (photoResult as IconPackInstallResult.Failure).issues.single()
        assertEquals("wrong-folder", photoIssue.rule)
        assertEquals(listOf("root"), photos.queries)
    }

    @Test
    fun `more than 1000 files reports the number of files`() {
        val tree = FakePackTree.fromAssetPack(context)
        for (index in 0 until 961) {
            tree.file("junk/$index.txt", "x".toByteArray())
        }
        val result = store.installFromTree(tree.install(context))
        assertTrue(result is IconPackInstallResult.Failure)
        val issue = (result as IconPackInstallResult.Failure).issues.single()
        assertEquals("too-many-files", issue.rule)
        assertTrue("message was: ${issue.message}", issue.message.contains("1001"))
        assertTrue(issue.message.contains("1000"))
        assertFalse(issue.fix.contains("accessible"))
    }

    @Test
    fun `unreadable folder message does not show only a class name`() {
        val tree = FakePackTree.fromAssetPack(context)
        tree.queryFailure = SecurityException()
        val result = store.installFromTree(tree.install(context))
        assertTrue(result is IconPackInstallResult.Failure)
        val issue = (result as IconPackInstallResult.Failure).issues.single()
        assertEquals("folder", issue.rule)
        assertTrue(issue.message.startsWith("Could not read the selected folder:"))
        assertFalse("message only named the class: ${issue.message}", issue.message.contains("SecurityException"))
        assertTrue(issue.fix.isNotBlank())
    }

    @Test
    fun `files that are not allowed are never opened`() {
        val tree = FakePackTree.fromAssetPack(context)
        var opened = 0
        tree.file("script.sh", {
            opened++
            ByteArrayInputStream("echo hi".toByteArray())
        })
        val result = store.installFromTree(tree.install(context))
        assertTrue(result is IconPackInstallResult.Failure)
        assertTrue((result as IconPackInstallResult.Failure).issues.any {
            it.path == "script.sh" && it.rule == "files"
        })
        assertEquals(0, opened)
    }

    @Test
    fun `stored pack with overlong name is rejected when read from storage`() {
        val files = customPack("Ok")
        files["pack.json"] = PackTestSupport.packJson("W".repeat(2000))
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("active", "custom").commit()

        val fresh = IconPackStore(context)
        assertTrue(fresh.hasInstalledPack())
        assertEquals("custom", fresh.activeSelection())
        assertEquals(null, fresh.activeMetadata())
        assertEquals(null, fresh.installedMetadata())
    }

    @Test
    fun `version 2 pack is installed with its larger weather drawings and served to the widget`() {
        val files = PackTestSupport.loadAssetPack(context, "iconpack-syed")
        val result = store.install(files)
        assertTrue("install failed: $result", result is IconPackInstallResult.Success)
        assertTrue(store.isCustomActive())
        assertEquals("Pixel icons, based on Syed Sarib", store.activeMetadata()?.name)
        assertEquals(2, store.activeMetadata()?.version)
        assertEquals(23, store.activeLargeWeatherSize())
        assertEquals(23, store.largeWeatherSize("custom"))
        assertTrue(File(context.filesDir, "iconpacks/custom/weather-large/CLEAR_day.png").isFile)
        assertTrue(
            store.readActiveLargeWeather("weather/CLEAR_day.png")!!
                .contentEquals(files.getValue("weather-large/CLEAR_day.png")),
        )
        // Provider contract v1 keeps serving the 16x16 and 8x8 files only.
        val servedSmall = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.CLEAR, "day"), "r"),
        )
        assertTrue(servedSmall.contentEquals(files.getValue("weather/CLEAR_day.png")))
        val servedMetric = readAll(
            provider.openFile(WeatherDataContract.metricIconUri("feels"), "r"),
        )
        assertTrue(servedMetric.contentEquals(files.getValue("metric/feels.png")))
        assertFalse(store.readActiveFile("weather-large/CLEAR_day.png") != null)
    }

    @Test
    fun `version 2 pack is copied from a picked folder tree`() {
        val tree = FakePackTree.fromAssetPack(context, "iconpack-syed")
        val result = store.installFromTree(tree.install(context))
        assertTrue("install failed: $result", result is IconPackInstallResult.Success)
        assertEquals(23, store.activeLargeWeatherSize())
        assertTrue(File(context.filesDir, "iconpacks/custom/weather-large/SNOW_night.png").isFile)
        assertTrue(
            store.readActiveLargeWeather("weather/SNOW_night.png")!!
                .contentEquals(
                    context.assets.open("iconpack-syed/weather-large/SNOW_night.png")
                        .use { it.readBytes() },
                ),
        )
    }

    @Test
    fun `replacing a version 2 pack by a version 1 pack leaves no larger files behind`() {
        val v2 = PackTestSupport.loadAssetPack(context, "iconpack-syed")
        assertTrue(store.install(v2) is IconPackInstallResult.Success)
        assertEquals(23, store.activeLargeWeatherSize())
        assertTrue(File(context.filesDir, "iconpacks/custom/weather-large").isDirectory)

        val v1 = customPack("Back To V1")
        assertTrue(store.install(v1) is IconPackInstallResult.Success)
        assertEquals("Back To V1", store.activeMetadata()?.name)
        assertEquals(1, store.activeMetadata()?.version)
        assertEquals(0, store.activeLargeWeatherSize())
        assertFalse(File(context.filesDir, "iconpacks/custom/weather-large").exists())
        assertTrue(
            File(context.filesDir, "iconpacks/custom").walkTopDown()
                .none { it.path.contains("weather-large") },
        )
        assertEquals(null, store.readActiveLargeWeather("weather/CLEAR_day.png"))
        val served = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(served.contentEquals(v1.getValue("weather/RAIN_day.png")))
    }

    @Test
    fun `an installed version 1 pack from 0_9_0 survives the update`() {
        val v1 = PackTestSupport.loadAssetPack(context)
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in v1) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("active", "custom").commit()

        val updated = IconPackStore(context)
        assertEquals("custom", updated.activeSelection())
        assertTrue(updated.hasInstalledPack())
        assertEquals("bitweather default", updated.activeMetadata()?.name)
        assertEquals(1, updated.activeMetadata()?.version)
        assertEquals(0, updated.activeLargeWeatherSize())
        assertEquals(null, updated.readActiveLargeWeather("weather/CLEAR_day.png"))
        assertTrue(
            updated.readActiveFile("weather/CLEAR_day.png")!!
                .contentEquals(v1.getValue("weather/CLEAR_day.png")),
        )
        val served = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.CLEAR, "day"), "r"),
        )
        assertTrue(served.contentEquals(v1.getValue("weather/CLEAR_day.png")))
    }

    @Test
    fun `installed version 1 pack with invalid utf8 pack json from 0_9_0 stays active`() {
        val files = PackTestSupport.loadAssetPack(context)
        val prefix = "{\"format\":\"bitweather-iconpack\",\"version\":1,\"name\":\"Old".toByteArray()
        val suffix = "Pack\",\"author\":\"A\",\"license\":\"MIT\"}".toByteArray()
        files["pack.json"] = prefix + byteArrayOf(0xFF.toByte()) + suffix
        val swapped = files.getValue("weather/SNOW_day.png")
        files["weather/RAIN_day.png"] = swapped
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("active", "custom").commit()

        val updated = IconPackStore(context)
        assertEquals("custom", updated.activeSelection())
        val metadata = updated.activeMetadata()
        assertNotNull(metadata)
        assertTrue(metadata!!.name.contains('\uFFFD'))
        assertEquals(1, metadata.version)
        assertEquals(0, updated.activeLargeWeatherSize())
        val served = readAll(
            provider.openFile(WeatherDataContract.iconUri(Condition.RAIN, "day"), "r"),
        )
        assertTrue(served.contentEquals(swapped))
    }

    @Test
    fun `broken missing and oversized larger files refuse the version 2 pack`() {
        val cases = listOf(
            "weather-large/CLEAR_day.png" to "required file is missing.",
            "weather-large/SNOW_day.png" to "PNG chunk IHDR has a damaged CRC checksum.",
            "weather-large/WIND_day.png" to "file is 4096 bytes, which is not under 4 KB (4096 bytes).",
        )
        for ((path, expectedMessage) in cases) {
            val files = PackTestSupport.loadAssetPack(context, "iconpack-syed")
            when {
                path.endsWith("CLEAR_day.png") -> files.remove(path)
                path.endsWith("SNOW_day.png") -> {
                    files[path] = TestPng.corruptChunkCrc(files.getValue(path), "IHDR")
                }
                else -> {
                    val png = files.getValue(path)
                    files[path] = png + ByteArray(4096 - png.size)
                }
            }
            val result = store.install(files)
            assertTrue("$path should be refused", result is IconPackInstallResult.Failure)
            val issue = (result as IconPackInstallResult.Failure).issues.singleOrNull { it.path == path }
            assertNotNull("$path issue missing: ${result.issues}", issue)
            assertEquals(path, expectedMessage, issue!!.message)
            assertFalse(store.isCustomActive())
        }
    }

    @Test
    fun `stored default custom and unknown pack selections keep working`() {
        val prefs = context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("active", "default").commit()
        assertEquals("default", store.activeSelection())
        assertEquals("built-in default pack", "bitweather default", store.activeMetadata()?.name)

        prefs.edit().putString("active", "bogus").commit()
        assertEquals("default", store.activeSelection())
        assertEquals("bitweather default", store.activeMetadata()?.name)

        assertTrue(store.install(customPack("Legacy Custom")) is IconPackInstallResult.Success)
        prefs.edit().putString("active", "custom").commit()
        assertEquals("custom", store.activeSelection())
        assertTrue(store.isCustomActive())
        assertEquals("Legacy Custom", IconPackStore(context).activeMetadata()?.name)
        assertFalse(store.selectInstalled() && store.activeSelection() != "custom")
        assertFalse(store.selectBuiltin("unknown"))
    }
}
