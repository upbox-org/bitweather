// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.view.View
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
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
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.WindUnit
import org.upbox.weatherwidget.data.WidgetTextSize

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetConfigUiTest {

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
    }

    @Test
    fun `widget display settings exist with defaults and persist changes`() {
        val settings = SharedPrefsWeatherSettings(context)
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()

        val switch = activity.findViewById<Switch>(R.id.widget_detail_switch)
        assertNotNull(switch)
        assertTrue(switch.isChecked)
        assertEquals("Detail row", switch.text.toString())
        assertNotNull(activity.findViewById<RadioButton>(R.id.widget_wind_kmh))
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_wind_kmh).isChecked)
        assertNotNull(activity.findViewById<RadioButton>(R.id.widget_text_size_standard))
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_text_size_standard).isChecked)

        val slot1 = activity.findViewById<Spinner>(R.id.widget_slot_1)
        val slot5 = activity.findViewById<Spinner>(R.id.widget_slot_5)
        assertEquals(DetailMetric.entries.indexOf(DetailMetric.FEELS_LIKE), slot1.selectedItemPosition)
        assertEquals(DetailMetric.entries.indexOf(DetailMetric.PRESSURE), slot5.selectedItemPosition)
        assertEquals(7, slot1.adapter.count)
        assertEquals("Slot 1", activity.findViewById<TextView>(R.id.widget_slot_label_1).text.toString())
        assertEquals("Slot 5", activity.findViewById<TextView>(R.id.widget_slot_label_5).text.toString())

        switch.isChecked = false
        assertFalse(settings.widgetDetailEnabled)

        slot1.setSelection(DetailMetric.entries.indexOf(DetailMetric.UV))
        assertEquals(DetailMetric.UV, settings.widgetSlot(0))

        activity.findViewById<RadioButton>(R.id.widget_wind_beaufort).performClick()
        assertEquals(WindUnit.BEAUFORT, settings.widgetWindUnit)

        activity.findViewById<RadioButton>(R.id.widget_text_size_large).performClick()
        assertEquals(WidgetTextSize.LARGE, settings.widgetTextSize)

        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `german widget settings labels are localized`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(
            "Detailzeile",
            activity.findViewById<Switch>(R.id.widget_detail_switch).text.toString(),
        )
        assertEquals(
            "Widget-Anzeige",
            activity.findViewById<TextView>(R.id.widget_settings_section_label).text.toString(),
        )
        val slot1 = activity.findViewById<Spinner>(R.id.widget_slot_1)
        val labels = (0 until slot1.adapter.count).map { slot1.adapter.getItem(it).toString() }
        assertEquals(
            listOf(
                "Gefühlt",
                "Luftfeuchtigkeit",
                "Wind",
                "Niederschlag",
                "Luftdruck",
                "UV-Index",
                "Keine",
            ),
            labels,
        )
        assertEquals("Platz 1", activity.findViewById<TextView>(R.id.widget_slot_label_1).text.toString())
        assertEquals(
            "Kompakt",
            activity.findViewById<RadioButton>(R.id.widget_text_size_compact).text.toString(),
        )
        assertEquals(
            "Groß",
            activity.findViewById<RadioButton>(R.id.widget_text_size_large).text.toString(),
        )
        controller.pause().stop().destroy()
    }
}
