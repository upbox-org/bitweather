// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherRepositoryTest {

    private class FakeSource(
        override val source: WeatherSource,
    ) : WeatherDataSource {
        val requestedPlaces = mutableListOf<Place?>()
        var result: () -> WeatherSnapshot = {
            error("fake result not configured")
        }

        override fun fetch(place: Place?): WeatherSnapshot {
            requestedPlaces += place
            return result()
        }
    }

    private class InMemoryCache(@Volatile var snapshot: WeatherSnapshot? = null) : WeatherCache {
        @Volatile
        var writes = 0
        @Synchronized
        override fun read(): WeatherSnapshot? = snapshot
        @Synchronized
        override fun write(snapshot: WeatherSnapshot) {
            writes++
            this.snapshot = snapshot
        }
    }

    private class FailingWriteCache(private val message: String) : WeatherCache {
        var writes = 0
        override fun read(): WeatherSnapshot? = null
        override fun write(snapshot: WeatherSnapshot) {
            writes++
            throw IOException(message)
        }
    }

    private class FakeSettings(
        @Volatile override var mode: SourceMode = SourceMode.AUTO,
        @Volatile override var manualLat: Double = 52.52,
        @Volatile override var manualLon: Double = 13.41,
        @Volatile override var manualName: String = "Berlin",
        @Volatile override var manualAdminArea: String? = "State of Berlin",
        @Volatile override var manualCountry: String? = "Germany",
        @Volatile override var lastBreezyPlace: Place? = null,
        @Volatile override var lastError: String? = null,
        @Volatile override var temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
        @Volatile override var manualPlaceChosen: Boolean = false,
    ) : WeatherSettings

    private fun snapshot(
        source: WeatherSource,
        place: Place = Place("Berlin", 52.52, 13.41),
        tempC: Double = 3.0,
        updatedAt: Long = 1_700_000_000_000L,
    ): WeatherSnapshot {
        val condition = if (source == WeatherSource.BREEZY) Condition.CLOUDY else Condition.RAIN
        val daily = (0 until 5).map { i ->
            Daily("2026-12-${15 + i}", 8.0 - i, 1.0 + i, Condition.CLOUDY)
        }
        return WeatherSnapshot(
            place = place,
            current = Current(tempC, condition, true),
            daily = daily,
            updatedAt = updatedAt,
            source = source,
        )
    }

    private fun repository(
        breezy: FakeSource,
        openMeteo: FakeSource,
        cache: WeatherCache,
        settings: FakeSettings,
        clock: () -> Long = { 1_700_000_000_000L },
    ) = WeatherRepository(breezy, openMeteo, cache, settings, clock)

    private fun <T> async(block: () -> T): Future<T> {
        val executor = Executors.newSingleThreadExecutor()
        return executor.submit(Callable { block() }).also { executor.shutdown() }
    }

    @Test
    fun `cache write failure stops the source chain after Breezy`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings(mode = SourceMode.AUTO)
        val cache = FailingWriteCache("write failed: ENOSPC (No space left on device)")
        breezy.result = { snapshot(WeatherSource.BREEZY) }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        val result = repository(breezy, openMeteo, cache, settings).refresh()

        assertTrue(result is RefreshResult.Failure)
        assertEquals(1, cache.writes)
        assertTrue(openMeteo.requestedPlaces.isEmpty())
        assertNotNull(settings.lastError)
    }

    @Test
    fun `auto uses Breezy and does not call Open-Meteo`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings()
        val cache = InMemoryCache()
        val breezySnapshot = snapshot(WeatherSource.BREEZY)
        breezy.result = { breezySnapshot }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        val result = repository(breezy, openMeteo, cache, settings).refresh()

        assertTrue(result is RefreshResult.Success)
        result as RefreshResult.Success
        assertEquals(breezySnapshot, result.snapshot)
        assertFalse(result.usedFallback)
        assertEquals(1, breezy.requestedPlaces.size)
        assertTrue(openMeteo.requestedPlaces.isEmpty())
        assertEquals(breezySnapshot, cache.snapshot)
        assertEquals(breezySnapshot.place, settings.lastBreezyPlace)
        assertNull(settings.lastError)
    }

    @Test
    fun `auto falls back to Open-Meteo after Breezy failure`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings()
        val cache = InMemoryCache()
        val openMeteoSnapshot = snapshot(WeatherSource.OPEN_METEO)
        breezy.result = { throw PermissionMissingException("org.breezyweather.READ_PROVIDER", "org.breezyweather") }
        openMeteo.result = { openMeteoSnapshot }

        val result = repository(breezy, openMeteo, cache, settings).refresh()

        assertTrue(result is RefreshResult.Success)
        result as RefreshResult.Success
        assertEquals(WeatherSource.OPEN_METEO, result.snapshot.source)
        assertTrue(result.usedFallback)
        assertEquals(1, openMeteo.requestedPlaces.size)
        assertEquals("Berlin", openMeteo.requestedPlaces[0]?.name)
        assertEquals(52.52, openMeteo.requestedPlaces[0]!!.lat, 0.0001)
        assertEquals(13.41, openMeteo.requestedPlaces[0]!!.lon, 0.0001)
        assertEquals(openMeteoSnapshot, cache.snapshot)
        assertTrue(settings.lastError!!.contains("BREEZY"))
        assertTrue(settings.lastError!!.contains("org.breezyweather.READ_PROVIDER"))
    }

    @Test
    fun `breezy only does not fall back and keeps cached snapshot on failure`() {
        val cached = snapshot(WeatherSource.BREEZY, tempC = 1.0)
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings(mode = SourceMode.BREEZY_ONLY)
        val cache = InMemoryCache(cached)
        breezy.result = { throw BreezyDataSharingDisabledException() }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        val result = repository(breezy, openMeteo, cache, settings).refresh()

        assertTrue(result is RefreshResult.Failure)
        result as RefreshResult.Failure
        assertEquals(cached, result.cached)
        assertEquals(cached, result.snapshotOrCached)
        assertTrue(openMeteo.requestedPlaces.isEmpty())
        assertEquals(cached, cache.snapshot)
        assertEquals(0, cache.writes)
        assertEquals(cached, repository(breezy, openMeteo, cache, settings).cachedSnapshot())
        assertNotNull(settings.lastError)
        assertTrue(settings.lastError!!.contains("BREEZY"))
    }

    @Test
    fun `open meteo only never calls Breezy`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings(
            mode = SourceMode.OPEN_METEO_ONLY,
            manualLat = 48.1,
            manualLon = 11.5,
        )
        val cache = InMemoryCache()
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        val result = repository(breezy, openMeteo, cache, settings).refresh()

        assertTrue(result is RefreshResult.Success)
        assertTrue(breezy.requestedPlaces.isEmpty())
        assertEquals(1, openMeteo.requestedPlaces.size)
        assertEquals("Berlin", openMeteo.requestedPlaces[0]!!.name)
        assertEquals(48.1, openMeteo.requestedPlaces[0]!!.lat, 0.0001)
        assertEquals(11.5, openMeteo.requestedPlaces[0]!!.lon, 0.0001)
    }

    @Test
    fun `manual place without a name uses formatted coordinates`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings(
            mode = SourceMode.OPEN_METEO_ONLY,
            manualName = "",
            manualAdminArea = null,
            manualCountry = null,
            manualLat = 48.1,
            manualLon = 11.5,
        )
        val cache = InMemoryCache()
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        repository(breezy, openMeteo, cache, settings).refresh()

        assertEquals("48.10, 11.50", openMeteo.requestedPlaces[0]?.name)
    }

    @Test
    fun `open meteo only uses chosen place over remembered Breezy place`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val lastBreezy = Place("Hamburg", 53.55, 9.99)
        val settings = FakeSettings(
            mode = SourceMode.OPEN_METEO_ONLY,
            manualName = "München",
            manualLat = 48.1,
            manualLon = 11.5,
            manualPlaceChosen = true,
            lastBreezyPlace = lastBreezy,
        )
        val cache = InMemoryCache()
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        repository(breezy, openMeteo, cache, settings).refresh()

        val requested = openMeteo.requestedPlaces.single()!!
        assertEquals("München", requested.name)
        assertEquals(48.1, requested.lat, 0.0001)
        assertEquals(11.5, requested.lon, 0.0001)
    }

    @Test
    fun `automatic fallback without Breezy uses chosen place when no Breezy place is remembered`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings(
            mode = SourceMode.AUTO,
            manualName = "München",
            manualLat = 48.1,
            manualLon = 11.5,
            manualPlaceChosen = true,
            lastBreezyPlace = null,
        )
        val cache = InMemoryCache()
        breezy.result = { throw ProviderAbsentException() }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        repository(breezy, openMeteo, cache, settings).refresh()

        val requested = openMeteo.requestedPlaces.single()!!
        assertEquals("München", requested.name)
        assertEquals(48.1, requested.lat, 0.0001)
    }

    @Test
    fun `automatic fallback keeps remembered Breezy place over manual choice`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val lastBreezy = Place("Hamburg", 53.55, 9.99)
        val settings = FakeSettings(
            mode = SourceMode.AUTO,
            manualName = "München",
            manualLat = 48.1,
            manualLon = 11.5,
            manualPlaceChosen = true,
            lastBreezyPlace = lastBreezy,
        )
        val cache = InMemoryCache()
        breezy.result = { throw ProviderAbsentException() }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO, place = lastBreezy) }

        repository(breezy, openMeteo, cache, settings).refresh()

        assertEquals(listOf<Place?>(lastBreezy), openMeteo.requestedPlaces)
    }

    @Test
    fun `open meteo only without a choice keeps remembered Breezy place`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val lastBreezy = Place("Hamburg", 53.55, 9.99)
        val settings = FakeSettings(
            mode = SourceMode.OPEN_METEO_ONLY,
            manualPlaceChosen = false,
            lastBreezyPlace = lastBreezy,
        )
        val cache = InMemoryCache()
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO, place = lastBreezy) }

        repository(breezy, openMeteo, cache, settings).refresh()

        assertEquals(listOf<Place?>(lastBreezy), openMeteo.requestedPlaces)
    }

    @Test
    fun `no choice and no Breezy place uses default manual place`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings(
            mode = SourceMode.AUTO,
            manualName = "Berlin",
            manualLat = 52.52,
            manualLon = 13.41,
            manualPlaceChosen = false,
            lastBreezyPlace = null,
        )
        val cache = InMemoryCache()
        breezy.result = { throw ProviderAbsentException() }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }

        repository(breezy, openMeteo, cache, settings).refresh()

        val requested = openMeteo.requestedPlaces.single()!!
        assertEquals("Berlin", requested.name)
        assertEquals(52.52, requested.lat, 0.0001)
    }

    @Test
    fun `automatic fallback asks for the place named by a failing Breezy source`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val vienna = Place("Vienna", 48.21, 16.37)
        val settings = FakeSettings(
            mode = SourceMode.AUTO,
            manualPlaceChosen = false,
            lastBreezyPlace = null,
        )
        val cache = InMemoryCache()
        breezy.result = {
            throw BreezyTooFewDaysException(days = 1, needed = 3).apply { place = vienna }
        }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO, place = vienna) }

        repository(breezy, openMeteo, cache, settings).refresh()

        assertEquals(listOf<Place?>(vienna), openMeteo.requestedPlaces)
        assertEquals(vienna, settings.lastBreezyPlace)
    }

    @Test
    fun `open meteo only failure without cache returns failure and empty display`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings(mode = SourceMode.OPEN_METEO_ONLY)
        val cache = InMemoryCache()
        openMeteo.result = { throw NetworkException("offline") }

        val result = repository(breezy, openMeteo, cache, settings).refresh()

        assertTrue(result is RefreshResult.Failure)
        result as RefreshResult.Failure
        assertNull(result.cached)
        assertNull(result.snapshotOrCached)
        assertTrue(settings.lastError!!.contains("OPEN_METEO"))
    }

    @Test
    fun `successful refresh updates cache and stale flag`() {
        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val settings = FakeSettings()
        val cache = InMemoryCache()
        val now = 1_800_000_000_000L
        val fresh = snapshot(WeatherSource.BREEZY, updatedAt = now - 1_000L)
        breezy.result = { fresh }
        val repo = repository(breezy, openMeteo, cache, settings) { now }

        repo.refresh()
        assertFalse(repo.isStale(fresh))

        val stale = snapshot(WeatherSource.BREEZY, updatedAt = now - Staleness.STALE_AFTER_MILLIS - 1L)
        assertTrue(repo.isStale(stale))
    }

    @Test
    fun `only open meteo mode requires network constraint`() {
        assertFalse(RefreshPolicy.requiresNetworkConstraint(SourceMode.AUTO))
        assertFalse(RefreshPolicy.requiresNetworkConstraint(SourceMode.BREEZY_ONLY))
        assertTrue(RefreshPolicy.requiresNetworkConstraint(SourceMode.OPEN_METEO_ONLY))
    }
    @Test
    fun `a old request does not replace Munich picked and stored meanwhile`() {
        val berlin = Place("Berlin", 52.52, 13.41)
        val munich = Place("Munich", 48.14, 11.58)
        val settings = FakeSettings(
            mode = SourceMode.OPEN_METEO_ONLY,
            manualName = "Berlin",
            manualLat = 52.52,
            manualLon = 13.41,
            manualPlaceChosen = false,
        )
        val cache = InMemoryCache()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val oldOpenMeteo = FakeSource(WeatherSource.OPEN_METEO)
        oldOpenMeteo.result = {
            val place = oldOpenMeteo.requestedPlaces.last()
            if (place?.name == "Berlin") {
                started.countDown()
                assertTrue("old request was not released", release.await(5, TimeUnit.SECONDS))
                snapshot(WeatherSource.OPEN_METEO, berlin)
            } else {
                snapshot(WeatherSource.OPEN_METEO, place!!)
            }
        }
        val oldRepository = WeatherRepository(
            FakeSource(WeatherSource.BREEZY),
            oldOpenMeteo,
            cache,
            settings,
        )
        val oldFuture = async { oldRepository.refresh() }
        assertTrue("old request did not start", started.await(5, TimeUnit.SECONDS))

        settings.manualName = "Munich"
        settings.manualAdminArea = null
        settings.manualCountry = null
        settings.manualLat = 48.14
        settings.manualLon = 11.58
        settings.manualPlaceChosen = true
        val newOpenMeteo = FakeSource(WeatherSource.OPEN_METEO)
        newOpenMeteo.result = { snapshot(WeatherSource.OPEN_METEO, munich) }
        val newResult = WeatherRepository(
            FakeSource(WeatherSource.BREEZY),
            newOpenMeteo,
            cache,
            settings,
        ).refresh()
        assertTrue(newResult is RefreshResult.Success)
        assertEquals(munich, cache.snapshot?.place)

        release.countDown()
        val oldResult = oldFuture.get(5, TimeUnit.SECONDS)
        assertTrue(oldResult is RefreshResult.Success)
        assertEquals(munich, (oldResult as RefreshResult.Success).snapshot.place)
        assertEquals(munich, cache.snapshot?.place)
        assertNull(settings.lastError)
    }

    @Test
    fun `b source change to Open-Meteo only wins over slow Breezy answer`() {
        val settings = FakeSettings(mode = SourceMode.AUTO)
        val cache = InMemoryCache()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val breezy = FakeSource(WeatherSource.BREEZY)
        breezy.result = {
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            snapshot(WeatherSource.BREEZY)
        }
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO) }
        val repository = WeatherRepository(breezy, openMeteo, cache, settings)
        val future = async { repository.refresh() }
        assertTrue(started.await(5, TimeUnit.SECONDS))

        settings.mode = SourceMode.OPEN_METEO_ONLY
        release.countDown()
        val result = future.get(5, TimeUnit.SECONDS)
        assertTrue(result is RefreshResult.Success)
        assertEquals(WeatherSource.OPEN_METEO, cache.snapshot?.source)
        assertEquals(WeatherSource.OPEN_METEO, (result as RefreshResult.Success).snapshot.source)
    }

    @Test
    fun `c old failure after change leaves new state error untouched`() {
        val munich = Place("Munich", 48.14, 11.58)
        val settings = FakeSettings(mode = SourceMode.AUTO)
        val cache = InMemoryCache()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val breezy = FakeSource(WeatherSource.BREEZY)
        breezy.result = {
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            throw NetworkException("old Breezy failure")
        }
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO, munich) }
        val oldRepository = WeatherRepository(breezy, openMeteo, cache, settings)
        val future = async { oldRepository.refresh() }
        assertTrue(started.await(5, TimeUnit.SECONDS))

        settings.mode = SourceMode.OPEN_METEO_ONLY
        settings.manualName = "Munich"
        settings.manualLat = 48.14
        settings.manualLon = 11.58
        settings.manualPlaceChosen = true
        val newResult = WeatherRepository(
            FakeSource(WeatherSource.BREEZY),
            openMeteo,
            cache,
            settings,
        ).refresh()
        assertTrue(newResult is RefreshResult.Success)
        assertNull(settings.lastError)

        release.countDown()
        val oldResult = future.get(5, TimeUnit.SECONDS)
        assertTrue(oldResult is RefreshResult.Success)
        assertNull("old failure wrote the new state error", settings.lastError)
        assertEquals(munich, cache.snapshot?.place)
    }

    @Test
    fun `d fail after another refresh stored weather reports success without error`() {
        val settings = FakeSettings(mode = SourceMode.OPEN_METEO_ONLY)
        val cache = InMemoryCache()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val failing = FakeSource(WeatherSource.OPEN_METEO)
        failing.result = {
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            throw NetworkException("slow timeout")
        }
        val first = WeatherRepository(failing, failing, cache, settings)
        val future = async { first.refresh() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val fresh = snapshot(WeatherSource.OPEN_METEO, tempC = 9.0)
        val second = WeatherRepository(
            FakeSource(WeatherSource.BREEZY),
            FakeSource(WeatherSource.OPEN_METEO).apply { result = { fresh } },
            cache,
            settings,
        )
        assertTrue(second.refresh() is RefreshResult.Success)
        release.countDown()
        val result = future.get(5, TimeUnit.SECONDS)
        assertTrue(result is RefreshResult.Success)
        result as RefreshResult.Success
        assertEquals(fresh, result.snapshot)
        assertFalse(result.usedFallback)
        assertTrue(result.errors.isEmpty())
        assertNull("stale request wrote an error next to fresh weather", settings.lastError)
    }

    @Test
    fun `e same question failure then later success leaves fresh weather and no error`() {
        val settings = FakeSettings(mode = SourceMode.OPEN_METEO_ONLY)
        val cache = InMemoryCache()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val failing = FakeSource(WeatherSource.OPEN_METEO)
        failing.result = {
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            throw NetworkException("first fails")
        }
        val first = WeatherRepository(failing, failing, cache, settings)
        val future = async { first.refresh() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        release.countDown()
        val failed = future.get(5, TimeUnit.SECONDS)
        assertTrue(failed is RefreshResult.Failure)
        assertNotNull(settings.lastError)
        val fresh = snapshot(WeatherSource.OPEN_METEO, tempC = 7.0)
        val second = WeatherRepository(
            FakeSource(WeatherSource.BREEZY),
            FakeSource(WeatherSource.OPEN_METEO).apply { result = { fresh } },
            cache,
            settings,
        )
        assertTrue(second.refresh() is RefreshResult.Success)
        assertEquals(fresh, cache.snapshot)
        assertNull(settings.lastError)
    }

    @Test
    fun `f automatic mode picking the same own place wins over old Breezy place request`() {
        val breezyPlace = Place("Hamburg", 53.55, 9.99)
        val ownPlace = Place("Munich", 48.14, 11.58, "Bavaria", "Germany")
        val settings = FakeSettings(
            mode = SourceMode.AUTO,
            manualName = "Munich",
            manualAdminArea = "Bavaria",
            manualCountry = "Germany",
            manualLat = 48.14,
            manualLon = 11.58,
            manualPlaceChosen = true,
            lastBreezyPlace = breezyPlace,
        )
        val cache = InMemoryCache()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val breezy = FakeSource(WeatherSource.BREEZY)
        breezy.result = { throw ProviderAbsentException() }
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        openMeteo.result = {
            val place = openMeteo.requestedPlaces.last()
            if (place?.name == breezyPlace.name) {
                started.countDown()
                assertTrue(release.await(5, TimeUnit.SECONDS))
                snapshot(WeatherSource.OPEN_METEO, breezyPlace)
            } else {
                snapshot(WeatherSource.OPEN_METEO, place ?: ownPlace)
            }
        }
        val oldRepository = WeatherRepository(breezy, openMeteo, cache, settings)
        val future = async { oldRepository.refresh() }
        assertTrue("old Breezy-place request did not start", started.await(5, TimeUnit.SECONDS))

        // Picking the same own place again clears only lastBreezyPlace.
        settings.lastBreezyPlace = null
        release.countDown()
        val result = future.get(5, TimeUnit.SECONDS)
        assertTrue(result is RefreshResult.Success)
        assertEquals(ownPlace, cache.snapshot?.place)
        assertEquals(ownPlace, (result as RefreshResult.Success).snapshot.place)
    }

    @Test
    fun `g changing settings in every round stops after three rounds without storing`() {
        val cached = snapshot(WeatherSource.OPEN_METEO, tempC = 1.0)
        val settings = FakeSettings(
            mode = SourceMode.OPEN_METEO_ONLY,
            lastError = "keep this error",
        )
        val cache = InMemoryCache(cached)
        var calls = 0
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        openMeteo.result = {
            calls++
            settings.manualLat = 10.0 + calls
            settings.manualName = "Place $calls"
            snapshot(WeatherSource.OPEN_METEO)
        }
        val result = WeatherRepository(
            FakeSource(WeatherSource.BREEZY),
            openMeteo,
            cache,
            settings,
        ).refresh()
        assertTrue(result is RefreshResult.Failure)
        result as RefreshResult.Failure
        assertTrue(result.errors.isEmpty())
        assertEquals(cached, result.cached)
        assertEquals(3, calls)
        assertEquals(0, cache.writes)
        assertEquals("keep this error", settings.lastError)
    }

}
