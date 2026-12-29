// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

@Serializable
data class OpenMeteoResponseDto(
    val timezone: String? = null,
    @SerialName("utc_offset_seconds") val utcOffsetSeconds: Int? = null,
    val current: OpenMeteoCurrentDto? = null,
    val daily: OpenMeteoDailyDto? = null,
    val hourly: OpenMeteoHourlyDto? = null,
)

@Serializable
data class OpenMeteoCurrentDto(
    @SerialName("temperature_2m") val temperature2m: Double? = null,
    @SerialName("weather_code") val weatherCode: Int? = null,
    @SerialName("is_day") val isDay: Int? = null,
    @SerialName("apparent_temperature") val apparentTemperature: Double? = null,
    @SerialName("relative_humidity_2m") val relativeHumidity2m: Double? = null,
    @SerialName("wind_speed_10m") val windSpeed10m: Double? = null,
    @SerialName("wind_direction_10m") val windDirection10m: Double? = null,
    @SerialName("pressure_msl") val pressureMsl: Double? = null,
    @SerialName("uv_index") val uvIndex: Double? = null,
)

@Serializable
data class OpenMeteoDailyDto(
    val time: List<JsonElement?>? = null,
    @SerialName("temperature_2m_max") val temperature2mMax: List<Double?>? = null,
    @SerialName("temperature_2m_min") val temperature2mMin: List<Double?>? = null,
    @SerialName("weather_code") val weatherCode: List<Int?>? = null,
)

/**
 * Both values describe the preceding hour ("Preceding hour sum",
 * "of the preceding hour" in Open-Meteo's documentation): the one stamped
 * 14:00 covers 13:00 to 14:00.
 */
@Serializable
data class OpenMeteoHourlyDto(
    val time: List<JsonElement?>? = null,
    val precipitation: List<Double?>? = null,
    @SerialName("precipitation_probability")
    val precipitationProbability: List<Double?>? = null,
)

object OpenMeteoParser {

    val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    const val MIN_DAILY_DAYS = 5
    private const val HOUR_MILLIS = 3_600_000L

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

        // The whole answer uses this one offset, also for the days after a time change,
        // and an old phone may not know the name of the time zone.
        val offset = dto.utcOffsetSeconds
            ?.let { runCatching { ZoneOffset.ofTotalSeconds(it) }.getOrNull() }
        val namedZone = dto.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() }
        val answerZone = offset ?: namedZone ?: ZoneOffset.UTC
        val placeZone = namedZone ?: answerZone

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
            val date = parseDailyDate(times[i], answerZone, i)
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

        val precip = parsePrecipWindow(dto.hourly, answerZone, placeZone, nowMillis)

        return WeatherSnapshot(
            place = place,
            current = Current(
                tempC = temp,
                condition = OpenMeteoMapping.conditionForWmo(code),
                isDay = isDay,
                feelsLikeC = current.apparentTemperature,
                humidity = current.relativeHumidity2m,
                windSpeedKmh = current.windSpeed10m,
                windDirDeg = current.windDirection10m,
                pressureHpa = current.pressureMsl,
                uv = current.uvIndex,
            ),
            daily = daily,
            updatedAt = nowMillis,
            source = WeatherSource.OPEN_METEO,
            precip = precip,
        )
    }

    private fun parseDailyDate(element: JsonElement?, zone: ZoneId, index: Int): String {
        if (element == null || element is JsonNull) {
            throw EmptyDataException("Open-Meteo daily time is null at index $index")
        }
        val primitive = element as? JsonPrimitive
            ?: throw EmptyDataException("Open-Meteo daily time has invalid type at index $index")
        val content = primitive.contentOrNull?.trim().orEmpty()
        if (content.isEmpty()) {
            throw EmptyDataException("Open-Meteo daily time is null at index $index")
        }
        if (primitive.isString) {
            return content
        }
        val seconds = content.toLongOrNull()
            ?: throw EmptyDataException("Open-Meteo daily time is invalid at index $index")
        return Instant.ofEpochSecond(seconds).atZone(zone).toLocalDate().toString()
    }

    private fun parsePrecipWindow(
        hourly: OpenMeteoHourlyDto?,
        answerZone: ZoneId,
        placeZone: ZoneId,
        nowMillis: Long,
    ): PrecipWindow? {
        val times = hourly?.time ?: return null
        val precipitation = hourly.precipitation ?: return null
        if (times.isEmpty()) return null
        val probability = hourly.precipitationProbability
        val slots = times.indices.mapNotNull { i ->
            val endMillis = parseHourMillis(times.getOrNull(i), answerZone) ?: return@mapNotNull null
            HourlyPrecipitation(
                timeMillis = endMillis - HOUR_MILLIS,
                precipitationMm = precipitation.getOrNull(i),
                probabilityPercent = probability?.getOrNull(i),
            )
        }
        if (slots.isEmpty() || slots.none { it.precipitationMm != null }) return null
        return precipitationWindow(slots, nowMillis, placeZone)
    }

    private fun parseHourMillis(element: JsonElement?, zone: ZoneId): Long? {
        if (element == null || element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        val content = primitive.contentOrNull?.trim().orEmpty()
        if (content.isEmpty()) return null
        if (!primitive.isString) {
            val seconds = content.toLongOrNull() ?: return null
            return seconds * 1000L
        }
        runCatching { Instant.parse(content).toEpochMilli() }.getOrNull()?.let { return it }
        return runCatching {
            LocalDateTime.parse(content).atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }
}
