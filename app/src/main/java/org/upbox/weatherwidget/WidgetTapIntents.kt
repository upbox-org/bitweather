// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import org.upbox.weatherwidget.data.BreezyAccess

/**
 * Tap targets for the transparent overlay views. Every PendingIntent is
 * immutable. If no app handles a target intent, the tap falls back to
 * ConfigActivity instead of crashing.
 */
object WidgetTapIntents {

    const val CALENDAR_TIME_URI_PREFIX = "content://com.android.calendar/time/"

    const val REQUEST_CLOCK = 2101
    const val REQUEST_DATE = 2102
    const val REQUEST_WEATHER = 2103

    const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun clockIntent(context: Context): Intent {
        return resolveOrFallback(context, Intent(AlarmClock.ACTION_SHOW_ALARMS))
    }

    fun calendarIntent(context: Context, nowMillis: Long): Intent {
        val uri = Uri.parse("$CALENDAR_TIME_URI_PREFIX$nowMillis")
        return resolveOrFallback(context, Intent(Intent.ACTION_VIEW, uri))
    }

    fun weatherIntent(context: Context): Intent {
        val variant = BreezyAccess.firstInstalled(context)
        if (variant != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(variant.packageName)
            if (launch != null && launch.resolveActivity(context.packageManager) != null) {
                return launch
            }
        }
        return configIntent(context)
    }

    fun clockPendingIntent(context: Context): PendingIntent {
        return pending(context, REQUEST_CLOCK, clockIntent(context))
    }

    fun datePendingIntent(context: Context, nowMillis: Long): PendingIntent {
        return pending(context, REQUEST_DATE, calendarIntent(context, nowMillis))
    }

    fun weatherPendingIntent(context: Context): PendingIntent {
        return pending(context, REQUEST_WEATHER, weatherIntent(context))
    }

    fun resolveOrFallback(context: Context, candidate: Intent): Intent {
        return if (candidate.resolveActivity(context.packageManager) != null) {
            candidate
        } else {
            configIntent(context)
        }
    }

    fun configIntent(context: Context): Intent {
        return Intent(context, ConfigActivity::class.java)
    }

    private fun pending(context: Context, requestCode: Int, intent: Intent): PendingIntent {
        return PendingIntent.getActivity(context, requestCode, intent, FLAGS)
    }
}
