// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Success callback of requestPinAppWidget: marks the pinned widget as placed. */
class WidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (widgetId > 0) {
            WidgetConfigState(context).markPlaced(widgetId)
        }
    }

    companion object {
        const val ACTION_PINNED = "org.upbox.weatherwidget.action.WIDGET_PINNED"

        fun successCallback(context: Context, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context.applicationContext,
                requestCode,
                Intent(context.applicationContext, WidgetPinReceiver::class.java)
                    .setAction(ACTION_PINNED),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
