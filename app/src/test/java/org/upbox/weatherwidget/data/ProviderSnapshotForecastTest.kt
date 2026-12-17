// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.app.Application
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProviderSnapshotForecastTest {

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var provider: WeatherDataProvider

    @Before
    fun setUp() {
        provider = Robolectric.setupContentProvider(
            WeatherDataProvider::class.java,
            WeatherDataContract.AUTHORITY,
        )
        Shadows.shadowOf(context as Application)
            .grantPermissions(WeatherDataContract.PERMISSION_READ_WEATHER)
    }

    private fun snapshot(
        place: Place,
        dailyCount: Int = 8,
    ): WeatherSnapshot {
        val daily = (0 until dailyCount).map { i ->
            Daily(
                date = "2026-12-${(15 + i).toString().padStart(2, '0')}",
                maxC = 8.0 - i,
                minC = 1.0 + i,
                condition = Condition.CLOUDY,
            )
        }
        return WeatherSnapshot(
            place = place,
            current = Current(4.2, Condition.CLOUDY, false),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
        )
    }

    private fun queryJson(): Map<String, kotlinx.serialization.json.JsonElement> {
        val cursor = context.contentResolver.query(
            WeatherDataContract.SNAPSHOT_URI,
            null,
            null,
            null,
            null,
        )!!
        cursor.use {
            assertTrue(it.moveToFirst())
            return Json.parseToJsonElement(
                it.getString(it.getColumnIndexOrThrow("json")),
            ).jsonObject
        }
    }

    @Test
    fun `snapshot place is never Manual and falls back to formatted coordinates`() {
        FileWeatherCache.forContext(context).write(snapshot(Place("Manual", 52.52, 13.41)))
        assertEquals("52.52, 13.41", queryJson().getValue("place").jsonPrimitive.content)

        FileWeatherCache.forContext(context).write(snapshot(Place("", 48.1372, 11.5756)))
        assertEquals("48.14, 11.58", queryJson().getValue("place").jsonPrimitive.content)

        FileWeatherCache.forContext(context).write(snapshot(Place("Berlin", 52.52, 13.41)))
        assertEquals("Berlin", queryJson().getValue("place").jsonPrimitive.content)
    }

    @Test
    fun `provider sanitizes legacy Breezy Weather place name`() {
        FileWeatherCache.forContext(context).write(
            snapshot(Place("Breezy Weather", 52.46438980102539, 13.591229438781738)),
        )
        assertEquals("52.46, 13.59", queryJson().getValue("place").jsonPrimitive.content)
    }

    @Test
    fun `provider passes all eight cached forecast days through`() {
        FileWeatherCache.forContext(context).write(snapshot(Place("Berlin", 52.52, 13.41), 8))
        val daily = queryJson().getValue("daily").jsonArray
        assertEquals(8, daily.size)
        assertEquals("2026-12-15", daily.first().jsonObject.getValue("date").jsonPrimitive.content)
        assertEquals("2026-12-22", daily.last().jsonObject.getValue("date").jsonPrimitive.content)
    }
}
