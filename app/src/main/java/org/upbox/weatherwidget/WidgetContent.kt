// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.PressureUnit
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WindUnit
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Resolved, localized labels used by the standalone widget bitmap and planner. */
data class WidgetStrings(
    val today: String,
    val stale: String,
    val noData: String,
    val noWeatherData: String,
    val directions: List<String>,
    val conditions: Map<Condition, String>,
    val metricLabels: Map<DetailMetric, String>,
    val precipitation: PrecipitationStrings,
    val a11yRoot: String,
    val a11yTime: String,
    val a11yDate: String,
    val a11yWeather: String,
    val a11yDegrees: String,
    val a11yForecast: String,
    val a11yDetail: String,
    val a11yDetails: String,
    val a11yStale: String,
    val a11yNoForecast: String,
    val tapClock: String,
    val tapDate: String,
    val tapWeather: String,
    val tapForecast: String,
    val placeholder: String = "--",
) {
    fun conditionLabel(condition: Condition): String =
        conditions[condition] ?: condition.name.lowercase().replace('_', ' ')

    fun metricLabel(metric: DetailMetric): String = metricLabels[metric] ?: metric.key
}

/** Resolved content of one detail-row slot. */
data class WidgetDetailContent(
    val metric: DetailMetric,
    val iconName: String?,
    val text: String,
    /** The same value in fewer characters, for narrow rows. */
    val shortText: String = text,
    /** [text] and [shortText] in full words for the screen reader. */
    val spoken: String = text,
    val spokenShort: String = shortText,
    /** Must not be hidden by the layout. */
    val essential: Boolean = false,
    /** What this value can look like in any weather. */
    val reference: List<String> = listOf(shortText),
)

/** The eight compass sectors used by the wind metric (meteorological direction, from). */
enum class CompassSector(val index: Int, val iconName: String, val labelKey: String) {
    N(0, "wind_n", "N"),
    NE(1, "wind_ne", "NE"),
    E(2, "wind_e", "E"),
    SE(3, "wind_se", "SE"),
    S(4, "wind_s", "S"),
    SW(5, "wind_sw", "SW"),
    W(6, "wind_w", "W"),
    NW(7, "wind_nw", "NW"),
}

/** Formatting and metric computation for the standalone widget detail row. */
object WidgetDetail {
    const val PLACEHOLDER = WidgetLabels.PLACEHOLDER

    fun compassSector(degrees: Double): CompassSector {
        val normalized = ((degrees % 360.0) + 360.0) % 360.0
        val index = (((normalized + 22.5) / 45.0).toInt()) % 8
        return CompassSector.entries[index]
    }

    /** Standard Beaufort scale from wind speed in km/h (integer km/h thresholds). */
    fun beaufort(kmh: Double): Int {
        val speed = kmh.coerceAtLeast(0.0)
        return when {
            speed < 1.0 -> 0
            speed < 6.0 -> 1
            speed < 12.0 -> 2
            speed < 20.0 -> 3
            speed < 29.0 -> 4
            speed < 39.0 -> 5
            speed < 50.0 -> 6
            speed < 62.0 -> 7
            speed < 75.0 -> 8
            speed < 89.0 -> 9
            speed < 103.0 -> 10
            speed < 118.0 -> 11
            else -> 12
        }
    }

    fun windSpeedValue(kmh: Double, unit: WindUnit): Int = when (unit) {
        WindUnit.KMH -> kmh.coerceAtLeast(0.0).roundToInt()
        WindUnit.BEAUFORT -> beaufort(kmh)
    }

    /** Localized compass label followed by the speed in the selected unit, e.g. "SW 19". */
    fun windText(
        windDirDegrees: Double?,
        windSpeedKmh: Double?,
        unit: WindUnit,
        directionLabels: List<String>,
    ): String {
        if (windDirDegrees == null || windSpeedKmh == null) return PLACEHOLDER
        val sector = compassSector(windDirDegrees)
        val label = directionLabels.getOrNull(sector.index) ?: sector.iconName
        return "$label ${windSpeedValue(windSpeedKmh, unit)}"
    }

    /**
     * Texts [metric] can show in any weather, with these settings. The row is
     * sized for them, so it does not change with the current values.
     */
    fun referenceTexts(
        metric: DetailMetric,
        windUnit: WindUnit,
        temperatureUnit: TemperatureUnit,
        pressureUnit: PressureUnit,
        directionLabels: List<String>,
        precipitation: PrecipitationWording,
        locale: Locale,
    ): List<String> = when (metric) {
        DetailMetric.NONE -> emptyList()
        DetailMetric.FEELS_LIKE -> listOf(-20.0, 40.0).map { temperatureUnit.formatDegree(it, locale) }
        DetailMetric.HUMIDITY -> listOf("100%")
        DetailMetric.WIND -> CompassSector.entries.map { sector ->
            windText(sector.index * 45.0, 120.0, windUnit, directionLabels)
        }
        DetailMetric.PRECIPITATION -> precipitation.shortForms()
        DetailMetric.PRESSURE -> listOf(pressureUnit.formatFromHpa(1040.0, locale))
        DetailMetric.UV -> listOf("11")
    } + PLACEHOLDER

