// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.AlarmClock as AlarmClockProvider
import android.view.View
import android.widget.FrameLayout
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowPackageManager
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetTapTargetsTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val packageManager get() = context.packageManager
    private val shadowPackageManager get() = Shadows.shadowOf(packageManager) as ShadowPackageManager

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun installLaunchable(packageName: String, className: String): ComponentName {
        val component = ComponentName(packageName, "$packageName.$className")
        val info = shadowPackageManager.addActivityIfNotPresent(component)
        info.enabled = true
        val filter = IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        shadowPackageManager.addIntentFilterForActivity(component, filter)
        return component
    }

    private fun installSystemResolvers(): ResolveInfo {
        val clockResolve = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.example.systemclock"
                name = "ClockActivity"
            }
        }
        shadowPackageManager.addResolveInfoForIntent(
            Intent(AlarmClockProvider.ACTION_SHOW_ALARMS),
            clockResolve,
        )
        val calendarResolve = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.example.systemcalendar"
                name = "CalendarActivity"
            }
        }
        shadowPackageManager.addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/1234")),
            calendarResolve,
        )
        return clockResolve
    }

    private fun snapshot(): WeatherSnapshot {
        val daily = listOf(
            Daily("2026-12-17", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-18", 3.0, 0.0, Condition.CLEAR),
            Daily("2026-12-19", 1.0, -3.0, Condition.FOG),
            Daily("2026-12-20", 2.0, -2.0, Condition.PARTLY_CLOUDY),
            Daily("2026-12-21", 2.0, -2.0, Condition.WIND),
        )
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(4.2, Condition.RAIN, false),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
        )
    }

    @Test
    fun `manifest queries MAIN LAUNCHER and never requests QUERY_ALL_PACKAGES`() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.first { it.isFile }.readText()
        assertFalse(
            "QUERY_ALL_PACKAGES must not be requested",
            manifest.contains("QUERY_ALL_PACKAGES"),
        )
        val queries = Regex("""<queries>(.*?)</queries>""", RegexOption.DOT_MATCHES_ALL)
            .find(manifest)?.groupValues?.get(1) ?: error("manifest has no <queries>")
        assertTrue(queries.contains("android.intent.action.MAIN"))
        assertTrue(queries.contains("android.intent.category.LAUNCHER"))
    }

    @Test
    fun `installed launchable apps are listed and selected app launches explicitly`() {
        val fakeClock = installLaunchable("com.example.clockapp", "ClockActivity")
        val fakeCalendar = installLaunchable("com.example.calendarapp", "CalendarActivity")

        val apps = TapTargetApps.launchableApps(context)
        assertTrue(apps.any { it.component == fakeClock })
        assertTrue(apps.any { it.component == fakeCalendar })
        assertTrue(apps.all { it.label.isNotBlank() })

        val clockIntent = WidgetTapIntents.clockTargetIntent(context, fakeClock.flattenToString())!!
        assertEquals(Intent.ACTION_MAIN, clockIntent.action)
        assertTrue(clockIntent.hasCategory(Intent.CATEGORY_LAUNCHER))
        assertEquals(fakeClock, clockIntent.component)
        assertTrue(clockIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

        val clockPending = WidgetTapIntents.clockPendingIntent(context, fakeClock.flattenToString())
        assertEquals(fakeClock, Shadows.shadowOf(clockPending).savedIntent.component)
        assertTrue(Shadows.shadowOf(clockPending).isImmutable)

        val dateIntent = WidgetTapIntents.calendarTargetIntent(
            context,
            1234L,
            fakeCalendar.flattenToString(),
        )!!
        assertEquals(fakeCalendar, dateIntent.component)
        assertEquals(Intent.ACTION_MAIN, dateIntent.action)
        assertTrue(dateIntent.hasCategory(Intent.CATEGORY_LAUNCHER))
    }

    @Test
    fun `uninstalled chosen app falls back to the system default target`() {
        val fakeClock = installLaunchable("com.example.goneclock", "ClockActivity")
        val fakeCalendar = installLaunchable("com.example.gonecalendar", "CalendarActivity")
        installSystemResolvers()

        val selectedClock = fakeClock.flattenToString()
        val selectedDate = fakeCalendar.flattenToString()
        assertEquals(fakeClock, WidgetTapIntents.clockTargetIntent(context, selectedClock)?.component)
        assertEquals(fakeCalendar, WidgetTapIntents.calendarTargetIntent(context, 1234L, selectedDate)?.component)

        shadowPackageManager.removePackage("com.example.goneclock")
        shadowPackageManager.removePackage("com.example.gonecalendar")
        shadowPackageManager.removeActivity(fakeClock)
        shadowPackageManager.removeActivity(fakeCalendar)

        // System alarm clock / calendar defaults are used again.
        val clockFallback = WidgetTapIntents.clockTargetIntent(context, selectedClock)!!
        assertEquals(AlarmClockProvider.ACTION_SHOW_ALARMS, clockFallback.action)
        assertNull(clockFallback.component)
        val dateFallback = WidgetTapIntents.calendarTargetIntent(context, 1234L, selectedDate)!!
        assertEquals(Intent.ACTION_VIEW, dateFallback.action)
        assertEquals("content://com.android.calendar/time/1234", dateFallback.data.toString())
        assertNull(dateFallback.component)

        // Without a system target a short toast is shown, never bitweather's Settings.
        shadowPackageManager.removeResolveInfosForIntent(
            Intent(AlarmClockProvider.ACTION_SHOW_ALARMS),
            "com.example.systemclock",
        )
        shadowPackageManager.removeResolveInfosForIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/1234")),
            "com.example.systemcalendar",
        )
        // Invalid stored component names also fall back rather than crashing.
        val clockNoSystem = WidgetTapIntents.clockTargetIntent(context, "not-a-component")
        assertNull(clockNoSystem)
        val dateNoSystem = WidgetTapIntents.calendarTargetIntent(context, 1234L, "bad/name/extra")
        assertNull(dateNoSystem)
        val clockPending = WidgetTapIntents.clockPendingIntent(context, "not-a-component")
        val datePending = WidgetTapIntents.datePendingIntent(context, 1234L, "bad/name/extra")
        assertEquals(
            BreezyForecastTapActivity::class.java.name,
            Shadows.shadowOf(clockPending).savedIntent.component?.className,
        )
        assertEquals(
            BreezyForecastTapActivity::class.java.name,
            Shadows.shadowOf(datePending).savedIntent.component?.className,
        )
    }

    @Test
    fun `widget remote views use the chosen clock and date tap targets`() {
        val fakeClock = installLaunchable("com.example.widgetclock", "ClockActivity")
        val fakeCalendar = installLaunchable("com.example.widgetcalendar", "CalendarActivity")
        val settings = SharedPrefsWeatherSettings(context)
        settings.widgetClockTapTarget = fakeClock.flattenToString()
        settings.widgetDateTapTarget = fakeCalendar.flattenToString()
        assertEquals(fakeClock.flattenToString(), settings.widgetClockTapTarget)
        assertEquals(fakeCalendar.flattenToString(), settings.widgetDateTapTarget)
        assertEquals(fakeClock.flattenToString(), settings.widgetDisplaySettings().clockTapTarget)

        val now = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val state = WidgetRenderState(
            snapshot = snapshot(),
            nowMillis = now,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = settings.widgetDisplaySettings(),
            font = FontCatalog.load(context).resolve(null),
            strings = WidgetStringsFactory.fromContext(context),
            locale = Locale.US,
            zoneId = ZoneId.of("Europe/Berlin"),
            is24Hour = true,
            stale = false,
        )
        val render = WidgetBitmapRenderer.render(context, state, 864, 420, 2.75f)
        val views = BitweatherWidgetProvider().buildRemoteViews(context, state, render, now)
        val parent = FrameLayout(context)
        @Suppress("DEPRECATION")
        val root = views.apply(context, parent)
        assertNotNull(root)
        val clockView = root.findViewById<View>(R.id.tap_clock_d)
        val dateView = root.findViewById<View>(R.id.tap_date_d)
        assertNotNull(clockView)
        assertNotNull(dateView)
        clockView.performClick()
        dateView.performClick()
        val app = context as android.app.Application
        val first = Shadows.shadowOf(app).nextStartedActivity
        val second = Shadows.shadowOf(app).nextStartedActivity
        val components = setOfNotNull(first?.component, second?.component)
        assertTrue("chosen clock component was not launched: $components", fakeClock in components)
        assertTrue("chosen date component was not launched: $components", fakeCalendar in components)
    }
}
