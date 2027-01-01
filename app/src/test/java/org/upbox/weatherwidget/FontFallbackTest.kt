// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.FontTextFallback
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.screenshot.ScreenshotSupport

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class FontFallbackTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun catalog(): FontCatalog = FontCatalog.load(context)

    @Test
    fun `fonts without fallback lists return the very same string object`() {
        val text = "Łódź Říčany Şanlıurfa 123"
        for (id in listOf("press-start-2p", "micro5", "jersey15")) {
            val font = catalog().resolve(id)
            assertNull("$id should have no fallback list", font.fallbacks)
            assertSame(text, FontTextFallback.apply(text, font))
        }
        for (id in listOf(
            "pixeloid-sans", "proggyclean", "monocraft", "scientifica", "tiny5", "ark-pixel-10",
        )) {
            assertNotNull("$id should have a fallback list", catalog().resolve(id).fallbacks)
        }
    }

    @Test
    fun `decomposed unicode is composed first only for the six new fonts`() {
        val decomposed = "Lo\u0301dz\u0301"
        val old = catalog().resolve("press-start-2p")
        assertSame(decomposed, FontTextFallback.apply(decomposed, old))
        val pixeloid = catalog().resolve("pixeloid-sans")
        assertEquals("Lódź", FontTextFallback.apply(decomposed, pixeloid))
        val proggy = catalog().resolve("proggyclean")
        assertEquals("Lódz", FontTextFallback.apply("Ło\u0301dz\u0301", proggy))
    }

    @Test
    fun `fallback maps replace letters the fonts cannot draw well`() {
        val catalog = catalog()
        val proggy = catalog.resolve("proggyclean")
        assertEquals("Lódz", FontTextFallback.apply("Łódź", proggy))
        assertEquals("Kraków", FontTextFallback.apply("Kraków", proggy))
        assertEquals("Plzen", FontTextFallback.apply("Plzeň", proggy))
        assertEquals("Rícany", FontTextFallback.apply("Říčany", proggy))
        assertEquals("Sanliurfa", FontTextFallback.apply("Şanlıurfa", proggy))
        assertEquals("Ñuñoa", FontTextFallback.apply("Ñuñoa", proggy))
        assertEquals("Straße", FontTextFallback.apply("Straße", proggy))

        val scientifica = catalog.resolve("scientifica")
        assertEquals("Lódz", FontTextFallback.apply("Łódź", scientifica))
        assertEquals("Plzeň", FontTextFallback.apply("Plzeň", scientifica))
        assertEquals("Ríčany", FontTextFallback.apply("Říčany", scientifica))
        assertEquals("Şanlıurfa", FontTextFallback.apply("Şanlıurfa", scientifica))
        assertEquals("Ñuñoa", FontTextFallback.apply("Ñuñoa", scientifica))
        assertEquals("Straße", FontTextFallback.apply("Straße", scientifica))

        val monocraft = catalog.resolve("monocraft")
        assertEquals("Łódź", FontTextFallback.apply("Łódź", monocraft))
        assertEquals("Straße", FontTextFallback.apply("Straße", monocraft))
        assertEquals("DdHhNnRrUu", FontTextFallback.apply("ĐđĦħŊŋŖŗŲų", monocraft))
    }

    @Test
    fun `widget draws fallback spelling while screen reader keeps real place name`() {
        val localized = ScreenshotSupport.localizedContext(context, "de")
        IconPackStore(localized).selectBuiltin("default")
        val originalPlace = Place("Łódź", 51.76, 19.46)
        val snapshot = ScreenshotSupport.snapshot().copy(place = originalPlace)
        val state = WidgetRenderState(
            snapshot = snapshot,
            nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = WidgetDisplaySettings(
                dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC,
                outlineMode = OutlineMode.OUTLINE,
            ),
            font = catalog().resolve("proggyclean"),
            strings = WidgetStringsFactory.fromContext(localized),
            locale = ScreenshotSupport.localeFor("de"),
            zoneId = ScreenshotSupport.FIXED_ZONE,
            is24Hour = true,
            stale = false,
        )
        val result = WidgetBitmapRenderer.render(localized, state, 1080, 630, 2.75f)
        assertTrue(result.plan.placeTemp.text, result.plan.placeTemp.text.startsWith("Lódz 4°"))
        assertEquals("Łódź 4°", result.placeTempText)
        assertTrue(result.contentDescription.contains("Łódź"))
        assertEquals("Łódź", snapshot.place.name)
    }

    @Test
    fun `custom date literal uses fallback in layout but keeps original spelling in result`() {
        val localized = ScreenshotSupport.localizedContext(context, "de")
        IconPackStore(localized).selectBuiltin("default")
        val pattern = "dd.mm.yyyy 'Łódź'"
        val state = WidgetRenderState(
            snapshot = ScreenshotSupport.snapshot(),
            nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = WidgetDisplaySettings(
                dateFormat = WidgetDateFormat.CUSTOM,
                dateCustomPattern = pattern,
                outlineMode = OutlineMode.OUTLINE,
            ),
            font = catalog().resolve("proggyclean"),
            strings = WidgetStringsFactory.fromContext(localized),
            locale = ScreenshotSupport.localeFor("de"),
            zoneId = ScreenshotSupport.FIXED_ZONE,
            is24Hour = true,
            stale = false,
        )
        val result = WidgetBitmapRenderer.render(localized, state, 1080, 630, 2.75f)
        assertTrue(result.plan.date.text, result.plan.date.text.endsWith(" Lódz"))
        assertTrue(result.dateText, result.dateText.endsWith(" Łódź"))
        assertTrue(result.contentDescription.contains("Łódź"))
    }
}
