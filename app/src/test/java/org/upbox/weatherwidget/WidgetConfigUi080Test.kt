// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.provider.Settings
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowPackageManager
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.PressureUnit
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTimeFormat
import org.upbox.weatherwidget.data.WindUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetConfigUi080Test {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
    }

    private fun spinnerLabels(spinner: Spinner): List<String> =
        (0 until spinner.adapter.count).map { spinner.adapter.getItem(it).toString() }

    private fun installFakeApp(packageName: String, label: String): ComponentName {
        val component = ComponentName(packageName, "$packageName.$label")
        val shadow = Shadows.shadowOf(context.packageManager) as ShadowPackageManager
        val info = shadow.addActivityIfNotPresent(component)
        info.enabled = true
        info.nonLocalizedLabel = label
        shadow.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        return component
    }

    @Test
    fun `new widget settings default persist through controls and reset restores defaults`() {
        val fakeClock = installFakeApp("com.example.uiclock", "UiClock")
        val settings = SharedPrefsWeatherSettings(context)
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()

        val clockRow = activity.findViewById<Switch>(R.id.widget_clock_row_switch)
        val dateRow = activity.findViewById<Switch>(R.id.widget_date_row_switch)
        val detailRow = activity.findViewById<Switch>(R.id.widget_detail_switch)
        val forecastRow = activity.findViewById<Switch>(R.id.widget_forecast_row_switch)
        assertTrue(clockRow.isChecked)
        assertTrue(dateRow.isChecked)
        assertTrue(detailRow.isChecked)
        assertTrue(forecastRow.isChecked)
        assertEquals("Clock row", clockRow.text.toString())
        assertEquals("Date and place row", dateRow.text.toString())
        assertEquals("Detail row", detailRow.text.toString())
        assertEquals("Forecast row", forecastRow.text.toString())
        assertEquals("Rows", activity.findViewById<TextView>(R.id.widget_rows_label).text.toString())
        assertEquals(
            "Look",
            activity.findViewById<TextView>(R.id.widget_settings_section_label).text.toString(),
        )
        assertEquals(
            "Forecast days",
            activity.findViewById<TextView>(R.id.widget_forecast_days_label).text.toString(),
        )
        assertEquals(
            "Date format",
            activity.findViewById<TextView>(R.id.widget_date_format_label).text.toString(),
        )
        assertEquals(
            "Time format",
            activity.findViewById<TextView>(R.id.widget_time_format_label).text.toString(),
        )
        assertEquals(
            "Air pressure",
            activity.findViewById<TextView>(R.id.widget_pressure_unit_label).text.toString(),
        )
        assertEquals(
            "Tapping the widget",
            activity.findViewById<TextView>(R.id.widget_tap_targets_label).text.toString(),
        )
        assertEquals(
            "Clock",
            activity.findViewById<TextView>(R.id.widget_clock_tap_target_label).text.toString(),
        )
        assertEquals(
            "Date",
            activity.findViewById<TextView>(R.id.widget_date_tap_target_label).text.toString(),
        )

        val days = activity.findViewById<Spinner>(R.id.widget_forecast_days_spinner)
        assertEquals(listOf("3 days", "4 days", "5 days"), spinnerLabels(days))
        assertEquals(2, days.selectedItemPosition)

        val dateFormat = activity.findViewById<Spinner>(R.id.widget_date_format_spinner)
        assertEquals(
            listOf("Mon, Dec 21", "Dec 21", "12/21", "Mon., 21.12.2026", "Monday, 21.12.2026", "Custom"),
            spinnerLabels(dateFormat),
        )
        assertEquals(0, dateFormat.selectedItemPosition)

        val timeFormat = activity.findViewById<Spinner>(R.id.widget_time_format_spinner)
        assertEquals(
            listOf("Like the system (9:02 PM)", "12 hours (9:02 PM)", "24 hours (21:02)"),
            spinnerLabels(timeFormat),
        )
        assertEquals(0, timeFormat.selectedItemPosition)

        assertTrue(activity.findViewById<RadioButton>(R.id.widget_pressure_hpa).isChecked)
        assertEquals("hPa", activity.findViewById<RadioButton>(R.id.widget_pressure_hpa).text.toString())
        assertEquals("inHg", activity.findViewById<RadioButton>(R.id.widget_pressure_inhg).text.toString())
        assertEquals("mmHg", activity.findViewById<RadioButton>(R.id.widget_pressure_mmhg).text.toString())

        val clockTap = activity.findViewById<Spinner>(R.id.widget_clock_tap_target_spinner)
        val dateTap = activity.findViewById<Spinner>(R.id.widget_date_tap_target_spinner)
        assertEquals("Clock app of the system", spinnerLabels(clockTap).first())
        assertEquals("Calendar of the system", spinnerLabels(dateTap).first())
        assertEquals(0, clockTap.selectedItemPosition)
        assertEquals(0, dateTap.selectedItemPosition)
        val clockLabels = spinnerLabels(clockTap)
        val fakeIndex = clockLabels.indexOf("UiClock")
        assertTrue("fake app label missing from $clockLabels", fakeIndex > 0)

        // Change every new setting through the UI.
        clockRow.performClick()
        dateRow.performClick()
        forecastRow.performClick()
        assertFalse(settings.widgetClockRowEnabled)
        assertFalse(settings.widgetDateRowEnabled)
        assertFalse(settings.widgetForecastRowEnabled)

        days.setSelection(0)
        assertEquals(3, settings.widgetForecastDays)
        dateFormat.setSelection(2)
        assertEquals(WidgetDateFormat.NUMERIC, settings.widgetDateFormat)
        timeFormat.setSelection(1)
        assertEquals(WidgetTimeFormat.HOUR_12, settings.widgetTimeFormat)
        activity.findViewById<RadioButton>(R.id.widget_pressure_mmhg).performClick()
        assertEquals(PressureUnit.MMHG, settings.widgetPressureUnit)

        clockTap.setSelection(fakeIndex)
        assertEquals(fakeClock.flattenToString(), settings.widgetClockTapTarget)
        dateTap.setSelection(fakeIndex)
        assertEquals(fakeClock.flattenToString(), settings.widgetDateTapTarget)

        // Confirmation dialog: cancel keeps changes, confirming resets all defaults.
        val resetButton = activity.findViewById<android.widget.Button>(R.id.reset_widget_display_button)
        assertEquals("Reset display settings", resetButton.text.toString())
        resetButton.performClick()
        val cancelDialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertNotNull(cancelDialog)
        cancelDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(settings.widgetClockRowEnabled)
        assertEquals(3, settings.widgetForecastDays)
        assertEquals(PressureUnit.MMHG, settings.widgetPressureUnit)

        resetButton.performClick()
        val confirmDialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertNotNull(confirmDialog)
        assertTrue(confirmDialog.isShowing)
        confirmDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(WidgetDisplaySettings.defaults(), settings.widgetDisplaySettings())
        assertTrue(clockRow.isChecked)
        assertTrue(dateRow.isChecked)
        assertTrue(detailRow.isChecked)
        assertTrue(forecastRow.isChecked)
        assertEquals(2, days.selectedItemPosition)
        assertEquals(0, dateFormat.selectedItemPosition)
        assertEquals(0, timeFormat.selectedItemPosition)
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_pressure_hpa).isChecked)
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_wind_kmh).isChecked)
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_text_size_standard).isChecked)
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_icon_color_original).isChecked)
        assertTrue(activity.findViewById<RadioButton>(R.id.widget_outline_outline).isChecked)
        assertEquals(0, clockTap.selectedItemPosition)
        assertEquals(0, dateTap.selectedItemPosition)
        assertEquals(WidgetColor.WHITE, settings.widgetTextColor)
        assertEquals(IconColorMode.ORIGINAL, settings.widgetIconColorMode)
        assertEquals(OutlineMode.OUTLINE, settings.widgetOutlineMode)
        assertEquals(WindUnit.KMH, settings.widgetWindUnit)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `german labels exist for rows forecast days formats pressure and tap targets`() {
        installFakeApp("com.example.uiclockde", "UiClockDe")
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertEquals("Uhrzeile", activity.findViewById<Switch>(R.id.widget_clock_row_switch).text.toString())
        assertEquals(
            "Datums- und Ortszeile",
            activity.findViewById<Switch>(R.id.widget_date_row_switch).text.toString(),
        )
        assertEquals(
            "Vorhersagezeile",
            activity.findViewById<Switch>(R.id.widget_forecast_row_switch).text.toString(),
        )
        assertEquals(
            listOf("3 Tage", "4 Tage", "5 Tage"),
            spinnerLabels(activity.findViewById(R.id.widget_forecast_days_spinner)),
        )
        assertEquals(
            listOf(
                "Mo., 21. Dez.",
                "21. Dez.",
                "21.12.",
                "Mo., 21.12.2026",
                "Montag, 21.12.2026",
                "Eigenes Format",
            ),
            spinnerLabels(activity.findViewById(R.id.widget_date_format_spinner)),
        )
        assertEquals(
            listOf("Wie im System (21:02)", "12 Stunden (9:02 PM)", "24 Stunden (21:02)"),
            spinnerLabels(activity.findViewById(R.id.widget_time_format_spinner)),
        )
        assertEquals("Zeilen", activity.findViewById<TextView>(R.id.widget_rows_label).text.toString())
        assertEquals(
            "Vorhersagetage",
            activity.findViewById<TextView>(R.id.widget_forecast_days_label).text.toString(),
        )
        assertEquals(
            "Datumsformat",
            activity.findViewById<TextView>(R.id.widget_date_format_label).text.toString(),
        )
        assertEquals(
            "Zeitformat",
            activity.findViewById<TextView>(R.id.widget_time_format_label).text.toString(),
        )
        assertEquals(
            "Luftdruck",
            activity.findViewById<TextView>(R.id.widget_pressure_unit_label).text.toString(),
        )
        assertEquals(
            "Tippen auf das Widget",
            activity.findViewById<TextView>(R.id.widget_tap_targets_label).text.toString(),
        )
        assertEquals(
            "Uhr",
            activity.findViewById<TextView>(R.id.widget_clock_tap_target_label).text.toString(),
        )
        assertEquals(
            "Datum",
            activity.findViewById<TextView>(R.id.widget_date_tap_target_label).text.toString(),
        )
        assertEquals("mmHg", activity.findViewById<RadioButton>(R.id.widget_pressure_mmhg).text.toString())
        assertEquals(
            "Anzeigeeinstellungen zurücksetzen",
            activity.findViewById<android.widget.Button>(R.id.reset_widget_display_button).text.toString(),
        )
        assertEquals(
            "Uhr-App des Systems",
            spinnerLabels(activity.findViewById(R.id.widget_clock_tap_target_spinner)).first(),
        )
        assertEquals(
            "Kalender des Systems",
            spinnerLabels(activity.findViewById(R.id.widget_date_tap_target_spinner)).first(),
        )
        controller.pause().stop().destroy()
    }
}
