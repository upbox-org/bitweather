// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

/** Success callback of requestPinAppWidget: marks the pinned widget as placed. */
class WidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (widgetId <= 0) return
        val own = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, BitweatherWidgetProvider::class.java))
        if (widgetId in own) WidgetConfigState(context).markPlaced(widgetId)
    }

    companion object {
        const val ACTION_PINNED = "org.upbox.weatherwidget.action.WIDGET_PINNED"

        fun successCallback(context: Context, requestCode: Int): PendingIntent {
            // Mutable so the system can fill in the widget id; safe, as it is explicit to our non-exported receiver.
            val mutability = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            return PendingIntent.getBroadcast(
                context.applicationContext,
                requestCode,
                Intent(context.applicationContext, WidgetPinReceiver::class.java)
                    .setAction(ACTION_PINNED),
                PendingIntent.FLAG_UPDATE_CURRENT or mutability,
            )
        }
    }
}
