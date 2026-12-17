// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WidgetStringsTest {

    private fun strings(path: String): Map<String, String> {
        val candidates = listOf(File(path), File("app/$path"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("missing string resource $path")
        val text = file.readText()
        return Regex("""<string name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private val english by lazy { strings("src/main/res/values/strings.xml") }
    private val german by lazy { strings("src/main/res/values-de/strings.xml") }

    @Test
    fun `English widget labels are present`() {
        assertEquals("Today", english.getValue("widget_today"))
        assertEquals("stale", english.getValue("widget_stale"))
        assertEquals("No data", english.getValue("widget_no_data"))
        assertEquals("No weather data", english.getValue("widget_no_weather_data"))
        assertEquals("Breezy Weather is not installed", english.getValue("widget_breezy_missing"))
        assertEquals(
            listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW"),
            listOf("n", "ne", "e", "se", "s", "sw", "w", "nw").map {
                english.getValue("widget_dir_$it")
            },
        )
        assertEquals("Detail row", english.getValue("config_widget_detail_label"))
        assertEquals("Wind unit", english.getValue("config_widget_wind_unit_label"))
        assertEquals("Beaufort", english.getValue("config_widget_wind_unit_beaufort"))
        assertEquals("Text size", english.getValue("config_widget_text_size_label"))
        assertEquals("Compact", english.getValue("config_widget_text_size_compact"))
        assertEquals("Standard", english.getValue("config_widget_text_size_standard"))
        assertEquals("Large", english.getValue("config_widget_text_size_large"))
        assertEquals(
            listOf("Feels like", "Humidity", "Wind", "Precipitation", "Pressure", "UV index", "None"),
            listOf("feels", "humidity", "wind", "precip", "pressure", "uv", "none").map {
                english.getValue("config_widget_metric_$it")
            },
        )
    }

    @Test
    fun `German widget labels are present`() {
        assertEquals("Heute", german.getValue("widget_today"))
        assertEquals("veraltet", german.getValue("widget_stale"))
        assertEquals("Keine Daten", german.getValue("widget_no_data"))
        assertEquals("Keine Wetterdaten", german.getValue("widget_no_weather_data"))
        assertEquals(
            listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW"),
            listOf("n", "ne", "e", "se", "s", "sw", "w", "nw").map {
                german.getValue("widget_dir_$it")
            },
        )
        assertEquals("Detailzeile", german.getValue("config_widget_detail_label"))
        assertEquals("Wind-Einheit", german.getValue("config_widget_wind_unit_label"))
        assertEquals("Textgröße", german.getValue("config_widget_text_size_label"))
        assertEquals("Kompakt", german.getValue("config_widget_text_size_compact"))
        assertEquals("Standard", german.getValue("config_widget_text_size_standard"))
        assertEquals("Groß", german.getValue("config_widget_text_size_large"))
        assertEquals(
            listOf(
                "Gefühlt",
                "Luftfeuchtigkeit",
                "Wind",
                "Niederschlag",
                "Luftdruck",
                "UV-Index",
                "Keine",
            ),
            listOf("feels", "humidity", "wind", "precip", "pressure", "uv", "none").map {
                german.getValue("config_widget_metric_$it")
            },
        )
    }

    @Test
    fun `both locales define the same widget string keys`() {
        val widgetKeys = english.keys.filter {
            it.startsWith("widget_") || it.startsWith("tap_") ||
                it.startsWith("config_widget_")
        }.toSet()
        assertTrue(english.keys.containsAll(widgetKeys))
        assertTrue(english.keys.containsAll(widgetKeys))
        val missing = widgetKeys.filter { it !in german }
        assertTrue("German strings missing: $missing", missing.isEmpty())
    }
}
