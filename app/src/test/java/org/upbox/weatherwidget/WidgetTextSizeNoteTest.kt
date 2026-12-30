// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppWidgetManager
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.WidgetTextSize

/**
 * The Large note follows the placed widgets when there are any, and only falls
 * back to the preview when no widget is placed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w411dp-h891dp-440dpi")
class WidgetTextSizeNoteTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager get() = AppWidgetManager.getInstance(context)

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        ShadowAppWidgetManager.reset()
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        SharedPrefsWeatherSettings(context).widgetTextSize = WidgetTextSize.LARGE
    }

    private fun providerInfo() = AppWidgetProviderInfo().apply {
        provider = ComponentName(context, BitweatherWidgetProvider::class.java)
    }

    private fun bind(id: Int, widthDp: Int, heightDp: Int) {
        val shadow = Shadows.shadowOf(manager) as ShadowAppWidgetManager
        shadow.addBoundWidget(id, providerInfo())
        manager.updateAppWidgetOptions(
            id,
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            },
        )
    }

    private fun showNote(): Int {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java)
            .create().start()
        val activity = controller.get()
        val previewPanel = activity.findViewById<View>(R.id.config_preview_panel)
        previewPanel.layoutParams = previewPanel.layoutParams.apply {
            width = 180
            height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        controller.resume().visible()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, width, height)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val deadline = System.currentTimeMillis() + 10_000L
        while (activity.previewController.completedVersion < 1 && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val visibility = activity.findViewById<TextView>(R.id.widget_text_size_note).visibility
        controller.pause().stop().destroy()
        return visibility
    }

    private fun resetWidgets() {
        ShadowAppWidgetManager.reset()
    }

    @Test
    fun `note uses preview without placed widgets`() {
        val visibility = showNote()
        assertEquals("none placed: tiny preview counts", View.VISIBLE, visibility)
    }

    @Test
    fun `one placed widget that grows hides the preview note`() {
        resetWidgets()
        bind(1, 700, 300)
        assertEquals(View.GONE, showNote())
    }

    @Test
    fun `one placed widget that cannot grow shows the note`() {
        resetWidgets()
        bind(1, 66, 33)
        assertEquals(View.VISIBLE, showNote())
    }

    @Test
    fun `one growing and one non-growing placed widget hide the note`() {
        resetWidgets()
        bind(1, 700, 300)
        bind(2, 66, 33)
        assertEquals(View.GONE, showNote())
    }
}
