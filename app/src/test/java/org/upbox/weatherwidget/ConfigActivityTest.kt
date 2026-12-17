// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConfigActivityTest {

    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.BREEZY_ONLY
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
        }
    }

    @Test
    fun `config activity shows debug screen, place search and advanced fields`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.temperatureUnit = TemperatureUnit.FAHRENHEIT
        settings.opacityPercent = 70

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity.findViewById<TextView>(R.id.active_source))
        assertNotNull(activity.findViewById<TextView>(R.id.updated_at))
        assertNotNull(activity.findViewById<TextView>(R.id.last_error))
        assertNotNull(activity.findViewById<TextView>(R.id.raw_values))
        assertNotNull(activity.findViewById<Button>(R.id.refresh_now_button))
        assertNotNull(activity.findViewById<Button>(R.id.grant_breezy_button))
        assertNotNull(activity.findViewById<EditText>(R.id.place_search_input))
        assertNotNull(activity.findViewById<Button>(R.id.place_search_button))
        assertNotNull(activity.findViewById<LinearLayout>(R.id.place_search_results))
        assertNotNull(activity.findViewById<EditText>(R.id.manual_name))

        assertTrue(activity.findViewById<RadioButton>(R.id.unit_fahrenheit).isChecked)
        assertEquals(70, activity.findViewById<SeekBar>(R.id.opacity_seek).progress)
        assertEquals("70%", activity.findViewById<TextView>(R.id.opacity_value).text.toString())
        assertEquals(SourceMode.BREEZY_ONLY, settings.mode)
        assertEquals("Berlin", activity.findViewById<EditText>(R.id.manual_name).text.toString())

        activity.findViewById<RadioButton>(R.id.unit_celsius).performClick()
        assertEquals(TemperatureUnit.CELSIUS, settings.temperatureUnit)

        val name = activity.findViewById<EditText>(R.id.manual_name)
        val lat = activity.findViewById<EditText>(R.id.manual_lat)
        val lon = activity.findViewById<EditText>(R.id.manual_lon)
        name.setText("München")
        lat.setText("48.1372")
        lon.setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertEquals("München", settings.manualName)
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)
        assertEquals(null, settings.manualAdminArea)
        assertEquals(null, settings.manualCountry)
        controller.pause().stop().destroy()
    }

    @Test
    fun `advanced save with empty display name falls back to coordinates`() {
        val settings = SharedPrefsWeatherSettings(context)
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<EditText>(R.id.manual_name).setText("")
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertEquals("", settings.manualName)
        assertEquals("48.14, 11.58", activity.findViewById<TextView>(R.id.current_place).text.toString())
        controller.pause().stop().destroy()
    }
}
