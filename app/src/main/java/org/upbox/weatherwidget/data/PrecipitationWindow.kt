// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Serializable
data class PrecipWindow(
    val probMax: Int? = null,
    val startsAt: String? = null,
    val endsAt: String? = null,
    val ongoing: Boolean = false,
)

/**
 * One hour of precipitation. [timeMillis] is the start of the hour the values
 * cover. Weather services that stamp an hour with its end are shifted by their
 * parser.
 */
data class HourlyPrecipitation(
    val timeMillis: Long,
    val precipitationMm: Double?,
    val probabilityPercent: Double? = null,
)

const val WET_HOUR_THRESHOLD_MM = 0.1
const val PRECIP_WINDOW_HOURS = 12L

private val ISO_OFFSET_SECONDS: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")

/**
 * Pure precipitation-window rule (no Android types).
 *
 * Looks at the 12 hourly buckets starting with the hour containing [nowMillis]
 * in [zone]. An hour is wet when its precipitation is >= 0.1 mm. Missing
 * precipitation values are treated as not wet. The precipitation window is
 * evaluated over that window only; a wet run that reaches the window edge has
 * an unknown end (null).
 */
fun precipitationWindow(
    hourly: List<HourlyPrecipitation>,
    nowMillis: Long,
    zone: ZoneId,
): PrecipWindow {
    val currentHour = Instant.ofEpochMilli(nowMillis).atZone(zone)
        .withMinute(0)
        .withSecond(0)
        .withNano(0)

    val slotStarts = (0 until PRECIP_WINDOW_HOURS.toInt()).map { offset ->
        currentHour.plusHours(offset.toLong())
    }
    val slotStartMillis = slotStarts.map { it.toInstant().toEpochMilli() }

    val byHour = HashMap<Long, HourlyPrecipitation>()
    for (slot in hourly) {
        val hourStart = Instant.ofEpochMilli(slot.timeMillis).atZone(zone)
            .withMinute(0)
            .withSecond(0)
            .withNano(0)
            .toInstant()
            .toEpochMilli()
        byHour[hourStart] = slot
    }

    val wet = slotStartMillis.map { start ->
        val precipitation = byHour[start]?.precipitationMm
        precipitation != null && precipitation >= WET_HOUR_THRESHOLD_MM
    }

    val probabilities = slotStartMillis.mapNotNull { start ->
        byHour[start]?.probabilityPercent
    }
    val probMax = probabilities.maxOrNull()?.roundToInt()

    val ongoing = wet[0]
    val startsAt: String?
    val endsAt: String?
    if (ongoing) {
        startsAt = null
        val firstDry = (1 until wet.size).firstOrNull { !wet[it] }
        endsAt = firstDry?.let { format(slotStarts[it]) }
    } else {
        val firstWet = wet.indexOfFirst { it }
        if (firstWet < 0) {
            startsAt = null
            endsAt = null
        } else {
            startsAt = format(slotStarts[firstWet])
            val firstDryAfter = (firstWet + 1 until wet.size).firstOrNull { !wet[it] }
            endsAt = firstDryAfter?.let { format(slotStarts[it]) }
        }
    }

    return PrecipWindow(
        probMax = probMax,
        startsAt = startsAt,
        endsAt = endsAt,
        ongoing = ongoing,
    )
}

private fun format(time: ZonedDateTime): String = time.format(ISO_OFFSET_SECONDS)
