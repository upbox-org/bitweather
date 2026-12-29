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
    fun `error privacy cuts JSON input and request queries`() {
        val raw = """OPEN_METEO: Could not parse Open-Meteo JSON: JSON input: {"latitude":$latitude,"longitude":$longitude,"url":"https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude"}"""
        val cut = ErrorPrivacy.cutUrlQueries(raw).orEmpty()
        assertEquals("OPEN_METEO: Could not parse Open-Meteo JSON:", cut)
        assertFalse("JSON input must be cut: $cut", cut.contains("JSON input"))
        assertFalse("latitude leaked: $cut", cut.contains(latitude))
        assertFalse("longitude leaked: $cut", cut.contains(longitude))
        assertEquals(
            "could not read https://api.open-meteo.com/v1/forecast",
            ErrorPrivacy.cutUrlQueries("could not read https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude"),
        )
        assertEquals("plain text", ErrorPrivacy.cutUrlQueries("plain text"))
        assertNull(ErrorPrivacy.cutUrlQueries(null))
    }
}
