// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.widget.ScrollView
import org.upbox.weatherwidget.BitweatherWidgetProvider
import org.upbox.weatherwidget.R
import kotlin.math.max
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
 * extras [EXTRA_STALE], [EXTRA_BREEZY] and [EXTRA_REDRAW], plus [EXTRA_ALIGN]
 * together with [EXTRA_REDRAW]. It writes a fixed snapshot and fixed place
 * into the normal cache/settings and immediately redraws placed widgets.
 * [EXTRA_ALIGN] scrolls the settings screen in front so the named view top is
 * at the top of the visible scroll area (or the page end) and answers via the
 * ordered broadcast result: `before=<n> scrollY=<n>` or an error string.
 * Without [EXTRA_REDRAW] it only scrolls and answers, without redrawing. The fixture clock is fixed at Mon 2026-12-21 21:02
 * Europe/Berlin and the forecast/precipitation dates match that day, so the
 * UI tests do not depend on the calendar date. It always selects
 * OPEN_METEO_ONLY and leaves the files directory writable; the UI test script
 * switches airplane mode on for every flow, so WorkManager's network
 * constraint waits for a network and no refresh replaces the fixture.
 * [EXTRA_BREEZY] only selects source BREEZY in the snapshot for the Breezy
 * tap flows; those flows still use OPEN_METEO_ONLY in airplane mode, so no
 * refresh runs, while the day tap follows the snapshot source and Breezy's
 * own database in airplane mode. [EXTRA_REDRAW] re-renders placed widgets
 * and notifies WeatherDataProvider so an open activity re-renders its app
 * preview from the existing cache. The receiver and fixed data exist only in
 * the debug source set and debug manifest.
 */
class FixtureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SCROLL_PROBE) {
            DebugScrollProbe.arm()
            setResultCode(0)
            setResultData("armed")
            return
        }
        if (intent.action != ACTION_FIXTURE) return
        val app = context.applicationContext
        val redraw = intent.getBooleanExtra(EXTRA_REDRAW, false)
        if (redraw) {
            WeatherDataProvider.notifyChanged(app)
            BitweatherWidgetProvider.updateAllWidgets(app)
        }
        val align = intent.getStringExtra(EXTRA_ALIGN)
        if (align != null) {
            val (code, answer) = alignSettings(align)
            setResultCode(code)
            setResultData(answer)
            return
        }
        if (redraw) return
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
        settings.mode = SourceMode.OPEN_METEO_ONLY
        settings.manualName = "Berlin"
        settings.manualLat = 52.52
        settings.manualLon = 13.41
        settings.manualAdminArea = "State of Berlin"
        settings.manualCountry = "Germany"
        // Every flow runs in OPEN_METEO_ONLY with airplane mode on, so
        // WorkManager waits for a network and cannot replace the fixture.
        // Keep the files directory writable; no refresh writes and no error
        // is stored. Breezy day taps follow the snapshot source instead.
        FileWeatherCache.forContext(app).write(snapshot)
        settings.lastError = null
        WeatherDataProvider.notifyChanged(app)
        BitweatherWidgetProvider.updateAllWidgets(app)
    }

    private fun alignSettings(name: String): Pair<Int, String> {
        val activity = DebugActivityHolder.resumedConfigActivity()
            ?: return 1 to "no settings screen in front"
        if (name.isBlank()) return 1 to "unknown view: $name"
        val viewId = activity.resources.getIdentifier(name, "id", activity.packageName)
        if (viewId == 0) return 1 to "unknown view: $name"
        val target = activity.findViewById<View>(viewId)
            ?: return 1 to "unknown view: $name"
        val scroll = activity.findViewById<ScrollView>(R.id.config_scroll)
            ?: return 1 to "no settings screen in front"
        var parent = target.parent
        var inside = false
        while (parent != null) {
            if (parent === scroll) {
                inside = true
                break
            }
            parent = parent.parent
        }
        if (!inside) return 1 to "view $name not inside config_scroll"
        val content = scroll.getChildAt(0)
            ?: return 1 to "config_scroll has no content"
        val rect = Rect(0, 0, target.width, target.height)
        scroll.offsetDescendantRectToMyCoords(target, rect)
        val maxScroll = max(
            0,
            content.height - (scroll.height - scroll.paddingTop - scroll.paddingBottom),
        )
        val before = scroll.scrollY
        val targetY = rect.top.coerceIn(0, maxScroll)
        // scrollTo first, then fling(0): a zero fling starts at the current
        // mScrollY, so the next computeScroll frame keeps this target instead
        // of returning to the position from before the call.
        scroll.scrollTo(0, targetY)
        scroll.fling(0)
        val reached = scroll.scrollY
        val answer = "before=$before scrollY=$reached"
        if (reached != targetY) {
            return 1 to "$answer target=$targetY"
        }
        return 0 to answer
    }

    companion object {
        const val ACTION_FIXTURE = "org.upbox.weatherwidget.debug.FIXTURE"
        const val ACTION_SCROLL_PROBE = "org.upbox.weatherwidget.debug.SCROLL_PROBE"
        const val EXTRA_STALE = "stale"
        const val EXTRA_BREEZY = "breezy"
        const val EXTRA_REDRAW = "redraw"
        const val EXTRA_ALIGN = "align"
        const val FIXED_DATE = "2026-12-21"
        val FIXED_NOW_MILLIS: Long =
            OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()
        private const val STALE_AGE_MILLIS = 5L * 60L * 60L * 1000L
    }
}
