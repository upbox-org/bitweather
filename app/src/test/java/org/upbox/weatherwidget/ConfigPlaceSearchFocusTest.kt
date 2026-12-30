// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import java.io.File

@Implements(InputMethodManager::class)
class CountingInputMethodManagerShadow : ShadowInputMethodManager() {
    companion object {
        var showCount = 0
        var lastView: View? = null

        fun reset() {
            showCount = 0
            lastView = null
        }
    }

    @Implementation
    override fun showSoftInput(view: View, flags: Int): Boolean {
        showCount++
        lastView = view
        return true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [CountingInputMethodManagerShadow::class])
class ConfigPlaceSearchFocusTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "iconpacks").deleteRecursively()
        FileWeatherCache.forContext(context).let { cache ->
            // No cached weather is needed for the focus path.
        }
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.BREEZY_ONLY
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
        }
        CountingInputMethodManagerShadow.reset()
    }

    private fun intent(focusPlaceSearch: Boolean): Intent =
        Intent(context, ConfigActivity::class.java).apply {
            if (focusPlaceSearch) putExtra(ConfigActivity.EXTRA_FOCUS_PLACE_SEARCH, true)
        }

    private fun build(focusPlaceSearch: Boolean) =
        Robolectric.buildActivity(ConfigActivity::class.java, intent(focusPlaceSearch))
            .create().start().postCreate(null).resume().visible()

    @Test
    fun `with the extra the keyboard is requested once after window focus`() {
        val controller = build(focusPlaceSearch = true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val input = activity.findViewById<EditText>(R.id.place_search_input)

        assertEquals("no keyboard before window focus", 0, CountingInputMethodManagerShadow.showCount)
        assertFalse("search field is not focused before window focus", input.hasFocus())

        controller.windowFocusChanged(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("one keyboard request after window focus", 1, CountingInputMethodManagerShadow.showCount)
        assertTrue("search field focused after window focus", input.hasFocus())

        controller.windowFocusChanged(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        controller.windowFocusChanged(false)
        controller.windowFocusChanged(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("one keyboard request only", 1, CountingInputMethodManagerShadow.showCount)
        controller.pause().stop().destroy()
    }

    @Test
    fun `without the extra the keyboard is never requested`() {
        val controller = build(focusPlaceSearch = false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        controller.windowFocusChanged(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, CountingInputMethodManagerShadow.showCount)
        controller.pause().stop().destroy()
    }

    @Test
    fun `after recreate the keyboard is not requested again`() {
        val controller = build(focusPlaceSearch = true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val first = controller.get()
        controller.windowFocusChanged(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, CountingInputMethodManagerShadow.showCount)

        controller.recreate()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val recreated = controller.get()
        assertNotSame(first, recreated)
        controller.windowFocusChanged(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("no new request after recreate", 1, CountingInputMethodManagerShadow.showCount)
        controller.pause().stop().destroy()
    }
}
