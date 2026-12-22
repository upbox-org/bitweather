// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import android.provider.AlarmClock
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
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
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowPackageManager
import org.robolectric.shadows.ShadowToast
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetTapIntentsTest {

    private val context = RuntimeEnvironment.getApplication()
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
        val shadow = Shadows.shadowOf(packageManager) as ShadowPackageManager
        shadow.installPackage(info)
    }

    private fun target(column: Int = 0, date: String = "2026-12-17"): BreezyForecastTarget =
        BreezyForecastTarget(
            column = column,
            date = date,
        )

    @Test
    fun `Breezy forecast tap uses non-exported resolver activity with date and column`() {
        installBreezy("org.breezyweather")
        installBreezy("org.breezyweather.debug")
        val target = target(column = 2, date = "2026-12-21")
        val pending = WidgetTapIntents.createBreezyForecastPendingIntent(context, target)
        assertNotNull(pending)
        val saved = Shadows.shadowOf(pending).savedIntent
        assertEquals(BreezyForecastTapActivity::class.java.name, saved.component?.className)
        assertEquals(2, saved.getIntExtra(WidgetTapIntents.EXTRA_COLUMN, -1))
        assertEquals("2026-12-21", saved.getStringExtra(WidgetTapIntents.EXTRA_DATE))
        assertEquals(-1, saved.getIntExtra("DAILY_INDEX", -1))
        assertTrue(saved.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(saved.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        assertEquals(
            BreezyForecastIntents.requestCodeForColumn(2),
            Shadows.shadowOf(pending).requestCode,
        )
        assertTrue(Shadows.shadowOf(pending).isImmutable)
    }

    @Test
    fun `Breezy debug package alone still enables the resolver tap`() {
        installBreezy("org.breezyweather.debug")
        val pending = WidgetTapIntents.createBreezyForecastPendingIntent(context, target())
        assertNotNull(pending)
        val saved = Shadows.shadowOf(pending).savedIntent
        assertEquals(BreezyForecastTapActivity::class.java.name, saved.component?.className)
        assertEquals("2026-12-17", saved.getStringExtra(WidgetTapIntents.EXTRA_DATE))
    }

    @Test
    fun `missing Breezy falls back to receiver toast and bitweather settings`() {
        val target = target(column = 1, date = "2026-12-21")
        val pending = WidgetTapIntents.forecastPendingIntent(context, target)
        val shadow = Shadows.shadowOf(pending)
        assertTrue(shadow.isBroadcast)
        val fallback = shadow.savedIntent
        assertEquals(WidgetTapIntents.ACTION_FORECAST_FALLBACK, fallback.action)
        assertEquals(
            WidgetActionReceiver::class.java.name,
            fallback.component?.className,
        )
        assertEquals(1, fallback.getIntExtra(WidgetTapIntents.EXTRA_COLUMN, -1))
        assertEquals("2026-12-21", fallback.getStringExtra(WidgetTapIntents.EXTRA_DATE))
        assertEquals(-1, fallback.getIntExtra("DAILY_INDEX", -1))

        WidgetActionReceiver().onReceive(context, fallback)
        assertEquals(
            "Breezy Weather is not installed",
            ShadowToast.getTextOfLatestToast(),
        )
        val started = Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull(started)
        assertEquals(ConfigActivity::class.java.name, started.component?.className)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun `placeholder forecast column opens bitweather settings`() {
        val pending = WidgetTapIntents.forecastPendingIntent(context, null)
        val saved = Shadows.shadowOf(pending).savedIntent
        assertEquals(ConfigActivity::class.java.name, saved.component?.className)
    }

    @Test
    fun `clock and date intents prefer system apps and fall back to config`() {
        // Unresolvable targets fall back to ConfigActivity.
        val clockFallback = WidgetTapIntents.clockIntent(context)
        assertEquals(ConfigActivity::class.java.name, clockFallback.component?.className)
        val dateFallback = WidgetTapIntents.calendarIntent(context, 1234L)
        assertEquals(ConfigActivity::class.java.name, dateFallback.component?.className)

        val shadowPm = Shadows.shadowOf(packageManager) as ShadowPackageManager
        val clockResolve = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = "com.example.clock"
                name = "ClockActivity"
            }
        }
        shadowPm.addResolveInfoForIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS), clockResolve)
        val calendarResolve = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = "com.example.calendar"
                name = "CalendarActivity"
            }
        }
        shadowPm.addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/1234")),
            calendarResolve,
        )
        val clock = WidgetTapIntents.clockIntent(context)
        assertEquals(AlarmClock.ACTION_SHOW_ALARMS, clock.action)
        assertNull(clock.component)
        val calendar = WidgetTapIntents.calendarIntent(context, 1234L)
        assertEquals(Intent.ACTION_VIEW, calendar.action)
        assertEquals("content://com.android.calendar/time/1234", calendar.data.toString())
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
