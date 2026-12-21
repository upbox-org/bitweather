// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.work.Configuration
import androidx.work.WorkManager
import java.io.File
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.ConfigActivity
import org.upbox.weatherwidget.R
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit

/**
 * Roborazzi regression goldens for the ConfigActivity settings screen in
 * English and German, rendered through Robolectric Native Graphics (SDK 36).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ConfigActivityScreenshotTest {

    private lateinit var previousLocale: Locale
    private lateinit var previousTimeZone: TimeZone

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        previousTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
        TimeZone.setDefault(previousTimeZone)
    }

    private fun captureSettings(name: String, languageTag: String) {
        Locale.setDefault(ScreenshotSupport.localeFor(languageTag))
        val app = RuntimeEnvironment.getApplication()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        app.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        app.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(app.filesDir, "iconpacks").deleteRecursively()
        val settings = SharedPrefsWeatherSettings(app)
        settings.mode = SourceMode.AUTO
        settings.manualName = "Berlin"
        settings.manualAdminArea = "State of Berlin"
        settings.manualCountry = "Germany"
        settings.manualLat = 52.52
        settings.manualLon = 13.41
        settings.temperatureUnit = TemperatureUnit.CELSIUS
        settings.opacityPercent = 100
        IconPackStore(app).selectBuiltin("default")
        FileWeatherCache.forContext(app).write(ScreenshotSupport.configSnapshot())

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val width = app.resources.displayMetrics.widthPixels
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val scroll = content.getChildAt(0) as ScrollView
        val inner = scroll.getChildAt(0) as View
        inner.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val height = inner.measuredHeight.coerceAtLeast(1)
        inner.layout(0, 0, width, height)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(app.getColor(R.color.app_background))
        inner.draw(canvas)
        ScreenshotSupport.captureBitmap(name, bitmap)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-mdpi")
    fun settingsEnglish() = captureSettings("settings_en", "en")

    @Test
    @Config(qualifiers = "de-rDE-w411dp-mdpi")
    fun settingsGerman() = captureSettings("settings_de", "de")
}
