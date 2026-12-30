// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDatePattern
import org.upbox.weatherwidget.data.WidgetDisplaySettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetDateFormatRobustnessTest {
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
    fun `german tokens are valid in every language and stored after a locale change`() {
        val parsed = WidgetDatePattern.parse("TT.MM.JJJJ", Locale.US)
        assertTrue("TT.MM.JJJJ valid in English", parsed is WidgetDatePattern.ParseResult.Valid)
        val pattern = (parsed as WidgetDatePattern.ParseResult.Valid).pattern
        assertEquals(
            "30.12.2026",
            pattern.format(LocalDate.of(2026, 12, 30), Locale.GERMAN),
        )
        assertTrue(
            "tt.mm.jjjj lower case valid in English",
            WidgetDatePattern.parse("tt.mm.jjjj", Locale.UK) is WidgetDatePattern.ParseResult.Valid,
        )
        val settings = SharedPrefsWeatherSettings(context)
        settings.widgetDateCustomPattern = "TT.MM.JJJJ"
        assertEquals("TT.MM.JJJJ", settings.widgetDateCustomPattern)
        val display = WidgetDisplaySettings.fromStored(
            detailEnabled = true,
            slotKeys = listOf(null, null, null, null, null),
            windUnitKey = null,
            textSizeKey = null,
            dateFormatKey = "custom",
            dateCustomPattern = "TT.MM.JJJJ",
            locale = Locale.US,
        )
        assertEquals("TT.MM.JJJJ", display.dateCustomPattern)
    }

    @Test
    fun `pasted line breaks and tabs become spaces and invisible characters are named`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val spinner = activity.findViewById<Spinner>(R.id.widget_date_format_spinner)
        val input = activity.findViewById<EditText>(R.id.widget_date_format_custom_input)
        val error = activity.findViewById<TextView>(R.id.widget_date_format_custom_error)
        spinner.setSelection(customIndex)
        idle()

        input.setText("dd\nmm")
        idle()
        assertEquals("dd mm", input.text.toString())
        assertEquals(View.GONE, error.visibility)

        input.setText("dd\tmm")
        idle()
        assertEquals("dd mm", input.text.toString())
        assertEquals(View.GONE, error.visibility)

        input.setText("dd\u200Bmm")
        idle()
        assertEquals(View.VISIBLE, error.visibility)
        assertTrue(
            "invisible character named by code, was '${error.text}'",
            error.text.toString().contains("U+200B"),
        )
        assertEquals("dd mm", SharedPrefsWeatherSettings(context).widgetDateCustomPattern)
        controller.pause().stop().destroy()
    }

    @Test
    fun `invalid date text cursor and error survive rotation while widget keeps last valid pattern`() {
        SharedPrefsWeatherSettings(context).apply {
            widgetDateFormat = WidgetDateFormat.CUSTOM
            widgetDateCustomPattern = "dd.mm.yy"
        }
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val first = controller.get()
        val input = first.findViewById<EditText>(R.id.widget_date_format_custom_input)
        val error = first.findViewById<TextView>(R.id.widget_date_format_custom_error)
        input.setText("dd.mm.yy h")
        input.setSelection(4, 4)
        idle()
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals("Unknown value: h", error.text.toString())

        val saved = Bundle()
        controller.pause().saveInstanceState(saved).stop().destroy()
        val recreated = Robolectric.buildActivity(ConfigActivity::class.java).setup(saved)
        idle()
        val second = recreated.get()
        assertNotSame(first, second)
        val input2 = second.findViewById<EditText>(R.id.widget_date_format_custom_input)
        val error2 = second.findViewById<TextView>(R.id.widget_date_format_custom_error)
        assertEquals("dd.mm.yy h", input2.text.toString())
        assertEquals(4, input2.selectionStart)
        assertEquals(4, input2.selectionEnd)
        assertEquals(View.VISIBLE, error2.visibility)
        assertEquals("Unknown value: h", error2.text.toString())
        assertEquals("dd.mm.yy", SharedPrefsWeatherSettings(context).widgetDateCustomPattern)
        recreated.pause().stop().destroy()
    }
}
