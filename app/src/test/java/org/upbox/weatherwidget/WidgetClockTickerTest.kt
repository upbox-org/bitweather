// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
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
    }

    private fun screen(on: Boolean) =
        shadowOf(context.getSystemService(PowerManager::class.java)).setIsInteractive(on)

    private fun tick() = BitweatherWidgetProvider().onReceive(
        context,
        Intent(WidgetClockTicker.ACTION_MINUTE_TICK)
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

    private companion object {
        const val WIDGET = 41
    }
}
