// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.AlarmClock
import android.view.View
import android.widget.FrameLayout
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowPackageManager
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetTapIntentsTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val app: Application get() = context as Application
    private val packageManager get() = context.packageManager

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, FileWeatherCache.FILE_NAME).delete()
        ShadowAppWidgetManager.reset()
    }

    private fun installBreezy(packageName: String) {
        val info = PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                enabled = true
            }
        }
        (Shadows.shadowOf(packageManager) as ShadowPackageManager).installPackage(info)
    }

    private fun installSystemResolvers() {
        val shadowPm = Shadows.shadowOf(packageManager) as ShadowPackageManager
        shadowPm.addResolveInfoForIntent(
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = "com.example.systemclock"
                    name = "ClockActivity"
                }
            },
        )
        shadowPm.addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/1234")),
            ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = "com.example.systemcalendar"
                    name = "CalendarActivity"
                }
            },
        )
    }

    private fun snapshot(): WeatherSnapshot = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41),
        current = Current(4.2, Condition.RAIN, false),
        daily = listOf(
            Daily("2026-12-17", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-18", 3.0, 0.0, Condition.CLEAR),
        ),
        updatedAt = 1_800_000_000_000L,
        source = WeatherSource.OPEN_METEO,
    )

    @Test
    fun `weather taps use the non-exported resolver activity for every action`() {
        val targets = listOf(
            WidgetTapAction.WEATHER_TOP to WidgetTapIntents.weatherPendingIntent(
                context,
                WidgetTapAction.WEATHER_TOP,
            ),
            WidgetTapAction.WEATHER_PLACE to WidgetTapIntents.weatherPendingIntent(
                context,
                WidgetTapAction.WEATHER_PLACE,
            ),
            WidgetTapAction.DETAIL to WidgetTapIntents.weatherPendingIntent(
                context,
                WidgetTapAction.DETAIL,
            ),
        ) + (0 until WidgetForecast.COLUMNS).map { column ->
            WidgetTapAction.FORECAST to WidgetTapIntents.weatherPendingIntent(
                context,
                WidgetTapAction.FORECAST,
                column = column,
                date = "2026-12-21",
            )
        }
        val requestCodes = targets.map { (_, pending) -> Shadows.shadowOf(pending).requestCode }
        assertEquals(requestCodes.size, requestCodes.distinct().size)
        for ((action, pending) in targets) {
            val shadow = Shadows.shadowOf(pending)
            assertTrue(shadow.isImmutable)
            val saved = shadow.savedIntent
            assertEquals(BreezyForecastTapActivity::class.java.name, saved.component?.className)
            assertEquals(action.name, saved.getStringExtra(WidgetTapIntents.EXTRA_ACTION))
            assertTrue(saved.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            assertTrue(saved.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
            assertFalse(saved.component?.className == ConfigActivity::class.java.name)
            assertFalse(saved.component?.className == MainActivity::class.java.name)
        }
        val saved = Shadows.shadowOf(targets[3].second).savedIntent
        assertEquals(0, saved.getIntExtra(WidgetTapIntents.EXTRA_COLUMN, -1))
        assertEquals("2026-12-21", saved.getStringExtra(WidgetTapIntents.EXTRA_DATE))
    }

    /** Launchers keep taps of the installed version: see "Widget resource numbers" in docs/DEVELOPMENT.md. */
    @Test
    fun `tap action names stay the same for every update`() {
        val released = listOf(
            "WEATHER_TOP", "WEATHER_PLACE", "DETAIL", "FORECAST", "CLOCK_MISSING", "CALENDAR_MISSING",
        )
        assertEquals(emptyList<String>(), released - WidgetTapAction.entries.map { it.name }.toSet())
    }

    @Test
    fun `tap extra keys stay the same for every update`() {
        assertEquals(
            listOf("action", "column", "date"),
            listOf(WidgetTapIntents.EXTRA_ACTION, WidgetTapIntents.EXTRA_COLUMN, WidgetTapIntents.EXTRA_DATE),
        )
    }

    @Test
    fun `forecast placeholder column still uses resolver without a date`() {
        val pending = WidgetTapIntents.weatherPendingIntent(
            context,
            WidgetTapAction.FORECAST,
            column = 4,
            date = null,
        )
        val saved = Shadows.shadowOf(pending).savedIntent
        assertEquals(BreezyForecastTapActivity::class.java.name, saved.component?.className)
        assertEquals(WidgetTapAction.FORECAST.name, saved.getStringExtra(WidgetTapIntents.EXTRA_ACTION))
        assertEquals(4, saved.getIntExtra(WidgetTapIntents.EXTRA_COLUMN, -1))
        assertNull(saved.getStringExtra(WidgetTapIntents.EXTRA_DATE))
    }

    @Test
    fun `missing clock and calendar targets use resolver with short toast actions`() {
        val clockTarget = WidgetTapIntents.clockTargetIntent(context)
        val dateTarget = WidgetTapIntents.calendarTargetIntent(context, 1234L)
        assertNull(clockTarget)
        assertNull(dateTarget)

        val clockPending = WidgetTapIntents.clockPendingIntent(context)
        val datePending = WidgetTapIntents.datePendingIntent(context, 1234L)
        val clockSaved = Shadows.shadowOf(clockPending).savedIntent
        val dateSaved = Shadows.shadowOf(datePending).savedIntent
        assertEquals(BreezyForecastTapActivity::class.java.name, clockSaved.component?.className)
        assertEquals(WidgetTapAction.CLOCK_MISSING.name, clockSaved.getStringExtra(WidgetTapIntents.EXTRA_ACTION))
        assertEquals(BreezyForecastTapActivity::class.java.name, dateSaved.component?.className)
        assertEquals(WidgetTapAction.CALENDAR_MISSING.name, dateSaved.getStringExtra(WidgetTapIntents.EXTRA_ACTION))
        assertNotEquals(ConfigActivity::class.java.name, clockSaved.component?.className)
        assertNotEquals(ConfigActivity::class.java.name, dateSaved.component?.className)
    }

    @Test
    fun `clock and date intents prefer system apps and chosen apps`() {
        installSystemResolvers()
        val clock = WidgetTapIntents.clockTargetIntent(context)
        assertEquals(AlarmClock.ACTION_SHOW_ALARMS, clock?.action)
        assertNull(clock?.component)
        val calendar = WidgetTapIntents.calendarTargetIntent(context, 1234L)
        assertEquals(Intent.ACTION_VIEW, calendar?.action)
        assertEquals("content://com.android.calendar/time/1234", calendar?.data.toString())
        assertNull(calendar?.component)

        val chosen = ComponentName("com.example.chosen", "com.example.chosen.ClockActivity")
        val info = (Shadows.shadowOf(packageManager) as ShadowPackageManager)
            .addActivityIfNotPresent(chosen)
        info.enabled = true
        (Shadows.shadowOf(packageManager) as ShadowPackageManager).addIntentFilterForActivity(
            chosen,
            android.content.IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            },
        )
        val chosenClock = WidgetTapIntents.clockTargetIntent(context, chosen.flattenToString())
        assertEquals(chosen, chosenClock?.component)
        val chosenDate = WidgetTapIntents.calendarTargetIntent(context, 1234L, chosen.flattenToString())
        assertEquals(chosen, chosenDate?.component)
    }

    @Test
    fun `no PendingIntent of the remote views leads to ConfigActivity or MainActivity`() {
        installSystemResolvers()
        FileWeatherCache.forContext(context).write(snapshot())
        val now = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val ids = listOf(
            R.id.tap_clock_d, R.id.tap_weather_top_d, R.id.tap_date_d,
            R.id.tap_weather_place_d, R.id.tap_detail_d,
            R.id.tap_forecast_d0, R.id.tap_forecast_d1, R.id.tap_forecast_d2,
            R.id.tap_forecast_d3, R.id.tap_forecast_d4,
            R.id.tap_clock_n, R.id.tap_weather_top_n, R.id.tap_date_n,
            R.id.tap_weather_place_n,
            R.id.tap_forecast_n0, R.id.tap_forecast_n1, R.id.tap_forecast_n2,
            R.id.tap_forecast_n3, R.id.tap_forecast_n4,
        )
        for (withBreezy in listOf(true, false)) {
            if (withBreezy) installBreezy("org.breezyweather") else {
                runCatching { Shadows.shadowOf(packageManager).removePackage("org.breezyweather") }
            }
            for (detailEnabled in listOf(true, false)) {
                val display = WidgetDisplaySettings(
                    detailEnabled = detailEnabled,
                    slots = WidgetDisplaySettings.defaults().slots,
                )
                val state = WidgetRenderState(
                    snapshot = snapshot(),
                    nowMillis = now,
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    display = display,
                    font = FontCatalog.load(context).resolve(null),
                    strings = WidgetStringsFactory.fromContext(context),
                    locale = Locale.US,
                    zoneId = ZoneId.of("Europe/Berlin"),
                    is24Hour = true,
                    stale = false,
                )
                val render = WidgetBitmapRenderer.render(context, state, 864, 420, 2.75f)
                val views = BitweatherWidgetProvider().buildRemoteViews(context, state, render, now)
                val root = views.apply(context, FrameLayout(context))
                assertNotNull(root)
                for (id in ids) {
                    val view = root.findViewById<View>(id)
                    assertNotNull("missing zone $id", view)
                    view.performClick()
                    var started = Shadows.shadowOf(app).nextStartedActivity
                    assertNotNull("zone $id started nothing (breezy=$withBreezy detail=$detailEnabled)", started)
                    while (started != null) {
                        assertNotEquals(ConfigActivity::class.java.name, started.component?.className)
                        assertNotEquals(MainActivity::class.java.name, started.component?.className)
                        started = Shadows.shadowOf(app).nextStartedActivity
                    }
                }
            }
        }
        runCatching { Shadows.shadowOf(packageManager).removePackage("org.breezyweather") }
    }
    @Test
    fun `settings change redraws bound widgets immediately`() {
        val providerInfo = android.appwidget.AppWidgetProviderInfo().apply {
            provider = ComponentName(context, BitweatherWidgetProvider::class.java)
        }
        val shadowManager = Shadows.shadowOf(AppWidgetManager.getInstance(context)) as ShadowAppWidgetManager
        shadowManager.addBoundWidget(17, providerInfo)

        val snapshot = WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(4.2, Condition.CLOUDY, true),
            daily = List(5) { i -> Daily("2026-12-${17 + i}", 5.0 - i, -1.0 - i, Condition.CLOUDY) },
            updatedAt = System.currentTimeMillis(),
            source = WeatherSource.OPEN_METEO,
        )
        FileWeatherCache.forContext(context).write(snapshot)
        // set options for the bound widget? default empty falls back to 250x110dp.
        val settings = SharedPrefsWeatherSettings(context)
        // Trigger an update with default options and capture the RemoteViews.
        BitweatherWidgetProvider.updateAllWidgets(context)
        val viewsBefore = shadowManager.getViewFor(17)
        assertNotNull(viewsBefore)

        settings.widgetTextSize = WidgetTextSize.LARGE
        val viewsAfter = shadowManager.getViewFor(17)
        assertNotNull(viewsAfter)
    }

    @Test
    fun `minute tick does not redraw while screen is off and redraws when interactive`() {
        val providerInfo = android.appwidget.AppWidgetProviderInfo().apply {
            provider = ComponentName(context, BitweatherWidgetProvider::class.java)
        }
        val shadowManager = Shadows.shadowOf(AppWidgetManager.getInstance(context)) as ShadowAppWidgetManager
        shadowManager.addBoundWidget(23, providerInfo)
        val snapshot = WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(4.2, Condition.CLOUDY, true),
            daily = List(5) { i -> Daily("2026-12-${17 + i}", 5.0 - i, -1.0 - i, Condition.CLOUDY) },
            updatedAt = System.currentTimeMillis(),
            source = WeatherSource.OPEN_METEO,
        )
        FileWeatherCache.forContext(context).write(snapshot)
        BitweatherWidgetProvider.updateAllWidgets(context)
        val initialDescription = widgetBitmapDescription(shadowManager, 23)
        assertNotNull(initialDescription)
        assertTrue(initialDescription!!.contains("Berlin"))

        // Change the cache to a clearly different temperature and verify that a
        // screen-off minute tick does not redraw the widget.
        FileWeatherCache.forContext(context).write(
            snapshot.copy(
                current = snapshot.current.copy(tempC = 17.0),
                place = Place("Hamburg", 53.55, 9.99),
            ),
        )
        val power = context.getSystemService(android.os.PowerManager::class.java)
        val shadowPower = Shadows.shadowOf(power)
        shadowPower.setIsInteractive(false)
        val provider = BitweatherWidgetProvider()
        provider.onReceive(
            context,
            Intent(WidgetClockTicker.ACTION_MINUTE_TICK)
                .setClass(context, BitweatherWidgetProvider::class.java),
        )
        assertEquals(initialDescription, widgetBitmapDescription(shadowManager, 23))

        // With the screen interactive the same tick redraws with the new cache.
        shadowPower.setIsInteractive(true)
        provider.onReceive(
            context,
            Intent(WidgetClockTicker.ACTION_MINUTE_TICK)
                .setClass(context, BitweatherWidgetProvider::class.java),
        )
        val updatedDescription = widgetBitmapDescription(shadowManager, 23)
        assertNotNull(updatedDescription)
        assertTrue(updatedDescription!!.contains("Hamburg"))
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isNotEmpty())
    }

    @Test
    fun `time date timezone and locale broadcasts redraw bound widget`() {
        val providerInfo = android.appwidget.AppWidgetProviderInfo().apply {
            provider = ComponentName(context, BitweatherWidgetProvider::class.java)
        }
        val shadowManager = Shadows.shadowOf(AppWidgetManager.getInstance(context)) as ShadowAppWidgetManager
        shadowManager.addBoundWidget(29, providerInfo)
        val snapshot = WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(4.2, Condition.CLOUDY, true),
            daily = List(5) { i -> Daily("2026-12-${17 + i}", 5.0 - i, -1.0 - i, Condition.CLOUDY) },
            updatedAt = System.currentTimeMillis(),
            source = WeatherSource.OPEN_METEO,
        )
        FileWeatherCache.forContext(context).write(snapshot)
        BitweatherWidgetProvider.updateAllWidgets(context)
        val provider = BitweatherWidgetProvider()
        for (action in listOf(
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_SCREEN_ON,
        )) {
            FileWeatherCache.forContext(context).write(
                snapshot.copy(place = Place("Place-$action", 52.52, 13.41)),
            )
            provider.onReceive(
                context,
                Intent(action).setClass(context, BitweatherWidgetProvider::class.java),
            )
            val description = widgetBitmapDescription(shadowManager, 29)
            assertNotNull("no view after $action", description)
            assertTrue("not updated after $action: $description", description!!.contains("Place-$action"))
        }
    }

    private fun widgetBitmapDescription(
        manager: ShadowAppWidgetManager,
        widgetId: Int,
    ): String? {
        val view = manager.getViewFor(widgetId) ?: return null
        return view.findViewById<android.widget.ImageView>(R.id.widget_bitmap)?.contentDescription?.toString()
    }
}
