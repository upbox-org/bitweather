// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager
import org.upbox.weatherwidget.data.BreezyForecastResolver
import org.upbox.weatherwidget.data.BreezyParser
import org.upbox.weatherwidget.data.Gzip
import org.upbox.weatherwidget.data.Place
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BreezyForecastTapTest {

    private val context = RuntimeEnvironment.getApplication()
    private val packageManager get() = context.packageManager
    private val standard = "org.breezyweather"
    private val permission = "org.breezyweather.READ_PROVIDER"
    private val zone = ZoneId.of("Europe/Berlin")
    private val fixedNow = Instant.parse("2026-12-21T09:26:00Z").toEpochMilli()

    @Before
    fun setUp() {
        FakeBreezyProvider.reset()
        Robolectric.setupContentProvider(
            FakeBreezyProvider::class.java,
            "org.breezyweather.provider.weather",
        )
        Shadows.shadowOf(context as Application).grantPermissions(permission)
        installBreezy(standard)
    }

    private fun installBreezy(packageName: String) {
        val info = PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                enabled = true
            }
        }
        (Shadows.shadowOf(packageManager) as ShadowPackageManager).installPackage(info)
    }

    private fun localMidnight(date: String, zoneId: ZoneId = zone): Long =
        LocalDate.parse(date).atStartOfDay(zoneId).toInstant().toEpochMilli()

    private fun weatherJson(dates: List<Long?>, withTemperature: List<Boolean> = emptyList()): String {
        val daily = dates.mapIndexed { index, millis ->
            val date = if (millis == null) "null" else millis.toString()
            val hasTemp = withTemperature.getOrElse(index) { true }
            if (hasTemp) {
                """{"date":$date,"day":{"weatherCode":"cloudy","temperature":{"temperature":{"value":5.0,"unit":"c"}}},"night":{"weatherCode":"cloudy","temperature":{"temperature":{"value":0.0,"unit":"c"}}}}"""
            } else {
                """{"date":$date}"""
            }
        }.joinToString(",")
        return """
            {
              "refreshTime": $fixedNow,
              "current": {"weatherCode":"cloudy","temperature":{"temperature":{"value":4.0,"unit":"c"}}},
              "daily": [$daily],
              "hourly": []
            }
        """.trimIndent()
    }

    private fun localDate(millis: Long?, zoneId: ZoneId = zone): LocalDate? =
        millis?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }

    /** Models Breezy DetailsViewModel.initialIndex: -1 uses weather.todayIndex ?: 0. */
    private fun dateBehindBreezyIndex(
        index: Int,
        rawDates: List<Long?>,
        zoneId: ZoneId = zone,
        nowMillis: Long = fixedNow,
    ): LocalDate? {
        val chosen = if (index == -1 || index >= rawDates.size) {
            rawDates.indexOfFirst { millis ->
                millis != null && millis > nowMillis - 24L * 60L * 60L * 1000L
            }.let { if (it == -1) 0 else it }
        } else {
            index
        }
        return localDate(rawDates.getOrNull(chosen), zoneId)
    }

    private fun assertResolutionDate(
        targetDate: String,
        rawDates: List<Long?>,
        expectedIndex: Int,
        expectedDate: String,
        zoneId: ZoneId = zone,
        timeoutMillis: Long = BreezyForecastResolver.TIMEOUT_MILLIS,
    ): org.upbox.weatherwidget.data.BreezyForecastResolution? {
        FakeBreezyProvider.weatherJson = weatherJson(rawDates)
        val resolution = BreezyForecastResolver.resolve(context, targetDate, timeoutMillis)
        assertEquals(expectedIndex, resolution?.dailyIndex)
        assertEquals(
            "date behind index $expectedIndex for $targetDate",
            LocalDate.parse(expectedDate),
            dateBehindBreezyIndex(resolution!!.dailyIndex, rawDates, zoneId),
        )
        return resolution
    }

    @Test
    fun `list starting yesterday maps today to index one`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        assertResolutionDate("2026-12-21", dates, expectedIndex = 1, expectedDate = "2026-12-21")
    }

    @Test
    fun `list starting today maps today to index zero`() {
        val dates = listOf("2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25", "2026-12-26")
            .map { localMidnight(it) }
        assertResolutionDate("2026-12-21", dates, expectedIndex = 0, expectedDate = "2026-12-21")
    }

    @Test
    fun `list starting two days ago maps today to index two`() {
        val dates = listOf("2026-12-19", "2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24")
            .map { localMidnight(it) }
        assertResolutionDate("2026-12-21", dates, expectedIndex = 2, expectedDate = "2026-12-21")
    }

    @Test
    fun `entry without temperature before target keeps its raw index`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        FakeBreezyProvider.weatherJson = weatherJson(dates, withTemperature = listOf(false) + List(5) { true })
        val resolution = BreezyForecastResolver.resolve(context, "2026-12-21")
        assertEquals(1, resolution?.dailyIndex)
        assertEquals(
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(resolution!!.dailyIndex, dates),
        )
        val parsed = BreezyParser.parse(
            FakeBreezyProvider.weatherJson,
            Place("Berlin", 52.52, 13.41),
            "Europe/Berlin",
            fixedNow,
        )
        // BreezyParser drops the temperature-less entry; its list is shorter
        // and starts at the target date, so it must not be used for indexing.
        assertEquals("2026-12-21", parsed.daily.first().date)
        assertEquals(5, parsed.daily.size)
    }

    @Test
    fun `missing target date sends minus one which opens today`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        FakeBreezyProvider.weatherJson = weatherJson(dates)
        val resolution = BreezyForecastResolver.resolve(context, "2026-12-27")
        assertEquals(-1, resolution?.dailyIndex)
        assertEquals(
            "Breezy maps -1 to its today index",
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(resolution!!.dailyIndex, dates),
        )
    }

    @Test
    fun `permission denied sends minus one and does not query the provider`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        FakeBreezyProvider.weatherJson = weatherJson(dates)
        Shadows.shadowOf(context as Application).denyPermissions(permission)
        val resolution = BreezyForecastResolver.resolve(context, "2026-12-21")
        assertEquals(-1, resolution?.dailyIndex)
        assertEquals(standard, resolution?.variant?.packageName)
        assertEquals(0, FakeBreezyProvider.queriedLocations)
        assertEquals(
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(resolution!!.dailyIndex, dates),
        )
    }

    @Test
    fun `time zone boundary uses the location timezone`() {
        // Both epochs are on the previous UTC date but on 20/21 December in Berlin.
        val dates = listOf(
            Instant.parse("2026-12-19T23:30:00Z").toEpochMilli(),
            Instant.parse("2026-12-20T23:30:00Z").toEpochMilli(),
            Instant.parse("2026-12-21T23:30:00Z").toEpochMilli(),
        )
        FakeBreezyProvider.weatherJson = weatherJson(dates)
        val resolution = BreezyForecastResolver.resolve(context, "2026-12-21")
        assertEquals(1, resolution?.dailyIndex)
        assertEquals(
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(resolution!!.dailyIndex, dates),
        )
    }

    @Test
    fun `slow provider over one second sends minus one`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        FakeBreezyProvider.weatherJson = weatherJson(dates)
        FakeBreezyProvider.weatherDelayMs = 1500L
        val start = System.currentTimeMillis()
        val resolution = BreezyForecastResolver.resolve(context, "2026-12-21")
        val elapsed = System.currentTimeMillis() - start
        assertEquals(-1, resolution?.dailyIndex)
        assertTrue("resolver waited $elapsed ms beyond its one second limit", elapsed < 1400L)
        assertEquals(
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(resolution!!.dailyIndex, dates),
        )
    }

    @Test
    fun `unreadable provider sends minus one`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        FakeBreezyProvider.weatherJson = weatherJson(dates)
        FakeBreezyProvider.weatherCursorNull = true
        val resolution = BreezyForecastResolver.resolve(context, "2026-12-21")
        assertEquals(-1, resolution?.dailyIndex)
        assertEquals(
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(resolution!!.dailyIndex, dates),
        )
    }

    @Test
    fun `current position location row is selected like BreezySource`() {
        val utcDates = listOf("2026-12-20").map { localMidnight(it, ZoneId.of("UTC")) }
        val berlinDates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24")
            .map { localMidnight(it) }
        FakeBreezyProvider.locations = listOf(
            FakeBreezyProvider.FakeLocation("first", 0.0, 0.0, false, "UTC"),
            FakeBreezyProvider.FakeLocation("current", 52.52, 13.41, true, "Europe/Berlin"),
        )
        FakeBreezyProvider.weatherJson = weatherJson(berlinDates)
        val resolution = BreezyForecastResolver.resolve(context, "2026-12-21")
        assertEquals(1, resolution?.dailyIndex)
        assertEquals("id=current", FakeBreezyProvider.queriedWeatherSelections.last())
        assertEquals(
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(resolution!!.dailyIndex, berlinDates),
        )
        assertEquals(LocalDate.parse("2026-12-20"), localDate(utcDates.single(), ZoneId.of("UTC")))
    }

    @Test
    fun `tap activity sends the resolved date index to Breezy without UI`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        FakeBreezyProvider.weatherJson = weatherJson(dates)
        val intent = Intent(context, BreezyForecastTapActivity::class.java).apply {
            putExtra(WidgetTapIntents.EXTRA_COLUMN, 1)
            putExtra(WidgetTapIntents.EXTRA_DATE, "2026-12-21")
        }
        val controller = Robolectric.buildActivity(BreezyForecastTapActivity::class.java, intent).setup()
        val activity = controller.get()
        assertTrue(activity.isFinishing)
        val started = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals("org.breezyweather.ACTION_SHOW_DAILY_FORECAST", started.action)
        assertEquals(standard, started.`package`)
        assertEquals(1, started.getIntExtra("DAILY_INDEX", -99))
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        assertEquals(
            LocalDate.parse("2026-12-21"),
            localDate(dates[started.getIntExtra("DAILY_INDEX", -99)]),
        )
    }

    @Test
    fun `tap activity sends minus one when the date is absent`() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")
            .map { localMidnight(it) }
        FakeBreezyProvider.weatherJson = weatherJson(dates)
        val intent = Intent(context, BreezyForecastTapActivity::class.java).apply {
            putExtra(WidgetTapIntents.EXTRA_COLUMN, 0)
            putExtra(WidgetTapIntents.EXTRA_DATE, "2026-12-27")
        }
        val controller = Robolectric.buildActivity(BreezyForecastTapActivity::class.java, intent).setup()
        val started = Shadows.shadowOf(controller.get()).nextStartedActivity
        assertEquals("org.breezyweather.ACTION_SHOW_DAILY_FORECAST", started.action)
        assertEquals(-1, started.getIntExtra("DAILY_INDEX", -99))
        assertEquals(
            LocalDate.parse("2026-12-21"),
            dateBehindBreezyIndex(started.getIntExtra("DAILY_INDEX", -99), dates),
        )
    }

    @Test
    fun `tap activity is non-exported`() {
        val info = packageManager.getActivityInfo(
            ComponentName(context, BreezyForecastTapActivity::class.java),
            0,
        )
        assertFalse(info.exported)
    }
}

