// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.Switch
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.WindUnit
import java.io.File
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BitweatherWidgetProviderTest {

    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "iconpacks").deleteRecursively()
        File(context.filesDir, FileWeatherCache.FILE_NAME).delete()
    }

    private fun freshSnapshot(): WeatherSnapshot {
        val daily = listOf(
            Daily("2026-12-15", 5.0, -1.0, Condition.CLOUDY),
            Daily("2026-12-16", 6.0, -1.0, Condition.RAIN),
            Daily("2026-12-17", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-18", 3.0, 0.0, Condition.CLEAR),
            Daily("2026-12-19", 1.0, -3.0, Condition.FOG),
            Daily("2026-12-20", 2.0, -2.0, Condition.PARTLY_CLOUDY),
            Daily("2026-12-21", 2.0, -2.0, Condition.WIND),
        )
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(
                tempC = 4.2,
                condition = Condition.RAIN,
                isDay = false,
                feelsLikeC = 1.2,
                humidity = 77.4,
                windSpeedKmh = 18.6,
                windDirDeg = 225.0,
                pressureHpa = 1013.4,
                uv = 2.6,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = PrecipWindow(probMax = 2, ongoing = false),
        )
    }

    private fun state(
        snapshot: WeatherSnapshot? = freshSnapshot(),
        detailEnabled: Boolean = true,
        stale: Boolean = false,
        german: Boolean = false,
    ): WidgetRenderState {
        val locale = if (german) Locale.GERMAN else Locale.US
        return WidgetRenderState(
            snapshot = snapshot,
            nowMillis = 1_800_000_000_000L,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = WidgetDisplaySettings(
                detailEnabled = detailEnabled,
                slots = WidgetDisplaySettings.defaults().slots,
                windUnit = WindUnit.KMH,
                textSize = WidgetTextSize.STANDARD,
            ),
            font = FontCatalog.load(context).resolve(null),
            strings = testStrings(german),
            locale = locale,
            zoneId = ZoneId.of("Europe/Berlin"),
            is24Hour = true,
            stale = stale,
        )
    }

    private fun testStrings(german: Boolean): WidgetStrings = if (german) {
        WidgetStrings(
            today = "Heute",
            stale = "veraltet",
            noData = "Keine Daten",
            noWeatherData = "Keine Wetterdaten",
            directions = listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW"),
            conditions = mapOf(
                Condition.CLEAR to "klar",
                Condition.PARTLY_CLOUDY to "teils bewölkt",
                Condition.CLOUDY to "bewölkt",
                Condition.FOG to "Nebel",
                Condition.DRIZZLE to "Nieselregen",
                Condition.RAIN to "Regen",
                Condition.HEAVY_RAIN to "Starkregen",
                Condition.SNOW to "Schnee",
                Condition.SLEET to "Schneeregen",
                Condition.HAIL to "Hagel",
                Condition.THUNDER to "Gewitter",
                Condition.WIND to "Wind",
                Condition.UNKNOWN to "unbekannt",
            ),
            metricLabels = mapOf(
                DetailMetric.FEELS_LIKE to "Gefühlt",
                DetailMetric.HUMIDITY to "Luftfeuchtigkeit",
                DetailMetric.WIND to "Wind",
                DetailMetric.PRECIPITATION to "Niederschlag",
                DetailMetric.PRESSURE to "Luftdruck",
                DetailMetric.UV to "UV-Index",
                DetailMetric.NONE to "Keine",
            ),
            precipitation = TestPrecipitationStrings.DE,
            a11yRoot = "Wetter-Widget. %1\$s",
            a11yTime = "Uhrzeit %1\$s",
            a11yDate = "Datum %1\$s",
            a11yWeather = "%1\$s, %2\$s, %3\$s",
            a11yDegrees = "%1\$d Grad",
            a11yForecast = "Vorhersage %1\$s: Höchstwert %2\$s, Tiefstwert %3\$s, %4\$s",
            a11yDetail = "%1\$s %2\$s",
            a11yDetails = "Wetterdetails: %1\$s",
            a11yStale = "Wetterdaten sind veraltet",
            a11yNoForecast = "Keine Vorhersagedaten",
            tapClock = "Wecker öffnen",
            tapDate = "Kalender öffnen",
            tapBreezy = "Breezy Weather öffnen",
            tapMap = "Wetterkarte öffnen",
            tapBreezyMissing = "Breezy Weather ist nicht installiert",
        )
    } else {
        WidgetStrings(
            today = "Today",
            stale = "stale",
            noData = "No data",
            noWeatherData = "No weather data",
            directions = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW"),
            conditions = Condition.entries.associateWith { it.name.lowercase().replace('_', ' ') },
            metricLabels = DetailMetric.entries.associateWith { it.key },
            precipitation = TestPrecipitationStrings.EN,
            a11yRoot = "Weather widget. %1\$s",
            a11yTime = "Time %1\$s",
            a11yDate = "Date %1\$s",
            a11yWeather = "%1\$s, %2\$s, %3\$s",
            a11yDegrees = "%1\$d degrees",
            a11yForecast = "Forecast %1\$s: high %2\$s, low %3\$s, %4\$s",
            a11yDetail = "%1\$s %2\$s",
            a11yDetails = "Weather details: %1\$s",
            a11yStale = "Weather data is stale",
            a11yNoForecast = "No forecast data",
            tapClock = "Open alarm clock",
            tapDate = "Open calendar",
            tapBreezy = "Open Breezy Weather",
            tapMap = "Open weather map",
            tapBreezyMissing = "Breezy Weather is not installed",
        )
    }

    @Test
    fun `renderer draws exact size bitmap with integer text and nearest icons`() {
        val state = state().copy(nowMillis = 1_800_000_000_000L)
        // 2027-01-15 08:00 UTC is 09:00 in Berlin; use a fixed date in 2027 so forecasts are visible.
        val now = java.time.Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val render = WidgetBitmapRenderer.render(
            context = context,
            state = state.copy(
                nowMillis = now,
                snapshot = freshSnapshot().copy(
                    daily = listOf(
                        Daily("2026-12-15", 5.0, -1.0, Condition.CLOUDY),
                        Daily("2026-12-16", 6.0, -1.0, Condition.RAIN),
                        Daily("2026-12-17", 4.0, -2.0, Condition.SNOW),
                        Daily("2026-12-18", 3.0, 0.0, Condition.CLEAR),
                        Daily("2026-12-19", 1.0, -3.0, Condition.FOG),
                        Daily("2026-12-20", 2.0, -2.0, Condition.PARTLY_CLOUDY),
                    ),
                ),
                is24Hour = true,
            ),
            widthPx = 864,
            heightPx = 420,
            density = 2.75f,
        )

        assertEquals(864, render.bitmap.width)
        assertEquals(420, render.bitmap.height)
        assertEquals("11:05", render.clockText)
        assertEquals("Thu, Dec 17", render.dateText)
        assertEquals("Berlin 4°", render.placeTempText)
        assertEquals(listOf("1°", "77%", "SW 19", "2%", "1013"), render.detailTexts)
        assertEquals(listOf("Today", "Fri", "Sat", "Sun", "--"), render.forecastLabels)
        assertTrue(render.contentDescription.contains("Berlin, 4 degrees, rain"))
        assertTrue(render.contentDescription.contains("Time 11:05"))
        assertTrue(render.contentDescription.contains("Date Thu, Dec 17"))
        assertEquals(
            "Forecast Friday: high 3 degrees, low 0 degrees, clear",
            render.tapDescriptions.forecast[1].substringBefore(". Open "),
        )
        assertEquals(24, render.plan.detailSlots.firstNotNullOf { it.text }.textPx)
        assertEquals(24, render.plan.detailSlots.firstNotNullOf { it.icon }.size)

        // Clock area is text only: with antialiasing disabled every pixel is
        // transparent, pure white or the opaque black contrast shadow.
        val clock = render.plan.clock
        val iconLeft = render.plan.currentIcon!!.x
        var nonTransparent = 0
        for (y in render.plan.row1.top until render.plan.row1.bottom) {
            for (x in 0 until iconLeft) {
                val pixel = render.bitmap.getPixel(x, y)
                if (pixel != 0) {
                    nonTransparent++
                    assertTrue(
                        "unexpected clock pixel 0x${Integer.toHexString(pixel)} at ($x,$y)",
                        pixel == 0xFFFFFFFF.toInt() || pixel == 0xFF000000.toInt(),
                    )
                }
            }
        }
        assertTrue("clock text was not drawn", nonTransparent > 0)
        assertTrue(clock.width > 0)

        // Icon pixels are exact nearest-neighbour copies of the 16x16 source.
        val iconPlacement = render.plan.currentIcon!!
        val iconBytes = IconPackStore(context).readActiveFile(
            WeatherIcons.currentFile(Condition.RAIN, isDay = false),
        )!!
        val sourceBitmap = android.graphics.BitmapFactory.decodeByteArray(
            iconBytes,
            0,
            iconBytes.size,
        )
        assertEquals(16, sourceBitmap.width)
        assertEquals(16, sourceBitmap.height)
        var shadowPixels = 0
        for (dy in 0 until iconPlacement.size) {
            for (dx in 0 until iconPlacement.size) {
                val srcX = dx / iconPlacement.scale
                val srcY = dy / iconPlacement.scale
                val expected = sourceBitmap.getPixel(srcX, srcY)
                val actual = render.bitmap.getPixel(
                    iconPlacement.x + dx,
                    iconPlacement.y + dy,
                )
                if (((expected ushr 24) and 0xFF) != 0) {
                    assertEquals("icon pixel ($dx,$dy)", expected, actual)
                    if (actual == 0xFF000000.toInt()) shadowPixels++
                } else {
                    assertTrue(
                        "transparent icon pixel ($dx,$dy) is clean or own shadow, was ${Integer.toHexString(actual)}",
                        actual == 0 || actual == 0xFF000000.toInt(),
                    )
                    if (actual == 0xFF000000.toInt()) shadowPixels++
                }
            }
        }
        // The icon's one-cell hard shadow is actually drawn under the icon.
        assertTrue("icon shadow pixels", shadowPixels > 0)
    }

    @Test
    fun `remote views inflate layout with bitmap and transparent tap zones`() {
        val now = java.time.Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val state = state().copy(nowMillis = now)
        val render = WidgetBitmapRenderer.render(context, state, 864, 420, 2.75f)
        val views = BitweatherWidgetProvider().buildRemoteViews(context, state, render, now)
        assertEquals(R.layout.widget_bitweather, views.layoutId)
        val parent = FrameLayout(context)
        @Suppress("DEPRECATION")
        val view = views.apply(context, parent)
        assertNotNull(view)
        val image = view.findViewById<ImageView>(R.id.widget_bitmap)
        assertNotNull(image)
        val drawable = image.drawable as? android.graphics.drawable.BitmapDrawable
        assertNotNull("expected bitmap drawable", drawable)
        assertEquals(864, drawable!!.bitmap.width)
        assertEquals(420, drawable.bitmap.height)
        assertNotNull(view.findViewById<View>(R.id.tap_clock_d))
        assertNotNull(view.findViewById<View>(R.id.tap_date_d))
        assertNotNull(view.findViewById<View>(R.id.tap_weather_place_d))
        assertNotNull(view.findViewById<View>(R.id.tap_forecast_d0))
        assertNotNull(view.findViewById<View>(R.id.tap_forecast_d4))
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.tap_layer_detail).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.tap_layer_nodetail).visibility)
        assertTrue(view.findViewById<View>(R.id.tap_clock_d).isClickable)
        assertTrue(view.findViewById<View>(R.id.tap_forecast_d2).isClickable)
    }

    @Test
    fun `remote views hide detail tap layer when detail row is disabled`() {
        val now = java.time.Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val state = state(detailEnabled = false).copy(nowMillis = now)
        val render = WidgetBitmapRenderer.render(context, state, 864, 420, 2.75f)
        val views = BitweatherWidgetProvider().buildRemoteViews(context, state, render, now)
        val parent = FrameLayout(context)
        @Suppress("DEPRECATION")
        val view = views.apply(context, parent)
        assertEquals(View.GONE, view.findViewById<View>(R.id.tap_layer_detail).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.tap_layer_nodetail).visibility)
        assertNotNull(view.findViewById<View>(R.id.tap_forecast_n4))
    }

    @Test
    fun `german render labels date today stale and directions`() {
        val now = java.time.Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val render = WidgetBitmapRenderer.render(
            context,
            state(german = true, stale = true).copy(nowMillis = now),
            864,
            420,
            2.75f,
        )
        assertEquals("Do., 17. Dez.", render.dateText)
        assertEquals(listOf("Heute", "Fr.", "Sa.", "So.", "Mo."), render.forecastLabels)
        assertTrue(render.contentDescription.contains("veraltet"))
        assertTrue(render.contentDescription.contains("Berlin, 4 Grad, Regen"))
        assertTrue(render.contentDescription.contains("Vorhersage Freitag: Höchstwert 3 Grad"))
        assertEquals("SW 19", render.detailTexts[2])
    }

    @Test
    fun `no data still renders clock date placeholders without clipping`() {
        val now = java.time.Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val render = WidgetBitmapRenderer.render(
            context,
            state(snapshot = null).copy(nowMillis = now),
            864,
            420,
            2.75f,
        )
        assertEquals("11:05", render.clockText)
        assertEquals("No data", render.placeTempText)
        assertEquals(listOf("--", "--", "--", "--", "--"), render.forecastLabels)
        assertTrue(render.contentDescription.contains("No weather data"))
        assertEquals("No forecast data. Open weather map", render.tapDescriptions.forecast[0])
        assertEquals(864, render.bitmap.width)
        assertEquals(420, render.bitmap.height)
    }

    @Test
    fun `clock ticker knows the next minute boundary and cancels without widgets`() {
        assertEquals(60_000L, WidgetClockTicker.millisToNextMinute(0L))
        assertEquals(59_999L, WidgetClockTicker.millisToNextMinute(60_001L))
        assertEquals(1L, WidgetClockTicker.millisToNextMinute(59_999L))

        val power = context.getSystemService(android.os.PowerManager::class.java)
        val shadowPower = org.robolectric.Shadows.shadowOf(power)
        val alarmManager = context.getSystemService(android.app.AlarmManager::class.java)
        val shadowAlarm = org.robolectric.Shadows.shadowOf(alarmManager)
        shadowPower.setIsInteractive(true)
        assertTrue(WidgetClockTicker.isInteractive(context))
        shadowPower.setIsInteractive(false)
        assertFalse(WidgetClockTicker.isInteractive(context))
        // No widgets are bound in this test, so scheduling cancels everything.
        WidgetClockTicker.scheduleNextTick(context)
        assertTrue(shadowAlarm.scheduledAlarms.isEmpty())
    }
}
