// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowPackageManager
import org.robolectric.shadows.ShadowToast
import org.upbox.weatherwidget.data.BreezyForecastResolver
import org.upbox.weatherwidget.data.BreezyParser
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.Gzip
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        java.io.File(context.filesDir, FileWeatherCache.FILE_NAME).delete()
        FakeBreezyProvider.reset()
        Robolectric.setupContentProvider(
            FakeBreezyProvider::class.java,
            "org.breezyweather.provider.weather",
        )
        Shadows.shadowOf(context as Application).grantPermissions(permission)
        installBreezy(standard)
    }

    @After
    fun tearDown() = FakeBreezyProvider.reset()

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
    ): org.upbox.weatherwidget.data.BreezyForecastResolution? {
        FakeBreezyProvider.weatherJson = weatherJson(rawDates)
        val resolution = BreezyForecastResolver.resolve(context, targetDate)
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

    private val weekFromYesterday =
        listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25")

    private fun tap(date: String): ActivityController<BreezyForecastTapActivity> {
        val intent = Intent(context, BreezyForecastTapActivity::class.java)
            .putExtra(WidgetTapIntents.EXTRA_DATE, date)
        return Robolectric.buildActivity(BreezyForecastTapActivity::class.java, intent).setup()
    }

    private fun tapAction(
        action: WidgetTapAction,
        date: String? = null,
        column: Int = -1,
    ): ActivityController<BreezyForecastTapActivity> {
        val intent = Intent(context, BreezyForecastTapActivity::class.java)
            .putExtra(WidgetTapIntents.EXTRA_ACTION, action.name)
        if (column >= 0) intent.putExtra(WidgetTapIntents.EXTRA_COLUMN, column)
        if (date != null) intent.putExtra(WidgetTapIntents.EXTRA_DATE, date)
        return Robolectric.buildActivity(BreezyForecastTapActivity::class.java, intent).setup()
    }

    /** Breezy with a normal list whose weather query blocks until the returned latch opens. */
    private fun slowBreezy(): CountDownLatch {
        FakeBreezyProvider.weatherJson = weatherJson(weekFromYesterday.map { localMidnight(it) })
        return CountDownLatch(1).also { FakeBreezyProvider.weatherGate = it }
    }

    /**
     * Waits until the lookup thread hangs in the query of [slowBreezy]. The thread runs in real
     * time and decides on the way whether the opening toast is allowed, but [runMain] moves the
     * test clock at once: without this the toast could be due before the thread got that far.
     */
    private fun awaitBreezyAsked() =
        assertTrue("lookup asked Breezy", FakeBreezyProvider.weatherAsked.await(10, TimeUnit.SECONDS))

    private fun runMain(time: Duration = Duration.ZERO) =
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(time)

    /** Waits in real time for the lookup thread, then runs what it posted. */
    private fun awaitLookup() {
        Thread.getAllStackTraces().keys
            .filter { it.name == "breezy-forecast-index" }
            .forEach { it.join(10_000L) }
        runMain()
    }

    /** Oldest start by any activity of the app that was not looked at yet. */
    private fun nextStarted(): Intent? =
        Shadows.shadowOf(context as Application).nextStartedActivity

    @Test
    fun `tap opens Breezy on the tapped day`() {
        FakeBreezyProvider.weatherJson = weatherJson(weekFromYesterday.map { localMidnight(it) })
        val tap = tap("2026-12-21")
        awaitLookup()
        assertTrue(tap.get().isFinishing)
        val started = nextStarted()!!
        assertEquals("org.breezyweather.ACTION_SHOW_DAILY_FORECAST", started.action)
        assertEquals(standard, started.`package`)
        assertEquals(1, started.getIntExtra("DAILY_INDEX", -99))
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        assertNull("Breezy is opened once", nextStarted())
    }

    @Test
    fun `tap waits without blocking while Breezy starts and then opens the right day`() {
        val breezyStarted = slowBreezy()
        // Returning from here at all shows that the main thread does not wait.
        val tap = tap("2026-12-23")
        runMain(Duration.ofSeconds(9))
        assertNull(nextStarted())
        assertFalse(tap.get().isFinishing)
        breezyStarted.countDown()
        awaitLookup()
        assertEquals(3, nextStarted()!!.getIntExtra("DAILY_INDEX", -99))
        assertTrue(tap.get().isFinishing)
    }

    private val cityId = "52.520000&13.410000&openmeteo"
    private val city = FakeBreezyProvider.FakeLocation(cityId, 52.52, 13.41, false, "Europe/Berlin")
    private val here =
        FakeBreezyProvider.FakeLocation("CURRENT_POSITION", 3.0, 4.0, true, "Europe/Berlin")

    /** Lists that start on different days, so the same index means different days. */
    private fun twoPlaces(vararg order: FakeBreezyProvider.FakeLocation) {
        FakeBreezyProvider.locations = order.toList()
        FakeBreezyProvider.weatherJsonById = mapOf(
            cityId to weatherJson(weekFromYesterday.drop(1).map { localMidnight(it) }),
            here.id to weatherJson(weekFromYesterday.map { localMidnight(it) }),
        )
    }

    /** What Breezy opens: the place of the extra, or its first place if that is unknown. */
    private fun openedByBreezy(intent: Intent): Pair<String?, LocalDate?> {
        val asked = intent.getStringExtra("MAIN_ACTIVITY_LOCATION_FORMATTED_ID")
        val places = FakeBreezyProvider.locations
        val place = places.firstOrNull { it.id == asked } ?: places.first()
        val dates = BreezyForecastResolver.parseRawDailyDates(
            FakeBreezyProvider.weatherJsonById[place.id] ?: FakeBreezyProvider.weatherJson,
        )
        return place.id to dateBehindBreezyIndex(intent.getIntExtra("DAILY_INDEX", 0), dates)
    }

    private fun tapAndOpen(date: String): Intent {
        tap(date)
        awaitLookup()
        return nextStarted()!!
    }

    @Test
    fun `tap opens the current position when it is Breezy's second place`() {
        twoPlaces(city, here)
        val started = tapAndOpen("2026-12-23")
        assertEquals(here.id to LocalDate.parse("2026-12-23"), openedByBreezy(started))
    }

    @Test
    fun `tap opens the current position when it is Breezy's first place`() {
        twoPlaces(here, city)
        val started = tapAndOpen("2026-12-23")
        assertEquals(here.id to LocalDate.parse("2026-12-23"), openedByBreezy(started))
        assertEquals(here.id, started.getStringExtra("MAIN_ACTIVITY_LOCATION_FORMATTED_ID"))
    }

    @Test
    fun `tap opens the only place`() {
        twoPlaces(city)
        val started = tapAndOpen("2026-12-23")
        assertEquals(cityId to LocalDate.parse("2026-12-23"), openedByBreezy(started))
        assertEquals(cityId, started.getStringExtra("MAIN_ACTIVITY_LOCATION_FORMATTED_ID"))
    }

    @Test
    fun `entries without a date and empty entries keep their place in the list`() {
        // Breezy counts them too; leaving one out would open an earlier day.
        val undated = """{"day":{"weatherCode":"cloudy"}}"""
        val days = listOf("2026-12-21", "2026-12-22", "2026-12-23")
            .map { """{"date":${localMidnight(it)}}""" }
        for ((name, before) in listOf("no date" to listOf(undated), "empty" to listOf("null"), "both" to listOf("null", undated))) {
            val daily = before + days.first() + before + days.drop(1)
            FakeBreezyProvider.weatherJson = """{"daily":[${daily.joinToString(",")}]}"""
            tap("2026-12-23")
            awaitLookup()
            assertEquals(name, daily.lastIndex, nextStarted()!!.getIntExtra("DAILY_INDEX", -99))
        }
    }

    @Test
    fun `day missing in the list opens today of the same place`() {
        twoPlaces(city, here)
        val started = tapAndOpen("2026-12-29")
        assertEquals(-1, started.getIntExtra("DAILY_INDEX", -99))
        assertEquals(here.id to LocalDate.parse("2026-12-21"), openedByBreezy(started))
    }

    @Test
    fun `place without id or without days opens today and names no place`() {
        val week = weatherJson(weekFromYesterday.map { localMidnight(it) })
        val cases = listOf<Pair<String, () -> Unit>>(
            "id missing" to { FakeBreezyProvider.locations = listOf(here.copy(id = null)) },
            "id empty" to { FakeBreezyProvider.locations = listOf(here.copy(id = "")) },
            "no days" to {
                FakeBreezyProvider.locations = listOf(city, here)
                FakeBreezyProvider.weatherJsonById = mapOf(here.id to weatherJson(emptyList()))
            },
        )
        for ((name, prepare) in cases) {
            FakeBreezyProvider.weatherJson = week
            prepare()
            val started = tapAndOpen("2026-12-23")
            assertEquals(name, -1, started.getIntExtra("DAILY_INDEX", -99))
            assertFalse(name, started.hasExtra("MAIN_ACTIVITY_LOCATION_FORMATTED_ID"))
        }
    }

    private val launcherAction = Intent.ACTION_MAIN

    /** The widget shows weather for [lat], [lon] from [source]; Breezy has a start page. */
    private fun widgetShows(source: WeatherSource, lat: Double, lon: Double) {
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Somewhere", lat, lon),
                current = Current(1.0, Condition.CLOUDY, true),
                daily = emptyList(),
                updatedAt = fixedNow,
                source = source,
            ),
        )
        val main = ComponentName(standard, "org.breezyweather.ui.main.MainActivity")
        val packages = Shadows.shadowOf(packageManager) as ShadowPackageManager
        packages.addActivityIfNotPresent(main)
        packages.addIntentFilterForActivity(
            main,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }

    private fun assertStartPage(name: String, started: Intent) {
        assertEquals(name, launcherAction, started.action)
        assertEquals(name, standard, started.component?.packageName)
        assertFalse(name, started.hasExtra("DAILY_INDEX"))
        assertTrue(name, started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(name, started.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
    }

    @Test
    fun `Open-Meteo weather opens the place of Breezy near the widget`() {
        twoPlaces(here, city)
        // 27 km from the city; the current position is far away.
        widgetShows(WeatherSource.OPEN_METEO, 52.40, 13.06)
        val started = tapAndOpen("2026-12-23")
        assertEquals(cityId to LocalDate.parse("2026-12-23"), openedByBreezy(started))
    }

    @Test
    fun `debug build logs what Breezy is sent but not the place`() {
        twoPlaces(here, city)
        val lines = listOf(52.40, 52.82).map { lat ->
            widgetShows(WeatherSource.OPEN_METEO, lat, 13.41)
            ShadowLog.clear()
            tapAndOpen("2026-12-23")
            ShadowLog.getLogsForTag("bitweather").map { it.msg }
        }
        val near = "day tap: date 2026-12-23, index 2, place id sent"
        val startPage = "day tap: date 2026-12-23, index none, place id none"
        assertEquals(listOf(listOf(near), listOf(startPage)), lines)
    }

    @Test
    fun `Open-Meteo weather opens the nearest of several near places`() {
        twoPlaces(here.copy(lat = 52.40, lon = 13.06), city)
        widgetShows(WeatherSource.OPEN_METEO, 52.50, 13.30)
        val started = tapAndOpen("2026-12-23")
        assertEquals(cityId to LocalDate.parse("2026-12-23"), openedByBreezy(started))
    }

    @Test
    fun `Open-Meteo weather finds a near place beyond the first five`() {
        val far = (1..5).map { city.copy(id = "far$it", lat = it.toDouble()) }
        twoPlaces(*far.toTypedArray(), city)
        widgetShows(WeatherSource.OPEN_METEO, 52.52, 13.41)
        val started = tapAndOpen("2026-12-23")
        assertEquals(cityId to LocalDate.parse("2026-12-23"), openedByBreezy(started))
    }

    @Test
    fun `Open-Meteo weather without a near place opens the start page of Breezy`() {
        twoPlaces(city, here)
        // 33 km from the city.
        widgetShows(WeatherSource.OPEN_METEO, 52.82, 13.41)
        assertStartPage("no near place", tapAndOpen("2026-12-23"))
    }

    @Test
    fun `place that Breezy has not located yet is not a near place`() {
        twoPlaces(here.copy(lat = 0.0, lon = 0.0), city)
        // A place typed as 0/0, or one in the sea next to it.
        for (lat in listOf(0.0, 0.1)) {
            widgetShows(WeatherSource.OPEN_METEO, lat, 0.0)
            assertStartPage("$lat", tapAndOpen("2026-12-23"))
        }
    }

    @Test
    fun `Open-Meteo weather opens the start page when Breezy gives no answer`() {
        widgetShows(WeatherSource.OPEN_METEO, 52.52, 13.41)
        val never = slowBreezy()
        tap("2026-12-23")
        runMain(Duration.ofMillis(BreezyForecastTapActivity.MAX_WAIT_MILLIS))
        assertStartPage("too slow", nextStarted()!!)
        never.countDown()
        awaitLookup()
        FakeBreezyProvider.weatherGate = null
        FakeBreezyProvider.weatherCursorNull = true
        assertStartPage("unreadable", tapAndOpen("2026-12-23"))
    }

    @Test
    fun `without permission Open-Meteo weather opens the start page and Breezy weather today`() {
        twoPlaces(city, here)
        widgetShows(WeatherSource.OPEN_METEO, 52.52, 13.41)
        Shadows.shadowOf(context as Application).denyPermissions(permission)
        assertStartPage("no permission", tapAndOpen("2026-12-23"))

        widgetShows(WeatherSource.BREEZY, 52.52, 13.41)
        val started = tapAndOpen("2026-12-23")
        assertEquals("org.breezyweather.ACTION_SHOW_DAILY_FORECAST", started.action)
        assertEquals(-1, started.getIntExtra("DAILY_INDEX", -99))
        assertFalse(started.hasExtra("MAIN_ACTIVITY_LOCATION_FORMATTED_ID"))
    }

    @Test
    fun `weather from Breezy opens its place however far the others are`() {
        twoPlaces(city, here)
        widgetShows(WeatherSource.BREEZY, 52.52, 13.41)
        val started = tapAndOpen("2026-12-23")
        assertEquals(here.id to LocalDate.parse("2026-12-23"), openedByBreezy(started))
    }

    private fun openingToasts(): List<ShadowToast> =
        Shadows.shadowOf(context as Application).shownToasts
            .map { Shadows.shadowOf(it) }

    @Test
    fun `long wait shows a toast that disappears with the answer`() {
        val breezyStarted = slowBreezy()
        tap("2026-12-23")
        awaitBreezyAsked()
        // Setting up the activity already moved the clock a little.
        runMain(Duration.ofMillis(500))
        assertEquals(0, openingToasts().size)
        runMain(Duration.ofMillis(400))
        assertEquals(1, openingToasts().size)
        assertEquals(
            context.getString(R.string.widget_breezy_opening),
            ShadowToast.getTextOfLatestToast(),
        )
        assertFalse(openingToasts().single().isCancelled)
        breezyStarted.countDown()
        awaitLookup()
        assertTrue(openingToasts().single().isCancelled)
    }

    @Test
    fun `toast disappears when the user leaves`() {
        val breezyStarted = slowBreezy()
        val tap = tap("2026-12-23")
        awaitBreezyAsked()
        runMain(Duration.ofSeconds(1))
        assertFalse(openingToasts().single().isCancelled)
        tap.pause().stop()
        assertTrue(openingToasts().single().isCancelled)
        breezyStarted.countDown()
        awaitLookup()
    }

    @Test
    fun `quick answer shows no toast`() {
        FakeBreezyProvider.weatherJson = weatherJson(weekFromYesterday.map { localMidnight(it) })
        tap("2026-12-23")
        awaitLookup()
        runMain(Duration.ofSeconds(5))
        assertEquals(0, openingToasts().size)
    }

    @Test
    fun `Breezy that never answers opens on today after the limit`() {
        val never = slowBreezy()
        val tap = tap("2026-12-23")
        runMain(Duration.ofMillis(BreezyForecastTapActivity.MAX_WAIT_MILLIS))
        assertEquals(-1, nextStarted()!!.getIntExtra("DAILY_INDEX", -99))
        assertTrue(tap.get().isFinishing)
        never.countDown()
        awaitLookup()
        assertNull("a late answer does not open Breezy again", nextStarted())
    }

    @Test
    fun `Back while waiting opens nothing`() {
        val breezyStarted = slowBreezy()
        val tap = tap("2026-12-23")
        @Suppress("DEPRECATION")
        tap.get().onBackPressed()
        assertTrue(tap.get().isFinishing)
        breezyStarted.countDown()
        awaitLookup()
        runMain(Duration.ofSeconds(20))
        assertNull(nextStarted())
    }

    @Test
    fun `Home while waiting opens nothing later`() {
        val breezyStarted = slowBreezy()
        val tap = tap("2026-12-23").pause().stop()
        assertTrue(tap.get().isFinishing)
        breezyStarted.countDown()
        awaitLookup()
        runMain(Duration.ofSeconds(20))
        assertNull(nextStarted())
    }

    @Test
    fun `answer behind another window is used only when the tap is in front again`() {
        val breezyStarted = slowBreezy()
        val tap = tap("2026-12-23").pause()
        breezyStarted.countDown()
        awaitLookup()
        assertNull(nextStarted())
        tap.resume()
        assertEquals(3, nextStarted()!!.getIntExtra("DAILY_INDEX", -99))
        assertTrue(tap.get().isFinishing)
    }

    @Test
    fun `second tap replaces the first`() {
        val breezyStarted = slowBreezy()
        val first = tap("2026-12-22")
        // FLAG_ACTIVITY_CLEAR_TOP destroys the waiting activity.
        first.pause().stop().destroy()
        tap("2026-12-24")
        breezyStarted.countDown()
        awaitLookup()
        assertEquals(4, nextStarted()!!.getIntExtra("DAILY_INDEX", -99))
        assertNull(nextStarted())
    }

    @Test
    fun `activity recreated while waiting opens Breezy once`() {
        val breezyStarted = slowBreezy()
        val tap = tap("2026-12-23")
        tap.recreate()
        breezyStarted.countDown()
        awaitLookup()
        assertEquals(3, nextStarted()!!.getIntExtra("DAILY_INDEX", -99))
        assertNull(nextStarted())
    }

    @Test
    fun `tap opens today without permission, for an empty list and for a missing day`() {
        val cases = listOf<Pair<String, () -> Unit>>(
            "empty list" to { FakeBreezyProvider.weatherJson = weatherJson(emptyList()) },
            "day missing" to {
                FakeBreezyProvider.weatherJson = weatherJson(listOf(localMidnight("2026-12-21")))
            },
            "no permission" to {
                Shadows.shadowOf(context as Application).denyPermissions(permission)
            },
        )
        for ((name, prepare) in cases) {
            prepare()
            val tap = tap("2026-12-23")
            awaitLookup()
            assertEquals(name, -1, nextStarted()!!.getIntExtra("DAILY_INDEX", -99))
        }
    }

    @Test
    fun `place tap opens Breezy main page at the widget place`() {
        twoPlaces(city, here)
        widgetShows(WeatherSource.BREEZY, 52.52, 13.41)
        tapAction(WidgetTapAction.WEATHER_PLACE)
        awaitLookup()
        val started = nextStarted()!!
        assertEquals(BreezyForecastIntents.mainActionFor(standard), started.action)
        assertEquals(standard, started.`package`)
        assertEquals(here.id, started.getStringExtra(BreezyForecastIntents.KEY_LOCATION_ID))
        assertFalse(started.hasExtra(BreezyForecastIntents.KEY_DAILY_INDEX))
    }

    @Test
    fun `place tap without a known place opens Breezy start page`() {
        twoPlaces(city, here)
        widgetShows(WeatherSource.OPEN_METEO, 52.82, 13.41)
        tapAction(WidgetTapAction.WEATHER_PLACE)
        awaitLookup()
        assertStartPage("no near place", nextStarted()!!)
    }

    @Test
    fun `detail row opens Breezy today at the widget place`() {
        twoPlaces(city, here)
        widgetShows(WeatherSource.BREEZY, 52.52, 13.41)
        tapAction(WidgetTapAction.DETAIL)
        awaitLookup()
        val started = nextStarted()!!
        assertEquals("org.breezyweather.ACTION_SHOW_DAILY_FORECAST", started.action)
        assertEquals(-1, started.getIntExtra("DAILY_INDEX", -99))
        assertEquals(here.id, started.getStringExtra("MAIN_ACTIVITY_LOCATION_FORMATTED_ID"))
        assertEquals(here.id to LocalDate.parse("2026-12-21"), openedByBreezy(started))
    }

    @Test
    fun `debug build logs detail taps as detail tap`() {
        twoPlaces(city, here)
        widgetShows(WeatherSource.BREEZY, 52.52, 13.41)
        ShadowLog.clear()
        tapAction(WidgetTapAction.DETAIL)
        awaitLookup()
        val logs = ShadowLog.getLogsForTag("bitweather").map { it.msg }
        assertEquals(listOf("detail tap, index -1, place id sent"), logs)
    }

    @Test
    fun `forecast placeholder opens Breezy main page like place`() {
        twoPlaces(city, here)
        widgetShows(WeatherSource.BREEZY, 52.52, 13.41)
        tapAction(WidgetTapAction.FORECAST, date = null, column = 3)
        awaitLookup()
        val started = nextStarted()!!
        assertEquals(BreezyForecastIntents.mainActionFor(standard), started.action)
        assertEquals(here.id, started.getStringExtra(BreezyForecastIntents.KEY_LOCATION_ID))
        assertFalse(started.hasExtra(BreezyForecastIntents.KEY_DAILY_INDEX))
    }

    @Test
    fun `tap without Breezy opens Open-Meteo map in the browser`() {
        Shadows.shadowOf(packageManager).removePackage(standard)
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            val tap = tap("2026-12-23")
            awaitLookup()
            val started = nextStarted()!!
            assertEquals(Intent.ACTION_VIEW, started.action)
            assertEquals(
                "https://maps.open-meteo.com/?time=2026-12-23T1200#8/52.52/13.41",
                started.data.toString(),
            )
            assertTrue(tap.get().isFinishing)
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun `tap without Breezy in Breezy only mode shows toast and opens nothing`() {
        Shadows.shadowOf(packageManager).removePackage(standard)
        SharedPrefsWeatherSettings(context).mode = SourceMode.BREEZY_ONLY
        val tap = tap("2026-12-23")
        awaitLookup()
        assertNull(nextStarted())
        assertEquals(
            context.getString(R.string.widget_breezy_missing),
            ShadowToast.getTextOfLatestToast(),
        )
        assertTrue(tap.get().isFinishing)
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
        val id: String?,
        val lat: Double?,
        val lon: Double?,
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
        queryError?.let { throw it }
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
                    val limit = uri.getQueryParameter("limit")?.toInt() ?: locations.size
                    locations.take(limit).forEach { location ->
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
                weatherAsked.countDown()
                weatherGate?.await()
                if (weatherRowNull) return MatrixCursor(arrayOf("weather"))
                MatrixCursor(arrayOf("weather")).apply {
                    val json = weatherJsonById[selection?.removePrefix("id=")] ?: weatherJson
                    addRow(arrayOf<Any>(Gzip.compress(json)))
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
        /** Weather per place id; other places get [weatherJson]. */
        var weatherJsonById = emptyMap<String?, String>()
        /** The weather query blocks until this latch opens. */
        @Volatile
        var weatherGate: CountDownLatch? = null
        /** Opens when the weather query has reached [weatherGate]. */
        @Volatile
        var weatherAsked = CountDownLatch(1)
        var weatherCursorNull = false
        var weatherRowNull = false
        var queryError: RuntimeException? = null
        var queriedLocations = 0
        val queriedWeatherSelections = mutableListOf<String?>()

        fun reset() {
            versionMajor = 0
            locations = listOf(FakeLocation("loc", 52.52, 13.41, true, "Europe/Berlin"))
            weatherJson = "{}"
            weatherJsonById = emptyMap()
            weatherGate?.countDown()
            weatherGate = null
            weatherAsked = CountDownLatch(1)
            weatherCursorNull = false
            weatherRowNull = false
            queryError = null
            queriedLocations = 0
            queriedWeatherSelections.clear()
        }
    }
}
