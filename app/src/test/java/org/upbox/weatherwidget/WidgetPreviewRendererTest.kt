// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Color
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDisplaySettings

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetPreviewRendererTest {

    private lateinit var previousTimeZone: TimeZone
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val fixedNow: Long =
        OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()

    @Before
    fun setUp() {
        previousTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousTimeZone)
    }

    private fun snapshot() = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41),
        current = Current(tempC = 8.0, condition = Condition.RAIN, isDay = false),
        daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.RAIN)),
        updatedAt = fixedNow,
        source = WeatherSource.OPEN_METEO,
    )

    @Test
    fun `preview uses the same accessibility description as the real widget`() {
        val display = WidgetDisplaySettings.defaults()
        val font = FontCatalog.load(context).resolve(null)
        val locale = Locale.US
        val result = WidgetPreviewRenderer.render(
            context = context,
            snapshot = snapshot(),
            display = display,
            font = font,
            temperatureUnit = TemperatureUnit.CELSIUS,
            widthPx = 360,
            heightPx = 175,
            density = 1f,
            locale = locale,
            is24Hour = false,
            nowMillis = fixedNow,
        )
        val render = WidgetBitmapRenderer.render(
            context = context,
            state = WidgetRenderState(
                snapshot = snapshot(),
                nowMillis = fixedNow,
                temperatureUnit = TemperatureUnit.CELSIUS,
                display = display,
                font = font,
                strings = WidgetStringsFactory.fromContext(context),
                locale = locale,
                zoneId = ZoneId.systemDefault(),
                is24Hour = false,
                stale = false,
            ),
            widthPx = 360,
            heightPx = 175,
            density = 1f,
        )
        assertEquals(render.contentDescription, result.contentDescription)
        assertFalse(result.usedExample)
        assertEquals(360, result.bitmap.width)
        assertEquals(175, result.bitmap.height)
    }

    @Test
    fun `preview uses a light sky for dark text and a night sky for white text`() {
        val font = FontCatalog.load(context).resolve(null)
        fun cornerColor(textColor: Int): Int = WidgetPreviewRenderer.render(
            context = context,
            snapshot = snapshot(),
            display = WidgetDisplaySettings.defaults().copy(textColor = textColor),
            font = font,
            temperatureUnit = TemperatureUnit.CELSIUS,
            widthPx = 360,
            heightPx = 175,
            density = 1f,
            locale = Locale.US,
            is24Hour = true,
            nowMillis = fixedNow,
        ).bitmap.getPixel(0, 0)
        val night = cornerColor(WidgetColor.WHITE)
        val day = cornerColor(WidgetColor.BLACK)
        val nightLuma = (Color.red(night) + Color.green(night) + Color.blue(night)) / 3
        val dayLuma = (Color.red(day) + Color.green(day) + Color.blue(day)) / 3
        assertTrue("white text should get a dark sky", nightLuma < 80)
        assertTrue("dark text should get a light sky", dayLuma > 170)
    }

    @Test
    fun `missing weather uses the fixed example`() {
        val result = WidgetPreviewRenderer.render(
            context = context,
            snapshot = null,
            display = WidgetDisplaySettings.defaults(),
            font = FontCatalog.load(context).resolve(null),
            temperatureUnit = TemperatureUnit.CELSIUS,
            widthPx = 360,
            heightPx = 175,
            density = 1f,
            locale = Locale.US,
            is24Hour = true,
            nowMillis = 0L,
        )
        assertTrue(result.usedExample)
        assertTrue(result.contentDescription.contains("Berlin"))
        assertTrue(result.contentDescription.contains("cloudy"))
    }
}
