// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowAppWidgetManager
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherDataSource
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MainActivityTest {

    private lateinit var previousTimeZone: TimeZone
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private val updatedAt: Long = ZonedDateTime.now(ZoneId.of("Europe/Berlin"))
        .withHour(21)
        .withMinute(2)
        .withSecond(0)
        .withNano(0)
        .toInstant()
        .toEpochMilli()

    @Before
    fun setUp() {
        previousTimeZone = TimeZone.getDefault()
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
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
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
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousTimeZone)
    }

    private fun snapshot(source: WeatherSource) = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41, "State of Berlin", "Germany"),
        current = Current(tempC = 8.0, condition = Condition.CLOUDY, isDay = false),
        daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.RAIN)),
        updatedAt = updatedAt,
        source = source,
    )

    private fun setPinSupported(supported: Boolean) {
        Shadows.shadowOf(AppWidgetManager.getInstance(context))
            .setRequestPinAppWidgetSupported(supported)
    }

    private fun layoutMain(activity: MainActivity) {
        val width = context.resources.displayMetrics.widthPixels
        val height = context.resources.displayMetrics.heightPixels
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, width, height)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (activity.previewController.completedVersion >= 1) return
            Thread.sleep(10)
        }
        error("main preview did not render")
    }

    @Test
    fun `main screen builds its status from BuildConfig version without the feature list`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val status = controller.get().findViewById<TextView>(R.id.main_status).text.toString()
        assertEquals("Version ${BuildConfig.VERSION_NAME}", status)
        assertFalse(status.contains("rows"))
        assertFalse(status.contains("forecast days"))
        assertFalse(status.contains("tap targets"))
        assertFalse(status.contains("0.8.0"))
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `main screen version status is localized without the feature list`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val status = controller.get().findViewById<TextView>(R.id.main_status).text.toString()
        assertEquals("Version ${BuildConfig.VERSION_NAME}", status)
        assertFalse(status.contains("Zeilen"))
        assertFalse(status.contains("0.8.0"))
        controller.pause().stop().destroy()
    }

    @Test
    fun `main screen shows title subtitle preview and example when there is no weather`() {
        setPinSupported(true)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        layoutMain(activity)
        assertEquals("bitweather", activity.findViewById<TextView>(R.id.main_title).text.toString())
        assertEquals(
            "Pixel weather for your home screen",
            activity.findViewById<TextView>(R.id.main_subtitle).text.toString(),
        )
        assertEquals("No weather yet", activity.findViewById<TextView>(R.id.main_weather_status).text.toString())
        assertEquals(View.GONE, activity.findViewById<View>(R.id.main_weather_error).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.main_refresh_button).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.main_place_hint_container).visibility)
        assertEquals(
            "Choose your place to see its weather.",
            activity.findViewById<TextView>(R.id.main_place_hint).text.toString(),
        )
        assertEquals(
            "Choose place",
            activity.findViewById<Button>(R.id.main_choose_place_button).text.toString(),
        )
        val preview = activity.findViewById<WidgetPreviewView>(R.id.main_preview_image)
        assertNotNull(preview.contentDescription)
        assertTrue(preview.contentDescription.toString().startsWith("Weather widget."))
        assertEquals(
            "Example weather",
            activity.findViewById<TextView>(R.id.main_preview_caption).text.toString(),
        )
        assertEquals(View.VISIBLE, activity.findViewById<TextView>(R.id.main_preview_caption).visibility)
        assertFalse(preview.isClickable)
        assertFalse(preview.hasOnClickListeners())
        assertFalse(preview.performClick())
        controller.pause().stop().destroy()
    }

    @Test
    fun `pin button hides and instruction appears when the launcher cannot pin`() {
        setPinSupported(false)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.pin_widget_button).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.main_pin_unsupported).visibility)
        assertEquals(
            "Touch and hold your home screen, then choose Widgets.",
            activity.findViewById<TextView>(R.id.main_pin_unsupported).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `pin button is the primary action when the launcher supports pinning`() {
        setPinSupported(true)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.pin_widget_button).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.main_pin_unsupported).visibility)
        assertEquals(
            "Add widget",
            activity.findViewById<Button>(R.id.pin_widget_button).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `cached Open-Meteo weather shows status line and place hint that opens place search`() {
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(
            "Berlin, updated at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        assertEquals(View.GONE, activity.findViewById<View>(R.id.main_refresh_button).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.main_place_hint_container).visibility)
        assertEquals(
            "This is the weather for Berlin. Choose your place.",
            activity.findViewById<TextView>(R.id.main_place_hint).text.toString(),
        )
        activity.findViewById<Button>(R.id.main_choose_place_button).performClick()
        val intent = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(ConfigActivity::class.java.name, intent.component?.className)
        assertTrue(intent.getBooleanExtra(ConfigActivity.EXTRA_FOCUS_PLACE_SEARCH, false))
        controller.pause().stop().destroy()
    }

    @Test
    fun `place hint stays hidden for Breezy, a chosen place, or a legacy other place`() {
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.BREEZY))
        var controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(
            View.GONE,
            controller.get().findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        controller.pause().stop().destroy()

        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        SharedPrefsWeatherSettings(context).manualPlaceChosen = true
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(
            View.GONE,
            controller.get().findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        controller.pause().stop().destroy()

        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        SharedPrefsWeatherSettings(context).apply {
            manualName = "München"
            manualLat = 48.1372
            manualLon = 11.5756
        }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(
            View.GONE,
            controller.get().findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `place hint stays hidden when the remembered Breezy place is used`() {
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        SharedPrefsWeatherSettings(context).lastBreezyPlace =
            Place("Hamburg", 53.55, 9.99, "Hamburg", "Germany")
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(
            View.GONE,
            controller.get().findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `German main screen localizes status and place hint`() {
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(
            "Pixelwetter für deinen Startbildschirm",
            activity.findViewById<TextView>(R.id.main_subtitle).text.toString(),
        )
        assertEquals(
            "Berlin, aktualisiert um 21:02, von Open-Meteo",
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        assertEquals(
            "Das ist das Wetter für Berlin. Wähle deinen Ort.",
            activity.findViewById<TextView>(R.id.main_place_hint).text.toString(),
        )
        assertEquals(
            "Ort wählen",
            activity.findViewById<Button>(R.id.main_choose_place_button).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `failed refresh shows one short plain sentence next to the status`() {
        SharedPrefsWeatherSettings(context).lastError =
            "OPEN_METEO: Open-Meteo network error: Unable to resolve host"
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals("No weather yet", activity.findViewById<TextView>(R.id.main_weather_status).text.toString())
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.main_weather_error).visibility)
        assertEquals(
            "No internet connection.",
            activity.findViewById<TextView>(R.id.main_weather_error).text.toString(),
        )
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.main_refresh_button).visibility)
        controller.pause().stop().destroy()
    }

    @Test
    fun `repository and licences buttons open the expected destinations`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.main_source_code_button).performClick()
        val browserIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, browserIntent.action)
        assertEquals(
            Uri.parse(context.getString(R.string.project_url)),
            browserIntent.data,
        )
        assertEquals(
            "https://github.com/upbox-org/bitweather",
            context.getString(R.string.project_url),
        )
        activity.findViewById<Button>(R.id.main_licences_button).performClick()
        val licencesIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(LicencesActivity::class.java.name, licencesIntent.component?.className)
        controller.pause().stop().destroy()
    }

    private fun appWidgetManager(): AppWidgetManager =
        AppWidgetManager.getInstance(context)

    private fun widgetCount(): Int = appWidgetManager().getAppWidgetIds(
        ComponentName(context, BitweatherWidgetProvider::class.java),
    ).size

    private fun addWidgets(count: Int) {
        Shadows.shadowOf(appWidgetManager()).createWidgets(
            BitweatherWidgetProvider::class.java,
            R.layout.widget_bitweather,
            count,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun removeAllWidgets() {
        val shadow = Shadows.shadowOf(appWidgetManager())
        val field = shadow.javaClass.getDeclaredField("widgetInfos")
        field.isAccessible = true
        (field.get(shadow) as MutableMap<Int, Any>).clear()
    }

    private fun visibleMissing(activity: MainActivity): Boolean =
        activity.findViewById<View>(R.id.main_pin_missing).visibility == View.VISIBLE

    @Test
    fun `pin arrived, removed later, and a newer widget arrives again`() {
        setPinSupported(true)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(0, widgetCount())
        activity.findViewById<Button>(R.id.pin_widget_button).performClick()
        assertEquals(1, widgetCount())
        // First return: the widget placed during the dialog exists, so no hint.
        controller.pause().resume()
        assertFalse(visibleMissing(activity))
        // Second return: the launcher dropped the widget after going home.
        removeAllWidgets()
        controller.pause().resume()
        assertTrue("removed widget must show the hint", visibleMissing(activity))
        // Third return: a new widget arrived; the hint disappears again.
        addWidgets(1)
        controller.pause().resume()
        assertFalse(visibleMissing(activity))
        controller.pause().stop().destroy()
    }

    @Test
    fun `fresh activity shows no pin hint without a remembered count`() {
        setPinSupported(true)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertFalse(visibleMissing(activity))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.main_pin_missing).visibility)
        controller.pause().stop().destroy()
    }

    @Test
    fun `pin cancelled or not arrived shows the missing line until a widget appears`() {
        setPinSupported(true)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.pin_widget_button).performClick()
        // The launcher dropped or cancelled the request: no widget arrived.
        removeAllWidgets()
        assertEquals(0, widgetCount())
        controller.pause().resume()
        assertTrue(visibleMissing(activity))
        assertEquals(
            "No widget there? Touch and hold your home screen, then choose Widgets.",
            activity.findViewById<TextView>(R.id.main_pin_missing).text.toString(),
        )
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.pin_widget_button).visibility)
        // Still nothing on the next resume.
        controller.pause().resume()
        assertTrue(visibleMissing(activity))
        // A later widget arrives; the next resume hides the line.
        addWidgets(1)
        controller.pause().resume()
        assertFalse(visibleMissing(activity))
        controller.pause().stop().destroy()
    }

    @Test
    fun `fewer widgets than before counts as not arrived`() {
        setPinSupported(true)
        addWidgets(1)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(1, widgetCount())
        activity.findViewById<Button>(R.id.pin_widget_button).performClick()
        removeAllWidgets()
        assertEquals(0, widgetCount())
        controller.pause().resume()
        assertTrue(visibleMissing(activity))
        controller.pause().stop().destroy()
    }

    @Test
    fun `pending pin count survives rotation`() {
        setPinSupported(true)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.pin_widget_button).performClick()
        removeAllWidgets()
        val state = Bundle()
        controller.pause().saveInstanceState(state).stop().destroy()

        val recreated = Robolectric.buildActivity(MainActivity::class.java).setup(state)
        val second = recreated.get()
        assertTrue("missing line returns after rotation", visibleMissing(second))
        addWidgets(1)
        recreated.pause().resume()
        assertFalse(visibleMissing(second))
        recreated.pause().stop().destroy()
    }

    @Suppress("UNCHECKED_CAST")
    private fun removeOneWidget() {
        val shadow = Shadows.shadowOf(appWidgetManager())
        val field = shadow.javaClass.getDeclaredField("widgetInfos")
        field.isAccessible = true
        val widgets = field.get(shadow) as MutableMap<Int, Any>
        widgets.remove(widgets.keys.first())
    }

    @Test
    fun `remaining widget stays quiet after a second was pinned and one removed`() {
        setPinSupported(true)
        addWidgets(1)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(1, widgetCount())
        activity.findViewById<Button>(R.id.pin_widget_button).performClick()
        assertEquals(2, widgetCount())
        controller.pause().resume()
        assertFalse(visibleMissing(activity))
        removeOneWidget()
        assertEquals(1, widgetCount())
        controller.pause().resume()
        assertFalse("a remaining widget must not show the missing hint", visibleMissing(activity))
        removeAllWidgets()
        assertEquals(0, widgetCount())
        controller.pause().resume()
        assertTrue("no widget left must show the hint", visibleMissing(activity))
        controller.pause().stop().destroy()
    }

    @Test
    fun `arrival survives rotation when one of two widgets is removed`() {
        setPinSupported(true)
        addWidgets(1)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.pin_widget_button).performClick()
        assertEquals(2, widgetCount())
        controller.pause().resume()
        assertFalse(visibleMissing(activity))
        removeOneWidget()
        val state = Bundle()
        controller.pause().saveInstanceState(state).stop().destroy()

        val recreated = Robolectric.buildActivity(MainActivity::class.java).setup(state)
        val second = recreated.get()
        assertEquals(1, widgetCount())
        assertFalse("remaining widget after rotation must not show hint", visibleMissing(second))
        removeAllWidgets()
        recreated.pause().resume()
        assertTrue("removing the last widget must show the hint", visibleMissing(second))
        recreated.pause().stop().destroy()
    }

    @Test
    fun `second widget next to an existing one counts as arrived`() {
        setPinSupported(true)
        addWidgets(1)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(1, widgetCount())
        activity.findViewById<Button>(R.id.pin_widget_button).performClick()
        assertEquals(2, widgetCount())
        controller.pause().resume()
        assertFalse(visibleMissing(activity))
        controller.pause().stop().destroy()
    }
    @Test
    fun `automatic mode hides Breezy absence when Open-Meteo succeeds`() {
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        SharedPrefsWeatherSettings(context).lastError =
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found"
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.main_weather_error).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.main_refresh_button).visibility)
        controller.pause().stop().destroy()
    }

    @Test
    fun `automatic mode shows Open-Meteo failure instead of ignored Breezy absence`() {
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        SharedPrefsWeatherSettings(context).lastError =
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found | " +
            "OPEN_METEO: HttpException: Open-Meteo returned HTTP 500"
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val error = activity.findViewById<TextView>(R.id.main_weather_error)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals("The weather service did not answer.", error.text.toString())
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.main_refresh_button).visibility)
        controller.pause().stop().destroy()
    }

    @Test
    fun `automatic mode keeps a connected Breezy failure after Open-Meteo fallback`() {
        val info = android.content.pm.PackageInfo().apply {
            packageName = "org.breezyweather"
            applicationInfo = android.content.pm.ApplicationInfo().apply {
                packageName = "org.breezyweather"
                enabled = true
            }
        }
        (Shadows.shadowOf(context.packageManager) as
            org.robolectric.shadows.ShadowPackageManager).installPackage(info)
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions("org.breezyweather.READ_PROVIDER")
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        SharedPrefsWeatherSettings(context).lastError =
            "BREEZY: BreezyDataSharingDisabledException: Breezy Weather data sharing is disabled"
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val error = activity.findViewById<TextView>(R.id.main_weather_error)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals("Data sharing is turned off in Breezy Weather.", error.text.toString())
        controller.pause().stop().destroy()
    }

    private class BlockingSource(override val source: WeatherSource) : WeatherDataSource {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        lateinit var result: WeatherSnapshot

        override fun fetch(place: Place?): WeatherSnapshot {
            started.countDown()
            try {
                release.await()
                return result
            } finally {
                finished.countDown()
            }
        }
    }

    private fun widgetDescription(manager: ShadowAppWidgetManager, id: Int): String? =
        manager.getViewFor(id)?.findViewById<ImageView>(R.id.widget_bitmap)
            ?.contentDescription?.toString()

    @Test
    fun `leaving main screen during refresh keeps result and updates widgets`() {
        val providerInfo = AppWidgetProviderInfo().apply {
            provider = ComponentName(context, BitweatherWidgetProvider::class.java)
        }
        val shadowManager = Shadows.shadowOf(AppWidgetManager.getInstance(context))
            as ShadowAppWidgetManager
        shadowManager.addBoundWidget(41, providerInfo)
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        BitweatherWidgetProvider.updateAllWidgets(context)
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val source = BlockingSource(WeatherSource.OPEN_METEO)
        source.result = snapshot(WeatherSource.OPEN_METEO).copy(
            place = Place("München", 48.1372, 11.5756),
        )
        val fakeRepository = WeatherRepository(
            source,
            source,
            FileWeatherCache.forContext(context),
            settings,
        )
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.repository = fakeRepository
        activity.findViewById<Button>(R.id.main_refresh_button).performClick()
        assertTrue("refresh did not start", source.started.await(5, TimeUnit.SECONDS))
        controller.pause().stop().destroy()
        source.release.countDown()
        assertTrue("refresh did not finish", source.finished.await(5, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            (FileWeatherCache.forContext(context).read()?.place?.name != "München" ||
                !widgetDescription(shadowManager, 41).orEmpty().contains("München"))
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertNull("leaving the screen stored an error", settings.lastError)
        assertEquals(
            "München",
            FileWeatherCache.forContext(context).read()?.place?.name,
        )
        assertTrue(
            widgetDescription(shadowManager, 41).orEmpty().contains("München"),
        )
    }

    private fun installBreezyPackage() {
        val info = android.content.pm.PackageInfo().apply {
            packageName = "org.breezyweather"
            applicationInfo = android.content.pm.ApplicationInfo().apply {
                packageName = "org.breezyweather"
                enabled = true
            }
        }
        (Shadows.shadowOf(context.packageManager) as
            org.robolectric.shadows.ShadowPackageManager).installPackage(info)
    }

    private fun installConnectedBreezy() {
        installBreezyPackage()
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions("org.breezyweather.READ_PROVIDER")
    }

    @Test
    fun `fresh place hint hides when Breezy is connected`() {
        installConnectedBreezy()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(
            View.GONE,
            controller.get().findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `fresh place hint shows in Open-Meteo only even when Breezy is connected`() {
        installConnectedBreezy()
        SharedPrefsWeatherSettings(context).mode = SourceMode.OPEN_METEO_ONLY
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(
            View.VISIBLE,
            activity.findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        assertEquals(
            "Choose your place to see its weather.",
            activity.findViewById<TextView>(R.id.main_place_hint).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `German fresh place hint is localized`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(
            "Wähle deinen Ort, dann siehst du sein Wetter.",
            activity.findViewById<TextView>(R.id.main_place_hint).text.toString(),
        )
        assertEquals(
            "Ort wählen",
            activity.findViewById<Button>(R.id.main_choose_place_button).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `weather notification updates visible main screen only between onStart and onStop`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        activity.previewController.nowMillisProvider = { updatedAt }
        // Before onStart the observer is not registered.
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(context)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            "No weather yet",
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        controller.start().resume()
        layoutMain(activity)
        assertEquals(
            "Berlin, updated at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        val versionBefore = activity.previewController.completedVersion
        val munich = snapshot(WeatherSource.OPEN_METEO).copy(
            place = Place("München", 48.1372, 11.5756),
        )
        FileWeatherCache.forContext(context).write(munich)
        org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(context)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            (activity.findViewById<TextView>(R.id.main_weather_status).text.toString() !=
                "München, updated at 21:02, from Open-Meteo" ||
                activity.previewController.completedVersion <= versionBefore)
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(
            "München, updated at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        assertTrue(activity.previewController.completedVersion > versionBefore)
        controller.pause().stop()
        val versionStopped = activity.previewController.completedVersion
        val hamburg = snapshot(WeatherSource.OPEN_METEO).copy(
            place = Place("Hamburg", 53.55, 9.99),
        )
        FileWeatherCache.forContext(context).write(hamburg)
        org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(context)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            "München, updated at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        assertEquals(versionStopped, activity.previewController.completedVersion)
        controller.start().resume()
        assertEquals(
            "Hamburg, updated at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    private fun assertBreezyOnlyHasNoHint(
        withOldSnapshot: Boolean,
        lastError: String,
        expectedError: String,
    ) {
        SharedPrefsWeatherSettings(context).mode = SourceMode.BREEZY_ONLY
        SharedPrefsWeatherSettings(context).lastError = lastError
        if (withOldSnapshot) {
            FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(
            View.GONE,
            activity.findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        val error = activity.findViewById<TextView>(R.id.main_weather_error)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals(expectedError, error.text.toString())
        assertEquals(
            if (withOldSnapshot) {
                "Berlin, updated at 21:02, from Open-Meteo"
            } else {
                "No weather yet"
            },
            activity.findViewById<TextView>(R.id.main_weather_status).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `Breezy only without Breezy shows no hint without a snapshot`() {
        assertBreezyOnlyHasNoHint(
            withOldSnapshot = false,
            lastError = "BREEZY: ProviderAbsentException: No Breezy Weather installation found",
            expectedError = "Breezy Weather is not installed.",
        )
    }

    @Test
    fun `Breezy only without Breezy shows no hint with an old snapshot`() {
        assertBreezyOnlyHasNoHint(
            withOldSnapshot = true,
            lastError = "BREEZY: ProviderAbsentException: No Breezy Weather installation found",
            expectedError = "Breezy Weather is not installed.",
        )
    }

    @Test
    fun `Breezy only without access shows no hint without a snapshot`() {
        installBreezyPackage()
        assertBreezyOnlyHasNoHint(
            withOldSnapshot = false,
            lastError = "BREEZY: PermissionMissingException: Breezy permission " +
                "org.breezyweather.READ_PROVIDER is not granted",
            expectedError = "Access to Breezy Weather is not allowed.",
        )
    }

    @Test
    fun `Breezy only without access shows no hint with an old snapshot`() {
        installBreezyPackage()
        assertBreezyOnlyHasNoHint(
            withOldSnapshot = true,
            lastError = "BREEZY: PermissionMissingException: Breezy permission " +
                "org.breezyweather.READ_PROVIDER is not granted",
            expectedError = "Access to Breezy Weather is not allowed.",
        )
    }

    @Test
    fun `Open-Meteo only shows the old-snapshot hint like automatic mode`() {
        SharedPrefsWeatherSettings(context).mode = SourceMode.OPEN_METEO_ONLY
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(
            View.VISIBLE,
            activity.findViewById<View>(R.id.main_place_hint_container).visibility,
        )
        assertEquals(
            "This is the weather for Berlin. Choose your place.",
            activity.findViewById<TextView>(R.id.main_place_hint).text.toString(),
        )
        controller.pause().stop().destroy()
    }

}
