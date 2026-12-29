// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.ErrorPrivacy
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.NetworkException
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherCache
import org.upbox.weatherwidget.data.WeatherDataSource
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiagnosticsPrivacyTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.AUTO
            manualName = "Open sea"
            manualAdminArea = null
            manualCountry = null
            manualLat = -45.16
            manualLon = -135.68
            manualPlaceChosen = true
        }
    }

    private fun textOf(view: View): String = buildString {
        fun visit(node: View) {
            if (node is TextView) {
                append(node.text?.toString().orEmpty()).append('\n')
            }
            if (node is ViewGroup) {
                for (index in 0 until node.childCount) visit(node.getChildAt(index))
            }
        }
        visit(view)
    }

    @Test
    fun `diagnostics rounds coordinates and cuts query parameters everywhere`() {
        val lat = -45.16
        val lon = -135.68
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m"
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Open sea", lat, lon),
                current = Current(
                    tempC = 8.0,
                    condition = Condition.CLOUDY,
                    isDay = false,
                    humidity = 72.0,
                    pressureHpa = 1013.0,
                ),
                daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.CLOUDY)),
                updatedAt = 1_797_883_320_000L,
                source = WeatherSource.OPEN_METEO,
            ),
        )
        SharedPrefsWeatherSettings(context).lastError =
            "OPEN_METEO: Open-Meteo network error: Could not reach $url"

        val prefs = context.getSharedPreferences(
            SharedPrefsWeatherSettings.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val storedError = prefs.getString("last_error", null).orEmpty()
        assertFalse("stored error keeps query: $storedError", storedError.contains("?"))
        assertFalse("stored error keeps latitude: $storedError", storedError.contains("45.16"))
        assertFalse("stored error keeps longitude: $storedError", storedError.contains("135.68"))
        assertTrue(storedError.contains("https://api.open-meteo.com/v1/forecast"))

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.diagnostics_panel).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.diagnostics_privacy_note).visibility)
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.diagnostics_panel).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.diagnostics_privacy_note).visibility)
        assertEquals(
            "For bug reports. Coordinates are rounded, the name of the place is still in there.",
            activity.findViewById<TextView>(R.id.diagnostics_privacy_note).text.toString(),
        )

        val shown = textOf(activity.findViewById(R.id.diagnostics_panel))
        for (secret in listOf("-45.16", "-135.68", "45.16", "135.68")) {
            assertFalse("diagnostics panel exposes $secret:\n$shown", shown.contains(secret))
        }
        assertTrue("rounded latitude missing from raw JSON", shown.contains("\"lat\": -45.2"))
        assertTrue("rounded longitude missing from raw JSON", shown.contains("\"lon\": -135.7"))
        assertTrue(shown.contains("\"name\": \"Open sea\""))
        assertTrue("privacy note should say the name remains", shown.contains("Open sea"))
        val errorText = activity.findViewById<TextView>(R.id.last_error).text.toString()
        assertFalse(errorText.contains("?"))
        assertFalse(errorText.contains("45.16"))
        assertTrue(errorText.contains("https://api.open-meteo.com/v1/forecast"))

        val stored = FileWeatherCache.forContext(context).read()!!
        assertEquals(lat, stored.place.lat, 0.0)
        assertEquals(lon, stored.place.lon, 0.0)
        assertEquals(lat, SharedPrefsWeatherSettings(context).manualLat, 0.0)
        assertEquals(lon, SharedPrefsWeatherSettings(context).manualLon, 0.0)
        controller.pause().stop().destroy()
    }

    @Test
    fun `repository strips request query before storing last error`() {
        val settings = SharedPrefsWeatherSettings(context)
        val failing = object : WeatherDataSource {
            override val source: WeatherSource = WeatherSource.OPEN_METEO
            override fun fetch(place: Place?): WeatherSnapshot {
                throw NetworkException(
                    "Open-Meteo network error: could not read " +
                        "https://api.open-meteo.com/v1/forecast?latitude=-45.16&longitude=-135.68",
                )
            }
        }
        val cache = object : WeatherCache {
            override fun read(): WeatherSnapshot? = null
            override fun write(snapshot: WeatherSnapshot) = Unit
        }
        val repository = WeatherRepository(failing, failing, cache, settings)
        repository.refresh()
        val stored = settings.lastError.orEmpty()
        assertFalse(stored.contains("?"))
        assertFalse(stored.contains("45.16"))
        assertFalse(stored.contains("135.68"))
        assertTrue(stored.contains("https://api.open-meteo.com/v1/forecast"))
        val raw = context.getSharedPreferences(
            SharedPrefsWeatherSettings.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString("last_error", null).orEmpty()
        assertFalse(raw.contains("?"))
        assertEquals("plain text", ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress("plain text"))
        assertNull(ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(null))
    }
}
