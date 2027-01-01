// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.FontEntry
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetFontSizingTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val canonicalSizes = listOf(
        "4x2" to (864 to 420),
        "5x2" to (1080 to 420),
        "5x3" to (1080 to 630),
        // Actual launcher cell sizes captured on the 1080x2400 / 420 dpi
        // emulator (5x6 grid) for the committed screenshots.
        "4x2-launcher" to (796 to 492),
        "5x2-launcher" to (1003 to 492),
        "5x3-launcher" to (1003 to 754),
    )

    private fun snapshot(): WeatherSnapshot {
        val daily = listOf(
            Daily("2026-12-17", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-18", 3.0, 0.0, Condition.CLEAR),
            Daily("2026-12-19", 1.0, -3.0, Condition.FOG),
            Daily("2026-12-20", 2.0, -2.0, Condition.PARTLY_CLOUDY),
            Daily("2026-12-21", 2.0, -2.0, Condition.WIND),
            Daily("2026-12-22", 0.0, -4.0, Condition.RAIN),
            Daily("2026-12-23", 2.0, -1.0, Condition.CLOUDY),
        )
        return WeatherSnapshot(
            place = Place("Berlin", 52.52, 13.41),
            current = Current(
                tempC = 4.2,
                condition = Condition.RAIN,
                isDay = false,
                feelsLikeC = 1.2,
                humidity = 77.4,
                windSpeedKmh = 18.6,
                windDirDeg = 225.0,
                pressureHpa = 1013.4,
                uv = 2.6,
            ),
            daily = daily,
            updatedAt = 1_800_000_000_000L,
            source = WeatherSource.OPEN_METEO,
            precip = PrecipWindow(probMax = 2, ongoing = false),
        )
    }

    private fun testStrings(german: Boolean): WidgetStrings = if (german) {
        WidgetStrings(
            today = "Heute",
            stale = "veraltet",
            noData = "Keine Daten",
            noWeatherData = "Keine Wetterdaten",
            directions = listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW"),
            conditions = Condition.entries.associateWith { it.name.lowercase() },
            metricLabels = DetailMetric.entries.associateWith { it.key },
            precipitation = TestPrecipitationStrings.DE,
            a11yRoot = "Wetter-Widget. %1\$s",
            a11yTime = "Uhrzeit %1\$s",
            a11yDate = "Datum %1\$s",
            a11yWeather = "%1\$s, %2\$s, %3\$s",
            a11yDegrees = "%1\$d Grad",
            a11yForecast = "Vorhersage %1\$s: Höchstwert %2\$s, Tiefstwert %3\$s, %4\$s",
            a11yDetail = "%1\$s %2\$s",
            a11yDetails = "Wetterdetails: %1\$s",
            a11yStale = "Wetterdaten sind veraltet",
            a11yNoForecast = "Keine Vorhersagedaten",
            tapClock = "Wecker öffnen",
            tapDate = "Kalender öffnen",
            tapBreezy = "Breezy Weather öffnen",
            tapMap = "Wetterkarte öffnen",
            tapBreezyMissing = "Breezy Weather ist nicht installiert",
        )
    } else {
        WidgetStrings(
            today = "Today",
            stale = "stale",
            noData = "No data",
            noWeatherData = "No weather data",
            directions = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW"),
            conditions = Condition.entries.associateWith { it.name.lowercase().replace('_', ' ') },
            metricLabels = DetailMetric.entries.associateWith { it.key },
            precipitation = TestPrecipitationStrings.EN,
            a11yRoot = "Weather widget. %1\$s",
            a11yTime = "Time %1\$s",
            a11yDate = "Date %1\$s",
            a11yWeather = "%1\$s, %2\$s, %3\$s",
            a11yDegrees = "%1\$d degrees",
            a11yForecast = "Forecast %1\$s: high %2\$s, low %3\$s, %4\$s",
            a11yDetail = "%1\$s %2\$s",
            a11yDetails = "Weather details: %1\$s",
            a11yStale = "Weather data is stale",
            a11yNoForecast = "No forecast data",
            tapClock = "Open alarm clock",
            tapDate = "Open calendar",
            tapBreezy = "Open Breezy Weather",
            tapMap = "Open weather map",
            tapBreezyMissing = "Breezy Weather is not installed",
        )
    }

    private fun assertNoClipping(plan: WidgetLayoutPlan, font: FontEntry, label: String) {
        with(plan) {
            val whole = RectI(0, 0, widthPx, heightPx)
            assertTrue("$label row1 inside bitmap", whole.contains(row1))
            assertTrue("$label row2 inside bitmap", whole.contains(row2))
            detailRow?.let { assertTrue("$label detail row inside bitmap", whole.contains(it)) }
            assertTrue("$label forecast row inside bitmap", whole.contains(forecastRow))

            assertTrue("$label clock inside row1", row1.contains(clock.bounds))
            stale?.let { assertTrue("$label stale inside row1", row1.contains(it.bounds)) }
            currentIcon?.let { assertTrue("$label current icon inside row1", row1.contains(it.bounds)) }
            assertTrue("$label date inside row2", row2.contains(date.bounds))
            assertTrue("$label place inside row2", row2.contains(placeTemp.bounds))
            detailRow?.let { row ->
                detailSlots.forEach { slot ->
                    slot.text?.let { assertTrue("$label detail text inside row", row.contains(it.bounds)) }
                    slot.icon?.let { assertTrue("$label detail icon inside row", row.contains(it.bounds)) }
                }
            }
            forecastColumns.forEach { column ->
                assertTrue("$label forecast label inside row", forecastRow.contains(column.label.bounds))
                assertTrue("$label forecast temp inside row", forecastRow.contains(column.temperature.bounds))
                column.icon?.let { assertTrue("$label forecast icon inside row", forecastRow.contains(it.bounds)) }
                assertFalse(
                    "$label forecast label/temp overlap",
                    column.label.bounds.overlaps(column.temperature.bounds),
                )
                column.icon?.let { icon ->
                    assertFalse("$label forecast label/icon overlap", column.label.bounds.overlaps(icon.bounds))
                    assertFalse(
                        "$label forecast icon/temp overlap",
                        icon.bounds.overlaps(column.temperature.bounds),
                    )
                }
            }
            assertFalse("$label clock/date overlap", clock.bounds.overlaps(date.bounds))
            stale?.let {
                assertFalse("$label clock/stale overlap", clock.bounds.overlaps(it.bounds))
                currentIcon?.let { icon ->
                    assertFalse("$label stale/icon overlap", it.bounds.overlaps(icon.bounds))
                }
            }
            currentIcon?.let {
                assertFalse("$label clock/current icon overlap", clock.bounds.overlaps(it.bounds))
            }
            assertFalse("$label date/place overlap", date.bounds.overlaps(placeTemp.bounds))
            val detailBounds = detailSlots.flatMap { listOfNotNull(it.text?.bounds, it.icon?.bounds) }
            for (i in detailBounds.indices) {
                for (j in i + 1 until detailBounds.size) {
                    assertFalse("$label detail slot overlap", detailBounds[i].overlaps(detailBounds[j]))
                }
            }
            forecastColumns.forEach { column ->
                assertTrue("$label forecast label inside its column", column.bounds.contains(column.label.bounds))
                assertTrue(
                    "$label forecast temp inside its column",
                    column.bounds.contains(column.temperature.bounds),
                )
                column.icon?.let {
                    assertTrue("$label forecast icon inside its column", column.bounds.contains(it.bounds))
                }
            }

            allTextPlacements.forEach { text ->
                assertTrue(
                    "$label text starts inside bitmap (${text.text})",
                    text.bounds.left >= 0 && text.bounds.top >= 0,
                )
                assertTrue(
                    "$label text ends inside bitmap (${text.text})",
                    text.bounds.right <= widthPx && text.bounds.bottom <= heightPx,
                )
                assertTrue("$label textPx is positive multiple of nativePx", text.textPx > 0 && text.textPx % nativePx == 0)
                assertTrue(
                    "$label text multiple matches nativePx",
                    text.textPx == nativePx * text.multiple,
                )
                if (text.text.isNotEmpty()) {
                    assertFalse("$label unexpected truncation: ${text.text}", text.truncated)
                }
            }
            allIconPlacements.forEach { icon ->
                assertTrue("$label icon inside bitmap", whole.contains(icon.bounds))
            }
            detailSlots.forEach { slot ->
                slot.icon?.let { icon ->
                    assertEquals("$label metric icon multiple of 8", 0, icon.size % 8)
                    assertTrue("$label metric icon scale", icon.scale in 1..3)
                }
            }
            forecastColumns.forEach { column ->
                column.icon?.let { icon ->
                    assertEquals("$label forecast icon multiple of 16", 0, icon.size % 16)
                    assertTrue("$label forecast icon scale", icon.scale in 1..4)
                }
            }
        }
    }

    private fun assertBitmapCrisp(
        bitmap: Bitmap,
        plan: WidgetLayoutPlan,
        label: String,
    ) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val rows = listOfNotNull(plan.row1, plan.row2, plan.detailRow, plan.forecastRow)
        fun inRows(x: Int, y: Int): Boolean = rows.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom }
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = pixels[y * bitmap.width + x]
                val alpha = (pixel ushr 24) and 0xFF
                assertTrue(
                    "$label pixel ($x,$y) alpha $alpha is not 0 or 255 (pixel=${Integer.toHexString(pixel)})",
                    alpha == 0 || alpha == 255,
                )
                if (alpha != 0) {
                    assertTrue("$label ink at ($x,$y) is outside all widget rows", inRows(x, y))
                }
            }
        }
        plan.allTextPlacements.forEach { placement ->
            if (placement.text.isEmpty()) return@forEach
            var ink = false
            val b = placement.bounds
            for (y in b.top until b.bottom) {
                for (x in b.left until b.right) {
                    if (((pixels[y * bitmap.width + x] ushr 24) and 0xFF) != 0) {
                        ink = true
                        break
                    }
                }
                if (ink) break
            }
            assertTrue("$label no rendered ink for '${placement.text}' inside $b", ink)
        }
    }

    private data class ScalingReport(
        val role: String,
        val preferred: Int,
        val actual: Int,
    )

    @Test
    fun `every checked font sizes cleanly for every text size widget and locale`() {
        val fonts = FontCatalog.load(context).fonts
        assertEquals(9, fonts.size)
        val now = Instant.parse("2026-12-17T10:05:00Z").toEpochMilli()
        val density = 2.75f
        val report = ArrayList<String>()
        for (font in fonts) {
            for (textSize in WidgetTextSize.entries) {
                val prefs = when (textSize) {
                    WidgetTextSize.COMPACT -> listOf(5, 3, 2, 2)
                    WidgetTextSize.STANDARD -> listOf(6, 4, 3, 3)
                    WidgetTextSize.LARGE -> listOf(8, 5, 4, 4)
                }
                for ((sizeName, size) in canonicalSizes) {
                    for (german in listOf(false, true)) {
                        val label = "${font.id} $textSize $sizeName de=$german"
                        val locale = if (german) Locale.GERMAN else Locale.US
                        val state = WidgetRenderState(
                            snapshot = snapshot(),
                            nowMillis = now,
                            temperatureUnit = TemperatureUnit.CELSIUS,
                            display = WidgetDisplaySettings(
                                detailEnabled = true,
                                slots = WidgetDisplaySettings.defaults().slots,
                                textSize = textSize,
                            ),
                            font = font,
                            strings = testStrings(german),
                            locale = locale,
                            zoneId = ZoneId.of("Europe/Berlin"),
                            is24Hour = true,
                            stale = false,
                        )
                        val render = WidgetBitmapRenderer.render(
                            context,
                            state,
                            size.first,
                            size.second,
                            density,
                        )
                        assertEquals(label, size.first, render.bitmap.width)
                        assertEquals(label, size.second, render.bitmap.height)
                        assertNoClipping(render.plan, font, label)
                        assertBitmapCrisp(render.bitmap, render.plan, label)
                        val plan = render.plan
                        val roles = listOf(
                            ScalingReport("clock", prefs[0], plan.clock.multiple),
                            ScalingReport("row2", prefs[1], plan.date.multiple),
                            ScalingReport("detail", prefs[2], plan.detailSlots.firstOrNull { it.text != null }?.text?.multiple ?: 0),
                            ScalingReport("forecast", prefs[3], plan.forecastColumns.first().label.multiple),
                        )
                        val stepped = roles.filter { it.actual < it.preferred }
                        if (stepped.isNotEmpty() || plan.detailVisibleSlots < 5) {
                            report.add(
                                "$label: " +
                                    roles.joinToString(", ") { "${it.role}=${it.actual}/${it.preferred}" } +
                                    ", detailSlots=${plan.detailVisibleSlots}/5",
                            )
                        }
                    }
                }
            }
        }
        println("STEPDOWN_REPORT_BEGIN")
        report.forEach(::println)
        println("STEPDOWN_REPORT_END")
    }
}
