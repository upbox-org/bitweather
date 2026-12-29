// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Own DTOs for the Breezy data-sharing JSON payload (contract, not copied code). */
@Serializable
data class BreezyWeatherDto(
    val refreshTime: Long? = null,
    val current: BreezyCurrentDto? = null,
    val daily: List<BreezyDailyDto>? = null,
    val hourly: List<BreezyHourlyDto>? = null,
    val sources: Map<String, BreezySourceDto?>? = null,
)

@Serializable
data class BreezySourceDto(
    val text: String? = null,
)

@Serializable
data class BreezyCurrentDto(
    val weatherCode: String? = null,
    val temperature: BreezyTemperatureDto? = null,
    val wind: BreezyWindDto? = null,
    val uV: BreezyUnitDto? = null,
    val relativeHumidity: BreezyUnitDto? = null,
    val pressure: BreezyUnitDto? = null,
)

@Serializable
data class BreezyTemperatureDto(
    val temperature: BreezyUnitDto? = null,
    val sourceFeelsLike: BreezyUnitDto? = null,
    val computedApparent: BreezyUnitDto? = null,
)

@Serializable
data class BreezyUnitDto(
    val value: Double? = null,
    val unit: String? = null,
)

@Serializable
data class BreezyWindDto(
    val degree: Double? = null,
    val speed: BreezyUnitDto? = null,
    val gusts: BreezyUnitDto? = null,
)

@Serializable
data class BreezyPrecipitationDto(
    val total: BreezyUnitDto? = null,
)

@Serializable
data class BreezyPrecipitationProbabilityDto(
    val total: BreezyUnitDto? = null,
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
    val precipitation: BreezyPrecipitationDto? = null,
    val precipitationProbability: BreezyPrecipitationProbabilityDto? = null,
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
        locationId: String? = null,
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

        val zone = zoneFor(timeZoneId)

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
            throw BreezyTooFewDaysException(daily.size, MIN_DAILY_DAYS)
        }

        val nearestHour = dto.hourly
            .orEmpty()
            .minByOrNull { abs(it.date - nowMillis) }
        val isDay = nearestHour?.isDaylight ?: true

        val updatedAt = dto.refreshTime?.takeIf { it > 0 } ?: nowMillis

        val feelsLikeUnit = currentDto.temperature?.sourceFeelsLike
            ?.takeIf { it.value != null }
            ?: currentDto.temperature?.computedApparent?.takeIf { it.value != null }
        val feelsLikeC = feelsLikeUnit?.let { toCelsius(it.value!!, it.unit) }
        val humidity = percentValue(currentDto.relativeHumidity)
        val windSpeedKmh = speedToKmh(currentDto.wind?.speed)
        val windDirDeg = currentDto.wind?.degree
            ?.takeIf { it in 0.0..360.0 }
            ?.let { ((it % 360.0) + 360.0) % 360.0 }
        val pressureHpa = pressureToHpa(currentDto.pressure)
        val uv = currentDto.uV?.let { unit ->
            val value = unit.value ?: return@let null
            val id = unit.unit?.trim()?.lowercase()
            if (id == null || id == "uvi") value else null
        }

        val hourly = dto.hourly.orEmpty()
        val slots = hourly.map { hour ->
            HourlyPrecipitation(
                timeMillis = hour.date,
                precipitationMm = precipitationToMm(hour.precipitation?.total),
                probabilityPercent = percentValue(hour.precipitationProbability?.total),
            )
        }.let { if (stampsEndOfHour(locationId, dto.sources)) hoursBeforeStamp(it) else it }
        val precip = if (slots.any { it.precipitationMm != null }) {
            precipitationWindow(slots, nowMillis, zone)
        } else {
            null
        }

        return WeatherSnapshot(
            place = place,
            current = Current(
                tempC = currentTempC,
                condition = BreezyMapping.condition(currentDto.weatherCode),
                isDay = isDay,
                feelsLikeC = feelsLikeC,
                humidity = humidity,
                windSpeedKmh = windSpeedKmh,
                windDirDeg = windDirDeg,
                pressureHpa = pressureHpa,
                uv = uv,
            ),
            daily = daily,
            updatedAt = updatedAt,
            source = WeatherSource.BREEZY,
            precip = precip,
        )
    }

    /** The place's time zone, or the phone's own when the phone does not know that name. */
    fun zoneFor(timeZoneId: String): ZoneId = try {
        ZoneId.of(timeZoneId)
    } catch (_: DateTimeException) {
        ZoneId.systemDefault()
    }

    /**
     * Breezy passes on the time stamps of its forecast source, which may mark the end of
     * an hour. The [locationId] ends with the id of that source, except for the current
     * position; there only the attribution tells it.
     */
    private fun stampsEndOfHour(
        locationId: String?,
        sources: Map<String, BreezySourceDto?>?,
    ): Boolean {
        locationId?.split('&')?.getOrNull(2)?.let { return it in END_OF_HOUR_SOURCES }
        val attribution = sources?.get("forecast")?.text?.trim() ?: return false
        return END_OF_HOUR_SOURCES.values.any { attribution.startsWith(it) }
    }

    private fun percentValue(unit: BreezyUnitDto?): Double? {
        val value = unit?.value ?: return null
        val id = unit.unit?.trim()?.lowercase()
        return if (id == null || id == "percent" || id == "%") value else null
    }

    private fun speedToKmh(unit: BreezyUnitDto?): Double? {
        val value = unit?.value ?: return null
        return when (unit.unit?.trim()?.lowercase()) {
            "kph", "kmh", "km/h" -> value
            "mps" -> value * 3.6
            "mph" -> value * 1.609344
            "kn" -> value * 1.852
            "ftps" -> value * 1.09728
            "cmps" -> value * 0.036
            else -> null
        }
    }

    private fun pressureToHpa(unit: BreezyUnitDto?): Double? {
        val value = unit?.value ?: return null
        return when (unit.unit?.trim()?.lowercase()) {
            "hpa", "mb" -> value
            "pa" -> value / 100.0
            "kpa" -> value * 10.0
            "mmhg" -> value * 1.333223684
            "inhg" -> value * 33.8638866667
            "atm" -> value * 1013.25
            "kgfpsqcm" -> value * 980.665
            else -> null
        }
    }

    private fun precipitationToMm(unit: BreezyUnitDto?): Double? {
        val value = unit?.value ?: return null
        return when (unit.unit?.trim()?.lowercase()) {
            "mm", "lpsqm" -> value
            "cm" -> value * 10.0
            "in" -> value * 25.4
            "microm" -> value / 1000.0
            else -> null
        }
    }

    private fun toCelsius(value: Double, unit: String?): Double {
        return when (unit?.trim()?.lowercase()) {
            "f" -> (value - 32.0) * 5.0 / 9.0
            "k" -> value - 273.15
            else -> value
        }
    }

    const val MIN_DAILY_DAYS = 5

    /**
     * Weather services proven to stamp an hour with its end: Breezy's source id and the
     * start of the attribution. Proofs: docs/BREEZY_PROVIDER.md.
     */
    private val END_OF_HOUR_SOURCES = mapOf(
        "openmeteo" to "Open-Meteo",
        "brightsky" to "Bright Sky",
        "smhi" to "SMHI",
        "geosphereat" to "GeoSphere Austria",
        // One value every 3 hours, for the 3 hours before the stamp.
        "openweather" to "OpenWeather",
    )
}
