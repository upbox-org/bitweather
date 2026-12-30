// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import java.io.File
import java.time.OffsetDateTime
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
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
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

/**
 * Returning to the settings screen redraws the preview, but must not change
 * the layout around the settings scroll view: the preview caption stayed GONE
 * with cached weather, so showing "Drawing preview…" for one frame made the
 * page jump and moved an aligned scroll position after settle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h914dp-420dpi")
class ConfigResumeLayoutTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var previousLocale: Locale
    private lateinit var previousZone: TimeZone

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        previousZone = TimeZone.getDefault()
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
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.OPEN_METEO_ONLY
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
            widgetOutlineMode = OutlineMode.OFF
        }
        val now = OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Berlin", 52.52, 13.41, "State of Berlin", "Germany"),
                current = Current(
                    tempC = 8.0,
                    condition = Condition.PARTLY_CLOUDY,
                    isDay = true,
                    feelsLikeC = 6.0,
                    humidity = 72.0,
                    windSpeedKmh = 18.0,
                    windDirDeg = 225.0,
                    pressureHpa = 1013.0,
                    uv = 2.0,
                ),
                daily = listOf(
                    Daily("2026-12-21", 9.0, 2.0, Condition.PARTLY_CLOUDY),
                    Daily("2026-12-22", 7.0, 1.0, Condition.RAIN),
                    Daily("2026-12-23", 4.0, -2.0, Condition.SNOW),
                    Daily("2026-12-24", 6.0, 0.0, Condition.FOG),
                    Daily("2026-12-25", 8.0, 3.0, Condition.CLOUDY),
                    Daily("2026-12-26", 10.0, 5.0, Condition.CLEAR),
                    Daily("2026-12-27", 5.0, 0.0, Condition.WIND),
                ),
                updatedAt = now,
                source = WeatherSource.OPEN_METEO,
                precip = PrecipWindow(
                    probMax = 40,
                    startsAt = "2026-12-21T20:00:00+01:00",
                    endsAt = "2026-12-21T22:00:00+01:00",
                    ongoing = false,
                    runProbMax = 40,
                ),
            ),
        )
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
        TimeZone.setDefault(previousZone)
    }

    private fun layout(activity: ConfigActivity, idle: Boolean = true) {
        if (idle) Shadows.shadowOf(Looper.getMainLooper()).idle()
        val metrics = activity.resources.displayMetrics
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        if (idle) Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun awaitPreview(activity: ConfigActivity) {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (activity.previewController.completedVersion >= 1) return
            Thread.sleep(10)
        }
        error("preview did not render")
    }

    private data class Geometry(
        val contentHeight: Int,
        val scrollHeight: Int,
        val maxScroll: Int,
        val resetTop: Int,
        val captionVisibility: Int,
        val scrollY: Int,
    )

    private fun geometry(activity: ConfigActivity): Geometry {
        val scroll = activity.findViewById<ScrollView>(R.id.config_scroll)
        val content = scroll.getChildAt(0) as ViewGroup
        val reset = activity.findViewById<View>(R.id.reset_widget_display_button)
        val rect = Rect(0, 0, reset.width, reset.height)
        content.offsetDescendantRectToMyCoords(reset, rect)
        val maxScroll = maxOf(
            0,
            content.height - (scroll.height - scroll.paddingTop - scroll.paddingBottom),
        )
        return Geometry(
            contentHeight = content.height,
            scrollHeight = scroll.height,
            maxScroll = maxScroll,
            resetTop = rect.top,
            captionVisibility = activity.findViewById<TextView>(R.id.config_preview_caption).visibility,
            scrollY = scroll.scrollY,
        )
    }

    @Test
    fun `returning to settings keeps the preview caption and scroll layout`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java)
            .create().start()
        val activity = controller.get()
        val fixed = OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()
        activity.previewController.nowMillisProvider = { fixed }
        controller.resume().visible()
        layout(activity)
        awaitPreview(activity)
        layout(activity)

        val scroll = activity.findViewById<ScrollView>(R.id.config_scroll)
        val steady = geometry(activity)
        assertEquals(View.GONE, steady.captionVisibility)
        scroll.scrollTo(0, steady.maxScroll)
        scroll.fling(0)
        val aligned = geometry(activity)
        assertEquals(steady.maxScroll, aligned.scrollY)

        controller.pause().stop()
        controller.start().resume()
        // Lay out the frame before the redraw result is posted, as on the device.
        layout(activity, idle = false)
        val pending = geometry(activity)
        assertEquals(
            "scroll viewport height after resume (caption ${pending.captionVisibility})",
            aligned.scrollHeight,
            pending.scrollHeight,
        )
        assertEquals("content height after resume", aligned.contentHeight, pending.contentHeight)
        assertEquals("max scroll after resume", aligned.maxScroll, pending.maxScroll)
        assertEquals(
            "the loading caption must not appear on a return to settings",
            View.GONE,
            pending.captionVisibility,
        )
        assertEquals("reset button position after resume", aligned.resetTop, pending.resetTop)
        assertEquals("scroll position after resume", aligned.scrollY, pending.scrollY)

        awaitPreview(activity)
        layout(activity)
        val settled = geometry(activity)
        assertEquals(aligned, settled)
        controller.pause().stop().destroy()
    }
}
