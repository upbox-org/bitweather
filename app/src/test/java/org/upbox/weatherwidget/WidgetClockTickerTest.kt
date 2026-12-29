// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.ImageView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * Scheduling of the minute redraw. The rules of the real AlarmManager are
 * modelled in [systemWindow]; scripts/clock-check.sh measures the real one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetClockTickerTest {

    private val context = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val widgets = shadowOf(AppWidgetManager.getInstance(context))

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        widgets.addBoundWidget(
            WIDGET,
            AppWidgetProviderInfo().apply {
                provider = ComponentName(context, BitweatherWidgetProvider::class.java)
            },
        )
        screen(on = true)
        // Runs with Robolectric's controlled clock.
        WidgetClockTicker.wallClock = { SystemClock.elapsedRealtime() }
    }

    @After
    fun tearDown() {
        WidgetClockTicker.cancel(context)
        WidgetClockTicker.wallClock = System::currentTimeMillis
        WidgetClockTicker.permissionCanBeTakenAway = { false }
    }

    private fun screen(on: Boolean) =
        shadowOf(context.getSystemService(PowerManager::class.java)).setIsInteractive(on)

    private fun tick(action: String = WidgetClockTicker.ACTION_MINUTE_TICK) = BitweatherWidgetProvider().onReceive(
        context,
        Intent(action)
            .setClass(context, BitweatherWidgetProvider::class.java),
    )

    /** Moves the wall clock to [second] of the next minute without running tasks. */
    private fun advanceToSecond(second: Double) {
        val now = WidgetClockTicker.wallClock()
        val target = now + WidgetClockTicker.millisToNextMinute(now) + (second * 1000).toLong()
        ShadowSystemClock.advanceBy(Duration.ofMillis(target - now))
    }

    private fun alarm() = shadowOf(alarmManager).scheduledAlarms.single()

    private fun alarmDelay() = alarm().triggerAtMs - SystemClock.elapsedRealtime()

    private fun drawnView(): Any? = widgets.getViewFor(WIDGET)
        .findViewById<ImageView>(R.id.widget_bitmap).drawable

    /** Earliest and latest delivery of AlarmManager.set() on Android 8 to 16. */
    private fun systemWindow(delay: Long): LongRange {
        val trigger = maxOf(delay, 5_000L)
        return trigger..(if (trigger < 10_000L) trigger else trigger + trigger * 3 / 4)
    }

    @Test
    fun `every possible alarm delivery leads to a redraw at the full minute`() {
        // Follow the earliest, middle and latest delivery from every start.
        for (start in 0L until WidgetClockTicker.MINUTE_MILLIS step 37L) {
            for (part in 0..2) {
                var now = start
                var alarms = 0
                while (true) {
                    val delay = WidgetClockTicker.nextAlarmDelay(now) ?: break
                    val window = systemWindow(delay)
                    now += window.first + (window.last - window.first) * part / 2
                    alarms++
                    assertTrue(
                        "start $start part $part: delivered at $now",
                        now <= WidgetClockTicker.MINUTE_MILLIS - 2_990L,
                    )
                }
                val wait = WidgetClockTicker.millisToNextMinute(now)
                assertTrue("broadcast open for $wait ms", wait <= 8_000L)
                assertTrue("$alarms alarms from $start", alarms <= 4)
                if (start == 0L && part == 2) assertEquals("quiet device", 1, alarms)
            }
        }
    }

    @Test
    fun `an alarm for the full minute itself would be late`() {
        // The reason for the lead: this is what 0.8.2 did.
        assertEquals(60_500L..105_875L, systemWindow(60_500L))
    }

    @Test
    fun `tick far from the minute sets one alarm that cannot wake the device`() {
        advanceToSecond(2.0)
        tick()
        assertEquals(AlarmManager.ELAPSED_REALTIME, alarm().type)
        assertEquals(55_000L * 4 / 7, alarmDelay())
        assertNull(alarm().alarmClockInfo)
    }

    @Test
    fun `tick shortly before the minute waits and redraws at the minute`() {
        advanceToSecond(5.0)
        tick()
        val before = drawnView()
        advanceToSecond(-3.0)
        tick()
        assertEquals("same minute is not drawn twice", before, drawnView())
        // If the process dies while waiting, the alarm takes over.
        assertEquals(6_000L, alarmDelay())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2_900))
        assertEquals("not before the minute", before, drawnView())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertTrue("drawn at the full minute", before !== drawnView())
        assertEquals("next alarm", 57_000L * 4 / 7, alarmDelay())
    }

    @Test
    fun `redraw in the last seconds of a minute does not lose the full minute`() {
        advanceToSecond(-2.0)
        // For example a changed setting or a weather refresh at second 58.
        BitweatherWidgetProvider.updateAllWidgets(context)
        val before = drawnView()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertTrue(before !== drawnView())
    }

    @Test
    fun `nothing is drawn while the screen is off and the alarm stays due`() {
        advanceToSecond(5.0)
        tick()
        val before = drawnView()
        screen(on = false)
        repeat(5) {
            advanceToSecond(30.0)
            tick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
            assertEquals(before, drawnView())
            assertTrue("due within 5 s", alarmDelay() <= WidgetClockTicker.SHORTEST_ALARM_MILLIS)
            assertEquals(AlarmManager.ELAPSED_REALTIME, alarm().type)
        }
        screen(on = true)
        tick()
        assertTrue("drawn at once after switching on", before !== drawnView())
    }

    @Test
    fun `alarm that arrives a moment before the screen is on still redraws`() {
        advanceToSecond(5.0)
        tick()
        val before = drawnView()
        screen(on = false)
        advanceToSecond(20.0)
        tick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        screen(on = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertTrue(before !== drawnView())
    }

    @Test
    fun `weather refresh while the screen is off keeps the alarm due`() {
        screen(on = false)
        advanceToSecond(5.0)
        BitweatherWidgetProvider.updateAllWidgets(context)
        assertEquals(WidgetClockTicker.SHORTEST_ALARM_MILLIS, alarmDelay())
    }

    @Test
    fun `without widgets there is no alarm`() {
        tick()
        assertFalse(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        WidgetClockTicker.cancel(context)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    // With the permission for exact alarms (Android 12 and later).

    private fun allowExact(allowed: Boolean) = ShadowAlarmManager.setCanScheduleExactAlarms(allowed)

    private fun alarms(action: String) = shadowOf(alarmManager).scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.action == action }

    private fun exactAlarms() = alarms(WidgetClockTicker.ACTION_FULL_MINUTE)

    private fun inexactAlarms() = alarms(WidgetClockTicker.ACTION_MINUTE_TICK)

    private fun delayOf(alarm: ShadowAlarmManager.ScheduledAlarm) =
        alarm.triggerAtMs - SystemClock.elapsedRealtime()

    @Test
    fun `with the permission one exact alarm at the full minute is the only one`() {
        tick() // Leaves an inexact alarm, like the version before an update.
        allowExact(true)
        advanceToSecond(2.0)
        tick()
        assertEquals(58_000L, alarmDelay())
        assertEquals(AlarmManager.ELAPSED_REALTIME, alarm().type)
        assertEquals("exact", 0L, alarm().windowLengthMs)
        assertTrue("also in battery saver", alarm().isAllowWhileIdle)
        assertNull(alarm().alarmClockInfo)

        val before = drawnView()
        advanceToSecond(0.1)
        tick(WidgetClockTicker.ACTION_FULL_MINUTE)
        assertTrue("drawn at the full minute", before !== drawnView())
        assertEquals(59_900L, alarmDelay())
    }

    @Test
    fun `an exact alarm delivered a millisecond early does not break the chain`() {
        allowExact(true)
        advanceToSecond(2.0)
        tick()
        val before = drawnView()
        val delivered = alarm()
        advanceToSecond(-0.001)
        alarmManager.cancel(delivered.operation!!) // Delivered, so no longer waiting.
        tick(WidgetClockTicker.ACTION_FULL_MINUTE)
        assertEquals("set again at once", 1, exactAlarms().size)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
        assertTrue(before !== drawnView())
        assertEquals(60_000L, alarmDelay())
    }

    @Test
    fun `permission taken away and given back while running`() {
        WidgetClockTicker.permissionCanBeTakenAway = { true }
        allowExact(true)
        advanceToSecond(2.0)
        tick()
        assertEquals(1, exactAlarms().size)
        // Android 12 deletes the exact alarm; this one has to bring the clock back.
        assertEquals(WidgetClockTicker.RESCUE_ALARM_MILLIS, delayOf(inexactAlarms().single()))
        assertFalse("does not count", inexactAlarms().single().isAllowWhileIdle)

        alarmManager.cancel(exactAlarms().single().operation!!)
        allowExact(false)
        advanceToSecond(32.0)
        tick()
        assertTrue(exactAlarms().isEmpty())
        advanceToSecond(2.0)
        val before = drawnView()
        tick()
        assertTrue("goes on without the permission", before !== drawnView())
        assertEquals(55_000L * 4 / 7, alarmDelay())

        allowExact(true)
        tick(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
        assertEquals(58_000L, delayOf(exactAlarms().single()))
    }

    @Test
    fun `with the permission nothing is drawn while the screen is off`() {
        allowExact(true)
        advanceToSecond(5.0)
        tick()
        val before = drawnView()
        screen(on = false)
        repeat(5) {
            advanceToSecond(0.1)
            tick(WidgetClockTicker.ACTION_FULL_MINUTE)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
            assertEquals(before, drawnView())
            // The exact alarm is up to a minute away. The second one is due when
            // the screen comes on, also in battery saver, and is counted apart.
            val due = inexactAlarms().single()
            assertTrue(delayOf(due) <= WidgetClockTicker.SHORTEST_ALARM_MILLIS)
            assertTrue(due.isAllowWhileIdle)
            assertTrue("not an exact one", due.windowLengthMs != 0L)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.all { it.type == AlarmManager.ELAPSED_REALTIME })
        }
        screen(on = true)
        tick()
        assertTrue("drawn at once after switching on", before !== drawnView())
        assertEquals("only the exact alarm is left", 1, shadowOf(alarmManager).scheduledAlarms.size)
    }

    @Test
    fun `a busy hour needs at most 60 of the 72 exact alarms`() {
        allowExact(true)
        advanceToSecond(2.0)
        tick()
        // Every few seconds something redraws the widget or asks for the next
        // tick. Worst case: an alarm is always delivered the moment it is due.
        var delivered = 0
        val end = SystemClock.elapsedRealtime() + 60 * WidgetClockTicker.MINUTE_MILLIS
        var step = 0
        while (SystemClock.elapsedRealtime() < end) {
            val next = shadowOf(alarmManager).scheduledAlarms.minOf { it.triggerAtMs }
            val wait = (next - SystemClock.elapsedRealtime()).coerceIn(0L, 7_300L)
            ShadowSystemClock.advanceBy(Duration.ofMillis(wait))
            val due = shadowOf(alarmManager).scheduledAlarms
                .filter { it.triggerAtMs <= SystemClock.elapsedRealtime() }
            for (alarm in due) {
                alarmManager.cancel(alarm.operation!!)
                if (alarm.windowLengthMs == 0L && alarm.isAllowWhileIdle) delivered++
                tick(shadowOf(alarm.operation).savedIntent.action!!)
            }
            shadowOf(Looper.getMainLooper()).idle()
            when (step++ % 12) {
                1 -> BitweatherWidgetProvider.updateAllWidgets(context)
                2 -> tick()
                3 -> tick(Intent.ACTION_TIMEZONE_CHANGED)
                4 -> tick(Intent.ACTION_TIME_CHANGED)
                5 -> screen(on = false)
                10 -> screen(on = true)
                11 -> WidgetClockTicker.onTick(context) // ACTION_SCREEN_ON, ACTION_TIME_TICK
            }
        }
        assertTrue("$delivered exact alarms in an hour", delivered in 50..60)
    }

    @Test
    fun `the clock goes on by itself after the limit was used up`() {
        allowExact(true)
        advanceToSecond(2.0)
        tick()
        // Only the exact alarm runs here, so nothing else can restart the chain.
        val delivered = ArrayList<Long>()
        val hour = 60 * WidgetClockTicker.MINUTE_MILLIS
        repeat(150) {
            val waiting = exactAlarms().single()
            var at = waiting.triggerAtMs
            if (delivered.size >= 20) at = maxOf(at, delivered[delivered.size - 20] + hour)
            ShadowSystemClock.advanceBy(Duration.ofMillis(at - SystemClock.elapsedRealtime()))
            alarmManager.cancel(waiting.operation!!)
            delivered += at
            tick(WidgetClockTicker.ACTION_FULL_MINUTE)
        }
        val pauses = delivered.zipWithNext { a, b -> b - a }
        assertTrue("the limit was reached", pauses.max() > 10 * WidgetClockTicker.MINUTE_MILLIS)
        assertEquals("back to every minute", 60_000L, pauses.last())
    }

    @Test
    fun `the permission of Android 13 and later is declared`() {
        val info = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue("android.permission.USE_EXACT_ALARM" in info.requestedPermissions!!)
    }

    private companion object {
        const val WIDGET = 41
    }
}
