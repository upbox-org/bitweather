// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ParseErrorMessagesTest {

    private val latitude = "52.52"
    private val longitude = "13.41"
    private val place = Place("Berlin", 52.52, 13.41)

    private fun assertParseFailure(label: String, expected: String, block: () -> Unit) {
        try {
            block()
            fail("$label did not throw ParseException")
        } catch (e: ParseException) {
            assertEquals(label, expected, e.message)
            assertNotNull("$label must keep the original cause", e.cause)
            assertTrue("$label must say parse", e.message.orEmpty().contains("parse", ignoreCase = true))
            assertFalse("$label leaks latitude: ${e.message}", e.message.orEmpty().contains(latitude))
            assertFalse("$label leaks longitude: ${e.message}", e.message.orEmpty().contains(longitude))
            assertFalse("$label leaks JSON input: ${e.message}", e.message.orEmpty().contains("JSON input"))
        }
    }

    private fun truncatedJson(): String = """{"latitude":$latitude,"longitude":$longitude,"current":{"""

    private fun malformedJson(): String =
        """{"latitude":$latitude,"longitude":$longitude,"current":{"temperature_2m":}}"""

    @Test
    fun `open meteo truncated and malformed answers use a fixed parse error`() {
        for (json in listOf(truncatedJson(), malformedJson())) {
            assertParseFailure("Open-Meteo", "Could not parse the Open-Meteo answer") {
                OpenMeteoParser.parse(json, place, 0L)
            }
        }
    }

    @Test
    fun `breezy truncated and malformed answers use a fixed parse error`() {
        for (json in listOf(truncatedJson(), malformedJson())) {
            assertParseFailure("Breezy", "Could not parse the Breezy Weather answer") {
                BreezyParser.parse(json, place, "Europe/Berlin", 0L)
            }
        }
    }

    @Test
    fun `geocoding truncated and malformed answers use a fixed parse error`() {
        val cutOff = """{"latitude":$latitude,"longitude":$longitude,"results":["""
        val malformed = """{"latitude":$latitude,"longitude":$longitude,"results":[{"name": }]}"""
        for (json in listOf(cutOff, malformed)) {
            assertParseFailure("Geocoding", "Could not parse the Open-Meteo geocoding answer") {
                GeocodingParser.parse(json)
            }
        }
    }

    @Test
    fun `error privacy removes own address and keeps server address and cause`() {
        val ipv4 = "failed to connect to api.open-meteo.com/192.0.2.10 (port 443) " +
            "from /192.0.2.23 (port 48238) after 10000ms"
        assertEquals(
            "failed to connect to api.open-meteo.com/192.0.2.10 (port 443) after 10000ms",
            ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(ipv4),
        )
        val ipv6 = "failed to connect to api.open-meteo.com/2001:db8::2 (port 443) " +
            "from /2001:db8::23%wlan0 (port 48238) after 10000ms: " +
            "isConnected failed: ECONNREFUSED (Connection refused)"
        assertEquals(
            "failed to connect to api.open-meteo.com/2001:db8::2 (port 443) " +
                "after 10000ms: isConnected failed: ECONNREFUSED (Connection refused)",
            ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(ipv6),
        )
        assertEquals(
            "failed to connect to api.open-meteo.com/192.0.2.10 (port 443)",
            ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(
                "failed to connect to api.open-meteo.com/192.0.2.10 (port 443) " +
                    "from /:: (port 0)",
            ),
        )
        assertEquals(
            "failed to connect to api.open-meteo.com/192.0.2.10 (port 443) after 10000ms",
            ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(
                "failed to connect to api.open-meteo.com/192.0.2.10 (port 443) " +
                    "from phone.lan/192.0.2.23 (port 48238) after 10000ms",
            ),
        )
        val two = "OPEN_METEO: failed to connect to api.open-meteo.com/192.0.2.10 (port 443) " +
            "from /198.51.100.23 (port 48238) after 10000ms | " +
            "OPEN_METEO: failed to connect to api.open-meteo.com/2001:db8::2 (port 443) " +
            "from /2001:db8::23 (port 48239) after 10000ms"
        val cleaned = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(two).orEmpty()
        assertFalse(cleaned.contains("198.51.100.23"))
        assertFalse(cleaned.contains("2001:db8::23"))
        assertTrue(cleaned.contains("api.open-meteo.com/192.0.2.10 (port 443)"))
        assertTrue(cleaned.contains("api.open-meteo.com/2001:db8::2 (port 443)"))
        assertTrue(cleaned.contains("after 10000ms | OPEN_METEO:"))
        val noFrom = "Open-Meteo network error: Unable to resolve host"
        assertEquals(noFrom, ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(noFrom))
        val sentence = "This error comes from the weather service."
        assertEquals(sentence, ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(sentence))
    }

    @Test
    fun `error privacy cuts JSON input and request queries`() {
        val raw = """OPEN_METEO: Could not parse Open-Meteo JSON: JSON input: {"latitude":$latitude,"longitude":$longitude,"url":"https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude"}"""
        val cut = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(raw).orEmpty()
        assertEquals("OPEN_METEO: Could not parse Open-Meteo JSON:", cut)
        assertFalse("JSON input must be cut: $cut", cut.contains("JSON input"))
        assertFalse("latitude leaked: $cut", cut.contains(latitude))
        assertFalse("longitude leaked: $cut", cut.contains(longitude))
        assertEquals(
            "could not read https://api.open-meteo.com/v1/forecast",
            ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress("could not read https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude"),
        )
        assertEquals("plain text", ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress("plain text"))
        assertNull(ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(null))
    }
}
