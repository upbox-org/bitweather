// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.debug

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.ConfigActivity
import org.upbox.weatherwidget.R
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FixtureAlignTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.OPEN_METEO_ONLY
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
        }
        DebugActivityHolder.register(context as Application)
    }

    private fun align(name: String): Pair<Int, String?> {
        val intent = Intent(context, FixtureReceiver::class.java).apply {
            action = FixtureReceiver.ACTION_FIXTURE
            putExtra(FixtureReceiver.EXTRA_REDRAW, true)
            putExtra(FixtureReceiver.EXTRA_ALIGN, name)
        }
        var result: Pair<Int, String?>? = null
        val done = CountDownLatch(1)
        val resultReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                result = resultCode to resultData
                done.countDown()
            }
        }
        context.sendOrderedBroadcast(intent, null, resultReceiver, null, 0, null, null)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("ordered broadcast result missing", done.await(2, TimeUnit.SECONDS))
        return assertNotNull(result).let { result!! }
    }

    @Test
    fun `align returns same scrollY from two scroll positions and rejects unknown view`() {
        val activity = Robolectric.buildActivity(ConfigActivity::class.java).setup().get()
        val metrics = activity.resources.displayMetrics
        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val scroll = activity.findViewById<ScrollView>(R.id.config_scroll)
        assertNotNull(scroll)
        val content = scroll.getChildAt(0) as ViewGroup
        val target = activity.findViewById<View>(R.id.font_press_start_2p)
        assertNotNull(target)
        val maxScroll = max(
            0,
            content.height - (scroll.height - scroll.paddingTop - scroll.paddingBottom),
        )
        assertTrue("settings page must be scrollable", maxScroll > 0)
        val rect = Rect(0, 0, target.width, target.height)
        content.offsetDescendantRectToMyCoords(target, rect)
        val viewTopInContent = rect.top
        assertTrue(
            "target must be in the middle of the page, top=$viewTopInContent max=$maxScroll",
            viewTopInContent > 0 && viewTopInContent < maxScroll,
        )

        val middle = maxScroll / 2
        assertTrue("middle must differ from page ends", middle > 0 && middle < maxScroll)
        scroll.scrollTo(0, middle)
        assertEquals(middle, scroll.scrollY)
        val first = align("font_press_start_2p")
        assertEquals("align failed: ${first.second}", 0, first.first)
        assertEquals("scrollY=$viewTopInContent", first.second)
        assertEquals(viewTopInContent, scroll.scrollY)
        val second = align("font_press_start_2p")
        assertEquals("align failed: ${second.second}", 0, second.first)
        assertEquals("scrollY=$viewTopInContent", second.second)

        scroll.scrollTo(0, maxScroll)
        assertEquals(maxScroll, scroll.scrollY)
        val fromEnd = align("font_press_start_2p")
        assertEquals("align failed: ${fromEnd.second}", 0, fromEnd.first)
        assertEquals("scrollY=$viewTopInContent", fromEnd.second)
        assertEquals(viewTopInContent, scroll.scrollY)

        val unknown = align("no_such_view_for_bildvergleich")
        assertNotEquals(0, unknown.first)
        assertTrue(
            "unknown view answer was: ${unknown.second}",
            unknown.second.orEmpty().contains("unknown view"),
        )
    }
}
