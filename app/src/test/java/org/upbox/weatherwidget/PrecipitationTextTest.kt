// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.upbox.weatherwidget.data.HourlyPrecipitation
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.precipitationWindow
import java.time.OffsetDateTime
import java.util.Locale
import java.time.ZoneId

class PrecipitationTextTest {
    private val now = OffsetDateTime.parse("2026-12-20T21:02:00+01:00").toInstant().toEpochMilli()

    private val berlin = ZoneId.of("Europe/Berlin")

    private fun at(time: String) = "2026-12-${time}:00+01:00"

    /** Rain with its times: the probability is that of the rain itself. */
    private fun rain(chance: Int?, start: String?, end: String? = null, ongoing: Boolean = false) =
        PrecipWindow(
            chance,
            start,
            end,
            ongoing,
            runProbMax = chance,
            validUntil = at("21T09:00"),
            slotProbabilities = chance?.let { value -> List(12) { value } },
        )

    private fun hourlyWindow(
        startTime: String,
        fetchMillis: Long,
        probability: (Int) -> Double?,
        wet: (Int) -> Boolean = { true },
    ): PrecipWindow {
        val start = OffsetDateTime.parse(startTime)
        val hourly = (0 until 24).map { offset ->
            HourlyPrecipitation(
                timeMillis = start.plusHours(offset.toLong()).toInstant().toEpochMilli(),
                precipitationMm = if (wet(offset)) 0.5 else 0.0,
                probabilityPercent = probability(offset),
            )
        }
        return precipitationWindow(hourly, fetchMillis, berlin)
    }

    private data class Case(
        val name: String,
        val window: PrecipWindow?,
        val en12: String,
        val en24: String,
        val de12: String,
        val de24: String,
        val timed: Boolean,
    )

    private val cases = listOf(
        Case("no window", null, "--", "--", "--", "--", false),
        Case("window without values", PrecipWindow(), "--", "--", "--", "--", false),
        Case("dry", PrecipWindow(40), "40%", "40%", "40%", "40%", false),
        Case("dry with zero", PrecipWindow(0), "0%", "0%", "0%", "0%", false),
        Case(
            "now, end known", rain(40, null, at("20T22:00"), true),
            "until 10 PM", "until 22:00", "bis 10 PM", "bis 22 Uhr", true,
        ),
        Case(
            "now, end without probability", rain(null, null, at("20T22:00"), true),
            "until 10 PM", "until 22:00", "bis 10 PM", "bis 22 Uhr", true,
        ),
        Case(
            "now, end unknown", rain(40, null, null, true),
            "40% now", "40% now", "40% jetzt", "40% jetzt", true,
        ),
        Case(
            "now, end and probability unknown", rain(null, null, null, true),
            "now", "now", "jetzt", "jetzt", true,
        ),
        Case(
            "later, end known", rain(60, at("20T23:00"), at("21T02:00")),
            "60% from 11 PM", "60% from 23:00", "60% ab 11 PM", "60% ab 23 Uhr", true,
        ),
        Case(
            "later, end unknown", rain(60, at("21T03:00")),
            "60% from 3 AM", "60% from 03:00", "60% ab 3 AM", "60% ab 3 Uhr", true,
        ),
        Case(
            "later without probability", rain(null, at("21T00:00"), at("21T02:00")),
            "from 12 AM", "from 00:00", "ab 12 AM", "ab 0 Uhr", true,
        ),
        Case(
            "started since the last update, end known", rain(60, at("20T20:00"), at("20T22:00")),
            "until 10 PM", "until 22:00", "bis 10 PM", "bis 22 Uhr", true,
        ),
        Case(
            "started since the last update, end unknown", rain(60, at("20T20:00")),
            "60% now", "60% now", "60% jetzt", "60% jetzt", true,
        ),
        Case(
            "ended since the last update", rain(60, at("20T18:00"), at("20T20:00")),
            "60%", "60%", "60%", "60%", false,
        ),
        Case(
            "ended without probability", rain(null, at("20T18:00"), at("20T20:00")),
            "--", "--", "--", "--", false,
        ),
        Case(
            "half hours", rain(60, null, at("20T22:30"), true),
            "until 10:30 PM", "until 22:30", "bis 10:30 PM", "bis 22:30", true,
        ),
        Case("unreadable times", PrecipWindow(60, "soon", "later"), "60%", "60%", "60%", "60%", false),
    )

    private fun wording(german: Boolean, is24Hour: Boolean) = PrecipitationWording(
        if (german) TestPrecipitationStrings.DE else TestPrecipitationStrings.EN,
        is24Hour,
        if (german) Locale.GERMANY else Locale.US,
    )

    @Test
    fun `every state reads as documented in both languages and clocks`() {
        for (case in cases) {
            val state = PrecipitationState.of(case.window, now, berlin)
            assertEquals(case.name, case.timed, state.isTimed)
            assertEquals(case.name, case.en12, wording(german = false, is24Hour = false).describe(state).text)
            assertEquals(case.name, case.en24, wording(german = false, is24Hour = true).describe(state).text)
            assertEquals(case.name, case.de12, wording(german = true, is24Hour = false).describe(state).text)
            assertEquals(case.name, case.de24, wording(german = true, is24Hour = true).describe(state).text)
        }
    }

