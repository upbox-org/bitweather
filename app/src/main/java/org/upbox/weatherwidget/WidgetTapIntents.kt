// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import org.upbox.weatherwidget.data.BreezyAccess

/**
 * Immutable PendingIntents for the transparent tap zones over the widget bitmap.
 * Unresolvable system targets fall back to the bitweather settings screen.
 */
object WidgetTapIntents {
    const val CALENDAR_TIME_URI_PREFIX = "content://com.android.calendar/time/"

    const val ACTION_FORECAST_FALLBACK =
        "org.upbox.weatherwidget.action.WIDGET_FORECAST_FALLBACK"
    const val EXTRA_COLUMN = "column"
    const val EXTRA_DATE = "date"
    const val EXTRA_DAILY_INDEX = "daily_index"

    const val REQUEST_CLOCK = 0x4250
    const val REQUEST_DATE = 0x4251
    const val REQUEST_CONFIG = 0x4252
    const val REQUEST_FALLBACK_BASE = 0x4260

    const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun configIntent(context: Context): Intent =
        Intent(context.applicationContext, ConfigActivity::class.java)

    fun clockIntent(context: Context, selectedComponent: String? = null): Intent {
        TapTargetApps.resolveInstalled(context, selectedComponent)?.let { component ->
            return TapTargetApps.launchIntent(component)
        }
        return resolveOrFallback(context, Intent(AlarmClock.ACTION_SHOW_ALARMS))
    }

    fun calendarIntent(
        context: Context,
        nowMillis: Long,
        selectedComponent: String? = null,
    ): Intent {
        TapTargetApps.resolveInstalled(context, selectedComponent)?.let { component ->
            return TapTargetApps.launchIntent(component)
        }
        val uri = Uri.parse("$CALENDAR_TIME_URI_PREFIX$nowMillis")
        val pm = context.packageManager
        val typed = Intent(Intent.ACTION_VIEW, uri).setType("time/epoch")
        if (typed.resolveActivity(pm) != null) return typed
        val plain = Intent(Intent.ACTION_VIEW, uri)
        if (plain.resolveActivity(pm) != null) return plain
        return configIntent(context)
    }

    fun clockPendingIntent(
        context: Context,
        selectedComponent: String? = null,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            REQUEST_CLOCK,
            clockIntent(context, selectedComponent),
            FLAGS,
        )

    fun datePendingIntent(
        context: Context,
        nowMillis: Long,
        selectedComponent: String? = null,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            REQUEST_DATE,
            calendarIntent(context, nowMillis, selectedComponent),
            FLAGS,
        )

    fun configPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(context, REQUEST_CONFIG, configIntent(context), FLAGS)

    fun resolveOrFallback(context: Context, candidate: Intent): Intent {
        return if (candidate.resolveActivity(context.packageManager) != null) {
            candidate
        } else {
            configIntent(context)
        }
    }

    /**
     * Direct Breezy daily-forecast intent for [target]: explicit Breezy package
     * (preferring standard, then debug), package-specific action and DAILY_INDEX.
     * Returns null when no Breezy build is installed/enabled.
     */
    fun createBreezyForecastPendingIntent(
        context: Context,
        target: BreezyForecastTarget,
    ): PendingIntent? {
        val packageName = BreezyAccess.firstInstalled(context)?.packageName ?: return null
        val intent = Intent(BreezyForecastIntents.actionFor(packageName)).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(BreezyForecastIntents.KEY_DAILY_INDEX, target.dailyIndex)
        }
        return PendingIntent.getActivity(
            context.applicationContext,
            BreezyForecastIntents.requestCodeForColumn(target.column),
            intent,
            FLAGS,
        )
    }

    /**
     * Forecast column tap: Breezy daily forecast when installed, otherwise a
     * broadcast fallback that shows the missing-Breezy toast and opens bitweather.
     * Placeholder columns (no date) open bitweather settings.
     */
    fun forecastPendingIntent(
        context: Context,
        target: BreezyForecastTarget?,
    ): PendingIntent {
        if (target == null) return configPendingIntent(context)
        createBreezyForecastPendingIntent(context, target)?.let { return it }
        val fallback = Intent(context.applicationContext, WidgetActionReceiver::class.java).apply {
            action = ACTION_FORECAST_FALLBACK
            putExtra(EXTRA_COLUMN, target.column)
            putExtra(EXTRA_DATE, target.date)
            putExtra(EXTRA_DAILY_INDEX, target.dailyIndex)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext,
            REQUEST_FALLBACK_BASE + target.column,
            fallback,
            FLAGS,
        )
    }
}
