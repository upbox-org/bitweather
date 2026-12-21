// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.ZoneId
import java.util.Locale
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

/** Shared fixtures and capture helpers for the Roborazzi screenshot tests. */
internal object ScreenshotSupport {
    const val DARK_BACKGROUND = 0xFF0B1520.toInt()
    const val LIGHT_BACKGROUND = 0xFFEEF2F6.toInt()
    const val MID_GREY_BACKGROUND = 0xFF808080.toInt()
    const val BLACK_BACKGROUND = 0xFF000000.toInt()
    const val WHITE_BACKGROUND = 0xFFFFFFFF.toInt()

    /** Fixed clock: 2026-12-20 21:02 in Europe/Berlin. */
    val FIXED_NOW_MILLIS: Long =
        java.time.OffsetDateTime.parse("2026-12-20T21:02:00+01:00").toInstant().toEpochMilli()
    val FIXED_ZONE: ZoneId = ZoneId.of("Europe/Berlin")

    /** Fixed snapshot used by every widget golden. */
    fun snapshot(): WeatherSnapshot = WeatherSnapshot(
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
        daily = listOf(
            Daily("2026-12-20", 7.0, 4.0, Condition.CLOUDY),
            Daily("2026-12-21", 6.0, 1.0, Condition.FOG),
            Daily("2026-12-22", 3.0, 2.0, Condition.FOG),
            Daily("2026-12-23", 4.0, 4.0, Condition.FOG),
            Daily("2026-12-24", 8.0, 6.0, Condition.RAIN),
            Daily("2026-12-25", 5.0, 2.0, Condition.SNOW),
            Daily("2026-12-26", 2.0, -1.0, Condition.CLEAR),
        ),
        updatedAt = FIXED_NOW_MILLIS - 32L * 60L * 1000L,
        source = WeatherSource.OPEN_METEO,
        precip = PrecipWindow(probMax = 2, ongoing = false),
    )

    /** Fixed stale snapshot: older than [org.upbox.weatherwidget.data.Staleness.STALE_AFTER_MILLIS]. */
    fun staleSnapshot(): WeatherSnapshot =
        snapshot().copy(updatedAt = FIXED_NOW_MILLIS - 5L * 60L * 60L * 1000L)

    /**
     * Fixed snapshot for the ConfigActivity settings screen. updatedAt is the
     * fixed 2026-12-20 20:30 fixture time, long past the 3-hour staleness
     * threshold, so the settings screen deterministically shows the stale
     * label and timestamp regardless of when the test runs.
     */
    fun configSnapshot(): WeatherSnapshot = snapshot()

    fun goldenFile(name: String): File {
        val root = System.getProperty("bitweather.screenshot.goldens")
            ?: "screenshots/roborazzi"
        return File(root, "$name.png").apply { parentFile?.mkdirs() }
    }

    fun captureBitmap(name: String, bitmap: Bitmap) {
        bitmap.captureRoboImage(goldenFile(name).absolutePath)
    }

    fun localizedContext(base: Context, languageTag: String): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(languageTag))
        return base.createConfigurationContext(config)
    }

    fun localeFor(languageTag: String): Locale =
        if (languageTag.startsWith("de")) Locale.GERMANY else Locale.US

}
