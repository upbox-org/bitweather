// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** Handles widget taps whose direct target is missing (for example Breezy not installed). */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WidgetTapIntents.ACTION_FORECAST_FALLBACK) return
        val column = intent.getIntExtra(WidgetTapIntents.EXTRA_COLUMN, -1)
        val date = intent.getStringExtra(WidgetTapIntents.EXTRA_DATE)
        val dailyIndex = intent.getIntExtra(WidgetTapIntents.EXTRA_DAILY_INDEX, -1)
        if (column in 0 until WidgetForecast.COLUMNS && date != null && dailyIndex >= 0) {
            val target = BreezyForecastTarget(column, date, dailyIndex)
            val fresh = WidgetTapIntents.createBreezyForecastPendingIntent(context, target)
            if (fresh != null) {
                try {
                    fresh.send()
                    return
                } catch (_: Exception) {
                    // Fall through to the missing-Breezy message.
                }
            }
        }
        Toast.makeText(
            context.applicationContext,
            R.string.widget_breezy_missing,
            Toast.LENGTH_SHORT,
        ).show()
        try {
            context.startActivity(
                WidgetTapIntents.configIntent(context).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
            )
        } catch (_: Exception) {
            // Do not crash a widget tap if no activity can be launched.
        }
    }
}
