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
    /** Highest probability inside the wet run; only for the widget, not part of the provider. */
    val runProbMax: Int? = null,
    /** End of the hours this window was computed for; only for the widget. */
    val validUntil: String? = null,
    /**
     * Chances of the 12 hourly slots in percent, or null per slot. The first
     * slot starts 12 hours before [validUntil]. Only for the widget, not part
     * of the provider.
     */
    val slotProbabilities: List<Int?>? = null,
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
private const val MAX_GAP_HOURS = 3
private const val HOUR_MILLIS = 3_600_000L

/**
 * Turns values stamped with the end of the time they cover into hours stamped with
 * their start. A value covers the time since the stamp before it, at most
 * [MAX_GAP_HOURS], so the value of a 3-hour step becomes three hours.
 */
fun hoursBeforeStamp(stamped: List<HourlyPrecipitation>): List<HourlyPrecipitation> {
    val sorted = stamped.sortedBy { it.timeMillis }
    val steps = sorted.zipWithNext { a, b -> ((b.timeMillis - a.timeMillis) / HOUR_MILLIS).toInt() }
    return sorted.flatMapIndexed { index, value ->
        val step = steps.getOrNull(maxOf(index - 1, 0)) ?: 1
        (step.coerceIn(1, MAX_GAP_HOURS) downTo 1).map { value.copy(timeMillis = value.timeMillis - it * HOUR_MILLIS) }
    }
}

private val ISO_OFFSET_SECONDS: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")

/**
 * Pure precipitation-window rule (no Android types).
 *
 * Looks at the 12 hourly buckets starting with the hour containing [nowMillis]
 * in [zone]. An hour is wet when its precipitation is >= 0.1 mm. An hour without
 * a precipitation value is dry, because some services leave out the zero. An
 * hour that is not in the list at all, as with 3-hour steps, counts like the last
 * hour before it, at most [MAX_GAP_HOURS] back; further away it is unknown. A wet
 * run ends with the first hour known to be dry. If there is none in the window,
 * its end is unknown (null).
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

    val slots = slotStartMillis.map { start ->
        (0..MAX_GAP_HOURS).firstNotNullOfOrNull { byHour[start - it * HOUR_MILLIS] }
    }
    val wet = slots.map { slot -> slot?.let { (it.precipitationMm ?: 0.0) >= WET_HOUR_THRESHOLD_MM } }

    val probabilities = slots.mapNotNull { it?.probabilityPercent }
    val probMax = probabilities.maxOrNull()?.roundToInt()
    val slotProbabilities = slots.map { it?.probabilityPercent?.roundToInt() }

    // From the first wet hour on, up to the first hour known to be dry.
    val run = wet.withIndex().dropWhile { it.value != true }.takeWhile { it.value != false }
    val runProbMax = run.mapNotNull { slots[it.index]?.probabilityPercent }.maxOrNull()?.roundToInt()

    val ongoing = wet[0] == true
    val startsAt: String?
    val endsAt: String?
    if (ongoing) {
        startsAt = null
        val firstDry = (1 until wet.size).firstOrNull { wet[it] == false }
        endsAt = firstDry?.let { format(slotStarts[it]) }
    } else {
        val firstWet = wet.indexOfFirst { it == true }
        if (firstWet < 0) {
            startsAt = null
            endsAt = null
        } else {
            startsAt = format(slotStarts[firstWet])
            val firstDryAfter = (firstWet + 1 until wet.size).firstOrNull { wet[it] == false }
            endsAt = firstDryAfter?.let { format(slotStarts[it]) }
        }
    }

    return PrecipWindow(
        probMax = probMax,
        startsAt = startsAt,
        endsAt = endsAt,
        ongoing = ongoing,
        runProbMax = runProbMax,
        validUntil = format(currentHour.plusHours(PRECIP_WINDOW_HOURS)),
        slotProbabilities = slotProbabilities,
    )
}

private fun format(time: ZonedDateTime): String = time.format(ISO_OFFSET_SECONDS)
