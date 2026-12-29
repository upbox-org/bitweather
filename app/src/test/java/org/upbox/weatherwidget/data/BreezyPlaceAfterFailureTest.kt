// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    /** Breezy sends the text null for a located place whose weather it has never loaded. */
    private fun sentenceWithoutWeather(mode: SourceMode): String? {
        settings.mode = mode
        FakeBreezyProvider.weatherJson = "null"
        refresh()
        return WeatherStatus.failureSentence(context, settings.lastError)
    }

    @Test
    fun `weather that Breezy has never loaded is named as the reason`() {
        val sentence = "Breezy Weather has no weather for this place yet. Open Breezy Weather once."
        assertEquals(sentence, sentenceWithoutWeather(SourceMode.BREEZY_ONLY))
        assertEquals(0, asked.size)
        assertEquals(sentence, sentenceWithoutWeather(SourceMode.AUTO))
        assertAskedForVienna("automatic")
    }

    @Test
    @Config(qualifiers = "de")
    fun `weather that Breezy has never loaded is named as the reason in German`() {
        assertEquals(
            "Breezy Weather hat für diesen Ort noch kein Wetter. Öffne Breezy Weather einmal.",
            sentenceWithoutWeather(SourceMode.BREEZY_ONLY),
        )
    }

    @Test
    fun `five days are enough`() {
        FakeBreezyProvider.weatherJson = days(5)
        refresh()
        assertNull(settings.lastError)
        assertEquals(0, asked.size)
    }

    // Breezy lists its current position at 0/0 with the weather "null" until it has found the phone.
    private fun notLocated(lat: Double? = 0.0, lon: Double? = 0.0, weather: String = "null") {
        FakeBreezyProvider.weatherJson = weather
        FakeBreezyProvider.locations = listOf(
            FakeBreezyProvider.FakeLocation("CURRENT_POSITION", lat, lon, true, "GMT"),
            FakeBreezyProvider.FakeLocation("vienna", 48.21, 16.37, false, "Europe/Vienna"),
        )
    }

    private fun chooseMunich() {
        settings.manualName = "Munich"
        settings.manualLat = 48.14
        settings.manualLon = 11.58
    }

    private fun assertNotLocatedIsNoPlace(name: String) {
        val berlin = Place("Berlin", 52.52, 13.41)
        settings.lastBreezyPlace = null
        refresh()
        assertEquals("$name, nothing chosen", "Berlin", asked.last()!!.name)
        assertNull("$name, nothing chosen", settings.lastBreezyPlace)

        chooseMunich()
        refresh()
        assertEquals("$name, city chosen", "Munich", asked.last()!!.name)
        assertNull("$name, city chosen", settings.lastBreezyPlace)

        settings.lastBreezyPlace = berlin
        refresh()
        assertEquals("$name, Berlin before", berlin, asked.last())
        assertEquals("$name, Berlin before", berlin, settings.lastBreezyPlace)
        assertNull("$name, Open-Meteo delivers, so there is nothing to say", settings.lastError)
    }

    @Test
    fun `Breezy that has not found the phone yet names no place`() {
        notLocated()
        assertNotLocatedIsNoPlace("no weather")
    }

    @Test
    fun `weather for zero zero is not taken either`() {
        notLocated(weather = days(5))
        assertNotLocatedIsNoPlace("with weather")
    }

    @Test
    fun `coordinates that are missing or impossible name no place`() {
        val cases = listOf(
            null to null, null to 13.41, 52.52 to null,
            Double.NaN to Double.NaN, Double.POSITIVE_INFINITY to 0.0, 91.0 to 13.41,
        )
        for ((lat, lon) in cases) {
            chooseMunich()
            settings.lastBreezyPlace = null
            notLocated(lat, lon, days(5))
            refresh()
            assertEquals("$lat $lon", "Munich", asked.lastOrNull()?.name)
            assertNull("$lat $lon", settings.lastBreezyPlace)
        }
    }

    @Test
    fun `stored zero zero counts as no place`() {
        chooseMunich()
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, 0).edit()
            .putString("last_breezy_place", """{"name":"0.00, 0.00","lat":0.0,"lon":0.0}""").commit()
        assertNull(settings.lastBreezyPlace)
        assertEquals("Munich", settings.placeForOpenMeteo().name)
    }

    @Test
    fun `places on the equator or the prime meridian are real`() {
        for ((lat, lon) in listOf(0.0 to 32.5, 51.48 to 0.0)) {
            notLocated(lat, lon, days(5))
            refresh()
            assertEquals("$lat $lon", lat, settings.lastBreezyPlace!!.lat, 0.0)
            assertEquals("$lat $lon", lon, settings.lastBreezyPlace!!.lon, 0.0)
        }
    }

    @Test
    fun `typed zero zero stays allowed`() {
        settings.manualLat = 0.0
        settings.manualLon = 0.0
        settings.mode = SourceMode.OPEN_METEO_ONLY
        refresh()
        assertEquals(0.0, asked.single()!!.lat, 0.0)
        assertEquals(0.0, asked.single()!!.lon, 0.0)
    }

    private fun sentenceWithBreezyOnly(): String? {
        settings.mode = SourceMode.BREEZY_ONLY
        notLocated(weather = days(5))
        val result = refresh()
        assertTrue("weather of the next place was taken", result is RefreshResult.Failure)
        return WeatherStatus.failureSentence(context, settings.lastError)
    }

    @Test
    fun `Breezy only says what to do and does not take the next place`() {
        assertEquals(
            "Breezy Weather has not found your location yet. Open Breezy Weather once.",
            sentenceWithBreezyOnly(),
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun `Breezy only says what to do in German`() {
        assertEquals(
            "Breezy Weather hat deinen Standort noch nicht gefunden. Öffne Breezy Weather einmal.",
            sentenceWithBreezyOnly(),
        )
    }
}
