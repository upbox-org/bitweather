// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.widget.Button
import android.widget.EditText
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
            manualLat = 52.52
            manualLon = 13.41
        }
    }

    @Test
    fun `config activity shows existing debug screen plus unit and opacity controls`() {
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

        assertTrue(activity.findViewById<RadioButton>(R.id.unit_fahrenheit).isChecked)
        assertEquals(70, activity.findViewById<SeekBar>(R.id.opacity_seek).progress)
        assertEquals("70%", activity.findViewById<TextView>(R.id.opacity_value).text.toString())
        assertEquals(SourceMode.BREEZY_ONLY, settings.mode)

        activity.findViewById<RadioButton>(R.id.unit_celsius).performClick()
        assertEquals(TemperatureUnit.CELSIUS, settings.temperatureUnit)

        val lat = activity.findViewById<EditText>(R.id.manual_lat)
        val lon = activity.findViewById<EditText>(R.id.manual_lon)
        lat.setText("48.1372")
        lon.setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)
        controller.pause().stop().destroy()
    }
}
