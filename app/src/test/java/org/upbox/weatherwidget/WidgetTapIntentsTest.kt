// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import android.provider.AlarmClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetTapIntentsTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun assertConfigFallback(intent: Intent) {
        assertEquals(context.packageName, intent.component?.packageName)
        assertEquals(ConfigActivity::class.java.name, intent.component?.className)
    }

    @Test
    fun `missing handlers fall back to config activity`() {
        assertConfigFallback(WidgetTapIntents.clockIntent(context))
        assertConfigFallback(WidgetTapIntents.calendarIntent(context, 1_800_000_000_000L))
        assertConfigFallback(WidgetTapIntents.weatherIntent(context))
    }

    @Test
    fun `clock and calendar intents resolve when handlers exist`() {
        val shadowPm = Shadows.shadowOf(context.packageManager)

        val clock = ComponentName("com.example.clock", "com.example.clock.ClockActivity")
        shadowPm.addActivityIfNotPresent(clock)
        shadowPm.addIntentFilterForActivity(
            clock,
            IntentFilter(AlarmClock.ACTION_SHOW_ALARMS).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
            },
        )

        val calendar = ComponentName("com.example.calendar", "com.example.calendar.CalendarActivity")
        shadowPm.addActivityIfNotPresent(calendar)
        shadowPm.addIntentFilterForActivity(
            calendar,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataAuthority("com.android.calendar", null)
            },
        )

        val now = 1_800_000_000_123L
        val clockIntent = WidgetTapIntents.clockIntent(context)
        assertEquals(AlarmClock.ACTION_SHOW_ALARMS, clockIntent.action)
        assertEquals(clock, clockIntent.resolveActivity(context.packageManager))

        val calendarIntent = WidgetTapIntents.calendarIntent(context, now)
        assertEquals(Intent.ACTION_VIEW, calendarIntent.action)
        assertEquals(
            Uri.parse("content://com.android.calendar/time/$now"),
            calendarIntent.data,
        )
        assertNotNull(calendarIntent.resolveActivity(context.packageManager))
    }

    @Test
    fun `weather tap opens Breezy when installed`() {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val packageInfo = PackageInfo().apply {
            packageName = "org.breezyweather"
            applicationInfo = ApplicationInfo().apply {
                packageName = "org.breezyweather"
                enabled = true
            }
        }
        shadowPm.installPackage(packageInfo)
        val main = ComponentName("org.breezyweather", "org.breezyweather.MainActivity")
        shadowPm.addActivityIfNotPresent(main)
        shadowPm.addIntentFilterForActivity(
            main,
            IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                addCategory(Intent.CATEGORY_DEFAULT)
            },
        )

        val intent = WidgetTapIntents.weatherIntent(context)
        assertEquals("org.breezyweather", intent.component?.packageName)
        assertEquals(main.className, intent.component?.className)
    }

    @Test
    fun `tap pending intents are immutable activity intents`() {
        val now = 1_800_000_000_000L
        listOf(
            WidgetTapIntents.clockPendingIntent(context),
            WidgetTapIntents.datePendingIntent(context, now),
            WidgetTapIntents.weatherPendingIntent(context),
        ).forEach { pendingIntent: PendingIntent ->
            assertTrue(pendingIntent.isActivity)
            val shadow = Shadows.shadowOf(pendingIntent)
            assertTrue(shadow.isImmutable)
            assertEquals(
                PendingIntent.FLAG_IMMUTABLE,
                shadow.flags and PendingIntent.FLAG_IMMUTABLE,
            )
            assertNotNull(shadow.savedIntent)
        }
    }

    @Test
    fun `fallback intent is explicit config activity`() {
        val intent = WidgetTapIntents.resolveOrFallback(
            context,
            Intent("org.upbox.weatherwidget.ACTION_NOBODY_HANDLES_THIS"),
        )
        assertConfigFallback(intent)
        assertNull(intent.resolveActivity(context.packageManager)?.takeIf {
            it.packageName != context.packageName
        })
    }
}
