// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.WidgetBitmapRenderer
import org.upbox.weatherwidget.WidgetInkElement
import org.upbox.weatherwidget.WidgetRenderResult
import org.upbox.weatherwidget.WidgetRenderState
import org.upbox.weatherwidget.WidgetStringsFactory
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize

/**
 * Roborazzi regression goldens rendered through the real WidgetBitmapRenderer
 * on Robolectric Native Graphics (SDK 36), composited over fixed backgrounds.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetScreenshotTest {

    private data class WidgetSize(val key: String, val width: Int, val height: Int)

    private val sizes = listOf(
        WidgetSize("4x2", 864, 420),
        WidgetSize("5x2", 1080, 420),
        WidgetSize("5x3", 1080, 630),
    )

    private val fonts = listOf(
        "press-start-2p" to "press-start-2p",
        "micro5" to "micro5",
        "jersey15" to "jersey15",
        "pixeloid-sans" to "pixeloid-sans",
        "proggyclean" to "proggyclean",
        "monocraft" to "monocraft",
        "scientifica" to "scientifica",
        "tiny5" to "tiny5",
        "ark-pixel-10" to "ark-pixel-10",
    )

    private val locales = listOf("en", "de")

    private fun defaultDisplay(
        textSize: WidgetTextSize = WidgetTextSize.STANDARD,
        textColor: Int = WidgetColor.WHITE,
        iconColorMode: IconColorMode = IconColorMode.ORIGINAL,
        outlineMode: OutlineMode = OutlineMode.OUTLINE,
        detailEnabled: Boolean = true,
        clockRowEnabled: Boolean = true,
        dateRowEnabled: Boolean = true,
        forecastRowEnabled: Boolean = true,
        forecastDays: Int = 5,
        slots: List<DetailMetric> = WidgetDisplaySettings.defaults().slots,
    ): WidgetDisplaySettings = WidgetDisplaySettings(
        detailEnabled = detailEnabled,
        slots = slots,
        windUnit = WidgetDisplaySettings.defaults().windUnit,
        textSize = textSize,
        textColor = WidgetColor.opaque(textColor),
        iconColorMode = iconColorMode,
        outlineMode = outlineMode,
        clockRowEnabled = clockRowEnabled,
        dateRowEnabled = dateRowEnabled,
        forecastRowEnabled = forecastRowEnabled,
        forecastDays = forecastDays,
    )

    private fun renderWidget(
        fontId: String,
        size: WidgetSize,
        localeTag: String,
        display: WidgetDisplaySettings = defaultDisplay(),
        iconPack: String = "default",
        background: Int = ScreenshotSupport.DARK_BACKGROUND,
        stale: Boolean = false,
        precip: PrecipWindow? = null,
    ): Pair<Bitmap, WidgetRenderResult> {
        val base = RuntimeEnvironment.getApplication()
        val context = ScreenshotSupport.localizedContext(base, localeTag)
        IconPackStore(context).selectBuiltin(iconPack)
        val font = FontCatalog.load(context).resolve(fontId)
        val locale = ScreenshotSupport.localeFor(localeTag)
        val state = WidgetRenderState(
            snapshot = (if (stale) ScreenshotSupport.staleSnapshot() else ScreenshotSupport.snapshot())
                .let { if (precip == null) it else it.copy(precip = precip) },
            nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = display,
            font = font,
            strings = WidgetStringsFactory.fromContext(context),
            locale = locale,
            zoneId = ScreenshotSupport.FIXED_ZONE,
            is24Hour = true,
            stale = stale,
        )
        val result = WidgetBitmapRenderer.render(
            context = context,
            state = state,
            widthPx = size.width,
            heightPx = size.height,
            density = 2.75f,
            collectInkMasks = true,
        )
        val composed = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        canvas.drawColor(background)
        canvas.drawBitmap(result.bitmap, 0f, 0f, null)
        return composed to result
    }

    private fun captureWidget(
        name: String,
        fontId: String,
        size: WidgetSize,
        localeTag: String,
        display: WidgetDisplaySettings = defaultDisplay(),
        iconPack: String = "default",
        background: Int = ScreenshotSupport.DARK_BACKGROUND,
        stale: Boolean = false,
        precip: PrecipWindow? = null,
    ) {
        val (composed, result) = renderWidget(
            fontId = fontId,
            size = size,
            localeTag = localeTag,
            display = display,
            iconPack = iconPack,
            background = background,
            stale = stale,
            precip = precip,
        )
        ScreenshotSupport.captureBitmap(name, composed)
        ScreenshotSupport.recordGoldenMetadata(
            name = name,
            background = background,
            width = size.width,
            height = size.height,
            elements = result.inkElements,
        )
    }

    private fun clearDecorationOutsideInk(
        bitmap: Bitmap,
        element: WidgetInkElement,
        background: Int,
    ) {
        val bounds = element.bounds
        val mask = element.mask
        for (my in 0 until mask.height) {
            for (mx in 0 until mask.width) {
                val x = bounds.left + mx
                val y = bounds.top + my
                if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) continue
                val bit = my * mask.width + mx
                val isInk = ((mask.bits[bit / 8].toInt() shr (bit % 8)) and 1) == 1
                if (!isInk) bitmap.setPixel(x, y, background)
            }
        }
    }

    private fun writeNegativeFixture(
        caseName: String,
        imageName: String,
        bitmap: Bitmap,
        elements: List<WidgetInkElement>,
        background: Int,
    ) {
        val directory = java.io.File(ScreenshotSupport.negativeFixtureDir(), caseName)
        directory.mkdirs()
        val png = java.io.File(directory, imageName)
        ScreenshotSupport.writePng(png, bitmap)
        ScreenshotSupport.writeSingleImageManifest(
            file = java.io.File(directory, "readability_manifest.json"),
            imageName = imageName,
            background = background,
            width = bitmap.width,
            height = bitmap.height,
            elements = elements,
        )
    }

    @Test
    fun fontMatrix() {
        for (font in fonts) {
            for (size in sizes) {
                for (locale in locales) {
                    captureWidget(
                        name = "widget_${font.first}_${size.key}_${locale}_standard",
                        fontId = font.first,
                        size = size,
                        localeTag = locale,
                    )
                }
            }
        }
    }

    @Test
    fun pressStart2pTextSizes() {
        val size4x2 = sizes.first { it.key == "4x2" }
        captureWidget(
            name = "widget_press-start-2p_4x2_en_compact",
            fontId = "press-start-2p",
            size = size4x2,
            localeTag = "en",
            display = defaultDisplay(textSize = WidgetTextSize.COMPACT),
        )
        captureWidget(
            name = "widget_press-start-2p_4x2_en_large",
            fontId = "press-start-2p",
            size = size4x2,
            localeTag = "en",
            display = defaultDisplay(textSize = WidgetTextSize.LARGE),
        )
    }

    @Test
    fun styling() {
        val size5x2 = sizes.first { it.key == "5x2" }
        captureWidget(
            name = "widget_press-start-2p_5x2_en_style-black-outline-light",
            fontId = "press-start-2p",
            size = size5x2,
            localeTag = "en",
            display = defaultDisplay(
                textColor = WidgetColor.BLACK,
                outlineMode = OutlineMode.OUTLINE,
            ),
            background = ScreenshotSupport.LIGHT_BACKGROUND,
        )
        captureWidget(
            name = "widget_press-start-2p_5x2_en_style-white-shadow-dark",
            fontId = "press-start-2p",
            size = size5x2,
            localeTag = "en",
            display = defaultDisplay(
                textColor = WidgetColor.WHITE,
                outlineMode = OutlineMode.SHADOW,
            ),
            background = ScreenshotSupport.DARK_BACKGROUND,
        )
        captureWidget(
            name = "widget_press-start-2p_5x2_en_style-outline-mid-grey",
            fontId = "press-start-2p",
            size = size5x2,
            localeTag = "en",
            display = defaultDisplay(
                textColor = WidgetColor.WHITE,
                outlineMode = OutlineMode.OUTLINE,
            ),
            background = ScreenshotSupport.MID_GREY_BACKGROUND,
        )
        captureWidget(
            name = "widget_press-start-2p_5x2_en_style-mono-pack-dark",
            fontId = "press-start-2p",
            size = size5x2,
            localeTag = "en",
            display = defaultDisplay(),
            iconPack = "mono",
            background = ScreenshotSupport.DARK_BACKGROUND,
        )
        captureWidget(
            name = "widget_press-start-2p_5x2_en_style-dark-pack-light",
            fontId = "press-start-2p",
            size = size5x2,
            localeTag = "en",
            display = defaultDisplay(
                textColor = WidgetColor.BLACK,
                outlineMode = OutlineMode.SHADOW,
            ),
            iconPack = "dark",
            background = ScreenshotSupport.LIGHT_BACKGROUND,
        )
    }

    @Test
    fun rows() {
        val size5x3 = sizes.first { it.key == "5x3" }
        captureWidget(
            name = "widget_press-start-2p_5x3_en_rows-forecast-off",
            fontId = "press-start-2p",
            size = size5x3,
            localeTag = "en",
            display = defaultDisplay(forecastRowEnabled = false),
        )
        captureWidget(
            name = "widget_press-start-2p_5x3_en_rows-detail-off",
            fontId = "press-start-2p",
            size = size5x3,
            localeTag = "en",
            display = defaultDisplay(detailEnabled = false),
        )
        captureWidget(
            name = "widget_press-start-2p_5x3_en_rows-all-off",
            fontId = "press-start-2p",
            size = size5x3,
            localeTag = "en",
            display = defaultDisplay(
                detailEnabled = false,
                clockRowEnabled = false,
                dateRowEnabled = false,
                forecastRowEnabled = false,
            ),
        )
        captureWidget(
            name = "widget_press-start-2p_5x3_en_rows-forecast-3-days",
            fontId = "press-start-2p",
            size = size5x3,
            localeTag = "en",
            display = defaultDisplay(forecastDays = 3),
        )
    }

    @Test
    fun precipitationTimes() {
        val now = PrecipWindow(40, null, "2026-12-20T22:00:00+01:00", true, runProbMax = 40)
        val later = PrecipWindow(60, "2026-12-20T23:00:00+01:00", "2026-12-21T02:00:00+01:00", false, runProbMax = 60)
        for (locale in locales) for ((key, window) in listOf("now" to now, "later" to later)) {
            captureWidget(
                name = "widget_press-start-2p_4x2_${locale}_precip-$key",
                fontId = "press-start-2p",
                size = sizes.first { it.key == "4x2" },
                localeTag = locale,
                precip = window,
            )
        }
    }

    @Test
    fun staleMarker() {
        captureWidget(
            name = "widget_press-start-2p_5x2_en_stale",
            fontId = "press-start-2p",
            size = sizes.first { it.key == "5x2" },
            localeTag = "en",
            stale = true,
        )
    }
    @Test
    fun defaultReadability() {
        val readabilitySizes = sizes.filter { it.key == "4x2" || it.key == "5x3" }
        val backgrounds = listOf(
            "black" to ScreenshotSupport.BLACK_BACKGROUND,
            "white" to ScreenshotSupport.WHITE_BACKGROUND,
            "mid-grey" to ScreenshotSupport.MID_GREY_BACKGROUND,
        )
        for (font in fonts) {
            for (size in readabilitySizes) {
                for ((backgroundName, background) in backgrounds) {
                    captureWidget(
                        name = "readability_${font.first}_${size.key}_$backgroundName",
                        fontId = font.first,
                        size = size,
                        localeTag = "en",
                        display = WidgetDisplaySettings.defaults(),
                        background = background,
                    )
                }
            }
        }
    }


    @Test
    fun readabilityNegativeFixtures() {
        val size4x2 = sizes.first { it.key == "4x2" }
        val root = ScreenshotSupport.negativeFixtureDir()
        root.deleteRecursively()
        root.mkdirs()

        val shadowDisplay = defaultDisplay(outlineMode = OutlineMode.SHADOW)
        val (shadowBitmap, shadowResult) = renderWidget(
            fontId = "press-start-2p",
            size = size4x2,
            localeTag = "en",
            display = shadowDisplay,
            background = ScreenshotSupport.WHITE_BACKGROUND,
        )
        writeNegativeFixture(
            caseName = "a-shadow-on-white",
            imageName = "shadow_white.png",
            bitmap = shadowBitmap,
            elements = shadowResult.inkElements,
            background = ScreenshotSupport.WHITE_BACKGROUND,
        )

        val outlineDisplay = defaultDisplay(outlineMode = OutlineMode.OUTLINE)
        val (outlineBitmap, outlineResult) = renderWidget(
            fontId = "press-start-2p",
            size = size4x2,
            localeTag = "en",
            display = outlineDisplay,
            background = ScreenshotSupport.WHITE_BACKGROUND,
        )

        val mainIcon = outlineResult.inkElements.first { it.name == "currentIcon" }
        val mainUndecorated = outlineBitmap.copy(Bitmap.Config.ARGB_8888, true)
        clearDecorationOutsideInk(
            mainUndecorated,
            mainIcon,
            ScreenshotSupport.WHITE_BACKGROUND,
        )
        writeNegativeFixture(
            caseName = "b-main-icon-undecorated-white",
            imageName = "outline_main_icon_undecorated_white.png",
            bitmap = mainUndecorated,
            elements = outlineResult.inkElements,
            background = ScreenshotSupport.WHITE_BACKGROUND,
        )

        val forecastIcon = outlineResult.inkElements.first { it.name == "forecast[0].icon" }
        val forecastUndecorated = outlineBitmap.copy(Bitmap.Config.ARGB_8888, true)
        clearDecorationOutsideInk(
            forecastUndecorated,
            forecastIcon,
            ScreenshotSupport.WHITE_BACKGROUND,
        )
        writeNegativeFixture(
            caseName = "c-forecast-icon-undecorated-white",
            imageName = "outline_forecast_icon_undecorated_white.png",
            bitmap = forecastUndecorated,
            elements = outlineResult.inkElements,
            background = ScreenshotSupport.WHITE_BACKGROUND,
        )
    }
}
