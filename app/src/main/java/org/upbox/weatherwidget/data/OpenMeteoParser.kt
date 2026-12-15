// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class OpenMeteoResponseDto(
    val current: OpenMeteoCurrentDto? = null,
    val daily: OpenMeteoDailyDto? = null,
)

@Serializable
data class OpenMeteoCurrentDto(
    @SerialName("temperature_2m") val temperature2m: Double? = null,
    @SerialName("weather_code") val weatherCode: Int? = null,
    @SerialName("is_day") val isDay: Int? = null,
)

@Serializable
data class OpenMeteoDailyDto(
    val time: List<String?>? = null,
    @SerialName("temperature_2m_max") val temperature2mMax: List<Double?>? = null,
    @SerialName("temperature_2m_min") val temperature2mMin: List<Double?>? = null,
    @SerialName("weather_code") val weatherCode: List<Int?>? = null,
)

object OpenMeteoParser {

    val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    const val MIN_DAILY_DAYS = 5

    fun parse(
        jsonText: String,
        place: Place,
        nowMillis: Long,
        json: Json = defaultJson,
    ): WeatherSnapshot {
        val dto = try {
            json.decodeFromString<OpenMeteoResponseDto>(jsonText)
        } catch (e: Exception) {
            throw ParseException("Could not parse Open-Meteo JSON: ${e.message}", e)
        }

        val current = dto.current
            ?: throw EmptyDataException("Open-Meteo response has no current data")
        val temp = current.temperature2m
            ?: throw EmptyDataException("Open-Meteo current temperature is missing")
        val code = current.weatherCode
            ?: throw EmptyDataException("Open-Meteo current weather_code is missing")
        val isDay = (current.isDay ?: 1) != 0

        val times = dto.daily?.time
            ?: throw EmptyDataException("Open-Meteo response has no daily data")
        val maxes = dto.daily.temperature2mMax
            ?: throw EmptyDataException("Open-Meteo daily temperature_2m_max is missing")
        val mins = dto.daily.temperature2mMin
            ?: throw EmptyDataException("Open-Meteo daily temperature_2m_min is missing")
        val codes = dto.daily.weatherCode
            ?: throw EmptyDataException("Open-Meteo daily weather_code is missing")

        if (times.size != maxes.size || times.size != mins.size || times.size != codes.size) {
            throw EmptyDataException("Open-Meteo daily arrays have mismatched lengths")
        }
        val daily = times.indices.map { i ->
            val date = times[i]
                ?: throw EmptyDataException("Open-Meteo daily time is null at index $i")
            val max = maxes[i]
                ?: throw EmptyDataException("Open-Meteo daily max is null at index $i")
            val min = mins[i]
                ?: throw EmptyDataException("Open-Meteo daily min is null at index $i")
            val wmo = codes[i]
                ?: throw EmptyDataException("Open-Meteo daily weather_code is null at index $i")
            Daily(
                date = date,
                maxC = max,
                minC = min,
                condition = OpenMeteoMapping.conditionForWmo(wmo),
            )
        }
        if (daily.size < MIN_DAILY_DAYS) {
            throw EmptyDataException(
                "Open-Meteo has ${daily.size} daily entries (need at least $MIN_DAILY_DAYS)",
            )
        }

        return WeatherSnapshot(
            place = place,
            current = Current(
                tempC = temp,
                condition = OpenMeteoMapping.conditionForWmo(code),
                isDay = isDay,
            ),
            daily = daily,
            updatedAt = nowMillis,
            source = WeatherSource.OPEN_METEO,
        )
    }
}
