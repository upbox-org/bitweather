// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsScreenTest {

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
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
    }

    @Test
    fun `coordinate fields have visible labels and no repeated hints`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.place_coordinates_panel).visibility)
        activity.findViewById<Button>(R.id.place_coordinates_toggle).performClick()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.place_coordinates_panel).visibility)

        val name = activity.findViewById<EditText>(R.id.manual_name)
        val lat = activity.findViewById<EditText>(R.id.manual_lat)
        val lon = activity.findViewById<EditText>(R.id.manual_lon)
        val nameLabel = activity.findViewById<TextView>(R.id.manual_name_label)
        val latLabel = activity.findViewById<TextView>(R.id.manual_lat_label)
        val lonLabel = activity.findViewById<TextView>(R.id.manual_lon_label)

        assertEquals("Name of the place", nameLabel.text.toString())
        assertEquals("Latitude", latLabel.text.toString())
        assertEquals("Longitude", lonLabel.text.toString())
        assertEquals(name.id, nameLabel.labelFor)
        assertEquals(lat.id, latLabel.labelFor)
        assertEquals(lon.id, lonLabel.labelFor)
        assertNull(name.hint)
        assertNull(lat.hint)
        assertNull(lon.hint)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `German coordinate labels are visible`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.place_coordinates_toggle).performClick()
        assertEquals("Name des Ortes", activity.findViewById<TextView>(R.id.manual_name_label).text.toString())
        assertEquals("Breitengrad", activity.findViewById<TextView>(R.id.manual_lat_label).text.toString())
        assertEquals("Längengrad", activity.findViewById<TextView>(R.id.manual_lon_label).text.toString())
        controller.pause().stop().destroy()
    }

    @Test
    fun `settings without effect are greyed out until their row is on`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val detail = activity.findViewById<Switch>(R.id.widget_detail_switch)
        val forecast = activity.findViewById<Switch>(R.id.widget_forecast_row_switch)
        val date = activity.findViewById<Switch>(R.id.widget_date_row_switch)
        val clock = activity.findViewById<Switch>(R.id.widget_clock_row_switch)
        val slotSpinners = listOf(
            R.id.widget_slot_1,
            R.id.widget_slot_2,
            R.id.widget_slot_3,
            R.id.widget_slot_4,
            R.id.widget_slot_5,
        ).map { activity.findViewById<Spinner>(it) }
        val slotLabels = listOf(
            R.id.widget_slot_label_1,
            R.id.widget_slot_label_2,
            R.id.widget_slot_label_3,
            R.id.widget_slot_label_4,
            R.id.widget_slot_label_5,
        ).map { activity.findViewById<TextView>(it) }
        val days = activity.findViewById<Spinner>(R.id.widget_forecast_days_spinner)
        val daysLabel = activity.findViewById<TextView>(R.id.widget_forecast_days_label)
        val dateFormat = activity.findViewById<Spinner>(R.id.widget_date_format_spinner)
        val dateFormatLabel = activity.findViewById<TextView>(R.id.widget_date_format_label)
        val timeFormat = activity.findViewById<Spinner>(R.id.widget_time_format_spinner)
        val timeFormatLabel = activity.findViewById<TextView>(R.id.widget_time_format_label)

        detail.performClick()
        slotSpinners.forEach { assertFalse("slot spinner enabled while detail off", it.isEnabled) }
        slotLabels.forEach {
            assertFalse("slot label enabled while detail off", it.isEnabled)
            assertTrue("slot label not greyed", it.alpha < 0.5f)
        }
        assertTrue("forecast days stays enabled", days.isEnabled)

        forecast.performClick()
        assertFalse(days.isEnabled)
        assertFalse(daysLabel.isEnabled)
        assertTrue(days.alpha < 0.5f)

        date.performClick()
        assertFalse(dateFormat.isEnabled)
        assertFalse(dateFormatLabel.isEnabled)
        assertTrue(timeFormat.isEnabled)

        clock.performClick()
        assertFalse(timeFormat.isEnabled)
        assertFalse(timeFormatLabel.isEnabled)
        assertTrue(timeFormat.alpha < 0.5f)

        detail.performClick()
        forecast.performClick()
        date.performClick()
        clock.performClick()
        slotSpinners.forEach { assertTrue(it.isEnabled) }
        slotLabels.forEach { assertTrue(it.isEnabled); assertEquals(1f, it.alpha) }
        assertTrue(days.isEnabled)
        assertTrue(dateFormat.isEnabled)
        assertTrue(timeFormat.isEnabled)
        controller.pause().stop().destroy()
    }

    @Test
    fun `font and icon pack samples are drawn at comparable integer steps`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val fontGroup = activity.findViewById<RadioGroup>(R.id.font_group)
        assertEquals(9, fontGroup.childCount)
        val sampleHeights = (0 until fontGroup.childCount).map { index ->
            val radio = fontGroup.getChildAt(index) as RadioButton
            val sample = radio.compoundDrawablesRelative[2]
            assertNotNull("missing font sample for ${radio.text}", sample)
            sample.intrinsicHeight
        }
        val fontNames = (0 until fontGroup.childCount).map {
            (fontGroup.getChildAt(it) as RadioButton).text.toString()
        }
        assertEquals(
            listOf(
                "Press Start 2P", "Micro 5", "Jersey 15", "Pixeloid Sans", "ProggyClean",
                "Monocraft", "Scientifica", "Tiny5", "Ark Pixel 10",
            ),
            fontNames,
        )
        assertTrue(
            "font samples differ too much in height: $sampleHeights",
            sampleHeights.maxOrNull()!! - sampleHeights.minOrNull()!! <= 5,
        )

        val packGroup = activity.findViewById<RadioGroup>(R.id.icon_pack_group)
        assertEquals(4, packGroup.childCount)
        val samples = (0 until packGroup.childCount).map { index ->
            val radio = packGroup.getChildAt(index) as RadioButton
            assertNotNull("missing icon pack sample for ${radio.text}", radio.compoundDrawablesRelative[2])
            radio.compoundDrawablesRelative[2]
        }
        assertTrue(
            "dark pack needs the extra light plate width",
            samples[2].intrinsicWidth > samples[0].intrinsicWidth,
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `stored own colour shows its value and the input field only for own colour`() {
        SharedPrefsWeatherSettings(context).widgetTextColor = 0xFF123ABC.toInt()
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val preset = activity.findViewById<Spinner>(R.id.widget_text_color_preset)
        val panel = activity.findViewById<View>(R.id.widget_text_color_custom_panel)
        assertEquals(6, preset.selectedItemPosition)
        assertEquals("Own colour (#123ABC)", preset.adapter.getItem(6).toString())
        assertEquals(View.VISIBLE, panel.visibility)
        assertEquals(
            "#123ABC",
            activity.findViewById<EditText>(R.id.widget_text_color_hex).text.toString(),
        )
        preset.setSelection(0)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, panel.visibility)
        assertEquals("Own colour...", preset.adapter.getItem(6).toString())
        controller.pause().stop().destroy()
    }
}
