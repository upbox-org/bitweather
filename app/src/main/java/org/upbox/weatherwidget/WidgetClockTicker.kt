// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/**
 * Redraws the widget at every full minute while the screen is on.
 *
 * The app has no visible component, so its process is cached and frozen
 * almost always. Since Android 14 a frozen process gets ACTION_TIME_TICK and
 * ACTION_SCREEN_ON only when something else wakes it. Only an alarm does that
 * reliably, but without a permission an alarm for the full minute may be up
 * to 45 seconds late: AlarmManager gives it a window of 75 percent of the
 * remaining time, and the exact minute alarm of the system does not take
 * other alarms along (FLAG_STANDALONE).
 *
 * Therefore the alarm is aimed *before* the minute, early enough that even
 * the end of its window is [LEAD_MILLIS] ahead of it. The receiver then keeps
 * its broadcast open for these last seconds, which keeps the process running,
 * and redraws exactly at the full minute. An alarm less than 10 seconds away
 * has no window at all, so an early delivery is corrected by a second alarm.
 *
 * While the screen is off nothing is drawn. The alarm never wakes the device;
 * it is kept permanently due instead. AlarmManager holds back due alarms while
 * the screen is off and delivers them the moment it is switched on, so the
 * first glance shows the right time.
 */
object WidgetClockTicker {
    const val ACTION_MINUTE_TICK = "org.upbox.weatherwidget.action.WIDGET_MINUTE_TICK"
    const val MINUTE_MILLIS = 60_000L

    /** The latest possible alarm delivery is planned this long before the minute. */
    const val LEAD_MILLIS = 3_000L

    /** AlarmManager never delivers an app alarm earlier than this (MIN_FUTURITY). */
    const val SHORTEST_ALARM_MILLIS = 5_000L

    /** Alarms set with less than 10 seconds to go are delivered without a window. */
    const val LONGEST_EXACT_ALARM_MILLIS = 9_500L

    private const val REQUEST_CODE = 0x4270
    private val SCREEN_ON_CHECKS_MILLIS = longArrayOf(300L, 700L, 1_500L, 2_500L)

    /** Replaced by tests only. */
    internal var wallClock: () -> Long = System::currentTimeMillis

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())
    private val openBroadcasts = ArrayList<BroadcastReceiver.PendingResult>()
    private var minuteTask: Runnable? = null
    private var screenOnTask: Runnable? = null
    private var dynamicReceiver: BroadcastReceiver? = null

    /** Minute shown by all widgets, or null when the next tick has to draw anyway. */
    private var drawnMinute: Long? = null

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = context.applicationContext
            when (intent.action) {
                Intent.ACTION_TIME_TICK,
                Intent.ACTION_SCREEN_ON,
                -> onTick(app)
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_LOCALE_CHANGED,
                -> BitweatherWidgetProvider.updateAllWidgets(app)
            }
        }
    }

    fun millisToNextMinute(nowMillis: Long): Long =
        MINUTE_MILLIS - Math.floorMod(nowMillis, MINUTE_MILLIS)

    /**
     * Delay of the next alarm, or null when the full minute is so close that
     * the process has to wait for it. The delivery window reaches from the
     * returned delay to 1.75 times the delay.
     */
    fun nextAlarmDelay(nowMillis: Long): Long? {
        val latest = millisToNextMinute(nowMillis) - LEAD_MILLIS
        return when {
            latest <= SHORTEST_ALARM_MILLIS -> null
            latest <= LONGEST_EXACT_ALARM_MILLIS -> latest
            else -> maxOf(LONGEST_EXACT_ALARM_MILLIS, latest * 4 / 7)
        }
    }

    fun isInteractive(context: Context): Boolean {
        val power = context.applicationContext.getSystemService(PowerManager::class.java)
        return power?.isInteractive == true
    }

    /**
     * Draws the widgets if they do not show the current minute yet and arranges
     * the next tick. [keepOpen] is called when the process has to stay awake
     * until the full minute; its result is finished after that redraw.
     */
    fun onTick(
        context: Context,
        keepOpen: () -> BroadcastReceiver.PendingResult? = { null },
    ) {
        val app = context.applicationContext
        if (isInteractive(app)) {
            val minute = Math.floorDiv(wallClock(), MINUTE_MILLIS)
            if (synchronized(lock) { drawnMinute } != minute) {
                BitweatherWidgetProvider.updateAllWidgets(app, scheduleTick = false)
            }
        }
        if (scheduleNextTick(app)) {
            keepOpen()?.let { synchronized(lock) { openBroadcasts.add(it) } }
        }
    }

    /** Called after all widgets were drawn with the time of [minute]. */
    internal fun onDrawn(minute: Long) {
        synchronized(lock) { drawnMinute = minute }
    }

    /** Returns true when the process now waits for a full minute only seconds away. */
    fun scheduleNextTick(context: Context): Boolean {
        val app = context.applicationContext
        if (BitweatherWidgetProvider.widgetIds(app).isEmpty()) {
            cancel(app)
            return false
        }
        synchronized(lock) {
            registerDynamicReceiver(app)
            cancelTasks()
            if (!isInteractive(app)) {
                // Due again at once: see the class comment.
                drawnMinute = null
                setAlarm(app, SHORTEST_ALARM_MILLIS)
                watchForScreenOn(app, 0)
                finishOpenBroadcasts()
                return false
            }
            val now = wallClock()
            val alarmDelay = nextAlarmDelay(now)
            if (alarmDelay != null) {
                setAlarm(app, alarmDelay)
                finishOpenBroadcasts()
                return false
            }
            val wait = millisToNextMinute(now)
            // Only needed if the process dies while it waits.
            setAlarm(app, wait + LEAD_MILLIS)
            minuteTask = Runnable { onTick(app) }.also { handler.postDelayed(it, wait) }
            return true
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            cancelTasks()
            finishOpenBroadcasts()
            drawnMinute = null
            unregisterDynamicReceiver(app)
        }
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = tickPendingIntent(app)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    /**
     * Pressing the power button can deliver the alarm a moment before the
     * device counts as interactive. The new alarm needs five seconds, so look
     * again a few times without keeping the device awake for it.
     */
    private fun watchForScreenOn(app: Context, check: Int) {
        val delay = SCREEN_ON_CHECKS_MILLIS.getOrNull(check) ?: return
        screenOnTask = Runnable {
            if (isInteractive(app)) {
                onTick(app)
            } else {
                synchronized(lock) { watchForScreenOn(app, check + 1) }
            }
        }.also { handler.postDelayed(it, delay) }
    }

    private fun cancelTasks() {
        minuteTask?.let(handler::removeCallbacks)
        screenOnTask?.let(handler::removeCallbacks)
        minuteTask = null
        screenOnTask = null
    }

    private fun finishOpenBroadcasts() {
        openBroadcasts.forEach { result -> runCatching { result.finish() } }
        openBroadcasts.clear()
    }

    private fun setAlarm(app: Context, delayMillis: Long) {
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        // set() and not setWindow(): only set() has no window below 10 seconds.
        alarmManager.set(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + delayMillis,
            tickPendingIntent(app),
        )
    }

    private fun registerDynamicReceiver(context: Context) {
        if (dynamicReceiver != null) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_SCREEN_ON)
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
