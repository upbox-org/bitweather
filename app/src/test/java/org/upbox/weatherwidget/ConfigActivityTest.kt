// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.view.View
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
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackInstallResult
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.PackTestSupport
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConfigActivityTest {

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

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity.findViewById<TextView>(R.id.active_source))
        assertNotNull(activity.findViewById<TextView>(R.id.updated_at))
        assertNotNull(activity.findViewById<TextView>(R.id.current_details))
        assertNotNull(activity.findViewById<TextView>(R.id.last_error))
        assertNotNull(activity.findViewById<TextView>(R.id.raw_values))
        assertNotNull(activity.findViewById<Button>(R.id.refresh_now_button))
        assertNotNull(activity.findViewById<Button>(R.id.grant_breezy_button))
        assertNotNull(activity.findViewById<EditText>(R.id.place_search_input))
        assertNotNull(activity.findViewById<Button>(R.id.place_search_button))
        assertNotNull(activity.findViewById<LinearLayout>(R.id.place_search_results))
        assertNotNull(activity.findViewById<EditText>(R.id.manual_name))
        val fontGroup = activity.findViewById<RadioGroup>(R.id.font_group)
        assertEquals(3, fontGroup.childCount)
        val fontOption = fontGroup.getChildAt(0) as RadioButton
        assertEquals("Press Start 2P", fontOption.text.toString())
        assertTrue(fontOption.isChecked)
        assertEquals("press-start-2p", fontOption.tag)
        assertNotNull("font sample missing", fontOption.compoundDrawablesRelative[2])
        assertNotNull(activity.findViewById<TextView>(R.id.icon_pack_status))
        assertEquals(View.GONE, activity.findViewById<TextView>(R.id.icon_pack_status).visibility)
        assertNotNull(activity.findViewById<TextView>(R.id.icon_pack_errors))
        assertEquals(View.GONE, activity.findViewById<TextView>(R.id.icon_pack_errors).visibility)
        assertNotNull(activity.findViewById<Button>(R.id.choose_icon_pack_button))
        val iconPackGroup = activity.findViewById<RadioGroup>(R.id.icon_pack_group)
        assertEquals(3, iconPackGroup.childCount)
        val monoOption = iconPackGroup.getChildAt(1) as RadioButton
        assertEquals("Light, one colour", monoOption.text.toString())
        assertNotNull("icon pack sample missing", monoOption.compoundDrawablesRelative[2])
        assertEquals("Colour", (iconPackGroup.getChildAt(0) as RadioButton).text.toString())
        assertEquals("Dark, one colour", (iconPackGroup.getChildAt(2) as RadioButton).text.toString())
        assertEquals("Slot 1", activity.findViewById<TextView>(R.id.widget_slot_label_1).text.toString())
        assertEquals(
            "Slot 5, only if there is room",
            activity.findViewById<TextView>(R.id.widget_slot_label_5).text.toString(),
        )
        assertEquals("Berlin", activity.findViewById<TextView>(R.id.current_place).text.toString())

        assertTrue(activity.findViewById<RadioButton>(R.id.unit_fahrenheit).isChecked)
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
    fun `debug screen shows extra current values and precipitation window`() {
        val daily = (15..19).map { day ->
            Daily("2026-12-$day", 6.0, -1.0, Condition.CLOUDY)
        }
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Berlin", 52.52, 13.41),
                current = Current(
                    tempC = 4.2,
                    condition = Condition.RAIN,
                    isDay = false,
                    feelsLikeC = 0.9,
                    humidity = 89.0,
                    windSpeedKmh = 10.8,
                    windDirDeg = 195.0,
                    pressureHpa = 1015.4,
                    uv = 0.0,
                ),
                daily = daily,
                updatedAt = 1_800_000_000_000L,
                source = WeatherSource.OPEN_METEO,
                precip = PrecipWindow(
                    probMax = 60,
                    startsAt = "2026-12-17T15:00:00+01:00",
                    endsAt = "2026-12-17T17:00:00+01:00",
                    ongoing = false,
                ),
            ),
        )

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val details = activity.findViewById<TextView>(R.id.current_details).text.toString()
        assertTrue(details.contains("feelsLike=0.9"))
        assertTrue(details.contains("humidity=89.0"))
        assertTrue(details.contains("windSpeed=10.8"))
        assertTrue(details.contains("windDir=195.0"))
        assertTrue(details.contains("pressure=1015.4"))
        assertTrue(details.contains("uv=0.0"))
        assertTrue(details.contains("probMax=60"))
        assertTrue(details.contains("ongoing=false"))
        val raw = activity.findViewById<TextView>(R.id.raw_values).text.toString()
        assertTrue(raw.contains("feelsLikeC"))
        assertTrue(raw.contains("precip"))
        controller.pause().stop().destroy()
    }

    @Test
    fun `icon pack setting lists built-ins installed pack and switches between them`() {
        val store = IconPackStore(context)
        val files = PackTestSupport.loadAssetPack(context)
        files["pack.json"] = PackTestSupport.packJson("Example Pack")
        assertTrue(store.install(files) is IconPackInstallResult.Success)

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val statusView = activity.findViewById<TextView>(R.id.icon_pack_status)
        assertEquals(View.VISIBLE, statusView.visibility)
        assertTrue(statusView.text.toString().contains("Installed pack: Example Pack"))
        assertTrue(statusView.text.toString().contains("upbox-org"))
        assertTrue(statusView.text.toString().contains("GPL-3.0-or-later"))
        val group = activity.findViewById<RadioGroup>(R.id.icon_pack_group)
        assertEquals(4, group.childCount)
        val labels = (0 until group.childCount)
            .map { (group.getChildAt(it) as RadioButton).text.toString() }
        assertEquals(
            listOf("Colour", "Light, one colour", "Dark, one colour", "Example Pack"),
            labels,
        )

        val mono = activity.findViewById<RadioButton>(R.id.icon_pack_mono)
        mono.performClick()
        assertEquals("mono", store.activeSelection())
        assertTrue(
            "installed pack details stay visible",
            activity.findViewById<TextView>(R.id.icon_pack_status).text.toString()
                .contains("Example Pack"),
        )

        val installed = activity.findViewById<RadioButton>(R.id.icon_pack_custom)
        installed.performClick()
        assertTrue(activity.findViewById<TextView>(R.id.icon_pack_status).text.toString().contains("Example Pack"))
        assertEquals("custom", store.activeSelection())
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