    @Test
    fun `no text can be read as a negative number or an open range`() {
        for (case in cases) for (german in listOf(false, true)) for (is24Hour in listOf(false, true)) {
            val value = wording(german, is24Hour).describe(PrecipitationState.of(case.window, now, berlin))
            for (text in setOf(value.text, value.short) - WidgetLabels.PLACEHOLDER) {
                assertFalse("${case.name}: $text", text.contains('-'))
            }
        }
    }

    @Test
    fun `boundaries switch exactly at the start and the end`() {
        val window = rain(60, at("20T21:00"), at("20T22:00"))
        fun text(time: String): String {
            val millis = OffsetDateTime.parse("2026-12-20T$time+01:00").toInstant().toEpochMilli()
            return wording(german = false, is24Hour = true).describe(PrecipitationState.of(window, millis, berlin)).text
        }
        assertEquals("60% from 21:00", text("20:59:59"))
        assertEquals("until 22:00", text("21:00:00"))
        assertEquals("until 22:00", text("21:59:59"))
        assertEquals("60%", text("22:00:00"))
    }

    @Test
    fun `rain now uses the chance of the hour at draw time, not of the wet run`() {
        val window = hourlyWindow(
            startTime = "2026-12-20T21:00:00+01:00",
            fetchMillis = now,
            probability = { offset ->
                when (offset) {
                    0 -> 40.0
                    3 -> 30.0
                    10 -> 95.0
                    else -> 10.0
                }
            },
        )
        assertEquals(
            "40% now",
            wording(german = false, is24Hour = true).describe(PrecipitationState.of(window, now, berlin)).text,
        )
        val threeHoursLater = now + 3 * 3_600_000L
        assertEquals(
            "30% now",
            wording(german = false, is24Hour = true)
                .describe(PrecipitationState.of(window, threeHoursLater, berlin)).text,
        )
    }

    @Test
    fun `Later becomes Now and shows the chance of that hour`() {
        val window = hourlyWindow(
            startTime = "2026-12-20T21:00:00+01:00",
            fetchMillis = now,
            wet = { it >= 3 },
            probability = { offset ->
                when (offset) {
                    3 -> 40.0
                    4 -> 70.0
                    5 -> 95.0
                    else -> 10.0
                }
            },
        )
        val later = PrecipitationState.of(window, now, berlin)
        assertEquals("95% from 00:00", wording(german = false, is24Hour = true).describe(later).text)
        val atStart = OffsetDateTime.parse("2026-12-21T00:03:00+01:00").toInstant().toEpochMilli()
        val during = PrecipitationState.of(window, atStart, berlin)
        assertTrue(during is PrecipitationState.Now)
        assertEquals("40% now", wording(german = false, is24Hour = true).describe(during).text)
    }

    @Test
    fun `zero or missing chance in the current hour reads only now`() {
        for (current in listOf(0.0, null)) {
            val window = hourlyWindow(
                startTime = "2026-12-20T21:00:00+01:00",
                fetchMillis = now,
                probability = { offset ->
                    when (offset) {
                        0 -> current
                        10 -> 95.0
                        else -> 10.0
                    }
                },
            )
            val state = PrecipitationState.of(window, now, berlin)
            assertNull("current=$current", state.chance)
            assertEquals("current=$current", "now", wording(german = false, is24Hour = true).describe(state).text)
        }
    }

    @Test
    fun `rain chance follows instants in the repeated hour when clocks go back`() {
        // 25 October 2026: 02:00 to 03:00 happens twice in Europe/Berlin.
        val start = OffsetDateTime.parse("2026-10-25T02:00:00+02:00")
        val hourly = (0 until 24).map { offset ->
            HourlyPrecipitation(
                timeMillis = start.plusHours(offset.toLong()).toInstant().toEpochMilli(),
                precipitationMm = 0.5,
                probabilityPercent = when (offset) {
                    0 -> 40.0
                    1 -> 95.0
                    else -> 10.0
                },
            )
        }
        val firstFetch = OffsetDateTime.parse("2026-10-25T02:30:00+02:00").toInstant().toEpochMilli()
        val window = precipitationWindow(hourly, firstFetch, berlin)
        assertEquals(
            "40% now",
            wording(german = false, is24Hour = true)
                .describe(PrecipitationState.of(window, firstFetch, berlin)).text,
        )
        val repeated = OffsetDateTime.parse("2026-10-25T02:30:00+01:00").toInstant().toEpochMilli()
        assertEquals(
            "95% now",
            wording(german = false, is24Hour = true)
                .describe(PrecipitationState.of(window, repeated, berlin)).text,
        )
    }

