// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.work.Configuration
import androidx.work.WorkManager
import java.io.File
import java.time.OffsetDateTime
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.ConfigActivity
import org.upbox.weatherwidget.LicencesActivity
import org.upbox.weatherwidget.MainActivity
import org.upbox.weatherwidget.R
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

/**
 * Renders before/after design proof pictures of the real activities through
 * Robolectric Native Graphics. Opt-in through BITWEATHER_PROOF_DIR so the
 * normal quality gate does not write review images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class DesignProofScreenshotTest {

    private lateinit var previousLocale: Locale
    private lateinit var previousTimeZone: TimeZone

    companion object {
        private val FIXED_NOW_MILLIS: Long =
            OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()
    }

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

    private fun outputDir(): File? {
        val path = System.getenv("BITWEATHER_PROOF_DIR")?.takeIf { it.isNotBlank() } ?: return null
        return File(path).apply { mkdirs() }
    }

    private fun prefix(): String =
        System.getenv("BITWEATHER_PROOF_PREFIX")?.takeIf { it.isNotBlank() } ?: "shot"

    private fun fixtureSnapshot(stale: Boolean): WeatherSnapshot = WeatherSnapshot(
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
        updatedAt = if (stale) FIXED_NOW_MILLIS - 5L * 60L * 60L * 1000L else FIXED_NOW_MILLIS,
        source = WeatherSource.OPEN_METEO,
        precip = PrecipWindow(
            probMax = 60,
            startsAt = "2026-12-21T23:00:00+01:00",
            endsAt = "2026-12-22T01:00:00+01:00",
            ongoing = false,
            runProbMax = 60,
        ),
    )

    private fun prepareApp(languageTag: String, withWeather: Boolean, stale: Boolean = false) {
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
        File(app.filesDir, "weather_cache.json").delete()
        Settings.System.putString(
            app.contentResolver,
            Settings.System.TIME_12_24,
            if (languageTag == "de") "24" else "12",
        )
        val settings = SharedPrefsWeatherSettings(app)
        settings.mode = SourceMode.AUTO
        settings.manualName = "Berlin"
        settings.manualAdminArea = "State of Berlin"
        settings.manualCountry = "Germany"
        settings.manualLat = 52.52
        settings.manualLon = 13.41
        settings.manualPlaceChosen = false
        settings.temperatureUnit = TemperatureUnit.CELSIUS
        IconPackStore(app).selectBuiltin("default")
        if (withWeather) {
            FileWeatherCache.forContext(app).write(fixtureSnapshot(stale))
        }
    }

    private fun renderActivity(
        controller: ActivityController<out Activity>,
        outputName: String,
        viewportHeightDp: Int,
        scrollY: Int = 0,
    ) {
        val dir = outputDir() ?: return
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val app = activity.applicationContext
        val width = app.resources.displayMetrics.widthPixels
        val density = app.resources.displayMetrics.density
        val height = (viewportHeightDp * density).toInt()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val root = content.getChildAt(0)
        if (scrollY > 0) {
            (root as? android.widget.ScrollView)?.scrollTo(0, scrollY)
            root?.let { findScrollView(it) }?.scrollTo(0, scrollY)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, width, height)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        waitForPreview(activity)
        var bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val background = app.getColor(R.color.app_background)
        canvas.drawColor(background)
        content.draw(canvas)
        if (viewportHeightDp >= 2000) {
            val last = lastContentRow(bitmap, background, width, height)
            val cropHeight = (last + 1 + (24 * density).toInt()).coerceAtMost(height)
            if (cropHeight in 1 until height) {
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, width, cropHeight)
            }
        }
        ScreenshotSupport.writePng(File(dir, "$outputName.png"), bitmap)
    }

    private fun lastContentRow(bitmap: Bitmap, background: Int, width: Int, height: Int): Int {
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var y = height - 1
        while (y >= 0) {
            var rowHasContent = false
            val offset = y * width
            for (x in 0 until width) {
                if (pixels[offset + x] != background) {
                    rowHasContent = true
                    break
                }
            }
            if (rowHasContent) return y
            y--
        }
        return height - 1
    }

    private fun waitForPreview(activity: Activity) {
        val preview = listOf(R.id.main_preview_image, R.id.config_preview_image)
            .firstNotNullOfOrNull { id ->
                runCatching { activity.findViewById<View>(id) }.getOrNull()
            } ?: return
        val caption = listOf(R.id.main_preview_caption, R.id.config_preview_caption)
            .firstNotNullOfOrNull { id ->
                runCatching { activity.findViewById<View>(id) }.getOrNull() as? android.widget.TextView
            }
        val placeholder = activity.getString(R.string.widget_content_description_placeholder)
        val loading = activity.getString(R.string.preview_loading)
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val description = preview.contentDescription?.toString().orEmpty()
            val captionText = caption?.text?.toString().orEmpty()
            if (preview.width > 0 &&
                description.isNotBlank() &&
                description != placeholder &&
                captionText != loading
            ) {
                break
            }
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun findScrollView(view: View): android.widget.ScrollView? {
        if (view is android.widget.ScrollView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findScrollView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun captureMain(
        name: String,
        languageTag: String,
        withWeather: Boolean,
        failed: Boolean = false,
        stale: Boolean = false,
        pinSupported: Boolean = true,
        pinMissing: Boolean = false,
        technicalError: String? = null,
        prefixOverride: String? = null,
        exactName: String? = null,
    ) {
        if (outputDir() == null) return
        prepareApp(languageTag, withWeather, stale)
        if (failed) {
            SharedPrefsWeatherSettings(RuntimeEnvironment.getApplication()).lastError =
                "OPEN_METEO: Open-Meteo network error: no network"
        }
        if (technicalError != null) {
            SharedPrefsWeatherSettings(RuntimeEnvironment.getApplication()).lastError =
                technicalError
        }
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(AppWidgetManager.getInstance(app))
            .setRequestPinAppWidgetSupported(pinSupported)
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create().start()
        controller.get().previewController.nowMillisProvider = { FIXED_NOW_MILLIS }
        controller.resume().visible()
        if (pinMissing) {
            val activity = controller.get()
            activity.findViewById<android.widget.Button>(R.id.pin_widget_button).performClick()
            val manager = AppWidgetManager.getInstance(app)
            val shadow = Shadows.shadowOf(manager)
            val field = shadow.javaClass.getDeclaredField("widgetInfos").apply {
                isAccessible = true
            }
            @Suppress("UNCHECKED_CAST")
            (field.get(shadow) as MutableMap<Int, Any>).clear()
            controller.pause().resume()
        }
        renderActivity(
            controller,
            exactName ?: "${prefixOverride ?: prefix()}_$name",
            viewportHeightDp = 891,
        )
        controller.pause().stop().destroy()
    }

    private fun captureSettings(
        name: String,
        languageTag: String,
        viewportHeightDp: Int = 9000,
        openCollapsed: Boolean = false,
        scrollY: Int = 0,
        prefixOverride: String? = null,
    ) {
        if (outputDir() == null) return
        prepareApp(languageTag, withWeather = true)
        val controller = Robolectric.buildActivity(ConfigActivity::class.java)
            .create().start()
        val activity = controller.get()
        activity.previewController.nowMillisProvider = { FIXED_NOW_MILLIS }
        controller.resume().visible()
        if (openCollapsed) {
            listOf("diagnostics_toggle", "place_coordinates_toggle").forEach { toggleName ->
                val id = activity.resources.getIdentifier(toggleName, "id", activity.packageName)
                if (id != 0) {
                    activity.findViewById<View>(id).performClick()
                }
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        renderActivity(
            controller,
            "${prefixOverride ?: prefix()}_$name",
            viewportHeightDp = viewportHeightDp,
            scrollY = scrollY,
        )
        controller.pause().stop().destroy()
    }

    private fun captureDiagnostics(name: String, languageTag: String) {
        if (outputDir() == null) return
        prepareApp(languageTag, withWeather = true)
        val app = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(
            app.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        val controller = Robolectric.buildActivity(ConfigActivity::class.java)
            .create().start()
        val activity = controller.get()
        activity.previewController.nowMillisProvider = { FIXED_NOW_MILLIS }
        controller.resume().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        activity.findViewById<View>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        renderActivity(
            controller,
            "${prefix()}_$name",
            viewportHeightDp = 3200,
        )
        controller.pause().stop().destroy()
        Settings.Global.putFloat(
            app.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }

    private fun captureLicences(name: String, languageTag: String) {
        if (outputDir() == null) return
        prepareApp(languageTag, withWeather = true)
        val controller = Robolectric.buildActivity(LicencesActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val app = activity.applicationContext
        val width = app.resources.displayMetrics.widthPixels
        val scroll = activity.findViewById<android.widget.ScrollView>(R.id.licences_scroll)
        val inner = scroll.getChildAt(0)
        inner.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val height = inner.measuredHeight.coerceAtLeast(1)
        inner.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(app.getColor(R.color.app_background))
        inner.draw(canvas)
        ScreenshotSupport.writePng(File(outputDir()!!, "${prefix()}_$name.png"), bitmap)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi")
    fun mainEn() = captureMain("main_en", "en", withWeather = true)

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-mdpi")
    fun mainDe() = captureMain("main_de", "de", withWeather = true)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi")
    fun mainNoPinEn() = captureMain("main_no_pin_en", "en", withWeather = true, pinSupported = false)

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-mdpi")
    fun mainNoPinDe() = captureMain("main_no_pin_de", "de", withWeather = true, pinSupported = false)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi")
    fun mainNoDataEn() = captureMain("main_no_data_en", "en", withWeather = false)

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-mdpi")
    fun mainNoDataDe() = captureMain("main_no_data_de", "de", withWeather = false)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi")
    fun mainFailedEn() = captureMain("main_failed_en", "en", withWeather = false, failed = true)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi")
    fun staleEn() = captureMain("stale_en", "en", withWeather = true, stale = true)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h6000dp-mdpi")
    fun settingsEn() = captureSettings("settings_en", "en")

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h6000dp-mdpi")
    fun settingsDe() = captureSettings("settings_de", "de")

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h6000dp-mdpi")
    fun settingsOpenEn() = captureSettings("settings_open_en", "en", openCollapsed = true)

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h6000dp-mdpi")
    fun settingsOpenDe() = captureSettings("settings_open_de", "de", openCollapsed = true)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h6000dp-mdpi", fontScale = 2.0f)
    fun settings200En() = captureSettings("settings_200_en", "en", viewportHeightDp = 14000)

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h6000dp-mdpi", fontScale = 2.0f)
    fun settings200De() = captureSettings("settings_200_de", "de", viewportHeightDp = 14000)

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi", fontScale = 2.0f)
    fun diagnosticsOpen200En() = captureDiagnostics("diagnostics_200_en", "en")

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-mdpi", fontScale = 2.0f)
    fun diagnosticsOpen200De() = captureDiagnostics("diagnostics_200_de", "de")

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-mdpi")
    fun settingsPhoneEn() = captureSettings("settings_phone_scrolled_en", "en", viewportHeightDp = 891, scrollY = 500)

    @Test
    @Config(qualifiers = "en-rUS-w891dp-h411dp-land-mdpi")
    fun settingsLandscapeEn() = captureSettings("settings_landscape_en", "en", viewportHeightDp = 411)

    @Test
    @Config(qualifiers = "de-rDE-w891dp-h411dp-land-mdpi")
    fun settingsLandscapeDe() = captureSettings("settings_landscape_de", "de", viewportHeightDp = 411)

    @Test
    @Config(qualifiers = "en-rUS-w891dp-h411dp-land-mdpi")
    fun settingsLandscapeScrolledEn() = captureSettings(
        "settings_landscape_scrolled_en",
        "en",
        viewportHeightDp = 411,
        scrollY = 300,
    )



    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-420dpi")
    fun mainPinMissing420En() = captureMain(
        "main_pin_missing_en",
        "en",
        withWeather = true,
        pinMissing = true,
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-420dpi")
    fun mainPinMissing420De() = captureMain(
        "main_pin_missing_de",
        "de",
        withWeather = true,
        pinMissing = true,
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-420dpi")
    fun mainFresh420En() = captureMain(
        "fresh",
        "en",
        withWeather = false,
        exactName = "main_fresh_en",
    )

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-420dpi")
    fun mainFresh420De() = captureMain(
        "fresh",
        "de",
        withWeather = false,
        exactName = "main_fresh_de",
    )

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-420dpi")
    fun mainOpenMeteoNoBreezy420En() = captureMain(
        "main_open_meteo_no_breezy_en",
        "en",
        withWeather = true,
        technicalError =
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found",
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-420dpi")
    fun mainOpenMeteoNoBreezy420De() = captureMain(
        "main_open_meteo_no_breezy_de",
        "de",
        withWeather = true,
        technicalError =
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found",
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-420dpi")
    fun main420En() = captureMain("main_en", "en", withWeather = true, prefixOverride = "after420")

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-420dpi")
    fun main420De() = captureMain("main_de", "de", withWeather = true, prefixOverride = "after420")

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-420dpi")
    fun settings420En() = captureSettings(
        "settings_en",
        "en",
        viewportHeightDp = 4200,
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-420dpi")
    fun settings420De() = captureSettings(
        "settings_de",
        "de",
        viewportHeightDp = 4200,
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-420dpi")
    fun settingsOpen420En() = captureSettings(
        "settings_open_en",
        "en",
        viewportHeightDp = 6200,
        openCollapsed = true,
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-420dpi")
    fun settingsOpen420De() = captureSettings(
        "settings_open_de",
        "de",
        viewportHeightDp = 6200,
        openCollapsed = true,
        prefixOverride = "after420",
    )

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h6000dp-mdpi")
    fun licencesEn() = captureLicences("licences_en", "en")

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h6000dp-mdpi")
    fun licencesDe() = captureLicences("licences_de", "de")
}
