// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.util.Log
import org.upbox.weatherwidget.data.BreezyAccess
import org.upbox.weatherwidget.data.BreezyForecastResolution
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.manualPlace
import org.upbox.weatherwidget.data.BreezyForecastResolver as Resolver

/** Every widget tap zone that goes through the invisible resolver activity. */
enum class WidgetTapAction {
    WEATHER_TOP,
    WEATHER_PLACE,
    DETAIL,
    FORECAST,
    CLOCK_MISSING,
    CALENDAR_MISSING,
}

/** Which target a weather tap opens. */
enum class WeatherTapTarget {
    BREEZY,
    OPEN_METEO_MAP,
}

/** Shared source rule for widget taps, used by intents, resolver and descriptions. */
object WeatherTapPolicy {
    fun target(context: Context, snapshot: WeatherSnapshot?): WeatherTapTarget {
        val app = context.applicationContext
        val installed = BreezyAccess.firstInstalled(app) != null
        val settings = SharedPrefsWeatherSettings(app)
        val breezy = snapshot?.source == WeatherSource.BREEZY ||
            settings.mode != SourceMode.OPEN_METEO_ONLY
        return if (installed && breezy) {
            WeatherTapTarget.BREEZY
        } else {
            WeatherTapTarget.OPEN_METEO_MAP
        }
    }

    fun breezyMissing(context: Context): Boolean {
        val app = context.applicationContext
        return SharedPrefsWeatherSettings(app).mode == SourceMode.BREEZY_ONLY &&
            BreezyAccess.firstInstalled(app) == null
    }
}

/** What the invisible tap activity should do after its tap-time decision. */
sealed interface WidgetTapDecision {
    data class Launch(val intent: Intent, val missingBrowserMessage: Int? = null) : WidgetTapDecision
    data class Toast(val messageRes: Int) : WidgetTapDecision
}

/** Tap-time decision for weather, detail and forecast zones. */
object WidgetTapResolver {
    private const val TAG = "bitweather"

    fun openingSignAllowed(target: WeatherTapTarget): Boolean =
        target == WeatherTapTarget.BREEZY

    fun resolve(
        context: Context,
        action: WidgetTapAction,
        column: Int,
        date: String?,
        onTarget: ((WeatherTapTarget) -> Unit)? = null,
    ): WidgetTapDecision {
        val app = context.applicationContext
        val snapshot = FileWeatherCache.forContext(app).read()
        val target = WeatherTapPolicy.target(app, snapshot)
        onTarget?.invoke(target)
        if (target == WeatherTapTarget.OPEN_METEO_MAP) {
            if (WeatherTapPolicy.breezyMissing(app)) {
                return WidgetTapDecision.Toast(R.string.widget_breezy_missing)
            }
            return WidgetTapDecision.Launch(
                browserIntent(app, action, date, snapshot),
                R.string.widget_no_browser_found,
            )
        }
        val resolution = when (action) {
            WidgetTapAction.WEATHER_TOP,
            WidgetTapAction.WEATHER_PLACE,
            -> Resolver.resolvePlace(app)
            WidgetTapAction.DETAIL -> Resolver.resolveToday(app)
            WidgetTapAction.FORECAST -> if (date.isNullOrBlank()) {
                Resolver.resolvePlace(app)
            } else {
                Resolver.resolve(app, date)
            }
            WidgetTapAction.CLOCK_MISSING,
            WidgetTapAction.CALENDAR_MISSING,
            -> null
        } ?: return WidgetTapDecision.Toast(R.string.widget_breezy_missing)
        if (BuildConfig.DEBUG) Log.d(TAG, describe(action, date, resolution))
        return WidgetTapDecision.Launch(breezyIntent(app, resolution))
    }

    fun timeoutDecision(
        context: Context,
        action: WidgetTapAction,
        date: String?,
    ): WidgetTapDecision {
        val app = context.applicationContext
        val snapshot = FileWeatherCache.forContext(app).read()
        if (WeatherTapPolicy.target(app, snapshot) == WeatherTapTarget.OPEN_METEO_MAP) {
            if (WeatherTapPolicy.breezyMissing(app)) {
                return WidgetTapDecision.Toast(R.string.widget_breezy_missing)
            }
            return WidgetTapDecision.Launch(
                browserIntent(app, action, date, snapshot),
                R.string.widget_no_browser_found,
            )
        }
        val resolution = when (action) {
            WidgetTapAction.WEATHER_TOP,
            WidgetTapAction.WEATHER_PLACE,
            -> Resolver.placeWithoutAnswer(app)
            WidgetTapAction.DETAIL -> Resolver.todayWithoutAnswer(app)
            WidgetTapAction.FORECAST -> if (date.isNullOrBlank()) {
                Resolver.placeWithoutAnswer(app)
            } else {
                Resolver.withoutAnswer(app)
            }
            WidgetTapAction.CLOCK_MISSING,
            WidgetTapAction.CALENDAR_MISSING,
            -> null
        } ?: return WidgetTapDecision.Toast(R.string.widget_breezy_missing)
        return WidgetTapDecision.Launch(breezyIntent(app, resolution))
    }

