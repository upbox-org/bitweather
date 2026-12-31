// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Looper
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowPackageManager
import org.robolectric.shadows.ShadowToast
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetTapResolverTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val app: Application get() = context as Application
    private val settings: SharedPrefsWeatherSettings get() = SharedPrefsWeatherSettings(context)
    private var previousTimeZone: TimeZone? = null

    @Before
    fun setUp() {
        previousTimeZone = TimeZone.getDefault()
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(WidgetConfigState.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        FileWeatherCache.forContext(context).let { cache ->
            context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
            cache.write(snapshot(WeatherSource.OPEN_METEO))
        }
        removeBreezy()
    }

    @After
    fun tearDown() {
        previousTimeZone?.let { TimeZone.setDefault(it) }
    }

    private fun snapshot(
        source: WeatherSource,
        lat: Double = 52.52,
        lon: Double = 13.41,
    ) = WeatherSnapshot(
        place = Place("Berlin", lat, lon),
        current = Current(4.2, Condition.RAIN, true),
        daily = emptyList(),
        updatedAt = 1_800_000_000_000L,
        source = source,
    )

    private fun installBreezy(packageName: String = "org.breezyweather") {
        val info = PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                enabled = true
            }
        }
        (Shadows.shadowOf(context.packageManager) as ShadowPackageManager).installPackage(info)
    }

    private fun removeBreezy(packageName: String = "org.breezyweather") {
        runCatching {
            (Shadows.shadowOf(context.packageManager) as ShadowPackageManager).removePackage(packageName)
        }
    }

    private fun tap(
        action: WidgetTapAction,
        column: Int = -1,
        date: String? = null,
    ): ActivityController<BreezyForecastTapActivity> {
        val intent = Intent(context, BreezyForecastTapActivity::class.java)
            .putExtra(WidgetTapIntents.EXTRA_ACTION, action.name)
        if (column >= 0) intent.putExtra(WidgetTapIntents.EXTRA_COLUMN, column)
        if (date != null) intent.putExtra(WidgetTapIntents.EXTRA_DATE, date)
        return Robolectric.buildActivity(BreezyForecastTapActivity::class.java, intent).setup()
    }

    private fun awaitLookup() {
        Thread.getAllStackTraces().keys
            .filter { it.name == "breezy-forecast-index" }
            .forEach { it.join(10_000L) }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun nextStarted(): Intent? = Shadows.shadowOf(app).nextStartedActivity

    @Test
    fun `source rule picks Breezy or Open-Meteo for every combination`() {
        val cases = listOf(
            Triple(false, SourceMode.AUTO, WeatherSource.OPEN_METEO) to WeatherTapTarget.OPEN_METEO_MAP,
            Triple(false, SourceMode.AUTO, WeatherSource.BREEZY) to WeatherTapTarget.OPEN_METEO_MAP,
            Triple(false, SourceMode.BREEZY_ONLY, WeatherSource.BREEZY) to WeatherTapTarget.OPEN_METEO_MAP,
            Triple(true, SourceMode.AUTO, WeatherSource.OPEN_METEO) to WeatherTapTarget.BREEZY,
            Triple(true, SourceMode.BREEZY_ONLY, WeatherSource.OPEN_METEO) to WeatherTapTarget.BREEZY,
            Triple(true, SourceMode.OPEN_METEO_ONLY, WeatherSource.BREEZY) to WeatherTapTarget.BREEZY,
            Triple(true, SourceMode.OPEN_METEO_ONLY, WeatherSource.OPEN_METEO) to WeatherTapTarget.OPEN_METEO_MAP,
        )
        for ((condition, expected) in cases) {
            val (installed, mode, source) = condition
            if (installed) installBreezy() else removeBreezy()
            settings.mode = mode
            assertEquals(
                "installed=$installed mode=$mode source=$source",
                expected,
                WeatherTapPolicy.target(context, snapshot(source)),
            )
        }
    }

    @Test
    fun `Open-Meteo map links cover place detail forecast today and other UTC day`() {
        assertEquals(
            "https://maps.open-meteo.com/#8/52.52/13.41",
            OpenMeteoMapLinks.placeUrl(52.52, 13.41),
        )
        assertEquals(
            "https://maps.open-meteo.com/#8/0.00/0.00",
            OpenMeteoMapLinks.placeUrl(-0.001, 0.0),
        )
        assertEquals(
            "https://maps.open-meteo.com/?variable=precipitation#8/48.14/11.58",
            OpenMeteoMapLinks.detailUrl(48.1372, 11.5756),
        )
        val kiritimati = ZoneId.of("Pacific/Kiritimati")
        val today = LocalDate.parse("2026-12-20")
        assertEquals(
            "https://maps.open-meteo.com/#8/1.87/-157.40",
            OpenMeteoMapLinks.forecastUrl(1.87, -157.40, "2026-12-20", today, kiritimati),
        )
        assertEquals(
            "https://maps.open-meteo.com/#8/1.87/-157.40",
            OpenMeteoMapLinks.forecastUrl(1.87, -157.40, null, today, kiritimati),
        )
        val utcTime = OpenMeteoMapLinks.forecastUrl(1.87, -157.40, "2026-12-23", today, kiritimati)
        assertEquals(
            "https://maps.open-meteo.com/?time=2026-12-22T2200#8/1.87/-157.40",
            utcTime,
        )
        val time = Regex("time=([^#]+)").find(utcTime)!!.groupValues[1]
        assertEquals(15, time.length)
    }

    @Test
    fun `browser url uses weather place else manual settings place`() {
        settings.mode = SourceMode.AUTO
        val now = LocalDate.parse("2026-12-20").atTime(12, 0)
            .atZone(ZoneId.of("Pacific/Kiritimati")).toInstant().toEpochMilli()
        val zone = ZoneId.of("Pacific/Kiritimati")
        val weather = snapshot(WeatherSource.OPEN_METEO, 1.87, -157.40)
        assertEquals(
            "https://maps.open-meteo.com/#8/1.87/-157.40",
            WidgetTapResolver.browserUrl(context, WidgetTapAction.WEATHER_TOP, null, weather, now, zone),
        )
        assertEquals(
            "https://maps.open-meteo.com/?variable=precipitation#8/1.87/-157.40",
            WidgetTapResolver.browserUrl(context, WidgetTapAction.DETAIL, null, weather, now, zone),
        )
        assertEquals(
            "https://maps.open-meteo.com/?time=2026-12-22T2200#8/1.87/-157.40",
            WidgetTapResolver.browserUrl(context, WidgetTapAction.FORECAST, "2026-12-23", weather, now, zone),
        )
        assertEquals(
            "https://maps.open-meteo.com/#8/1.87/-157.40",
            WidgetTapResolver.browserUrl(context, WidgetTapAction.FORECAST, null, weather, now, zone),
        )
        settings.manualLat = 52.52
        settings.manualLon = 13.41
        assertEquals(
            "https://maps.open-meteo.com/#8/52.52/13.41",
            WidgetTapResolver.browserUrl(context, WidgetTapAction.WEATHER_PLACE, null, null, now, zone),
        )
    }

    @Test
    fun `Open-Meteo only with Breezy installed opens browser map not Breezy`() {
        installBreezy()
        settings.mode = SourceMode.OPEN_METEO_ONLY
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val tap = tap(WidgetTapAction.FORECAST, column = 1, date = "2026-12-23")
        awaitLookup()
        val started = nextStarted()
        assertNotNull(started)
        assertEquals(Intent.ACTION_VIEW, started!!.action)
        assertTrue(
            "browser intent must start in its own task",
            started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0,
        )
        assertEquals(
            "https://maps.open-meteo.com/?time=2026-12-23T1200#8/52.52/13.41",
            started.data.toString(),
        )
        assertNull("browser is opened once", nextStarted())
        assertTrue(tap.get().isFinishing)
    }

    @Test
    fun `timeout map decision uses NEW_TASK and the same url`() {
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val decision = WidgetTapResolver.timeoutDecision(context, WidgetTapAction.WEATHER_PLACE, null)
        assertTrue(decision is WidgetTapDecision.Launch)
        val launch = decision as WidgetTapDecision.Launch
        assertEquals(Intent.ACTION_VIEW, launch.intent.action)
        assertTrue(launch.intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals("https://maps.open-meteo.com/#8/52.52/13.41", launch.intent.data.toString())
    }

    @Test
    fun `opening sign is shown only for a Breezy target`() {
        assertFalse(WidgetTapResolver.openingSignAllowed(WeatherTapTarget.OPEN_METEO_MAP))
        assertTrue(WidgetTapResolver.openingSignAllowed(WeatherTapTarget.BREEZY))
    }

    @Test
    fun `debug map tap log names only variable or time without coordinates`() {
        settings.mode = SourceMode.OPEN_METEO_ONLY
        FileWeatherCache.forContext(context).write(snapshot(WeatherSource.OPEN_METEO, 12.34, 56.78))
        ShadowLog.clear()
        var target: WeatherTapTarget? = null
        val decision = WidgetTapResolver.resolve(context, WidgetTapAction.DETAIL, -1, null) {
            target = it
        }
        assertTrue(target == WeatherTapTarget.OPEN_METEO_MAP)
        assertTrue(decision is WidgetTapDecision.Launch)
        val launch = decision as WidgetTapDecision.Launch
        assertTrue(launch.intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        val logs = ShadowLog.getLogsForTag("bitweather").map { it.msg }
        assertTrue(logs.contains("map tap: variable=precipitation"))
        assertFalse(logs.any { it.contains("12.34") || it.contains("56.78") })
    }

    @Test
    fun `Breezy only without Breezy shows short toast and opens nothing`() {
        settings.mode = SourceMode.BREEZY_ONLY
        val tap = tap(WidgetTapAction.WEATHER_PLACE)
        awaitLookup()
        assertNull(nextStarted())
        assertEquals(
            context.getString(R.string.widget_breezy_missing),
            ShadowToast.getTextOfLatestToast(),
        )
        assertTrue(tap.get().isFinishing)
    }

    @Test
    fun `no browser shows short toast and opens nothing else`() {
        Shadows.shadowOf(app).checkActivities(true)
        val tap = tap(WidgetTapAction.WEATHER_PLACE)
        awaitLookup()
        assertNull(nextStarted())
        assertEquals(
            context.getString(R.string.widget_no_browser_found),
            ShadowToast.getTextOfLatestToast(),
        )
        assertTrue(tap.get().isFinishing)
    }

    @Test
    fun `missing clock and calendar show short toasts and nothing else`() {
        val clock = tap(WidgetTapAction.CLOCK_MISSING)
        assertNull(nextStarted())
        assertEquals(context.getString(R.string.widget_no_clock_found), ShadowToast.getTextOfLatestToast())
        assertTrue(clock.get().isFinishing)
        clock.pause().stop().destroy()

        val calendar = tap(WidgetTapAction.CALENDAR_MISSING)
        assertNull(nextStarted())
        assertEquals(context.getString(R.string.widget_no_calendar_found), ShadowToast.getTextOfLatestToast())
        assertTrue(calendar.get().isFinishing)
        calendar.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `missing target toasts are localized in German`() {
        val clock = tap(WidgetTapAction.CLOCK_MISSING)
        assertEquals("Keine Uhr-App gefunden", ShadowToast.getTextOfLatestToast())
        clock.pause().stop().destroy()
        val calendar = tap(WidgetTapAction.CALENDAR_MISSING)
        assertEquals("Keine Kalender-App gefunden", ShadowToast.getTextOfLatestToast())
        calendar.pause().stop().destroy()
    }
}
