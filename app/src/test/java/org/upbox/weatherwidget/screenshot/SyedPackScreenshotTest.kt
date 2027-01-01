// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.File
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.WidgetBitmapRenderer
import org.upbox.weatherwidget.WidgetRenderState
import org.upbox.weatherwidget.WidgetStringsFactory
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetDisplaySettings

/**
 * Reference pictures of the built-in pack "Pixel icons, based on Syed Sarib"
 * with its larger 23x23 weather drawings: 4x2, 5x3 and phone, each on dark and
 * light background. Rendered through the real WidgetBitmapRenderer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class SyedPackScreenshotTest {
    private data class WidgetSize(val key: String, val width: Int, val height: Int, val density: Float, val font: String)

    private data class Look(val condition: Condition, val isDay: Boolean = true)

    private val sizes = listOf(
        WidgetSize("4x2", 864, 420, 2.75f, "press-start-2p"),
        WidgetSize("5x3", 1080, 630, 2.75f, "press-start-2p"),
        WidgetSize("phone", 1116, 570, 3f, "jersey15"),
    )

    private val base: Context = RuntimeEnvironment.getApplication()
    private val context = ScreenshotSupport.localizedContext(base, "en")
    private val fonts = FontCatalog.load(context)
    private val strings = WidgetStringsFactory.fromContext(context)

    @Before
    fun resetStore() {
        base.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(base.filesDir, "iconpacks").deleteRecursively()
    }

    private fun weather(current: Look, days: List<Condition>): WeatherSnapshot {
        val snapshot = ScreenshotSupport.snapshot()
        return snapshot.copy(
            current = snapshot.current.copy(condition = current.condition, isDay = current.isDay),
            daily = days.mapIndexed { index, condition ->
                Daily("2026-12-${20 + index}", 7.0 - index, 4.0 - index, condition)
            },
        )
    }

    private fun capture(name: String, size: WidgetSize, snapshot: WeatherSnapshot, background: Int) {
        IconPackStore(context).selectBuiltin("syed")
        val state = WidgetRenderState(
            snapshot = snapshot,
            nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = WidgetDisplaySettings.defaults(),
            font = fonts.resolve(size.font),
            strings = strings,
            locale = ScreenshotSupport.localeFor("en"),
            zoneId = ScreenshotSupport.FIXED_ZONE,
            is24Hour = true,
            stale = false,
        )
        val result = WidgetBitmapRenderer.render(
            context = context,
            state = state,
            widthPx = size.width,
            heightPx = size.height,
            density = size.density,
            collectInkMasks = true,
        )
        val composed = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        Canvas(composed).apply {
            drawColor(background)
            drawBitmap(result.bitmap, 0f, 0f, null)
        }
        ScreenshotSupport.captureBitmap(name, composed)
        ScreenshotSupport.recordGoldenMetadata(
            name = name,
            background = background,
            width = size.width,
            height = size.height,
            elements = result.inkElements,
        )
    }

    @Test
    fun syedPackReferences() {
        val darkWeather = weather(
            Look(Condition.RAIN),
            listOf(Condition.CLOUDY, Condition.DRIZZLE, Condition.RAIN, Condition.HEAVY_RAIN, Condition.THUNDER),
        )
        val lightWeather = weather(
            Look(Condition.PARTLY_CLOUDY, isDay = false),
            listOf(Condition.SNOW, Condition.SLEET, Condition.HAIL, Condition.FOG, Condition.CLEAR),
        )
        for (size in sizes) {
            capture(
                name = "widget_syed_${size.key}_dark",
                size = size,
                snapshot = darkWeather,
                background = ScreenshotSupport.DARK_BACKGROUND,
            )
            capture(
                name = "widget_syed_${size.key}_light",
                size = size,
                snapshot = lightWeather,
                background = ScreenshotSupport.LIGHT_BACKGROUND,
            )
        }
    }
}
