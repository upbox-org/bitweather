// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceResolverTest {

    private val berlinLat = 50.941278
    private val berlinLon = 6.958281

    @Test
    fun `blank custom name and city fall back to district and populate admin fields`() {
        val place = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(
                customName = "  ",
                city = "",
                district = "Mitte",
                admin1 = "State of Berlin",
                country = "Germany",
            ),
        )

        assertEquals("Mitte", place.name)
        assertEquals(berlinLat, place.lat, 0.0)
        assertEquals(berlinLon, place.lon, 0.0)
        assertEquals("State of Berlin", place.adminArea)
        assertEquals("Germany", place.country)
    }

    @Test
    fun `blank custom name and city fall back to admin levels then country`() {
        val admin1 = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(
                customName = null,
                city = " ",
                district = null,
                admin1 = "State of Berlin",
                country = "Germany",
            ),
        )
        assertEquals("State of Berlin", admin1.name)

        val admin4 = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(
                city = "",
                district = "",
                admin1 = "State of Berlin",
                admin2 = "Berlin",
                admin3 = "Berlin",
                admin4 = "Mitte",
                country = "Germany",
            ),
        )
        assertEquals("Mitte", admin4.name)

        val country = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(city = "", country = "Germany"),
        )
        assertEquals("Germany", country.name)
        assertNull(country.adminArea)
        assertEquals("Germany", country.country)
    }

    @Test
    fun `custom name wins when valid and placeholder names are skipped`() {
        val custom = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(
                customName = "Home",
                city = "Berlin",
                district = "Mitte",
                country = "Germany",
            ),
        )
        assertEquals("Home", custom.name)

        val placeholder = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(
                customName = "Breezy Weather",
                city = "Berlin",
                district = "Mitte",
                country = "Germany",
            ),
        )
        assertEquals("Berlin", placeholder.name)
    }

    @Test
    fun `nearby cached snapshot place name is reused`() {
        val cached = Place(
            name = "Berlin",
            lat = 50.94,
            lon = 6.96,
            adminArea = "State of Berlin",
            country = "Germany",
        )
        val place = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(customName = "", city = ""),
            cachedPlace = cached,
        )

        assertEquals("Berlin", place.name)
        assertTrue(PlaceResolver.distanceKm(berlinLat, berlinLon, 50.94, 6.96) <= 10.0)
    }

    @Test
    fun `nearby configured place name is reused when cache is unavailable`() {
        val configured = Place("Berlin", 50.94, 6.96)
        val place = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(customName = "", city = ""),
            cachedPlace = null,
            configuredPlace = configured,
        )

        assertEquals("Berlin", place.name)
        assertNull(place.adminArea)
        assertNull(place.country)
    }

    @Test
    fun `far away cached and configured places fall back to formatted coordinates`() {
        val cached = Place("Hamburg", 53.5511, 9.9937)
        val configured = Place("München", 48.1372, 11.5756)
        val place = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(customName = "", city = ""),
            cachedPlace = cached,
            configuredPlace = configured,
        )

        assertEquals("50.94, 6.96", place.name)
        assertTrue(PlaceResolver.distanceKm(berlinLat, berlinLon, cached.lat, cached.lon) > 10.0)
        assertTrue(PlaceResolver.distanceKm(berlinLat, berlinLon, configured.lat, configured.lon) > 10.0)
    }

    @Test
    fun `cached raw coordinates and placeholders are not reused`() {
        val raw = PlaceDisplay.coordinates(52.52, 13.41)
        val configured = Place("Manual", 52.52, 13.41)
        val place = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(customName = "", city = ""),
            cachedPlace = Place(raw, 52.52, 13.41),
            configuredPlace = configured,
        )

        assertEquals("50.94, 6.96", place.name)
    }

    @Test
    fun `placeholder names never become place names`() {
        val place = PlaceResolver.resolve(
            lat = berlinLat,
            lon = berlinLon,
            names = BreezyPlaceNames(
                customName = "Breezy Weather",
                city = "Breezy Weather",
                district = "Breezy Weather",
                admin4 = "Breezy Weather",
                admin3 = "Breezy Weather",
                admin2 = "Breezy Weather",
                admin1 = "Breezy Weather",
                country = "Breezy Weather",
            ),
            cachedPlace = Place("Breezy Weather", 52.52, 13.41),
            configuredPlace = Place("Breezy Weather", 52.52, 13.41),
        )

        assertNotEquals("Breezy Weather", place.name)
        assertEquals("50.94, 6.96", place.name)
        assertNotEquals("Breezy Weather", place.adminArea)
        assertNotEquals("Breezy Weather", place.country)
    }

    @Test
    fun `sanitizePlace replaces legacy Breezy Weather and Manual names`() {
        val placeholder = Place("Breezy Weather", berlinLat, berlinLon)
        val manual = Place("Manual", berlinLat, berlinLon)
        val valid = Place("Berlin", berlinLat, berlinLon)

        assertEquals("50.94, 6.96", PlaceResolver.sanitizePlace(placeholder).name)
        assertEquals("50.94, 6.96", PlaceResolver.sanitizePlace(manual).name)
        assertEquals(valid, PlaceResolver.sanitizePlace(valid))
    }
}