    private fun browserIntent(
        context: Context,
        action: WidgetTapAction,
        date: String?,
        snapshot: WeatherSnapshot?,
    ): Intent {
        val url = browserUrl(context, action, date, snapshot)
        if (BuildConfig.DEBUG) Log.d(TAG, "map tap: ${mapTapDetail(url)}")
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun mapTapDetail(url: String): String {
        val query = url.substringAfter('?', "").substringBefore('#')
        return when {
            query.startsWith("variable=") -> query.substringBefore('&')
            query.startsWith("time=") -> query.substringBefore('&')
            else -> "place"
        }
    }

    fun browserUrl(
        context: Context,
        action: WidgetTapAction,
        date: String?,
        snapshot: WeatherSnapshot?,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): String {
        val app = context.applicationContext
        val place = snapshot?.place ?: SharedPrefsWeatherSettings(app).manualPlace()
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        return when (action) {
            WidgetTapAction.DETAIL -> OpenMeteoMapLinks.detailUrl(place.lat, place.lon)
            WidgetTapAction.FORECAST -> OpenMeteoMapLinks.forecastUrl(
                lat = place.lat,
                lon = place.lon,
                date = date,
                today = today,
                zoneId = zoneId,
            )
            else -> OpenMeteoMapLinks.placeUrl(place.lat, place.lon)
        }
    }

    private fun breezyIntent(context: Context, resolution: BreezyForecastResolution): Intent {
        val packageName = resolution.variant.packageName
        val launchIntent = if (resolution.startPage) {
            context.packageManager.getLaunchIntentForPackage(packageName)
                ?: Intent(BreezyForecastIntents.mainActionFor(packageName)).setPackage(packageName)
        } else if (resolution.mainPage) {
            Intent(BreezyForecastIntents.mainActionFor(packageName)).apply {
                setPackage(packageName)
                resolution.locationId?.let { putExtra(BreezyForecastIntents.KEY_LOCATION_ID, it) }
            }
        } else {
            Intent(BreezyForecastIntents.actionFor(packageName)).apply {
                setPackage(packageName)
                putExtra(BreezyForecastIntents.KEY_DAILY_INDEX, resolution.dailyIndex)
                resolution.locationId?.let { putExtra(BreezyForecastIntents.KEY_LOCATION_ID, it) }
            }
        }
        return launchIntent.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    private fun describe(
        action: WidgetTapAction,
        date: String?,
        resolution: BreezyForecastResolution,
    ): String {
        val index = if (resolution.startPage) "none" else resolution.dailyIndex.toString()
        val prefix = when (action) {
            WidgetTapAction.FORECAST -> "day tap: date ${date.orEmpty()}"
            WidgetTapAction.DETAIL -> "detail tap"
            else -> "place tap"
        }
        return "$prefix, index $index, place id " +
            if (resolution.locationId != null) "sent" else "none"
    }
}

/** Links to the Open-Meteo weather map for taps without Breezy Weather. */
object OpenMeteoMapLinks {
    const val BASE = "https://maps.open-meteo.com/"

    private fun coordinate(value: Double): String {
        val text = String.format(java.util.Locale.US, "%.2f", value)
        return if (text == "-0.00") "0.00" else text
    }

    private fun location(lat: Double, lon: Double): String =
        "#8/${coordinate(lat)}/${coordinate(lon)}"

    fun placeUrl(lat: Double, lon: Double): String = BASE + location(lat, lon)

    fun detailUrl(lat: Double, lon: Double): String =
        "${BASE}?variable=precipitation${location(lat, lon)}"

    fun forecastUrl(
        lat: Double,
        lon: Double,
        date: String?,
        today: java.time.LocalDate,
        zoneId: java.time.ZoneId,
    ): String {
        val parsed = date?.trim()?.let {
            runCatching { java.time.LocalDate.parse(it) }.getOrNull()
        }
        if (parsed == null || parsed == today) return placeUrl(lat, lon)
        val noonInUtc = parsed.atTime(12, 0)
            .atZone(zoneId)
            .withZoneSameInstant(java.time.ZoneOffset.UTC)
        val time = java.time.format.DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HHmm", java.util.Locale.ROOT)
            .format(noonInUtc)
        return "${BASE}?time=$time${location(lat, lon)}"
    }
}

/**
 * PendingIntents for the transparent tap zones over the widget bitmap.
 * Missing clock or calendar targets and all weather zones go through the
 * non-exported, UI-less resolver activity; nothing falls back to bitweather.
 */
object WidgetTapIntents {
    const val CALENDAR_TIME_URI_PREFIX = "content://com.android.calendar/time/"

    const val EXTRA_ACTION = "action"
    const val EXTRA_COLUMN = "column"
    const val EXTRA_DATE = "date"

    private const val REQUEST_CLOCK = 0x4250
    private const val REQUEST_DATE = 0x4251
    private const val REQUEST_WEATHER_TOP = 0x4260
    private const val REQUEST_WEATHER_PLACE = 0x4261
    private const val REQUEST_DETAIL = 0x4262

    const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun clockTargetIntent(context: Context, selectedComponent: String? = null): Intent? {
        TapTargetApps.resolveInstalled(context, selectedComponent)?.let { component ->
            return TapTargetApps.launchIntent(component)
        }
        val alarm = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        return if (alarm.resolveActivity(context.packageManager) != null) alarm else null
    }

    fun calendarTargetIntent(
        context: Context,
        nowMillis: Long,
        selectedComponent: String? = null,
    ): Intent? {
        TapTargetApps.resolveInstalled(context, selectedComponent)?.let { component ->
            return TapTargetApps.launchIntent(component)
        }
        val uri = Uri.parse("$CALENDAR_TIME_URI_PREFIX$nowMillis")
        val pm = context.packageManager
        val typed = Intent(Intent.ACTION_VIEW, uri).setType("time/epoch")
        if (typed.resolveActivity(pm) != null) return typed
        val plain = Intent(Intent.ACTION_VIEW, uri)
        if (plain.resolveActivity(pm) != null) return plain
        return null
    }

    fun clockPendingIntent(
        context: Context,
        selectedComponent: String? = null,
    ): PendingIntent {
        val target = clockTargetIntent(context, selectedComponent)
        return if (target != null) {
            PendingIntent.getActivity(context, REQUEST_CLOCK, target, FLAGS)
        } else {
            missingPendingIntent(context, WidgetTapAction.CLOCK_MISSING, REQUEST_CLOCK)
        }
    }

    fun datePendingIntent(
        context: Context,
        nowMillis: Long,
        selectedComponent: String? = null,
    ): PendingIntent {
        val target = calendarTargetIntent(context, nowMillis, selectedComponent)
        return if (target != null) {
            PendingIntent.getActivity(context, REQUEST_DATE, target, FLAGS)
        } else {
            missingPendingIntent(context, WidgetTapAction.CALENDAR_MISSING, REQUEST_DATE)
        }
    }

    fun weatherPendingIntent(
        context: Context,
        action: WidgetTapAction,
        column: Int = -1,
        date: String? = null,
    ): PendingIntent {
        val requestCode = when (action) {
            WidgetTapAction.WEATHER_TOP -> REQUEST_WEATHER_TOP
            WidgetTapAction.WEATHER_PLACE -> REQUEST_WEATHER_PLACE
            WidgetTapAction.DETAIL -> REQUEST_DETAIL
            WidgetTapAction.FORECAST -> BreezyForecastIntents.requestCodeForColumn(column)
            WidgetTapAction.CLOCK_MISSING,
            WidgetTapAction.CALENDAR_MISSING,
            -> error("not a weather action: $action")
        }
        val intent = Intent(context.applicationContext, BreezyForecastTapActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_ACTION, action.name)
            if (action == WidgetTapAction.FORECAST) {
                putExtra(EXTRA_COLUMN, column)
                if (!date.isNullOrBlank()) putExtra(EXTRA_DATE, date)
            }
        }
        return PendingIntent.getActivity(
            context.applicationContext,
            requestCode,
            intent,
            FLAGS,
        )
    }

    private fun missingPendingIntent(
        context: Context,
        action: WidgetTapAction,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context.applicationContext, BreezyForecastTapActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_ACTION, action.name)
        }
        return PendingIntent.getActivity(context.applicationContext, requestCode, intent, FLAGS)
    }
}
