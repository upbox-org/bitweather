// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlertDialog
import android.content.Context
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDatePattern
import org.upbox.weatherwidget.data.WidgetDisplaySettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetDateFormatSettingsTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val customIndex = WidgetDateFormat.entries.indexOf(WidgetDateFormat.CUSTOM)

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
    }

    private fun idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `custom date field appears with valid default example and saves while typing`() {
        val settings = SharedPrefsWeatherSettings(context)
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val spinner = activity.findViewById<Spinner>(R.id.widget_date_format_spinner)
        val panel = activity.findViewById<View>(R.id.widget_date_format_custom_panel)
        val input = activity.findViewById<EditText>(R.id.widget_date_format_custom_input)
        val example = activity.findViewById<TextView>(R.id.widget_date_format_custom_example)
        val hint = activity.findViewById<TextView>(R.id.widget_date_format_custom_hint)
        val error = activity.findViewById<TextView>(R.id.widget_date_format_custom_error)

        assertEquals(WidgetDateFormat.CUSTOM, WidgetDateFormat.entries.last())
        assertEquals(customIndex, spinner.adapter.count - 1)
        assertEquals("Custom", spinner.adapter.getItem(customIndex).toString())
        assertEquals(View.GONE, panel.visibility)
        assertTrue(hint.text.contains("d, dd, ddd, dddd"))
        assertTrue(hint.text.contains("yy, yyyy"))
        assertTrue(hint.text.contains("EEE, EEEE"))

        spinner.setSelection(customIndex)
        idle()
        assertEquals(WidgetDateFormat.CUSTOM, settings.widgetDateFormat)
        assertEquals(View.VISIBLE, panel.visibility)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, input.text.toString())
        assertEquals("Example: Mon., 21.12.2026", example.text.toString())
        assertEquals(View.GONE, error.visibility)

        input.setText("dd.mm.yy")
        idle()
        assertEquals("Example: 21.12.26", example.text.toString())
        assertEquals("dd.mm.yy", settings.widgetDateCustomPattern)
        assertEquals(View.GONE, error.visibility)

        // Invalid text keeps the last valid pattern and the preview example.
        input.setText("dd.mm.yy h")
        idle()
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals("Unknown value: h", error.text.toString())
        assertEquals("dd.mm.yy", settings.widgetDateCustomPattern)
        assertEquals("Example: 21.12.26", example.text.toString())

        input.setText("")
        idle()
        assertEquals("Enter a date format.", error.text.toString())
        assertEquals("dd.mm.yy", settings.widgetDateCustomPattern)

        input.setText("dd.mm.yy " + "x".repeat(30))
        idle()
        assertEquals("At most 30 characters.", error.text.toString())
        assertEquals("dd.mm.yy", settings.widgetDateCustomPattern)

        input.setText("dd 😀")
        idle()
        assertEquals("The pixel fonts cannot draw: 😀", error.text.toString())
        assertEquals("dd.mm.yy", settings.widgetDateCustomPattern)

        input.setText("'Tag' dd. mmmm yyyy")
        idle()
        assertEquals("Example: Tag 21. December 2026", example.text.toString())
        assertEquals("'Tag' dd. mmmm yyyy", settings.widgetDateCustomPattern)
        assertEquals(View.GONE, error.visibility)

        // Custom is greyed out together with the date row.
        activity.findViewById<Switch>(R.id.widget_date_row_switch).performClick()
        idle()
        assertFalse(input.isEnabled)
        assertFalse(panel.isEnabled)
        activity.findViewById<Switch>(R.id.widget_date_row_switch).performClick()
        idle()
        assertTrue(input.isEnabled)
        assertTrue(panel.isEnabled)
        controller.pause().stop().destroy()
    }

    @Test
    fun `custom choice survives restart and reset restores the default format`() {
        val settings = SharedPrefsWeatherSettings(context)
        val first = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val firstActivity = first.get()
        val spinner = firstActivity.findViewById<Spinner>(R.id.widget_date_format_spinner)
        spinner.setSelection(customIndex)
        idle()
        val input = firstActivity.findViewById<EditText>(R.id.widget_date_format_custom_input)
        input.setText("dddd, dd. mmmm yyyy")
        idle()
        assertEquals(WidgetDateFormat.CUSTOM, settings.widgetDateFormat)
        assertEquals("dddd, dd. mmmm yyyy", settings.widgetDateCustomPattern)
        first.pause().stop().destroy()

        val second = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val secondActivity = second.get()
        val secondSpinner = secondActivity.findViewById<Spinner>(R.id.widget_date_format_spinner)
        val secondInput = secondActivity.findViewById<EditText>(R.id.widget_date_format_custom_input)
        val secondPanel = secondActivity.findViewById<View>(R.id.widget_date_format_custom_panel)
        assertEquals(customIndex, secondSpinner.selectedItemPosition)
        assertEquals(View.VISIBLE, secondPanel.visibility)
        assertEquals("dddd, dd. mmmm yyyy", secondInput.text.toString())
        assertEquals(
            "Example: Monday, 21. December 2026",
            secondActivity.findViewById<TextView>(R.id.widget_date_format_custom_example).text.toString(),
        )

        secondActivity.findViewById<Button>(R.id.reset_widget_display_button).performClick()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertNotNull(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(WidgetDisplaySettings.defaults(), settings.widgetDisplaySettings())
        assertEquals(0, secondSpinner.selectedItemPosition)
        assertEquals(View.GONE, secondPanel.visibility)
        assertEquals(WidgetDatePattern.DEFAULT_PATTERN, settings.widgetDateCustomPattern)
        assertEquals(
            false,
            context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
                .contains("widget_date_custom_pattern"),
        )
        second.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `german custom field shows german labels values and errors`() {
        val settings = SharedPrefsWeatherSettings(context)
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val spinner = activity.findViewById<Spinner>(R.id.widget_date_format_spinner)
        assertEquals("Eigenes Format", spinner.adapter.getItem(customIndex).toString())
        spinner.setSelection(customIndex)
        idle()
        val input = activity.findViewById<EditText>(R.id.widget_date_format_custom_input)
        val example = activity.findViewById<TextView>(R.id.widget_date_format_custom_example)
        val hint = activity.findViewById<TextView>(R.id.widget_date_format_custom_hint)
        val error = activity.findViewById<TextView>(R.id.widget_date_format_custom_error)
        assertEquals("Beispiel: Mo., 21.12.2026", example.text.toString())
        assertTrue(hint.text.contains("auch T, TT, TTT, TTTT, J, JJ, JJJJ"))

        input.setText("TT.MM.JJJJ")
        idle()
        assertEquals("Beispiel: 21.12.2026", example.text.toString())
        assertEquals("TT.MM.JJJJ", settings.widgetDateCustomPattern)

        input.setText("TT.MM.JJJJ q")
        idle()
        assertEquals("Unbekannter Wert: q", error.text.toString())
        assertEquals("TT.MM.JJJJ", settings.widgetDateCustomPattern)
        controller.pause().stop().destroy()
    }
}
