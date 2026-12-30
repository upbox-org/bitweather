// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.ComponentName
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Returning to the settings screen must not reopen the keyboard just because
 * an EditText kept focus from the last visit. stateHidden hides the keyboard
 * when the user navigates forward to the activity; tapping a field still
 * shows it, and the adjust mode stays unspecified.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConfigActivityManifestTest {

    @Test
    fun `config activity hides the soft keyboard on forward navigation`() {
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, ConfigActivity::class.java),
            0,
        )
        val state = info.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE
        val adjust = info.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        assertEquals(
            "ConfigActivity must declare android:windowSoftInputMode=\"stateHidden\" " +
                "in app/src/main/AndroidManifest.xml so returning to it does not show the keyboard",
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN,
            state,
        )
        assertEquals(
            "stateHidden must leave the soft input adjust mode unspecified",
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED,
            adjust,
        )
    }
}
