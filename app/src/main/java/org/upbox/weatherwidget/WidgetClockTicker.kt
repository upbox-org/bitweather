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
import kotlin.math.abs

/**
 * Redraws the widget at every full minute while the screen is on.
 *
 * The app has no visible component, so its process is cached and frozen
 * almost always. Since Android 14 a frozen process gets ACTION_TIME_TICK and
 * ACTION_SCREEN_ON only when something else wakes it. Only an alarm does that
 * reliably.
 *
 * With the permission for exact alarms (Android 12 and later) one alarm per
 * minute is set for the full minute itself. It is the only one that also comes
 * while battery saver is on, but Android then allows just 72 of them per hour.
 * So there is never more than one for each full minute, no matter how often
 * [scheduleNextTick] is called. If the limit is reached all the same, Android
 * delivers the waiting alarm later, and that tick sets the next one.
 *
 * Without the permission (Android 8 to 11, or taken away on Android 12) an
 * alarm for the full minute may be up to 45 seconds late: AlarmManager gives
 * it a window of 75 percent of the remaining time, and the exact minute alarm
 * of the system does not take other alarms along (FLAG_STANDALONE).
 * Therefore that alarm is aimed *before* the minute, early enough that even
 * the end of its window is [LEAD_MILLIS] ahead of it. The receiver then keeps
 * its broadcast open for these last seconds, which keeps the process running,
 * and redraws exactly at the full minute. An alarm less than 10 seconds away
 * has no window at all, so an early delivery is corrected by a second alarm.
 *
 * While the screen is off nothing is drawn. No alarm ever wakes the device;
 * the inexact one is kept permanently due instead. AlarmManager holds back due
 * alarms while the screen is off and delivers them the moment it is switched
 * on, so the first glance shows the right time. With the permission this alarm
 * is allowed in battery saver too. Android counts it separately, so it never
 * uses up the 72 exact ones.
 */
object WidgetClockTicker {
    const val ACTION_MINUTE_TICK = "org.upbox.weatherwidget.action.WIDGET_MINUTE_TICK"

    /** The exact alarm; a name of its own makes it countable in dumpsys alarm. */
    const val ACTION_FULL_MINUTE = "org.upbox.weatherwidget.action.WIDGET_FULL_MINUTE"
    const val MINUTE_MILLIS = 60_000L

    /** The latest possible alarm delivery is planned this long before the minute. */
    const val LEAD_MILLIS = 3_000L

    /** AlarmManager never delivers an app alarm earlier than this (MIN_FUTURITY). */
    const val SHORTEST_ALARM_MILLIS = 5_000L

    /** Alarms set with less than 10 seconds to go are delivered without a window. */
    const val LONGEST_EXACT_ALARM_MILLIS = 9_500L

    /**
     * Android 12 deletes exact alarms and ends the process when the user takes
     * the permission away. This inexact alarm is pushed ahead every minute and
     * only comes when the exact one is gone.
     */
    const val RESCUE_ALARM_MILLIS = 90_000L

    /** Two alarm times closer than this are the same full minute. */
    private const val SAME_ALARM_MILLIS = 500L

    private const val REQUEST_CODE = 0x4270
    private val SCREEN_ON_CHECKS_MILLIS = longArrayOf(300L, 700L, 1_500L, 2_500L)

    /** Replaced by tests only. */
    internal var wallClock: () -> Long = System::currentTimeMillis

