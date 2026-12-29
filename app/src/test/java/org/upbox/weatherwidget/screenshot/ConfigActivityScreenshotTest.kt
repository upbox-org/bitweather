// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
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
import org.upbox.weatherwidget.WidgetPreviewView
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
        IconPackStore(app).selectBuiltin("default")
        FileWeatherCache.forContext(app).write(ScreenshotSupport.configSnapshot())
        Settings.System.putString(
            app.contentResolver,
            Settings.System.TIME_12_24,
            if (languageTag == "de") "24" else "12",
        )

        val controller = Robolectric.buildActivity(ConfigActivity::class.java)
            .create().start()
        val activity = controller.get()
        activity.previewController.nowMillisProvider = { ScreenshotSupport.FIXED_NOW_MILLIS }
        controller.resume().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val width = app.resources.displayMetrics.widthPixels
        val height = app.resources.displayMetrics.heightPixels
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, width, height)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val preview = activity.findViewById<WidgetPreviewView>(R.id.config_preview_image)
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (activity.previewController.completedVersion >= 1 && preview.previewBitmapForTest() != null) break
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        var bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val background = app.getColor(R.color.app_background)
        canvas.drawColor(background)
        content.draw(canvas)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var last = height - 1
        outer@ while (last > 0) {
            val offset = last * width
            for (x in 0 until width) {
                if (pixels[offset + x] != background) break@outer
            }
            last--
        }
        val cropHeight = minOf(height, last + 1 + (24 * app.resources.displayMetrics.density).toInt())
        bitmap = Bitmap.createBitmap(bitmap, 0, 0, width, cropHeight)
        ScreenshotSupport.captureBitmap(name, bitmap)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h6000dp-mdpi")
    fun settingsEnglish() = captureSettings("settings_en", "en")

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h6000dp-mdpi")
    fun settingsGerman() = captureSettings("settings_de", "de")
}