    fun contents(
        snapshot: WeatherSnapshot?,
        settings: WidgetDisplaySettings,
        temperatureUnit: TemperatureUnit,
        directionLabels: List<String>,
        is24Hour: Boolean,
        nowMillis: Long,
        zoneId: ZoneId,
        precipitationStrings: PrecipitationStrings,
        locale: Locale = Locale.US,
        pressureUnit: PressureUnit = settings.pressureUnit,
    ): List<WidgetDetailContent> {
        val precipitation = PrecipitationWording(precipitationStrings, is24Hour, locale)
        return settings.normalizedSlots().map { metric ->
            contentFor(
                metric,
                snapshot,
                settings.windUnit,
                temperatureUnit,
                directionLabels,
                nowMillis,
                zoneId,
                precipitation,
                locale,
                pressureUnit,
            ).copy(
                reference = referenceTexts(
                    metric,
                    settings.windUnit,
                    temperatureUnit,
                    pressureUnit,
                    directionLabels,
                    precipitation,
                    locale,
                ),
            )
        }
    }

    private fun contentFor(
        metric: DetailMetric,
        snapshot: WeatherSnapshot?,
        windUnit: WindUnit,
        temperatureUnit: TemperatureUnit,
        directionLabels: List<String>,
        nowMillis: Long,
        zoneId: ZoneId,
        precipitation: PrecipitationWording,
        locale: Locale,
        pressureUnit: PressureUnit,
    ): WidgetDetailContent {
        if (metric == DetailMetric.NONE) {
            return WidgetDetailContent(metric, null, "")
        }
        if (snapshot == null) {
            return WidgetDetailContent(metric, null, PLACEHOLDER)
        }
        val current = snapshot.current
        return when (metric) {
            DetailMetric.NONE -> WidgetDetailContent(metric, null, "")
            DetailMetric.FEELS_LIKE -> WidgetDetailContent(
                metric,
                "feels",
                current.feelsLikeC?.let { temperatureUnit.formatDegree(it, locale) } ?: PLACEHOLDER,
            )
            DetailMetric.HUMIDITY -> WidgetDetailContent(
                metric,
                "humidity",
                current.humidity?.let { "${it.roundToInt()}%" } ?: PLACEHOLDER,
            )
            DetailMetric.WIND -> {
                val direction = current.windDirDeg
                val sector = direction?.let { compassSector(it) }
                WidgetDetailContent(
                    metric,
                    sector?.iconName,
                    windText(direction, current.windSpeedKmh, windUnit, directionLabels),
                )
            }
            DetailMetric.PRECIPITATION -> {
                val state = PrecipitationState.of(snapshot.precip, nowMillis, zoneId)
                val value = precipitation.describe(state)
                WidgetDetailContent(
                    metric = metric,
                    iconName = "precip",
                    text = value.text,
                    shortText = value.short,
                    spoken = value.spoken,
                    spokenShort = value.spokenShort,
                    essential = state.isTimed,
                )
            }
            DetailMetric.PRESSURE -> WidgetDetailContent(
                metric,
                "pressure",
                current.pressureHpa?.let { pressureUnit.formatFromHpa(it, locale) } ?: PLACEHOLDER,
            )
            DetailMetric.UV -> WidgetDetailContent(
                metric,
                "uv",
                current.uv?.let { it.roundToInt().toString() } ?: PLACEHOLDER,
            )
        }
    }
}

/** Locale-aware clock, date and weekday labels (pure Java time; no Android types). */
object WidgetLabels {
    const val DATE_SKELETON = "EEE d MMM"
    const val WEEKDAY_SKELETON = "EEE"
    const val PLACEHOLDER = "--"

    /** Formats 24h as "09:05" and 12h in the locale's localized AM/PM form. */
    fun formatClock(
        hour: Int,
        minute: Int,
        locale: Locale,
        is24Hour: Boolean,
    ): String {
        if (is24Hour) {
            return String.format(locale, "%02d:%02d", hour, minute)
        }
        return DateTimeFormatter.ofPattern("h:mm a", locale).format(LocalTime.of(hour, minute))
    }

    /**
     * Formats [nowMillis] with the CLDR best pattern from
     * android.text.format.DateFormat.getBestDateTimePattern.
     */
    fun formatDate(
        nowMillis: Long,
        locale: Locale,
        bestPattern: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val formatter = SimpleDateFormat(bestPattern, locale)
        formatter.timeZone = TimeZone.getTimeZone(zoneId)
        return formatter.format(Date(nowMillis))
    }

    /** Today's localized label or the localized short weekday; malformed dates use "--". */
    fun dayLabel(
        date: String,
        today: LocalDate,
        locale: Locale,
        todayLabel: String,
        weekdayPattern: String = WEEKDAY_SKELETON,
    ): String {
        val parsed = parseDate(date) ?: return PLACEHOLDER
        if (parsed == today) return todayLabel
        return DateTimeFormatter.ofPattern(weekdayPattern, locale).format(parsed)
    }

    fun parseDate(value: String): LocalDate? {
        return try {
            LocalDate.parse(value.trim())
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun tempRange(
        maxC: Double,
        minC: Double,
        unit: TemperatureUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        return "${unit.formatDegree(maxC, locale)}/${unit.formatDegree(minC, locale)}"
    }

    fun currentLine(
        placeName: String?,
        tempC: Double,
        unit: TemperatureUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        val place = placeName?.trim().orEmpty().ifEmpty { PLACEHOLDER }
        return "$place ${unit.formatDegree(tempC, locale)}"
    }
}
