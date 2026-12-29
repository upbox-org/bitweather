// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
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
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FakePackTree
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.PackTestSupport
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.TestPng
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

/**
 * Opt-in review pictures of the icon pack refusal messages in settings at the
 * largest system font size, in English and German. Writes only when
 * BITWEATHER_PROOF_DIR is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class IconPackProofScreenshotTest {

    private lateinit var previousLocale: Locale
    private lateinit var previousTimeZone: TimeZone

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        previousTimeZone = TimeZone.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
        TimeZone.setDefault(previousTimeZone)
    }

    private fun outputDir(): File? {
        val path = System.getenv("BITWEATHER_PROOF_DIR")?.takeIf { it.isNotBlank() }
            ?: return null
        return File(path).apply { mkdirs() }
    }

    private fun snapshot(): WeatherSnapshot = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41, "State of Berlin", "Germany"),
        current = Current(
            tempC = 8.0,
            condition = Condition.CLOUDY,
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
            Daily("2026-12-27", 5.0, 0.0, Condition.WIND),
        ),
        updatedAt = ScreenshotSupport.FIXED_NOW_MILLIS,
        source = WeatherSource.OPEN_METEO,
    )

    private fun prepareApp(languageTag: String) {
        Locale.setDefault(ScreenshotSupport.localeFor(languageTag))
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        val app = RuntimeEnvironment.getApplication()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        app.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        app.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(app.filesDir, "iconpacks").deleteRecursively()
        Settings.System.putString(
            app.contentResolver,
            Settings.System.TIME_12_24,
            if (languageTag == "de") "24" else "12",
        )
        SharedPrefsWeatherSettings(app).apply {
            mode = SourceMode.AUTO
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
            manualPlaceChosen = false
            temperatureUnit = TemperatureUnit.CELSIUS
        }
        IconPackStore(app).selectBuiltin("default")
        FileWeatherCache.forContext(app).write(snapshot())
    }

    private fun offsetInContent(view: View, content: View): Int {
        var y = 0
        var current: View? = view
        while (current != null && current != content) {
            y += current.top
            current = current.parent as? View
        }
        return y
    }

    private fun capture(name: String, languageTag: String, wrongFolder: Boolean) {
        val dir = outputDir() ?: return
        prepareApp(languageTag)
        val app = RuntimeEnvironment.getApplication()
        val tree = if (wrongFolder) {
            FakePackTree().also { fake ->
                for ((path, bytes) in PackTestSupport.loadAssetPack(app)) {
                    fake.file("My pack/$path", bytes)
                }
            }
        } else {
            FakePackTree.fromAssetPack(app).also { fake ->
                fake.file("weather/CLEAR_day.png", TestPng.solid(32, 32, 255, 200, 0))
                fake.file("notes.txt", "x".toByteArray())
            }
        }
        val controller = Robolectric.buildActivity(ConfigActivity::class.java)
            .create().start()
        val activity = controller.get()
        activity.previewController.nowMillisProvider = { ScreenshotSupport.FIXED_NOW_MILLIS }
        controller.resume().visible()
        val method = ConfigActivity::class.java.getDeclaredMethod(
            "onActivityResult",
            Int::class.java,
            Int::class.java,
            Intent::class.java,
        ).apply { isAccessible = true }
        method.invoke(
            activity,
            4202,
            Activity.RESULT_OK,
            Intent().setData(tree.install(app)),
        )
        val button = activity.findViewById<Button>(R.id.choose_icon_pack_button)
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline && !button.isEnabled) {
            Thread.sleep(20)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val width = app.resources.displayMetrics.widthPixels
        val density = app.resources.displayMetrics.density
        val viewportHeight = (1700 * density).toInt()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(viewportHeight, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, width, viewportHeight)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val label = activity.findViewById<View>(R.id.config_icon_pack_label)
        val scroll = activity.findViewById<ScrollView>(R.id.config_scroll)
        val scrollContent = activity.findViewById<View>(R.id.config_content)
        scroll.scrollTo(
            0,
            (offsetInContent(label, scrollContent) - (8 * density).toInt()).coerceAtLeast(0),
        )
        val caption = activity.findViewById<TextView>(R.id.config_preview_caption)
        val loading = activity.getString(R.string.preview_loading)
        val previewDeadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < previewDeadline &&
            caption.text.toString() == loading
        ) {
            Thread.sleep(20)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(width, viewportHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(app.getColor(R.color.app_background))
        content.draw(canvas)
        ScreenshotSupport.writePng(File(dir, "$name.png"), bitmap)
        activity.previewController.shutdown()
    }

    private fun runProof(name: String, languageTag: String, wrongFolder: Boolean) {
        if (outputDir() == null) return
        capture(name, languageTag, wrongFolder)
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi", fontScale = 2.0f)
    fun refusedPack200En() = runProof("iconpack_refused_200_en", "en", wrongFolder = false)

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-mdpi", fontScale = 2.0f)
    fun refusedPack200De() = runProof("iconpack_refused_200_de", "de", wrongFolder = false)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi", fontScale = 2.0f)
    fun wrongFolder200En() = runProof("iconpack_wrong_folder_200_en", "en", wrongFolder = true)

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-mdpi", fontScale = 2.0f)
    fun wrongFolder200De() = runProof("iconpack_wrong_folder_200_de", "de", wrongFolder = true)
}
