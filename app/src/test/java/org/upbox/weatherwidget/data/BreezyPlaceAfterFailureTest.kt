// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.FakeBreezyProvider
import org.upbox.weatherwidget.WeatherStatus

/** Breezy is connected and knows the place, but its weather cannot be used. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BreezyPlaceAfterFailureTest {

    private val context: Application = RuntimeEnvironment.getApplication()
    private val settings = SharedPrefsWeatherSettings(context)
    private val asked = mutableListOf<Place?>()

    private val openMeteo = object : WeatherDataSource {
        override val source = WeatherSource.OPEN_METEO
        override fun fetch(place: Place?): WeatherSnapshot {
            asked += place
            return WeatherSnapshot(
                place = place!!,
                current = Current(1.0, Condition.CLOUDY, true),
                daily = emptyList(),
                updatedAt = 1L,
                source = WeatherSource.OPEN_METEO,
            )
        }
    }

    @Before
    fun setUp() {
        FakeBreezyProvider.reset()
        Robolectric.setupContentProvider(FakeBreezyProvider::class.java, "org.breezyweather.provider.weather")
        Shadows.shadowOf(context).grantPermissions("org.breezyweather.READ_PROVIDER")
        Shadows.shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                packageName = "org.breezyweather"
                applicationInfo = ApplicationInfo().apply {
                    packageName = "org.breezyweather"
                    enabled = true
                }
            },
        )
        FakeBreezyProvider.locations = listOf(
            FakeBreezyProvider.FakeLocation("CURRENT_POSITION", 48.21, 16.37, true, "Europe/Vienna"),
        )
    }

    @After
    fun tearDown() = FakeBreezyProvider.reset()

    private fun refresh() =
        WeatherRepository(BreezySource(context), openMeteo, FileWeatherCache.forContext(context), settings)
            .refresh()

    private fun days(count: Int): String {
        val daily = (0 until count).joinToString(",") {
            """{"date": ${1_797_807_600_000L + it * 86_400_000L}, "day": {"temperature": {"temperature": {"value": 1.0, "unit": "c"}}}}"""
        }
        return """{"current":{"temperature":{"temperature":{"value":1.0,"unit":"c"}}},"daily":[$daily]}"""
    }

    private fun assertAskedForVienna(name: String) {
        assertEquals(name, 48.21, asked.last()!!.lat, 0.0)
        assertEquals(name, 16.37, asked.last()!!.lon, 0.0)
        assertEquals(name, 48.21, settings.lastBreezyPlace!!.lat, 0.0)
    }

    @Test
    fun `Open-Meteo is asked for the place of Breezy when its weather cannot be used`() {
        val cases = listOf<Pair<String, () -> Unit>>(
            "too few days" to { FakeBreezyProvider.weatherJson = days(3) },
            "no weather yet" to { FakeBreezyProvider.weatherRowNull = true },
            "unreadable data" to { FakeBreezyProvider.weatherJson = "not json" },
        )
        for ((name, prepare) in cases) {
            settings.lastBreezyPlace = null
            FakeBreezyProvider.weatherRowNull = false
            prepare()
            refresh()
            assertAskedForVienna(name)
        }
    }

    @Test
    fun `failure before the place is known keeps the place as it was`() {
        FakeBreezyProvider.versionMajor = 1
        refresh()
        assertNull(settings.lastBreezyPlace)
        val before = Place("Graz", 47.07, 15.44)
        settings.lastBreezyPlace = before
        refresh()
        assertEquals(before, settings.lastBreezyPlace)
    }

    @Test
    fun `too few days are named as the reason`() {
        FakeBreezyProvider.weatherJson = days(3)
        refresh()
        assertEquals(
            "Breezy Weather has fewer than 5 forecast days for this place.",
            WeatherStatus.failureSentence(context, settings.lastError),
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun `too few days are named as the reason in German`() {
        FakeBreezyProvider.weatherJson = days(4)
        refresh()
        assertEquals(
            "Breezy Weather hat für diesen Ort weniger als 5 Vorhersagetage.",
            WeatherStatus.failureSentence(context, settings.lastError),
        )
    }

    @Test
    fun `five days are enough`() {
        FakeBreezyProvider.weatherJson = days(5)
        refresh()
        assertNull(settings.lastError)
        assertEquals(0, asked.size)
    }
}
