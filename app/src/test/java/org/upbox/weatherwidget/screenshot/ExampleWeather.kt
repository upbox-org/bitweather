// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.content.Context
import android.graphics.Bitmap
import java.time.OffsetDateTime
import java.time.ZoneId
import org.upbox.weatherwidget.WidgetBitmapRenderer
import org.upbox.weatherwidget.WidgetRenderState
import org.upbox.weatherwidget.WidgetStringsFactory
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetDisplaySettings

/**
 * The single example weather state shared by the launcher widget previews and
 * the README pictures. It is an evening in Berlin without a sun icon: cloudy
 * at 21:02, rain later, and 60% precipitation from 23:00. Change it here only.
 */
internal object ExampleWeather {
    const val DATE = "2026-12-21"
    const val LOCALE_EN = "en"
    const val LOCALE_DE = "de"
    const val PREVIEW_WIDTH_PX = 960
    const val PREVIEW_HEIGHT_PX = 450
    const val PREVIEW_DENSITY = 3.0f // drawable-xxhdpi: 320 x 150 dp
    const val REFERENCE_DENSITY = 2.75f

    val ZONE: ZoneId = ZoneId.of("Europe/Berlin")
    val NOW_MILLIS: Long =
        OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()

    fun snapshot(): WeatherSnapshot = WeatherSnapshot(
        place = Place(
            name = "Berlin",
            lat = 52.52,
            lon = 13.41,
            adminArea = "State of Berlin",
            country = "Germany",
        ),
        current = Current(
            tempC = 8.0,
            condition = Condition.CLOUDY,
            isDay = false,
            feelsLikeC = 6.0,
            humidity = 72.0,
            windSpeedKmh = 18.0,
            windDirDeg = 225.0,
            pressureHpa = 1013.0,
            uv = 2.0,
        ),
        daily = listOf(
            Daily("2026-12-21", 9.0, 2.0, Condition.RAIN),
            Daily("2026-12-22", 7.0, 1.0, Condition.RAIN),
            Daily("2026-12-23", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-24", 6.0, 0.0, Condition.FOG),
            Daily("2026-12-25", 8.0, 3.0, Condition.CLOUDY),
            Daily("2026-12-26", 10.0, 5.0, Condition.CLEAR),
            Daily("2026-12-27", 5.0, 0.0, Condition.WIND),
            Daily("2026-12-28", 3.0, -1.0, Condition.SLEET),
        ),
        updatedAt = NOW_MILLIS - 32L * 60L * 1000L,
        source = WeatherSource.OPEN_METEO,
        precip = PrecipWindow(
            probMax = 60,
            startsAt = "2026-12-21T23:00:00+01:00",
            endsAt = "2026-12-22T02:00:00+01:00",
            ongoing = false,
            runProbMax = 60,
        ),
    )

    /** Draws the example state through the real renderer, transparent background. */
    fun render(
        context: Context,
        localeTag: String,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        display: WidgetDisplaySettings = WidgetDisplaySettings.defaults(),
        fontId: String = "press-start-2p",
        iconPack: String = "default",
    ): Bitmap {
        val localized = ScreenshotSupport.localizedContext(context, localeTag)
        IconPackStore(localized).selectBuiltin(iconPack)
        val font = FontCatalog.load(localized).resolve(fontId)
        val state = WidgetRenderState(
            snapshot = snapshot(),
            nowMillis = NOW_MILLIS,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = display,
            font = font,
            strings = WidgetStringsFactory.fromContext(localized),
            locale = ScreenshotSupport.localeFor(localeTag),
            zoneId = ZONE,
            is24Hour = true,
            stale = false,
        )
        return WidgetBitmapRenderer.render(
            context = localized,
            state = state,
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
        ).bitmap
    }
}
