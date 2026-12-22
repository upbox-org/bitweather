// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityTest {

    @Test
    fun `main screen builds its status from BuildConfig version without the feature list`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val status = controller.get().findViewById<TextView>(R.id.main_status).text.toString()
        assertEquals("Version ${BuildConfig.VERSION_NAME}", status)
        assertEquals("Version 0.8.2", status)
        assertFalse(status.contains("rows"))
        assertFalse(status.contains("forecast days"))
        assertFalse(status.contains("tap targets"))
        assertFalse(status.contains("0.8.0"))
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `main screen version status is localized without the feature list`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val status = controller.get().findViewById<TextView>(R.id.main_status).text.toString()
        assertEquals("Version ${BuildConfig.VERSION_NAME}", status)
        assertFalse(status.contains("Zeilen"))
        assertFalse(status.contains("0.8.0"))
        controller.pause().stop().destroy()
    }
}
