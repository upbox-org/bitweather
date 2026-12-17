// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeocodingParserTest {

    private fun resource(name: String): String {
        val stream = javaClass.getResourceAsStream("/$name")
        if (stream == null) {
            fail("Missing test resource $name")
            throw AssertionError("Missing test resource $name")
        }
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    @Test
    fun `parses recorded Berlin geocoding fixture`() {
        val results = GeocodingParser.parse(resource("geocoding_berlin.json"))

        assertEquals(5, results.size)
        val berlin = results.first()
        assertEquals("Berlin", berlin.name)
        assertEquals("State of Berlin", berlin.adminArea)
        assertEquals("Germany", berlin.country)
        assertEquals(52.52437, berlin.lat, 0.00001)
        assertEquals(13.41053, berlin.lon, 0.00001)
        assertEquals("Berlin — State of Berlin, Germany", berlin.label())

        val place = berlin.toPlace()
        assertEquals("Berlin", place.name)
        assertEquals("State of Berlin", place.adminArea)
        assertEquals("Germany", place.country)
        assertEquals(52.52437, place.lat, 0.00001)
        assertEquals(13.41053, place.lon, 0.00001)
    }

    @Test
    fun `geocoding url carries query, device language, count and format`() {
        val url = GeocodingApi.buildUrl("Berlin", "de")
        assertEquals("https", url.scheme)
        assertEquals("geocoding-api.open-meteo.com", url.host)
        assertEquals("/v1/search", url.encodedPath)
        assertEquals("Berlin", url.queryParameter("name"))
        assertEquals("de", url.queryParameter("language"))
        assertEquals("5", url.queryParameter("count"))
        assertEquals("json", url.queryParameter("format"))
    }

    @Test
    fun `missing results parse to empty list`() {
        assertTrue(GeocodingParser.parse("""{"generationtime_ms":0.1}""").isEmpty())
        assertTrue(GeocodingParser.parse("""{"results":[]}""").isEmpty())
    }

    @Test
    fun `malformed geocoding json raises parse error`() {
        try {
            GeocodingParser.parse("{not valid json")
            fail("expected ParseException")
        } catch (e: ParseException) {
            assertTrue(e.message!!.contains("geocoding"))
        }
    }
}
