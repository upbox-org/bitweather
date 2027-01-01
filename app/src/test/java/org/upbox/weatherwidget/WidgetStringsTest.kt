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
        assertEquals("Wind", english.getValue("config_widget_wind_unit_label"))
        assertEquals("Slot %1\$d", english.getValue("config_widget_slot"))
        assertEquals("Slot 5, only if there is room", english.getValue("config_widget_slot_fifth"))
        assertEquals("Air pressure", english.getValue("config_widget_pressure_unit_label"))
        assertEquals("Edge around text and icons", english.getValue("config_widget_outline_label"))
        assertEquals("Colour", english.getValue("config_icon_pack_builtin_default"))
        assertEquals("Light, one colour", english.getValue("config_icon_pack_builtin_mono"))
        assertEquals("Dark, one colour", english.getValue("config_icon_pack_builtin_dark"))
        assertEquals("Pixel icons, based on Syed Sarib", english.getValue("config_icon_pack_builtin_syed"))
        assertEquals("Installed", english.getValue("config_icon_pack_installed_fallback"))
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
        assertEquals("Wind", german.getValue("config_widget_wind_unit_label"))
        assertEquals("Platz %1\$d", german.getValue("config_widget_slot"))
        assertEquals("Platz 5, nur wenn genug Platz ist", german.getValue("config_widget_slot_fifth"))
        assertEquals("Luftdruck", german.getValue("config_widget_pressure_unit_label"))
        assertEquals("Rand um Text und Symbole", german.getValue("config_widget_outline_label"))
        assertEquals("Farbig", german.getValue("config_icon_pack_builtin_default"))
        assertEquals("Hell, einfarbig", german.getValue("config_icon_pack_builtin_mono"))
        assertEquals("Dunkel, einfarbig", german.getValue("config_icon_pack_builtin_dark"))
        assertEquals("Pixelsymbole nach Syed Sarib", german.getValue("config_icon_pack_builtin_syed"))
        assertEquals("Installiert", german.getValue("config_icon_pack_installed_fallback"))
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
        assertTrue("German has no widget strings", german.isNotEmpty())
        val missing = widgetKeys.filter { it !in german }
        assertTrue("German strings missing: $missing", missing.isEmpty())
    }

    @Test
    fun `accessibility and condition strings are present in both locales`() {
        val a11yKeys = listOf(
            "widget_a11y_root",
            "widget_a11y_time",
            "widget_a11y_date",
            "widget_a11y_weather",
            "widget_a11y_degrees",
            "widget_a11y_forecast",
            "widget_a11y_detail",
            "widget_a11y_details",
            "widget_a11y_stale",
            "widget_a11y_no_forecast",
        )
        val conditionKeys = listOf(
            "clear", "partly_cloudy", "cloudy", "fog", "drizzle", "rain",
            "heavy_rain", "snow", "sleet", "hail", "thunder", "wind", "unknown",
        ).map { "widget_condition_$it" }
        val tapKeys = listOf(
            "tap_clock_description",
            "tap_date_description",
            "tap_breezy_description",
            "tap_map_description",
        )
        val allKeys = a11yKeys + conditionKeys + tapKeys
        for (key in allKeys) {
            assertTrue("English missing $key", english[key]?.isNotBlank() == true)
            assertTrue("German missing $key", german[key]?.isNotBlank() == true)
        }
        assertEquals("%1\$d degrees", english.getValue("widget_a11y_degrees"))
        assertEquals("%1\$d Grad", german.getValue("widget_a11y_degrees"))
        assertEquals("Wecker öffnen", german.getValue("tap_clock_description"))
        assertEquals("Breezy Weather öffnen", german.getValue("tap_breezy_description"))
        assertEquals("Wetterkarte öffnen", german.getValue("tap_map_description"))
        assertEquals("No clock app found", english.getValue("widget_no_clock_found"))
        assertEquals("No calendar app found", english.getValue("widget_no_calendar_found"))
        assertEquals("No browser found", english.getValue("widget_no_browser_found"))
        assertEquals("Keine Uhr-App gefunden", german.getValue("widget_no_clock_found"))
        assertEquals("Keine Kalender-App gefunden", german.getValue("widget_no_calendar_found"))
        assertEquals("Kein Browser gefunden", german.getValue("widget_no_browser_found"))
        assertEquals("Vorhersage %1\$s: Höchstwert %2\$s, Tiefstwert %3\$s, %4\$s", german.getValue("widget_a11y_forecast"))
    }

    @Test
    fun `precipitation strings match the ones used in tests without resources`() {
        for ((resources, expected) in listOf(
            english to TestPrecipitationStrings.EN,
            german to TestPrecipitationStrings.DE,
        )) {
            assertEquals(
                expected,
                PrecipitationStrings(
                    until = resources.getValue("widget_precip_until"),
                    from = resources.getValue("widget_precip_from"),
                    now = resources.getValue("widget_precip_now"),
                    hour24 = resources.getValue("widget_precip_hour_24"),
                    spokenChance = resources.getValue("widget_a11y_precip_chance"),
                    spokenUnknown = resources.getValue("widget_a11y_precip_unknown"),
                ),
            )
        }
    }
}
