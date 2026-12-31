// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppWidgetManager
import org.upbox.weatherwidget.data.BootReceiver
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetConfigStateTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val app: Application get() = context as Application

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        SharedPrefsWeatherSettings(context).mode = SourceMode.OPEN_METEO_ONLY
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(WidgetConfigState.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        ShadowAppWidgetManager.reset()
    }

    private fun configure(id: Int) = Robolectric.buildActivity(
        WidgetConfigActivity::class.java,
        Intent(context, WidgetConfigActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
    ).setup()

    private fun drainStarted(): List<Intent> = buildList {
        while (true) {
            val next = Shadows.shadowOf(app).nextStartedActivity ?: break
            add(next)
        }
    }

    @Test
    fun `widget info is reconfigurable and not configuration optional`() {
        val candidates = listOf(
            File("app/src/main/res/xml/bitweather_widget_info.xml"),
            File("src/main/res/xml/bitweather_widget_info.xml"),
        )
        val xml = candidates.first { it.isFile }.readText()
        assertTrue(xml.contains("""android:widgetFeatures="reconfigurable""""))
        assertFalse(xml.contains("configuration_optional"))
        assertTrue(xml.contains("android:configure=\"org.upbox.weatherwidget.WidgetConfigActivity\""))
    }

    @Test
    fun `state lives in its own preferences file not the settings file`() {
        assertTrue(WidgetConfigState.PREFS_NAME != SharedPrefsWeatherSettings.PREFS_NAME)
        WidgetConfigState(context).markPlaced(5)
        val settingsPrefs = context.getSharedPreferences(
            SharedPrefsWeatherSettings.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        assertTrue("marking a widget must not touch weather settings", settingsPrefs.all.isEmpty())
    }

    @Test
    fun `first configure call is silent then a second opens ConfigActivity`() {
        val first = configure(42)
        val firstActivity = first.get()
        assertEquals(Activity.RESULT_OK, Shadows.shadowOf(firstActivity).resultCode)
        assertEquals(
            42,
            Shadows.shadowOf(firstActivity).resultIntent
                ?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1),
        )
        assertTrue(firstActivity.isFinishing)
        assertTrue("first call must be silent", drainStarted().isEmpty())
        assertFalse(WidgetConfigState(context).shouldBeSilent(42))
        first.pause().stop().destroy()

        val second = configure(42)
        val secondActivity = second.get()
        assertEquals(Activity.RESULT_OK, Shadows.shadowOf(secondActivity).resultCode)
        val started = drainStarted()
        assertEquals(1, started.size)
        assertEquals(ConfigActivity::class.java.name, started.single().component?.className)
        assertTrue(secondActivity.isFinishing)
        second.pause().stop().destroy()
    }

    @Test
    fun `recent first seen is silent but old or clock set back opens ConfigActivity`() {
        val state = WidgetConfigState(context)
        state.markSeenIfAbsent(7, 1_000L)
        assertTrue(state.shouldBeSilent(7, 1_000L))
        assertTrue(state.shouldBeSilent(7, 60_999L))
        assertFalse("exactly 60 s counts as long ago", state.shouldBeSilent(7, 61_000L))
        assertFalse("a clock set back counts as long ago", state.shouldBeSilent(7, 500L))
        state.markSeenIfAbsent(7, 50_000L)
        assertFalse("first seen time is never moved", state.shouldBeSilent(7, 61_000L))

        val oldStart = System.currentTimeMillis() - WidgetConfigState.SILENT_WINDOW_MILLIS - 1_000L
        state.markSeenIfAbsent(8, oldStart)
        val oldTap = configure(8)
        val oldStarted = drainStarted()
        assertEquals(ConfigActivity::class.java.name, oldStarted.single().component?.className)
        assertTrue(oldTap.get().isFinishing)
        oldTap.pause().stop().destroy()

        state.markSeenIfAbsent(9, System.currentTimeMillis() + 60_000L)
        val back = configure(9)
        val backStarted = drainStarted()
        assertEquals(ConfigActivity::class.java.name, backStarted.single().component?.className)
        assertTrue(back.get().isFinishing)
        back.pause().stop().destroy()
    }

    @Test
    fun `never seen widget is silent once and opens settings on next call`() {
        val first = configure(1001)
        assertTrue("never seen first call is silent", drainStarted().isEmpty())
        first.pause().stop().destroy()
        val second = configure(1001)
        assertEquals(
            ConfigActivity::class.java.name,
            drainStarted().single().component?.className,
        )
        second.pause().stop().destroy()
    }

    @Test
    fun `provider first seen time makes a recent configure call silent`() {
        val state = WidgetConfigState(context)
        state.markSeenIfAbsent(11, System.currentTimeMillis())
        val silent = configure(11)
        assertTrue(drainStarted().isEmpty())
        silent.pause().stop().destroy()
        val opened = configure(11)
        assertEquals(
            ConfigActivity::class.java.name,
            drainStarted().single().component?.className,
        )
        opened.pause().stop().destroy()
    }

    @Test
    fun `package replaced marks existing widgets placed so settings open at once`() {
        val ids = Shadows.shadowOf(AppWidgetManager.getInstance(context))
            .createWidgets(BitweatherWidgetProvider::class.java, R.layout.widget_bitweather, 1)
        val id = ids.single()
        WidgetConfigState(context).markSeenIfAbsent(id, System.currentTimeMillis())
        BootReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertFalse(WidgetConfigState(context).shouldBeSilent(id))
        val controller = configure(id)
        assertEquals(
            ConfigActivity::class.java.name,
            drainStarted().single().component?.className,
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `pin success callback marks the new id placed`() {
        val callback = WidgetPinReceiver.successCallback(context, 0x4253)
        val shadow = Shadows.shadowOf(callback)
        assertTrue(shadow.isImmutable)
        val callbackIntent = shadow.savedIntent
        assertEquals(WidgetPinReceiver::class.java.name, callbackIntent.component?.className)
        WidgetPinReceiver().onReceive(
            context,
            Intent(callbackIntent).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 88),
        )
        assertFalse(WidgetConfigState(context).shouldBeSilent(88))
        val controller = configure(88)
        assertEquals(
            ConfigActivity::class.java.name,
            drainStarted().single().component?.className,
        )
        controller.pause().stop().destroy()

        WidgetPinReceiver().onReceive(
            context,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
        )
    }

    @Test
    fun `onDeleted removes ids and onRestored maps them`() {
        val state = WidgetConfigState(context)
        val now = System.currentTimeMillis()
        state.markSeenIfAbsent(21, now)
        state.markPlaced(21)
        assertFalse(state.shouldBeSilent(21, now))
        BitweatherWidgetProvider().onDeleted(context, intArrayOf(21))
        assertTrue("deleted id is forgotten", state.shouldBeSilent(21, now))

        state.markSeenIfAbsent(31, now)
        state.markPlaced(31)
        BitweatherWidgetProvider().onRestored(context, intArrayOf(31), intArrayOf(32))
        assertFalse("restored id keeps placed state", state.shouldBeSilent(32, now))
        assertTrue("old id is removed by restore", state.shouldBeSilent(31, now))

        state.markSeenIfAbsent(41, now)
        BitweatherWidgetProvider().onRestored(context, intArrayOf(41), intArrayOf(42))
        assertTrue("restored recent unseen call stays silent", state.shouldBeSilent(42, now + 1_000L))

        state.markSeenIfAbsent(5, now - 1_000L)
        state.markPlaced(5)
        state.markSeenIfAbsent(6, now - 2_000L)
        state.markPlaced(6)
        BitweatherWidgetProvider().onRestored(context, intArrayOf(5, 6), intArrayOf(6, 7))
        assertFalse("overlapping restore keeps new id 6", state.shouldBeSilent(6, now))
        assertFalse("overlapping restore maps 6 to 7", state.shouldBeSilent(7, now))
        assertTrue("old id 5 is removed", state.shouldBeSilent(5, now))
    }

    @Test
    fun `invalid and foreign ids never crash`() {
        for (id in listOf(AppWidgetManager.INVALID_APPWIDGET_ID, 0, -7)) {
            val controller = configure(id)
            assertEquals(Activity.RESULT_OK, Shadows.shadowOf(controller.get()).resultCode)
            assertTrue(controller.get().isFinishing)
            assertTrue(drainStarted().isEmpty())
            controller.pause().stop().destroy()
        }
        val foreign = configure(987654)
        assertTrue("fresh foreign id stays silent without crash", drainStarted().isEmpty())
        foreign.pause().stop().destroy()
        WidgetPinReceiver().onReceive(context, Intent())
        BitweatherWidgetProvider().onDeleted(context, intArrayOf(0, -1, 987654))
    }
}
