// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsMigrationTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun legacyPrefs() = context.getSharedPreferences(
        SharedPrefsWeatherSettings.PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    @Test
    fun `legacy manual coordinates are migrated once with coordinate display name`() {
        legacyPrefs().edit()
            .putString("manual_lat", "48.1372")
            .putString("manual_lon", "11.5756")
            .commit()

        val settings = SharedPrefsWeatherSettings(context)
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)
        assertEquals("48.14, 11.58", settings.manualName)
        assertNull(settings.manualAdminArea)
        assertNull(settings.manualCountry)
        assertEquals("48.14, 11.58", settings.manualPlace().name)

        settings.manualName = "München"
        val reloaded = SharedPrefsWeatherSettings(context)
        assertEquals("München", reloaded.manualName)
        assertEquals(48.1372, reloaded.manualLat, 0.0001)
        assertEquals(11.5756, reloaded.manualLon, 0.0001)
    }

    @Test
    fun `fresh install defaults to Berlin with a human readable name`() {
        val settings = SharedPrefsWeatherSettings(context)
        assertEquals(SharedPrefsWeatherSettings.DEFAULT_LAT, settings.manualLat, 0.0001)
        assertEquals(SharedPrefsWeatherSettings.DEFAULT_LON, settings.manualLon, 0.0001)
        assertEquals("Berlin", settings.manualName)
        assertEquals("State of Berlin", settings.manualAdminArea)
        assertEquals("Germany", settings.manualCountry)
        assertEquals("Berlin", settings.manualPlace().name)
    }

    @Test
    fun `legacy default coordinates migrate to Berlin`() {
        legacyPrefs().edit()
            .putString("manual_lat", "52.52")
            .putString("manual_lon", "13.41")
            .commit()

        val settings = SharedPrefsWeatherSettings(context)
        assertEquals("Berlin", settings.manualName)
        assertEquals("Germany", settings.manualCountry)
    }
    @Test
    fun `new installs default to outline and every stored outline choice is preserved`() {
        legacyPrefs().edit().clear().commit()
        val fresh = SharedPrefsWeatherSettings(context)
        assertEquals(OutlineMode.OUTLINE, fresh.widgetOutlineMode)
        assertEquals(OutlineMode.OUTLINE, SharedPrefsWeatherSettings(context).widgetDisplaySettings().outlineMode)

        // Stored choices from any previous version survive the new default.
        for (stored in listOf(OutlineMode.OFF, OutlineMode.SHADOW, OutlineMode.OUTLINE)) {
            legacyPrefs().edit().clear().putString("widget_outline", stored.key).commit()
            val migrated = SharedPrefsWeatherSettings(context)
            assertEquals("stored ${stored.key}", stored, migrated.widgetOutlineMode)
            assertEquals("display ${stored.key}", stored, migrated.widgetDisplaySettings().outlineMode)
        }
        legacyPrefs().edit().clear().commit()
    }

}
