// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDisplaySettings

/**
 * Renders the shared example weather for the launcher widget previews
 * (drawable-xxhdpi and drawable-de-xxhdpi) and the README reference pictures
 * (screenshots/example) through the real WidgetBitmapRenderer.
 *
 * Normal runs and `-PbitweatherScreenshotMode=verify` compare every committed
 * PNG pixel-exactly with the current renderer output. A record run
 * (`-PbitweatherScreenshotMode=record`) rewrites them from the renderer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ExampleWeatherImagesTest {

    private data class Target(
        val path: String,
        val localeTag: String,
        val width: Int,
        val height: Int,
        val density: Float,
        val display: WidgetDisplaySettings = WidgetDisplaySettings.defaults(),
        val fontId: String = "press-start-2p",
        val iconPack: String = "default",
    )

    private val previewEn = Target(
        path = "screenshots/example/preview_en.png",
        localeTag = ExampleWeather.LOCALE_EN,
        width = ExampleWeather.PREVIEW_WIDTH_PX,
        height = ExampleWeather.PREVIEW_HEIGHT_PX,
        density = ExampleWeather.PREVIEW_DENSITY,
    )

    private val previewDe = previewEn.copy(
        path = "screenshots/example/preview_de.png",
        localeTag = ExampleWeather.LOCALE_DE,
    )

    private val targets = listOf(
        previewEn,
        previewEn.copy(path = "app/src/main/res/drawable-xxhdpi/widget_preview.png"),
        previewDe,
        previewDe.copy(path = "app/src/main/res/drawable-de-xxhdpi/widget_preview.png"),
        Target(
            path = "screenshots/example/readme_hero_5x2_en.png",
            localeTag = ExampleWeather.LOCALE_EN,
            width = 1080,
            height = 420,
            density = ExampleWeather.REFERENCE_DENSITY,
        ),
        Target(
            path = "screenshots/example/readme_styles_jersey15_4x2_en.png",
            localeTag = ExampleWeather.LOCALE_EN,
            width = 864,
            height = 420,
            density = ExampleWeather.REFERENCE_DENSITY,
            fontId = "jersey15",
        ),
        Target(
            path = "screenshots/example/readme_styles_micro5_4x2_en.png",
            localeTag = ExampleWeather.LOCALE_EN,
            width = 864,
            height = 420,
            density = ExampleWeather.REFERENCE_DENSITY,
            fontId = "micro5",
        ),
        Target(
            path = "screenshots/example/readme_styles_mono_5x2_en.png",
            localeTag = ExampleWeather.LOCALE_EN,
            width = 1080,
            height = 420,
            density = ExampleWeather.REFERENCE_DENSITY,
            iconPack = "mono",
        ),
        Target(
            path = "screenshots/example/readme_styles_dark_light_5x2_en.png",
            localeTag = ExampleWeather.LOCALE_EN,
            width = 1080,
            height = 420,
            density = ExampleWeather.REFERENCE_DENSITY,
            display = WidgetDisplaySettings.defaults().copy(
                textColor = WidgetColor.opaque(WidgetColor.BLACK),
                outlineMode = OutlineMode.SHADOW,
            ),
            iconPack = "dark",
        ),
    )

    private fun repoRoot(): File {
        var directory = File("").absoluteFile
        while (!File(directory, "settings.gradle.kts").isFile) {
            directory = directory.parentFile ?: error("repository root not found")
        }
        return directory
    }

    private fun bitmapBytes(bitmap: Bitmap): ByteArray {
        val buffer = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, buffer)) { "PNG encoding failed" }
        return buffer.toByteArray()
    }

    private fun decode(path: File): Bitmap? {
        if (!path.isFile) return null
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path.absolutePath, options)
    }

    private fun mismatches(expected: Bitmap, actual: Bitmap): String? {
        if (expected.width != actual.width || expected.height != actual.height) {
            return "size ${actual.width}x${actual.height}, expected ${expected.width}x${expected.height}"
        }
        val expectedPixels = IntArray(expected.width * expected.height)
        val actualPixels = IntArray(actual.width * actual.height)
        expected.getPixels(expectedPixels, 0, expected.width, 0, 0, expected.width, expected.height)
        actual.getPixels(actualPixels, 0, actual.width, 0, 0, actual.width, actual.height)
        var differing = 0
        var first = -1
        for (index in expectedPixels.indices) {
            if (expectedPixels[index] != actualPixels[index]) {
                differing++
                if (first < 0) first = index
            }
        }
        if (differing == 0) return null
        val x = first % expected.width
        val y = first / expected.width
        return "$differing differing pixel(s), first at ($x, $y)"
    }

    @Test
    fun exampleWeatherImagesMatchRenderer() {
        val record = System.getProperty("roborazzi.test.record") == "true"
        val root = repoRoot()
        val app = RuntimeEnvironment.getApplication()
        val rendered = HashMap<Target, Bitmap>()

        fun render(target: Target): Bitmap = rendered.getOrPut(target) {
            ExampleWeather.render(
                context = app,
                localeTag = target.localeTag,
                widthPx = target.width,
                heightPx = target.height,
                density = target.density,
                display = target.display,
                fontId = target.fontId,
                iconPack = target.iconPack,
            )
        }

        if (record) {
            for (target in targets) {
                val file = File(root, target.path)
                file.parentFile?.mkdirs()
                val bytes = bitmapBytes(render(target))
                file.writeBytes(bytes)
                println("wrote ${target.path} (${target.width}x${target.height}, ${bytes.size} bytes)")
            }
            val enBytes = bitmapBytes(render(previewEn))
            val deBytes = bitmapBytes(render(previewDe))
            check(!enBytes.contentEquals(deBytes)) { "English and German previews are identical" }
            return
        }

        val failures = mutableListOf<String>()
        for (target in targets) {
            val expected = render(target)
            val file = File(root, target.path)
            val actual = decode(file)
            if (actual == null) {
                failures += "${target.path}: missing committed picture"
                continue
            }
            mismatches(expected, actual)?.let { detail ->
                failures += "${target.path}: does not match the renderer ($detail)"
            }
            val corners = listOf(
                0,
                expected.width - 1,
                (expected.height - 1) * expected.width,
                expected.height * expected.width - 1,
            )
            if (corners.any { expected.getPixel(it % expected.width, it / expected.width) != 0 }) {
                failures += "${target.path}: rendered example is not transparent at the corners"
            }
        }
        val en = File(root, previewEn.path)
        val de = File(root, previewDe.path)
        if (en.isFile && de.isFile && en.readBytes().contentEquals(de.readBytes())) {
            failures += "${previewDe.path}: German preview equals the English preview"
        }
        if (failures.isNotEmpty()) {
            failures.forEach { println("FAIL: $it") }
            throw AssertionError(
                "Example weather pictures are out of date. Re-record them with " +
                    "ExampleWeatherImagesTest and -PbitweatherScreenshotMode=record.",
            )
        }
        println("PASS: all ${targets.size} example weather pictures match the renderer")
    }
}