    /** From Android 13 on, USE_EXACT_ALARM is always granted. Replaced by tests only. */
    internal var permissionCanBeTakenAway: () -> Boolean = {
        Build.VERSION.SDK_INT in Build.VERSION_CODES.S..Build.VERSION_CODES.S_V2
    }

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())
    private val openBroadcasts = ArrayList<BroadcastReceiver.PendingResult>()
    private var minuteTask: Runnable? = null
    private var screenOnTask: Runnable? = null
    private var dynamicReceiver: BroadcastReceiver? = null

    /** Minute shown by all widgets, or null when the next tick has to draw anyway. */
    private var drawnMinute: Long? = null

    /** elapsedRealtime of the exact alarm set last by this process. */
    private var exactAlarmAt: Long? = null

    /** False once the inexact alarm is known to be cancelled. */
    private var inexactAlarmSet = true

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
     * [exactAlarmGone]: the exact alarm was just delivered, or Android may have
     * deleted it. Without this, one delivered a millisecond before the minute
     * would look as if it were still to come, and no further one would be set.
     */
    fun onTick(
        context: Context,
        exactAlarmGone: Boolean = false,
        keepOpen: () -> BroadcastReceiver.PendingResult? = { null },
    ) {
        val app = context.applicationContext
        if (exactAlarmGone) synchronized(lock) { exactAlarmAt = null }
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
            val now = wallClock()
            val exact = setExactAlarm(app, now)
            if (!isInteractive(app)) {
                // Due again at once: see the class comment.
                drawnMinute = null
                setAlarm(app, SHORTEST_ALARM_MILLIS, inBatterySaver = exact)
                watchForScreenOn(app, 0)
                finishOpenBroadcasts()
                return false
            }
            if (exact) {
                if (permissionCanBeTakenAway()) {
                    setAlarm(app, RESCUE_ALARM_MILLIS)
                } else {
                    cancelInexactAlarm(app)
                }
                finishOpenBroadcasts()
                val wait = millisToNextMinute(now)
                // An alarm set this late would come up to five seconds after the
                // minute. The process has just worked and is not frozen yet.
                if (wait <= SHORTEST_ALARM_MILLIS) drawAfter(app, wait)
                return false
            }
            val alarmDelay = nextAlarmDelay(now)
            if (alarmDelay != null) {
                setAlarm(app, alarmDelay)
                finishOpenBroadcasts()
                return false
            }
            val wait = millisToNextMinute(now)
            // Only needed if the process dies while it waits.
            setAlarm(app, wait + LEAD_MILLIS)
            drawAfter(app, wait)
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
            exactAlarmAt = null
            inexactAlarmSet = true
        }
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        for (action in listOf(ACTION_MINUTE_TICK, ACTION_FULL_MINUTE)) {
            val pendingIntent = tickPendingIntent(app, action)
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun drawAfter(app: Context, wait: Long) {
        minuteTask = Runnable { onTick(app) }.also { handler.postDelayed(it, wait) }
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

    /**
     * Sets the one alarm for the next full minute, unless it is already set.
     * Returns false without the permission, which is asked for every time
     * because Android 12 lets the user take it away.
     */
    private fun setExactAlarm(app: Context, now: Long): Boolean {
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return false
        val allowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            alarmManager.canScheduleExactAlarms()
        if (!allowed) {
            exactAlarmAt = null
            return false
        }
        val at = SystemClock.elapsedRealtime() + millisToNextMinute(now)
        val current = exactAlarmAt
        if (current != null && abs(at - current) <= SAME_ALARM_MILLIS) return true
        return try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME,
                at,
                tickPendingIntent(app, ACTION_FULL_MINUTE),
            )
            exactAlarmAt = at
            true
        } catch (_: SecurityException) {
            // Taken away between the question and the call.
            exactAlarmAt = null
            false
        }
    }

    private fun cancelInexactAlarm(app: Context) {
        if (!inexactAlarmSet) return
        app.getSystemService(AlarmManager::class.java)?.cancel(tickPendingIntent(app))
        inexactAlarmSet = false
    }

    private fun setAlarm(app: Context, delayMillis: Long, inBatterySaver: Boolean = false) {
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        inexactAlarmSet = true
        val at = SystemClock.elapsedRealtime() + delayMillis
        val pendingIntent = tickPendingIntent(app)
        if (inBatterySaver) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, at, pendingIntent)
        } else {
            // set() and not setWindow(): only set() has no window below 10 seconds.
            alarmManager.set(AlarmManager.ELAPSED_REALTIME, at, pendingIntent)
        }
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

    private fun tickPendingIntent(
        context: Context,
        tickAction: String = ACTION_MINUTE_TICK,
    ): PendingIntent {
        val intent = Intent(context, BitweatherWidgetProvider::class.java).apply {
            action = tickAction
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
