// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.provider.Settings
import java.time.OffsetDateTime
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WeatherStatusTest {

    private lateinit var previousTimeZone: TimeZone
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private val updatedAt: Long =
        OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()

    private fun snapshot(source: WeatherSource = WeatherSource.BREEZY) = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41),
        current = Current(tempC = 8.0, condition = Condition.CLOUDY, isDay = false),
        daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.CLOUDY)),
        updatedAt = updatedAt,
        source = source,
    )

    @Before
    fun setUp() {
        previousTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousTimeZone)
    }

    @Test
    fun `status line names place time and source in every state`() {
        assertEquals(
            "Berlin, updated at 21:02, from Breezy Weather",
            WeatherStatus.statusLine(context, snapshot(WeatherSource.BREEZY)),
        )
        assertEquals(
            "Berlin, updated at 21:02, from Open-Meteo",
            WeatherStatus.statusLine(context, snapshot(WeatherSource.OPEN_METEO)),
        )
        assertEquals("No weather yet", WeatherStatus.statusLine(context, null))
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
        assertEquals(
            "Berlin, updated at 9:02 PM, from Breezy Weather",
            WeatherStatus.statusLine(context, snapshot()),
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun `German status line is plain and localized`() {
        assertEquals(
            "Berlin, aktualisiert um 21:02, von Breezy Weather",
            WeatherStatus.statusLine(context, snapshot()),
        )
        assertEquals(
            "Berlin, aktualisiert um 21:02, von Open-Meteo",
            WeatherStatus.statusLine(context, snapshot(WeatherSource.OPEN_METEO)),
        )
        assertEquals("Noch keine Wetterdaten", WeatherStatus.statusLine(context, null))
        assertEquals("Keine Internetverbindung.", WeatherStatus.failureSentence(context, "OPEN_METEO: Open-Meteo network error: x"))
    }

    @Test
    fun `failure line turns each technical error into one short sentence`() {
        val cases = listOf(
            "OPEN_METEO: Open-Meteo network error: Unable to resolve host" to "No internet connection.",
            "OPEN_METEO: HttpException: Open-Meteo returned HTTP 503" to "The weather service did not answer.",
            "OPEN_METEO: ParseException: Could not parse Open-Meteo JSON" to "The weather service sent invalid data.",
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found" to "Breezy Weather is not installed.",
            "BREEZY: PermissionMissingException: Breezy permission org.breezyweather.READ_PROVIDER is not granted" to "Access to Breezy Weather is not allowed.",
            "BREEZY: BreezyDataSharingDisabledException: Breezy Weather data sharing is disabled" to "Data sharing is turned off in Breezy Weather.",
            "BREEZY: BreezyIncompatibleException: Breezy provider version 1.0 is not compatible" to "This version of Breezy Weather is not supported.",
            "BREEZY: Breezy Weather has not located this place yet" to "Breezy Weather has not found your location yet. Open Breezy Weather once.",
            "BREEZY: Breezy Weather has no weather for this place yet" to "Breezy Weather has no weather for this place yet. Open Breezy Weather once.",
            "BREEZY: EmptyDataException: Failed to read Breezy Weather data" to "Could not read Breezy Weather.",
            "something else" to "Refresh failed.",
        )
        for ((error, sentence) in cases) {
            assertEquals(error, sentence, WeatherStatus.failureSentence(context, error))
        }
        assertNull(WeatherStatus.failureSentence(context, null))
        assertNull(WeatherStatus.failureSentence(context, "  "))
        assertNull(WeatherStatus.failureReason(null))
    }

    @Test
    fun `source labels come from the shared strings`() {
        assertEquals("Breezy Weather", WeatherStatus.sourceLabel(context, WeatherSource.BREEZY))
        assertEquals("Open-Meteo", WeatherStatus.sourceLabel(context, WeatherSource.OPEN_METEO))
    }
    @Test
    fun `automatic mode ignores Breezy errors while Breezy is not connected`() {
        assertEquals(
            null,
            WeatherStatus.effectiveError(
                SourceMode.AUTO,
                "BREEZY: ProviderAbsentException: No Breezy Weather installation found",
                false,
            ),
        )
        assertEquals(
            "OPEN_METEO: HttpException: Open-Meteo returned HTTP 500",
            WeatherStatus.effectiveError(
                SourceMode.AUTO,
                "BREEZY: ProviderAbsentException: No Breezy Weather installation found | " +
                    "OPEN_METEO: HttpException: Open-Meteo returned HTTP 500",
                false,
            ),
        )
        assertEquals(
            null,
            WeatherStatus.effectiveError(SourceMode.AUTO, null, false),
        )
        assertEquals(
            null,
            WeatherStatus.effectiveError(SourceMode.AUTO, "  ", false),
        )
    }

    @Test
    fun `Breezy errors stay when Breezy is connected or Breezy only is selected`() {
        val sharing = "BREEZY: BreezyDataSharingDisabledException: Breezy Weather data sharing is disabled"
        assertEquals(
            sharing,
            WeatherStatus.effectiveError(SourceMode.AUTO, sharing, true),
        )
        assertEquals(
            sharing,
            WeatherStatus.effectiveError(SourceMode.BREEZY_ONLY, sharing, false),
        )
        val openMeteo = "OPEN_METEO: HttpException: Open-Meteo returned HTTP 500"
        assertEquals(
            openMeteo,
            WeatherStatus.effectiveError(SourceMode.OPEN_METEO_ONLY, openMeteo, false),
        )
    }

}
