// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** Shared text formatting for the weather bitmap and TalkBack description. */
object WeatherWidgetText {

    fun conditionLabel(condition: Condition): String = when (condition) {
        Condition.CLEAR -> "clear"
        Condition.PARTLY_CLOUDY -> "partly cloudy"
        Condition.CLOUDY -> "cloudy"
        Condition.FOG -> "fog"
        Condition.DRIZZLE -> "drizzle"
        Condition.RAIN -> "rain"
        Condition.HEAVY_RAIN -> "heavy rain"
        Condition.SNOW -> "snow"
        Condition.SLEET -> "sleet"
        Condition.HAIL -> "hail"
        Condition.THUNDER -> "thunder"
        Condition.WIND -> "wind"
        Condition.UNKNOWN -> "unknown"
    }

    fun today(nowMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate {
        return java.time.Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    }

    fun dayLabel(
        context: Context,
        daily: Daily,
        today: LocalDate,
        locale: Locale = Locale.getDefault(),
    ): String {
        val date = parseDate(daily.date)
        if (date != null && date == today) {
            return context.getString(R.string.widget_today)
        }
        if (date != null) {
            return DateTimeFormatter.ofPattern("EEE", locale).format(date)
        }
        return daily.date.take(3)
    }

    fun parseDate(value: String): LocalDate? {
        return try {
            LocalDate.parse(value)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun currentLine(
        snapshot: WeatherSnapshot,
        unit: TemperatureUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        val place = snapshot.place.name.trim().ifEmpty { "—" }
        return "$place ${unit.formatDegree(snapshot.current.tempC, locale)}"
    }

    fun rangeLine(
        daily: Daily,
        unit: TemperatureUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        return "${unit.formatDegree(daily.maxC, locale)}/${unit.formatDegree(daily.minC, locale)}"
    }

    private fun speechTemp(tempC: Double, unit: TemperatureUnit): String {
        return "${unit.fromCelsius(tempC)}${unit.degreeSymbol}"
    }

    /** Full weather text for TalkBack, including all forecast days and staleness. */
    fun contentDescription(
        context: Context,
        snapshot: WeatherSnapshot?,
        stale: Boolean,
        unit: TemperatureUnit,
        nowMillis: Long,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (snapshot == null) {
            return context.getString(R.string.widget_content_description_empty)
        }
        val today = today(nowMillis, zoneId)
        val current = snapshot.current
        val parts = mutableListOf<String>()
        parts += "${
            snapshot.place.name.trim().ifEmpty { "Unknown place" }
        }: ${conditionLabel(current.condition)}, ${speechTemp(current.tempC, unit)}."
        val forecast = snapshot.daily.take(5).joinToString("; ") { daily ->
            val label = dayLabel(context, daily, today, locale)
            "$label ${conditionLabel(daily.condition)}, " +
                "max ${speechTemp(daily.maxC, unit)}, min ${speechTemp(daily.minC, unit)}"
        }
        if (forecast.isNotEmpty()) {
            parts += "Forecast: $forecast."
        }
        if (stale) {
            parts += context.getString(R.string.widget_content_description_stale)
        }
        return parts.joinToString(" ")
    }
}
