// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.WindUnit
import org.upbox.weatherwidget.data.WidgetColor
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
        assertEquals(
            "Slot 5, only if there is room",
            activity.findViewById<TextView>(R.id.widget_slot_label_5).text.toString(),
        )

        switch.isChecked = false
        assertFalse(settings.widgetDetailEnabled)

        slot1.setSelection(DetailMetric.entries.indexOf(DetailMetric.UV))
        assertEquals(DetailMetric.UV, settings.widgetSlot(0))

        activity.findViewById<RadioButton>(R.id.widget_wind_beaufort).performClick()
        assertEquals(WindUnit.BEAUFORT, settings.widgetWindUnit)

        activity.findViewById<RadioButton>(R.id.widget_text_size_large).performClick()
        assertEquals(WidgetTextSize.LARGE, settings.widgetTextSize)

        // Text colour defaults and presets; the hex field only shows for own colour.
        assertEquals(WidgetColor.WHITE, settings.widgetTextColor)
        val colorPreset = activity.findViewById<Spinner>(R.id.widget_text_color_preset)
        assertEquals(7, colorPreset.adapter.count)
        val presetLabels = (0 until colorPreset.adapter.count).map { colorPreset.adapter.getItem(it).toString() }
        assertEquals(
            listOf("White", "Black", "Amber", "Green", "Cyan", "Pink", "Own colour..."),
            presetLabels,
        )
        assertEquals(0, colorPreset.selectedItemPosition)
        val customPanel = activity.findViewById<View>(R.id.widget_text_color_custom_panel)
        assertEquals(View.GONE, customPanel.visibility)
        val hex = activity.findViewById<EditText>(R.id.widget_text_color_hex)
        assertEquals("#FFFFFF", hex.text.toString())
        val colorStatus = activity.findViewById<TextView>(R.id.widget_text_color_status)
        assertEquals(View.GONE, colorStatus.visibility)
        colorPreset.setSelection(1)
        assertEquals(WidgetColor.BLACK, settings.widgetTextColor)
        assertEquals("#000000", hex.text.toString())
        assertEquals(View.GONE, customPanel.visibility)
        colorPreset.setSelection(3)
        assertEquals(0xFF4ADE80.toInt(), settings.widgetTextColor)
        colorPreset.setSelection(4)
        assertEquals(0xFF22D3EE.toInt(), settings.widgetTextColor)
        colorPreset.setSelection(5)
        assertEquals(0xFFF472B6.toInt(), settings.widgetTextColor)
        colorPreset.setSelection(2)
        assertEquals(0xFFFFD166.toInt(), settings.widgetTextColor)
        assertEquals(View.GONE, customPanel.visibility)

        // Choosing own colour shows the field; invalid input keeps the old colour.
        colorPreset.setSelection(6)
        assertEquals(View.VISIBLE, customPanel.visibility)
        assertEquals(0xFFFFD166.toInt(), settings.widgetTextColor)
        hex.setText("not-a-colour")
        activity.findViewById<Button>(R.id.widget_text_color_apply).performClick()
        assertEquals(0xFFFFD166.toInt(), settings.widgetTextColor)
        assertEquals(View.VISIBLE, colorStatus.visibility)
        assertTrue(colorStatus.text.toString().contains("Invalid hex colour"))
        hex.setText("#123ABC")
        activity.findViewById<Button>(R.id.widget_text_color_apply).performClick()
        assertEquals(0xFF123ABC.toInt(), settings.widgetTextColor)
        assertEquals(6, colorPreset.selectedItemPosition)
        assertEquals("Own colour (#123ABC)", colorPreset.adapter.getItem(6).toString())
        assertEquals(View.GONE, colorStatus.visibility)
        assertEquals(View.VISIBLE, customPanel.visibility)

        // Selecting a preset again hides the own-colour field.
        colorPreset.setSelection(0)
        assertEquals(WidgetColor.WHITE, settings.widgetTextColor)
        assertEquals(View.GONE, customPanel.visibility)
        assertEquals("Own colour...", colorPreset.adapter.getItem(6).toString())
        // Leave a custom colour for the later control assertions.
        colorPreset.setSelection(6)
        hex.setText("#123ABC")
        activity.findViewById<Button>(R.id.widget_text_color_apply).performClick()
        assertEquals(View.VISIBLE, customPanel.visibility)

        // Icon colour and outline controls persist.
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_icon_color_original).isChecked)
        activity.findViewById<RadioButton>(R.id.widget_icon_color_text).performClick()
        assertEquals(IconColorMode.TEXT, settings.widgetIconColorMode)
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_outline_outline).isChecked)
        activity.findViewById<RadioButton>(R.id.widget_outline_outline).performClick()
        assertEquals(OutlineMode.OUTLINE, settings.widgetOutlineMode)
        activity.findViewById<RadioButton>(R.id.widget_outline_off).performClick()
        assertEquals(OutlineMode.OFF, settings.widgetOutlineMode)

        val display = settings.widgetDisplaySettings()
        assertEquals(0xFF123ABC.toInt(), display.textColor)
        assertEquals(IconColorMode.TEXT, display.iconColorMode)
        assertEquals(OutlineMode.OFF, display.outlineMode)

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
            "Aussehen",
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
            "Platz 5, nur wenn genug Platz ist",
            activity.findViewById<TextView>(R.id.widget_slot_label_5).text.toString(),
        )
        assertEquals(
            "Kompakt",
            activity.findViewById<RadioButton>(R.id.widget_text_size_compact).text.toString(),
        )
        assertEquals(
            "Groß",
            activity.findViewById<RadioButton>(R.id.widget_text_size_large).text.toString(),
        )
        assertEquals(
            "Textfarbe",
            activity.findViewById<TextView>(R.id.widget_text_color_label).text.toString(),
        )
        val colorPreset = activity.findViewById<Spinner>(R.id.widget_text_color_preset)
        assertEquals(
            "Eigene Farbe...",
            colorPreset.adapter.getItem(6).toString(),
        )
        assertEquals(
            "Originalfarben des Pakets",
            activity.findViewById<RadioButton>(R.id.widget_icon_color_original).text.toString(),
        )
        assertEquals(
            "Wie Text",
            activity.findViewById<RadioButton>(R.id.widget_icon_color_text).text.toString(),
        )
        assertEquals(
            "Keiner",
            activity.findViewById<RadioButton>(R.id.widget_outline_off).text.toString(),
        )
        assertEquals(
            "Schatten",
            activity.findViewById<RadioButton>(R.id.widget_outline_shadow).text.toString(),
        )
        assertEquals(
            "Umriss",
            activity.findViewById<RadioButton>(R.id.widget_outline_outline).text.toString(),
        )
        val packGroup = activity.findViewById<RadioGroup>(R.id.icon_pack_group)
        val packLabels = (0 until packGroup.childCount)
            .map { (packGroup.getChildAt(it) as RadioButton).text.toString() }
        assertEquals(
            listOf("Farbig", "Hell, einfarbig", "Dunkel, einfarbig", "Pixelsymbole nach Syed Sarib"),
            packLabels,
        )
        controller.pause().stop().destroy()
    }
}