class FakeBreezyProvider : ContentProvider() {
    data class FakeLocation(
        val id: String,
        val lat: Double,
        val lon: Double,
        val isCurrent: Boolean,
        val timeZone: String,
    )

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        return when (uri.path?.removePrefix("/")) {
            "version" -> MatrixCursor(arrayOf("major", "minor")).apply {
                addRow(arrayOf(versionMajor, 2))
            }
            "locations" -> {
                queriedLocations++
                MatrixCursor(
                    arrayOf(
                        "id", "latitude", "longitude", "is_current_position", "timezone",
                        "custom_name", "city", "district", "admin1", "admin2", "admin3",
                        "admin4", "country",
                    ),
                ).apply {
                    locations.forEach { location ->
                        addRow(
                            arrayOf<Any?>(
                                location.id, location.lat, location.lon,
                                if (location.isCurrent) 1 else 0, location.timeZone,
                                null, location.id, null, null, null, null, null, null,
                            ),
                        )
                    }
                }
            }
            "weather" -> {
                queriedWeatherSelections.add(selection)
                if (weatherCursorNull) return null
                if (weatherDelayMs > 0) Thread.sleep(weatherDelayMs)
                if (weatherRowNull) return MatrixCursor(arrayOf("weather"))
                MatrixCursor(arrayOf("weather")).apply {
                    addRow(arrayOf<Any>(Gzip.compress(weatherJson)))
                }
            }
            else -> null
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        var versionMajor = 0
        var locations = listOf(FakeLocation("loc", 52.52, 13.41, true, "Europe/Berlin"))
        var weatherJson = "{}"
        var weatherDelayMs = 0L
        var weatherCursorNull = false
        var weatherRowNull = false
        var queriedLocations = 0
        val queriedWeatherSelections = mutableListOf<String?>()

        fun reset() {
            versionMajor = 0
            locations = listOf(FakeLocation("loc", 52.52, 13.41, true, "Europe/Berlin"))
            weatherJson = "{}"
            weatherDelayMs = 0L
            weatherCursorNull = false
            weatherRowNull = false
            queriedLocations = 0
            queriedWeatherSelections.clear()
        }
    }
}
