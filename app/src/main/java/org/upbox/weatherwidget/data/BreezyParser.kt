// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs

/** Own DTOs for the Breezy data-sharing JSON payload (contract, not copied code). */
@Serializable
data class BreezyWeatherDto(
    val refreshTime: Long? = null,
    val current: BreezyCurrentDto? = null,
    val daily: List<BreezyDailyDto>? = null,
    val hourly: List<BreezyHourlyDto>? = null,
)

@Serializable
data class BreezyCurrentDto(
    val weatherCode: String? = null,
    val temperature: BreezyTemperatureDto? = null,
)

@Serializable
data class BreezyTemperatureDto(
    val temperature: BreezyUnitDto? = null,
)

@Serializable
data class BreezyUnitDto(
    val value: Double? = null,
    val unit: String? = null,
)

@Serializable
data class BreezyDailyDto(
    val date: Long,
    val day: BreezyHalfDayDto? = null,
    val night: BreezyHalfDayDto? = null,
)

@Serializable
data class BreezyHalfDayDto(
    val weatherCode: String? = null,
    val temperature: BreezyTemperatureDto? = null,
)

@Serializable
data class BreezyHourlyDto(
    val date: Long,
    val isDaylight: Boolean = true,
    val weatherCode: String? = null,
)

object BreezyParser {

    val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    fun parse(
        jsonText: String,
        place: Place,
        timeZoneId: String,
        nowMillis: Long,
        json: Json = defaultJson,
    ): WeatherSnapshot {
        val dto = try {
            json.decodeFromString<BreezyWeatherDto>(jsonText)
        } catch (e: Exception) {
            throw ParseException("Could not parse Breezy weather JSON: ${e.message}", e)
        }

        val currentDto = dto.current
            ?: throw EmptyDataException("Breezy weather has no current data")
        val currentUnit = currentDto.temperature?.temperature
            ?: throw EmptyDataException("Breezy weather has no current temperature")
        val currentTemp = currentUnit.value
            ?: throw EmptyDataException("Breezy weather has no current temperature")
        val currentTempC = toCelsius(currentTemp, currentUnit.unit)

        val zone = try {
            ZoneId.of(timeZoneId)
        } catch (_: DateTimeException) {
            ZoneOffset.UTC
        }

        val daily = dto.daily.orEmpty().mapNotNull { day ->
            val dayTemp = day.day?.temperature?.temperature
            val nightTemp = day.night?.temperature?.temperature
            val temps = listOfNotNull(
                dayTemp?.let { t -> t.value?.let { toCelsius(it, t.unit) } },
                nightTemp?.let { t -> t.value?.let { toCelsius(it, t.unit) } },
            )
            if (temps.isEmpty()) return@mapNotNull null
            val conditionCode = day.day?.weatherCode ?: day.night?.weatherCode
            val date = Instant.ofEpochMilli(day.date).atZone(zone).toLocalDate().toString()
            Daily(
                date = date,
                maxC = temps.max(),
                minC = temps.min(),
                condition = BreezyMapping.condition(conditionCode),
            )
        }
        if (daily.size < MIN_DAILY_DAYS) {
            throw EmptyDataException(
                "Breezy weather has ${daily.size} daily entries (need at least $MIN_DAILY_DAYS)",
            )
        }

        val nearestHour = dto.hourly
            .orEmpty()
            .minByOrNull { abs(it.date - nowMillis) }
        val isDay = nearestHour?.isDaylight ?: true

        val updatedAt = dto.refreshTime?.takeIf { it > 0 } ?: nowMillis

        return WeatherSnapshot(
            place = place,
            current = Current(
                tempC = currentTempC,
                condition = BreezyMapping.condition(currentDto.weatherCode),
                isDay = isDay,
            ),
            daily = daily,
            updatedAt = updatedAt,
            source = WeatherSource.BREEZY,
        )
    }

    private fun toCelsius(value: Double, unit: String?): Double {
        return when (unit?.trim()?.lowercase()) {
            "f" -> (value - 32.0) * 5.0 / 9.0
            "k" -> value - 273.15
            else -> value
        }
    }

    const val MIN_DAILY_DAYS = 5
}
