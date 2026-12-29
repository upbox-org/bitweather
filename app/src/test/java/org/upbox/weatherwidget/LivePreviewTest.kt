// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.Switch
import androidx.work.Configuration
import androidx.work.WorkManager
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import org.junit.After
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
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

/** Changes every widget setting through its ConfigActivity control and proves the preview bitmap changes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-420dpi")
class LivePreviewTest {

    private lateinit var previousLocale: Locale
    private lateinit var previousTimeZone: TimeZone
    private val context: Context get() = RuntimeEnvironment.getApplication()

    companion object {
        private val FIXED_NOW: Long =
            OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()
        private val FIXED_ZONE: ZoneId = ZoneId.of("Europe/Berlin")
    }

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        previousTimeZone = TimeZone.getDefault()
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "iconpacks").deleteRecursively()
        File(context.filesDir, "weather_cache.json").delete()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.AUTO
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
            manualPlaceChosen = false
            temperatureUnit = TemperatureUnit.CELSIUS
        }
        IconPackStore(context).selectBuiltin("default")
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Berlin", 52.52, 13.41, "State of Berlin", "Germany"),
                current = Current(
                    tempC = 8.0,
                    condition = Condition.RAIN,
                    isDay = false,
                    feelsLikeC = 6.0,
                    humidity = 72.0,
                    windSpeedKmh = 18.0,
                    windDirDeg = 225.0,
                    pressureHpa = 1013.0,
                    uv = 2.0,
                ),
                daily = listOf(
                    Daily("2026-12-21", 9.0, 2.0, Condition.RAIN),
                    Daily("2026-12-22", 7.0, 1.0, Condition.RAIN),
                    Daily("2026-12-23", 4.0, -2.0, Condition.SNOW),
                    Daily("2026-12-24", 6.0, 0.0, Condition.FOG),
                    Daily("2026-12-25", 8.0, 3.0, Condition.CLOUDY),
                    Daily("2026-12-26", 10.0, 5.0, Condition.CLEAR),
                ),
                updatedAt = FIXED_NOW,
                source = WeatherSource.OPEN_METEO,
                precip = PrecipWindow(probMax = 40, ongoing = false),
            ),
        )
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
        TimeZone.setDefault(previousTimeZone)
    }

    private fun awaitPreview(activity: ConfigActivity) {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (activity.previewController.completedVersion >= 1) return
            Thread.sleep(10)
        }
        error("preview did not render within 10 seconds")
    }

    @Test
    fun `every widget setting redraws the live preview`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java)
            .create().start()
        val activity = controller.get()
        activity.previewController.nowMillisProvider = { FIXED_NOW }
        controller.resume().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val width = context.resources.displayMetrics.widthPixels
        val height = context.resources.displayMetrics.heightPixels
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, width, height)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        awaitPreview(activity)

        val preview = activity.findViewById<WidgetPreviewView>(R.id.config_preview_image)
        assertNotNull(preview.previewBitmapForTest())

        fun assertChange(label: String, action: () -> Unit) {
            val versionBefore = activity.previewController.completedVersion
            val before = preview.previewBitmapForTest()!!.copy(Bitmap.Config.ARGB_8888, false)
            action()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val deadline = System.currentTimeMillis() + 10_000L
            while (activity.previewController.completedVersion == versionBefore &&
                System.currentTimeMillis() < deadline
            ) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(5)
            }
            assertTrue(
                "preview did not redraw after $label",
                activity.previewController.completedVersion > versionBefore,
            )
            val after = preview.previewBitmapForTest()
                ?: error("preview bitmap missing after $label")
            assertFalse("preview picture did not change after $label", before.sameAs(after))
        }

        assertChange("text size") {
            activity.findViewById<RadioButton>(R.id.widget_text_size_large).performClick()
        }
        assertChange("font") {
            activity.findViewById<RadioButton>(R.id.font_micro5).performClick()
        }
        assertChange("text colour") {
            activity.findViewById<Spinner>(R.id.widget_text_color_preset).setSelection(1)
        }
        assertChange("own colour") {
            activity.findViewById<Spinner>(R.id.widget_text_color_preset).setSelection(6)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            activity.findViewById<EditText>(R.id.widget_text_color_hex).setText("#123ABC")
            activity.findViewById<Button>(R.id.widget_text_color_apply).performClick()
        }
        assertChange("icon pack") {
            activity.findViewById<RadioButton>(R.id.icon_pack_mono).performClick()
        }
        assertChange("icon colour") {
            activity.findViewById<RadioButton>(R.id.widget_icon_color_text).performClick()
        }
        assertChange("edge") {
            activity.findViewById<RadioButton>(R.id.widget_outline_off).performClick()
        }
        // Change wind and pressure units while their default detail slots are still visible.
        assertChange("wind unit") {
            activity.findViewById<RadioButton>(R.id.widget_wind_beaufort).performClick()
        }
        assertChange("pressure unit") {
            activity.findViewById<RadioButton>(R.id.widget_pressure_mmhg).performClick()
        }

        val slots = listOf(
            R.id.widget_slot_1 to DetailMetric.UV,
            R.id.widget_slot_2 to DetailMetric.PRESSURE,
            R.id.widget_slot_3 to DetailMetric.FEELS_LIKE,
            R.id.widget_slot_4 to DetailMetric.HUMIDITY,
            R.id.widget_slot_5 to DetailMetric.UV,
        )
        slots.forEachIndexed { index, (id, metric) ->
            assertChange("detail slot ${index + 1}") {
                activity.findViewById<Spinner>(id).setSelection(DetailMetric.entries.indexOf(metric))
            }
        }

        assertChange("forecast days") {
            activity.findViewById<Spinner>(R.id.widget_forecast_days_spinner).setSelection(0)
        }
        assertChange("date format") {
            activity.findViewById<Spinner>(R.id.widget_date_format_spinner).setSelection(1)
        }
        assertChange("time format") {
            activity.findViewById<Spinner>(R.id.widget_time_format_spinner).setSelection(2)
        }
        assertChange("temperature unit") {
            activity.findViewById<RadioButton>(R.id.unit_fahrenheit).performClick()
        }

        assertChange("clock row") {
            activity.findViewById<Switch>(R.id.widget_clock_row_switch).performClick()
        }
        assertChange("date row") {
            activity.findViewById<Switch>(R.id.widget_date_row_switch).performClick()
        }
        assertChange("detail row") {
            activity.findViewById<Switch>(R.id.widget_detail_switch).performClick()
        }
        assertChange("forecast row") {
            activity.findViewById<Switch>(R.id.widget_forecast_row_switch).performClick()
        }

        controller.pause().stop().destroy()
    }
}
