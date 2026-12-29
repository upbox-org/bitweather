// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.upbox.weatherwidget.BitweatherWidgetProvider
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherDataProvider
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * Debug-only fixture hook for deterministic Maestro UI tests.
 *
 * Triggered by the broadcast action [ACTION_FIXTURE] with optional boolean
 * extras [EXTRA_STALE], [EXTRA_BREEZY] and [EXTRA_REDRAW]. It writes a fixed
 * snapshot and fixed place into the normal cache/settings and immediately
 * redraws placed widgets. The fixture clock is fixed at Mon 2026-12-21 21:02
 * Europe/Berlin and the forecast/precipitation dates match that day, so the
 * UI tests do not depend on the calendar date. By default it selects
 * OPEN_METEO_ONLY with source OPEN_METEO and leaves the files directory
 * writable; the UI test script switches airplane mode on for those flows so
 * WorkManager waits for a network and no refresh replaces the fixture.
 * [EXTRA_BREEZY] selects BREEZY_ONLY with source BREEZY and makes the files
 * directory read-only after writing the cache so the Breezy tap flows keep
 * the fixture despite their read-only storage. [EXTRA_REDRAW] only re-renders
 * placed widgets from the existing cache. The receiver and fixed data exist
 * only in the debug source set and debug manifest.
 */
class FixtureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIXTURE) return
        val app = context.applicationContext
        if (intent.getBooleanExtra(EXTRA_REDRAW, false)) {
            BitweatherWidgetProvider.updateAllWidgets(app)
            return
        }
        val breezy = intent.getBooleanExtra(EXTRA_BREEZY, false)
        val stale = intent.getBooleanExtra(EXTRA_STALE, false)
        val updatedAt = if (stale) FIXED_NOW_MILLIS - STALE_AGE_MILLIS else FIXED_NOW_MILLIS
        val today = LocalDate.parse(FIXED_DATE)
        val daily = listOf(
            Daily(today.toString(), 9.0, 2.0, Condition.PARTLY_CLOUDY),
            Daily(today.plusDays(1).toString(), 7.0, 1.0, Condition.RAIN),
            Daily(today.plusDays(2).toString(), 4.0, -2.0, Condition.SNOW),
            Daily(today.plusDays(3).toString(), 6.0, 0.0, Condition.FOG),
            Daily(today.plusDays(4).toString(), 8.0, 3.0, Condition.CLOUDY),
            Daily(today.plusDays(5).toString(), 10.0, 5.0, Condition.CLEAR),
            Daily(today.plusDays(6).toString(), 5.0, 0.0, Condition.WIND),
            Daily(today.plusDays(7).toString(), 3.0, -1.0, Condition.SLEET),
        )
        val snapshot = WeatherSnapshot(
            place = Place(
                name = "Berlin",
                lat = 52.52,
                lon = 13.41,
                adminArea = "State of Berlin",
                country = "Germany",
            ),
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
            daily = daily,
            updatedAt = updatedAt,
            source = if (breezy) WeatherSource.BREEZY else WeatherSource.OPEN_METEO,
            precip = PrecipWindow(
                probMax = 40,
                startsAt = "2026-12-21T20:00:00+01:00",
                endsAt = "2026-12-21T22:00:00+01:00",
                ongoing = false,
                runProbMax = 40,
            ),
        )
        val settings = SharedPrefsWeatherSettings(app)
        settings.mode = if (breezy) SourceMode.BREEZY_ONLY else SourceMode.OPEN_METEO_ONLY
        settings.manualName = "Berlin"
        settings.manualLat = 52.52
        settings.manualLon = 13.41
        settings.manualAdminArea = "State of Berlin"
        settings.manualCountry = "Germany"
        // Maestro grants declared runtime permissions on launch, so a Breezy
        // refresh can succeed even in BREEZY_ONLY mode. For the Breezy tap
        // flows make the files directory read-only after writing the fixture
        // so WeatherRepository cannot replace the cached snapshot (cache.write
        // then fails inside its try block and the fixture is kept). The
        // Open-Meteo-only flows rely on airplane mode plus the WorkManager
        // network constraint instead, so they keep the directory writable
        // (the offline flow needs that for its later successful refresh).
        val filesDir = app.filesDir
        filesDir.setWritable(true, false)
        if (breezy) {
            try {
                FileWeatherCache.forContext(app).write(snapshot)
            } finally {
                filesDir.setWritable(false, false)
            }
        } else {
            FileWeatherCache.forContext(app).write(snapshot)
        }
        settings.lastError = null
        WeatherDataProvider.notifyChanged(app)
        BitweatherWidgetProvider.updateAllWidgets(app)
    }

    companion object {
        const val ACTION_FIXTURE = "org.upbox.weatherwidget.debug.FIXTURE"
        const val EXTRA_STALE = "stale"
        const val EXTRA_BREEZY = "breezy"
        const val EXTRA_REDRAW = "redraw"
        const val FIXED_DATE = "2026-12-21"
        val FIXED_NOW_MILLIS: Long =
            OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()
        private const val STALE_AGE_MILLIS = 5L * 60L * 60L * 1000L
    }
}
