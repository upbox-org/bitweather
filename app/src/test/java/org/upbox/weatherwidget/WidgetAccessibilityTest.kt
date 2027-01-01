// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.WindUnit
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * The widget scene is one bitmap, so TalkBack depends entirely on the
 * contentDescription of the root and of every transparent tap zone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetAccessibilityTest {

    private val tapZoneIds = listOf(
        R.id.tap_clock_d,
        R.id.tap_weather_top_d,
        R.id.tap_date_d,
        R.id.tap_weather_place_d,
        R.id.tap_detail_d,
        R.id.tap_forecast_d0,
        R.id.tap_forecast_d1,
        R.id.tap_forecast_d2,
        R.id.tap_forecast_d3,
        R.id.tap_forecast_d4,
        R.id.tap_clock_n,
        R.id.tap_weather_top_n,
        R.id.tap_date_n,
        R.id.tap_weather_place_n,
        R.id.tap_forecast_n0,
        R.id.tap_forecast_n1,
        R.id.tap_forecast_n2,
        R.id.tap_forecast_n3,
        R.id.tap_forecast_n4,
    )

    private fun snapshot(): WeatherSnapshot {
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

    private fun assertAllTapZonesDescribed(
        context: Context,
        detailEnabled: Boolean,
        tapTarget: WeatherTapTarget = WeatherTapTarget.OPEN_METEO_MAP,
    ): Map<Int, String> {
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        val now = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val state = WidgetRenderState(
            snapshot = snapshot(),
            nowMillis = now,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = WidgetDisplaySettings(
                detailEnabled = detailEnabled,
                slots = WidgetDisplaySettings.defaults().slots,
                windUnit = WindUnit.KMH,
                textSize = WidgetTextSize.STANDARD,
            ),
            font = FontCatalog.load(context).resolve(null),
            strings = WidgetStringsFactory.fromContext(context),
            locale = locale,
            zoneId = ZoneId.of("Europe/Berlin"),
            is24Hour = true,
            stale = false,
            tapTarget = tapTarget,
        )
        val render = WidgetBitmapRenderer.render(context, state, 864, 420, 2.75f)
        val views = BitweatherWidgetProvider().buildRemoteViews(context, state, render, now)
        val parent = FrameLayout(context)
        @Suppress("DEPRECATION")
        val root = views.apply(context, parent)
        assertNotNull(root)

        val rootDescription = root.findViewById<View>(R.id.widget_root).contentDescription
            ?.toString()
            .orEmpty()
        assertTrue("widget root description is empty", rootDescription.isNotBlank())
        val bitmapDescription = root.findViewById<View>(R.id.widget_bitmap).contentDescription
            ?.toString()
            .orEmpty()
        assertTrue("widget bitmap description is empty", bitmapDescription.isNotBlank())

        val descriptions = LinkedHashMap<Int, String>()
        for (id in tapZoneIds) {
            val view = root.findViewById<View>(id)
            assertNotNull("missing tap zone $id", view)
            val description = view.contentDescription?.toString().orEmpty()
            assertTrue(
                "tap zone ${context.resources.getResourceEntryName(id)} has no description " +
                    "(detailEnabled=$detailEnabled, locale=$locale)",
                description.isNotBlank(),
            )
            descriptions[id] = description
        }
        return descriptions
    }

    @Test
    fun `every English tap zone has a localized plain-text description`() {
        val context = RuntimeEnvironment.getApplication()
        for (detailEnabled in listOf(true, false)) {
            val descriptions = assertAllTapZonesDescribed(context, detailEnabled)
            assertTrue(descriptions.getValue(R.id.tap_clock_d).contains("Time 11:05"))
            assertTrue(descriptions.getValue(R.id.tap_clock_d).contains("Open alarm clock"))
            assertTrue(descriptions.getValue(R.id.tap_date_d).contains("Date Thu, Dec 17"))
            assertTrue(descriptions.getValue(R.id.tap_date_d).contains("Open calendar"))
            assertEquals(
                "Berlin, 4 degrees, rain. Open weather map",
                descriptions.getValue(R.id.tap_weather_place_d),
            )
            assertTrue(descriptions.getValue(R.id.tap_weather_top_d).contains("Berlin, 4 degrees, rain"))
            assertTrue(descriptions.getValue(R.id.tap_detail_d).contains("Weather details:"))
            assertTrue(descriptions.getValue(R.id.tap_detail_d).endsWith("Open weather map"))
            assertEquals(
                "Forecast Today: high 4 degrees, low -2 degrees, snow. Open weather map",
                descriptions.getValue(R.id.tap_forecast_d0),
            )
            assertEquals(
                "Forecast Friday: high 3 degrees, low 0 degrees, clear. Open weather map",
                descriptions.getValue(R.id.tap_forecast_d1),
            )
        }
    }

    @Test
    fun `Breezy target descriptions name Breezy Weather in both languages`() {
        val context = RuntimeEnvironment.getApplication()
        val english = assertAllTapZonesDescribed(context, true, WeatherTapTarget.BREEZY)
        assertTrue(english.getValue(R.id.tap_weather_place_d).endsWith("Open Breezy Weather"))
        assertTrue(english.getValue(R.id.tap_detail_d).endsWith("Open Breezy Weather"))
        assertTrue(english.getValue(R.id.tap_forecast_d0).endsWith("Open Breezy Weather"))
    }

    /** "Breezy Weather only" without Breezy: a tap shows only this sentence, no map. */
    private fun assertBreezyMissingIsSpoken(sentence: String) {
        val context = RuntimeEnvironment.getApplication()
        SharedPrefsWeatherSettings(context).mode = SourceMode.BREEZY_ONLY
        val tap = WidgetTapResolver.resolve(context, WidgetTapAction.DETAIL, -1, null)
        assertEquals(sentence, context.getString((tap as WidgetTapDecision.Toast).messageRes))

        val descriptions = assertAllTapZonesDescribed(
            context,
            detailEnabled = true,
            tapTarget = WeatherTapPolicy.target(context, snapshot()),
        )
        for (id in tapZoneIds) {
            val name = context.resources.getResourceEntryName(id)
            if (name.startsWith("tap_clock") || name.startsWith("tap_date")) continue
            val spoken = descriptions.getValue(id)
            assertTrue("$name says: $spoken", spoken.endsWith(". $sentence"))
        }
    }

    @Test
    fun `missing Breezy Weather is spoken in English when it is the only source`() =
        assertBreezyMissingIsSpoken("Breezy Weather is not installed")

    @Test
    @Config(qualifiers = "de")
    fun `missing Breezy Weather is spoken in German when it is the only source`() =
        assertBreezyMissingIsSpoken("Breezy Weather ist nicht installiert")

    @Test
    @Config(qualifiers = "de")
    fun `every German tap zone has a localized plain-text description`() {
        val context = RuntimeEnvironment.getApplication()
        for (detailEnabled in listOf(true, false)) {
            val descriptions = assertAllTapZonesDescribed(context, detailEnabled)
            assertTrue(descriptions.getValue(R.id.tap_clock_d).contains("Uhrzeit 11:05"))
            assertTrue(descriptions.getValue(R.id.tap_clock_d).contains("Wecker öffnen"))
            assertTrue(descriptions.getValue(R.id.tap_date_d).contains("Datum"))
            assertTrue(descriptions.getValue(R.id.tap_date_d).contains("Kalender öffnen"))
            assertEquals(
                "Berlin, 4 Grad, Regen. Wetterkarte öffnen",
                descriptions.getValue(R.id.tap_weather_place_d),
            )
            assertTrue(descriptions.getValue(R.id.tap_weather_top_d).contains("Berlin, 4 Grad, Regen"))
            assertTrue(descriptions.getValue(R.id.tap_detail_d).contains("Wetterdetails:"))
            assertTrue(descriptions.getValue(R.id.tap_detail_d).endsWith("Wetterkarte öffnen"))
            assertEquals(
                "Vorhersage Heute: Höchstwert 4 Grad, Tiefstwert -2 Grad, Schnee. Wetterkarte öffnen",
                descriptions.getValue(R.id.tap_forecast_d0),
            )
            assertEquals(
                "Vorhersage Freitag: Höchstwert 3 Grad, Tiefstwert 0 Grad, klar. Wetterkarte öffnen",
                descriptions.getValue(R.id.tap_forecast_d1),
            )
        }
    }
}
