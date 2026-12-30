// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.PRECIP_WINDOW_HOURS
import org.upbox.weatherwidget.data.PrecipWindow
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the cached precipitation window says at render time, in the time zone of the widget's clock. */
sealed interface PrecipitationState {
    /**
     * In percent, or null when unknown: next to a time the highest probability
     * of that rain, while raining now the chance of the hour containing the
     * draw time, otherwise that of the 12-hour window.
     */
    val chance: Int?

    /** Neither a probability nor a time is known. */
    data object Unknown : PrecipitationState {
        override val chance: Int? = null
    }

    /** No precipitation expected, or the cached one is already over. */
    data class Dry(override val chance: Int) : PrecipitationState

    /** Precipitation right now; [end] is null when it lasts beyond the 12-hour window, and true until that is over. */
    data class Now(override val chance: Int?, val end: OffsetDateTime?) : PrecipitationState

    data class Later(override val chance: Int?, val start: OffsetDateTime) : PrecipitationState

    /** Precipitation is on or expected: the widget must never hide this value. */
    val isTimed: Boolean get() = this is Now || this is Later

    companion object {
        fun of(window: PrecipWindow?, nowMillis: Long, zone: ZoneId): PrecipitationState {
            if (window == null) return Unknown
            val start = parse(window.startsAt, zone)
            val end = parse(window.endsAt, zone)
            val validUntil = parse(window.validUntil, zone)
            val endIsUnknown = end == null &&
                (validUntil == null || nowMillis >= validUntil.toInstant().toEpochMilli())
            val dry = window.probMax?.let(::Dry) ?: Unknown
            return when {
                end != null && nowMillis >= end.toInstant().toEpochMilli() -> dry
                start != null && nowMillis < start.toInstant().toEpochMilli() -> Later(window.runProbMax, start)
                // Nothing is known about the hours after the window.
                endIsUnknown -> dry
                window.ongoing -> Now(slotChance(window, nowMillis, zone), end)
                start != null || end != null -> Now(slotChance(window, nowMillis, zone), end)
                else -> dry
            }
        }

        private fun slotChance(window: PrecipWindow, nowMillis: Long, zone: ZoneId): Int? {
            val slots = window.slotProbabilities ?: return null
            val validUntil = parse(window.validUntil, zone) ?: return null
            val endMillis = validUntil.toInstant().toEpochMilli()
            val firstSlotMillis = endMillis - PRECIP_WINDOW_HOURS * HOUR_MILLIS
            if (nowMillis < firstSlotMillis || nowMillis >= endMillis) return null
            val slot = ((nowMillis - firstSlotMillis) / HOUR_MILLIS).toInt()
            return slots.getOrNull(slot)?.takeIf { it > 0 }
        }

        private const val HOUR_MILLIS = 3_600_000L

        private fun parse(value: String?, zone: ZoneId): OffsetDateTime? = value?.let {
            runCatching { OffsetDateTime.parse(it).atZoneSameInstant(zone).toOffsetDateTime() }.getOrNull()
        }
    }
}

/** Localized parts of the precipitation value, see `widget_precip_*` in strings.xml. */
data class PrecipitationStrings(
    val until: String,
    val from: String,
    val now: String,
    val hour24: String,
    val spokenChance: String,
    val spokenUnknown: String,
)

/**
 * One precipitation value: [text] for the widget, [short] when the row is too
 * narrow, and the same statements in full words for the screen reader.
 */
data class PrecipitationText(
    val text: String,
    val spoken: String,
    val short: String = text,
    val spokenShort: String = spoken,
)

/**
 * The wording of the precipitation slot. This is the only place that decides
 * how a [PrecipitationState] reads; layout and state rules do not depend on it.
 *
 * A clock time after a word ("until 22:00") stays true when the widget is not
 * redrawn in time and cannot be mistaken for a negative number.
 */
class PrecipitationWording(
    private val strings: PrecipitationStrings,
    private val is24Hour: Boolean,
    private val locale: Locale,
) {
    fun describe(state: PrecipitationState): PrecipitationText {
        val percent = state.chance?.let { "$it%" }
        val spokenChance = state.chance?.let { String.format(locale, strings.spokenChance, it) }
        return when (state) {
            PrecipitationState.Unknown ->
                PrecipitationText(WidgetLabels.PLACEHOLDER, strings.spokenUnknown)
            is PrecipitationState.Dry ->
                PrecipitationText(percent.orEmpty(), spokenChance.orEmpty())
            is PrecipitationState.Now -> when {
                state.end != null -> until(state.end).let { PrecipitationText(it, it) }
                state.chance != null -> PrecipitationText(
                    text = "$percent ${strings.now}",
                    spoken = "${strings.now}, ${spokenChance.orEmpty()}",
                    short = percent.orEmpty(),
                    spokenShort = spokenChance.orEmpty(),
                )
                else -> PrecipitationText(strings.now, strings.now)
            }
            is PrecipitationState.Later -> {
                val from = String.format(locale, strings.from, time(state.start))
                PrecipitationText(
                    text = listOfNotNull(percent, from).joinToString(" "),
                    spoken = listOfNotNull(from, spokenChance).joinToString(", "),
                    short = from,
                    spokenShort = from,
                )
            }
        }
    }

    /**
     * Every short form a full hour can produce. The planner sizes the row for
     * these, so the row geometry does not depend on the current weather.
     */
    fun shortForms(): List<String> = buildList {
        add(WidgetLabels.PLACEHOLDER)
        add("100%")
        add(strings.now)
        for (hour in 0 until 24) {
            val time = OffsetDateTime.parse(String.format(Locale.ROOT, "2026-01-01T%02d:00:00Z", hour))
            add(until(time))
            add(String.format(locale, strings.from, time(time)))
        }
    }

    private fun until(time: OffsetDateTime): String = String.format(locale, strings.until, time(time))

    private fun time(time: OffsetDateTime): String {
        if (is24Hour) {
            return if (time.minute == 0) {
                String.format(locale, strings.hour24, time.hour)
            } else {
                String.format(locale, "%02d:%02d", time.hour, time.minute)
            }
        }
        val hour = if (time.hour % 12 == 0) 12 else time.hour % 12
        val clock = if (time.minute == 0) {
            hour.toString()
        } else {
            String.format(locale, "%d:%02d", hour, time.minute)
        }
        return "$clock ${DateTimeFormatter.ofPattern("a", locale).format(time)}"
    }
}
