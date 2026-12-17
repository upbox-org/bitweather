// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager

/**
 * Minute redraws for the standalone widget.
 *
 * While the app process is alive a dynamic receiver listens to the protected
 * system ACTION_TIME_TICK and SCREEN_ON broadcasts; ACTION_TIME_TICK is only
 * acted on while PowerManager.isInteractive() is true. A one-shot non-wakeup
 * RTC alarm at the next minute boundary is kept as a fallback so a killed
 * process still catches up (the pending alarm fires as soon as the CPU wakes
 * for screen on). A screen-off minute tick never redraws the widget: if the
 * CPU happens to be awake anyway it only reschedules the next check.
 *
 * Battery impact: no RTC_WAKEUP alarms, no wakeups from the minute alarm and
 * no widget bitmap rendering, file I/O or network work while the screen is
 * off. With the screen on, redraws are limited to once per minute and one
 * local bitmap render of the cached snapshot.
 */
object WidgetClockTicker {
    const val ACTION_MINUTE_TICK = "org.upbox.weatherwidget.action.WIDGET_MINUTE_TICK"
    const val MINUTE_MILLIS = 60_000L
    const val SETTLE_MILLIS = 500L
    private const val WINDOW_MILLIS = 5_000L
    private const val REQUEST_CODE = 0x4270

    private var dynamicReceiver: BroadcastReceiver? = null

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = context.applicationContext
            when (intent.action) {
                Intent.ACTION_TIME_TICK -> {
                    if (isInteractive(app) && BitweatherWidgetProvider.widgetIds(app).isNotEmpty()) {
                        BitweatherWidgetProvider.updateAllWidgets(app)
                    }
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_LOCALE_CHANGED,
                -> {
                    if (BitweatherWidgetProvider.widgetIds(app).isNotEmpty()) {
                        BitweatherWidgetProvider.updateAllWidgets(app)
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    // Keep the pending non-wakeup alarm for screen-on catch-up;
                    // minute ticks check isInteractive() before redrawing.
                }
            }
        }
    }

    fun nextMinuteTrigger(nowMillis: Long): Long {
        val minuteStart = nowMillis - Math.floorMod(nowMillis, MINUTE_MILLIS)
        return minuteStart + MINUTE_MILLIS + SETTLE_MILLIS
    }

    fun isInteractive(context: Context): Boolean {
        val power = context.applicationContext.getSystemService(PowerManager::class.java)
        return power?.isInteractive == true
    }

    fun scheduleNextTick(context: Context) {
        val app = context.applicationContext
        if (BitweatherWidgetProvider.widgetIds(app).isEmpty()) {
            cancel(app)
            return
        }
        registerDynamicReceiver(app)
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        val triggerAt = nextMinuteTrigger(System.currentTimeMillis())
        alarmManager.setWindow(
            AlarmManager.RTC,
            triggerAt,
            WINDOW_MILLIS,
            tickPendingIntent(app),
        )
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        unregisterDynamicReceiver(app)
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = tickPendingIntent(app)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun registerDynamicReceiver(context: Context) {
        if (dynamicReceiver != null) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(systemReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(systemReceiver, filter)
            }
            dynamicReceiver = systemReceiver
        } catch (_: Exception) {
            dynamicReceiver = null
        }
    }

    private fun unregisterDynamicReceiver(context: Context) {
        val receiver = dynamicReceiver ?: return
        dynamicReceiver = null
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun tickPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, BitweatherWidgetProvider::class.java).apply {
            action = ACTION_MINUTE_TICK
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