    @Test
    fun `rain without an end shows chance and now with the right short and spoken forms`() {
        for (is24Hour in listOf(false, true)) {
            val en = wording(german = false, is24Hour = is24Hour).describe(PrecipitationState.Now(90, null))
            assertEquals("90% now", en.text)
            assertEquals("90%", en.short)
            assertEquals("now, probability 90 percent", en.spoken)
            assertEquals("probability 90 percent", en.spokenShort)
            val de = wording(german = true, is24Hour = is24Hour).describe(PrecipitationState.Now(90, null))
            assertEquals("90% jetzt", de.text)
            assertEquals("90%", de.short)
            assertEquals("jetzt, zu 90 Prozent wahrscheinlich", de.spoken)
            assertEquals("zu 90 Prozent wahrscheinlich", de.spokenShort)
        }
        for (german in listOf(false, true)) for (is24Hour in listOf(false, true)) {
            val unknown = wording(german, is24Hour).describe(PrecipitationState.Now(null, null))
            val word = if (german) "jetzt" else "now"
            assertEquals(word, unknown.text)
            assertEquals(word, unknown.short)
            assertEquals(word, unknown.spoken)
            assertEquals(word, unknown.spokenShort)
        }
    }

    @Test
    fun `short form drops only the percentage and is spoken without it`() {
        val later = PrecipitationState.of(rain(60, at("20T23:00"), at("21T02:00")), now, berlin)
        val en = wording(german = false, is24Hour = true).describe(later)
        assertEquals("from 23:00", en.short)
        assertEquals("from 23:00, probability 60 percent", en.spoken)
        assertEquals("from 23:00", en.spokenShort)
        val de = wording(german = true, is24Hour = true).describe(later)
        assertEquals("ab 23 Uhr", de.short)
        assertEquals("ab 23 Uhr, zu 60 Prozent wahrscheinlich", de.spoken)
        val dry = PrecipitationState.of(PrecipWindow(40), now, berlin)
        assertEquals("probability 40 percent", wording(german = false, is24Hour = true).describe(dry).spoken)
        assertEquals("unknown", wording(german = false, is24Hour = true).describe(PrecipitationState.Unknown).spoken)
    }

    @Test
    fun `reference forms contain every short form of a full hour`() {
        for (german in listOf(false, true)) for (is24Hour in listOf(false, true)) {
            val wording = wording(german, is24Hour)
            val forms = wording.shortForms()
            for (case in cases.filter { it.name != "half hours" }) {
                val short = wording.describe(PrecipitationState.of(case.window, now, berlin)).short
                assertTrue("$short in $forms", short in forms || short.endsWith("%"))
            }
        }
    }

    @Test
    fun `times are those of the clock in the widget, not of the place`() {
        // Rain in Tokyo from 22:00 to 23:00 there is 14:00 to 15:00 in Berlin.
        val tokyo = PrecipWindow(60, "2026-12-21T22:00:00+09:00", "2026-12-21T23:00:00+09:00", false)
        fun value(time: String, zone: ZoneId, german: Boolean = false): PrecipitationText {
            val millis = OffsetDateTime.parse(time).toInstant().toEpochMilli()
            return wording(german, is24Hour = true).describe(PrecipitationState.of(tokyo, millis, zone))
        }
        val before = value("2026-12-21T12:00:00+01:00", berlin)
        assertEquals("from 14:00", before.short)
        assertTrue(before.spoken, before.spoken.startsWith("from 14:00"))
        assertEquals("bis 15 Uhr", value("2026-12-21T14:30:00+01:00", berlin, german = true).spoken)
        assertEquals("from 22:00", value("2026-12-21T12:00:00+01:00", ZoneId.of("Asia/Tokyo")).short)
        assertEquals("from 18:30", value("2026-12-21T12:00:00+01:00", ZoneId.of("Asia/Kolkata")).short)
    }

    @Test
    fun `percentage next to a time is that of the shown rain`() {
        fun text(window: PrecipWindow) =
            wording(german = false, is24Hour = true).describe(PrecipitationState.of(window, now, berlin))
        val low = PrecipWindow(80, at("20T23:00"), at("21T02:00"), runProbMax = 20)
        assertEquals("20% from 23:00", text(low).text)
        assertEquals("from 23:00, probability 20 percent", text(low).spoken)
        assertEquals("from 23:00", text(low.copy(runProbMax = null)).text)
        assertEquals("80%", text(PrecipWindow(80)).text)
    }

    @Test
    fun `rain without a known end is only true for the hours of its window`() {
        fun text(window: PrecipWindow, time: String): String {
            val millis = OffsetDateTime.parse(at(time)).toInstant().toEpochMilli()
            return wording(german = false, is24Hour = true)
                .describe(PrecipitationState.of(window, millis, berlin)).text
        }
        for (window in listOf(rain(60, null, null, true), rain(60, at("20T20:00")))) {
            assertEquals("60% now", text(window, "21T08:59"))
            assertEquals("60%", text(window, "21T09:00"))
            assertEquals("60%", text(window, "24T12:00"))
            // Written by a version that did not note the end of the window.
            assertEquals("60%", text(window.copy(validUntil = null), "20T21:02"))
        }
        assertEquals("--", text(rain(null, null, null, true), "24T12:00"))
        assertEquals("60% from 23:00", text(rain(60, at("20T23:00")), "20T21:02"))
    }
}
