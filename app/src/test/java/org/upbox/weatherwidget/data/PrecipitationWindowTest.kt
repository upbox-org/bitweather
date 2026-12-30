// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PrecipitationWindowTest {

    private val berlin = ZoneId.of("Europe/Berlin")
    private val date = LocalDate.of(2026, 12, 17)

    private fun now(localTime: String, zone: ZoneId = berlin, day: LocalDate = date): Long {
        val (hour, minute) = localTime.split(":").map { it.toInt() }
        return ZonedDateTime.of(day, java.time.LocalTime.of(hour, minute), zone)
            .toInstant()
            .toEpochMilli()
    }

    private fun slots(
        startHour: Int,
        zone: ZoneId = berlin,
        day: LocalDate = date,
        precipitation: Map<Int, Double?> = emptyMap(),
        probability: Map<Int, Double?> = emptyMap(),
    ): List<HourlyPrecipitation> {
        val start = ZonedDateTime.of(day, java.time.LocalTime.of(startHour, 0), zone)
        return (0 until 24).map { offset ->
            val instant = start.plusHours(offset.toLong())
            HourlyPrecipitation(
                timeMillis = instant.toInstant().toEpochMilli(),
                precipitationMm = precipitation[offset],
                probabilityPercent = probability[offset],
            )
        }
    }

    private fun window(
        startHour: Int,
        precipitation: Map<Int, Double?>,
        probability: Map<Int, Double?> = emptyMap(),
        nowTime: String = "12:30",
        zone: ZoneId = berlin,
        day: LocalDate = date,
    ): PrecipWindow {
        return precipitationWindow(
            slots(startHour, zone, day, precipitation, probability),
            now(nowTime, zone, day),
            zone,
        )
    }

    @Test
    fun `dry window has no run and keeps zero probability`() {
        val result = window(
            startHour = 12,
            precipitation = (0 until 24).associateWith { 0.0 },
            probability = (0 until 24).associateWith { 0.0 },
        )
        assertFalse(result.ongoing)
        assertNull(result.startsAt)
        assertNull(result.endsAt)
        assertEquals(0, result.probMax)
    }

    @Test
    fun `first wet run starts at 15 and ends at 17`() {
        val result = window(
            startHour = 12,
            precipitation = mapOf(3 to 0.1, 4 to 1.2, 5 to 0.0),
            probability = mapOf(3 to 40.0, 4 to 60.0, 5 to 10.0),
        )
        assertFalse(result.ongoing)
        assertEquals("2026-12-17T15:00:00+01:00", result.startsAt)
        assertEquals("2026-12-17T17:00:00+01:00", result.endsAt)
        assertEquals(60, result.probMax)
    }

    @Test
    fun `ongoing wet run ends at 14`() {
        val result = window(
            startHour = 12,
            precipitation = mapOf(0 to 0.3, 1 to 0.8, 2 to 0.0),
            probability = mapOf(0 to 55.0, 1 to 70.0),
        )
        assertTrue(result.ongoing)
        assertNull(result.startsAt)
        assertEquals("2026-12-17T14:00:00+01:00", result.endsAt)
        assertEquals(70, result.probMax)
    }

    @Test
    fun `ongoing wet run beyond the 12 hour window has null end`() {
        val result = window(
            startHour = 12,
            precipitation = (0 until 12).associateWith { 0.5 },
            probability = (0 until 12).associateWith { 25.0 },
        )
        assertTrue(result.ongoing)
        assertNull(result.startsAt)
        assertNull(result.endsAt)
        assertEquals(25, result.probMax)
    }

    @Test
    fun `missing probability omits probMax`() {
        val result = window(
            startHour = 12,
            precipitation = mapOf(3 to 0.1, 4 to 0.2, 5 to 0.0),
        )
        assertFalse(result.ongoing)
        assertEquals("2026-12-17T15:00:00+01:00", result.startsAt)
        assertEquals("2026-12-17T17:00:00+01:00", result.endsAt)
        assertNull(result.probMax)
    }

    @Test
    fun `hour boundaries and 0_1 mm threshold`() {
        val justBefore = window(
            startHour = 12,
            precipitation = mapOf(3 to 0.1, 4 to 0.09, 5 to 0.0),
            probability = mapOf(3 to 30.0, 4 to 80.0),
            nowTime = "14:59",
        )
        assertFalse(justBefore.ongoing)
        assertEquals("2026-12-17T15:00:00+01:00", justBefore.startsAt)
        assertEquals("2026-12-17T16:00:00+01:00", justBefore.endsAt)
        // 0.09 mm at 16:00 is below the 0.1 mm threshold but 80% is still in the window.
        assertEquals(80, justBefore.probMax)

        val atBoundary = window(
            startHour = 12,
            precipitation = mapOf(3 to 0.1, 4 to 0.09, 5 to 0.0),
            probability = mapOf(3 to 30.0, 4 to 80.0),
            nowTime = "15:00",
        )
        assertTrue(atBoundary.ongoing)
        assertNull(atBoundary.startsAt)
        assertEquals("2026-12-17T16:00:00+01:00", atBoundary.endsAt)
    }

    @Test
    fun `not ongoing run reaching the window edge has unknown end`() {
        val result = window(
            startHour = 12,
            precipitation = mapOf(10 to 0.4, 11 to 0.6),
        )
        assertFalse(result.ongoing)
        assertEquals("2026-12-17T22:00:00+01:00", result.startsAt)
        assertNull(result.endsAt)
    }

    @Test
    fun `DST day 2026-03-29 Europe Berlin crosses the spring forward gap`() {
        val day = LocalDate.of(2026, 3, 29)
        val start = ZonedDateTime.of(day, java.time.LocalTime.of(0, 0), berlin)
        // ZonedDateTime shifts the nonexistent 02:00 local time to 03:00+02:00.
        val nonexistent = ZonedDateTime.of(day, java.time.LocalTime.of(2, 0), berlin)
        assertEquals("2026-03-29T03:00+02:00", nonexistent.toOffsetDateTime().toString())

        val hourly = (0 until 12).map { offset ->
            val instant = start.plusHours(offset.toLong())
            HourlyPrecipitation(
                timeMillis = instant.toInstant().toEpochMilli(),
                precipitationMm = when (offset) {
                    1, 2 -> 0.5
                    else -> 0.0
                },
                probabilityPercent = if (offset == 2) 65.0 else 10.0,
            )
        }
        val result = precipitationWindow(hourly, now("00:30", berlin, day), berlin)
        assertFalse(result.ongoing)
        assertEquals("2026-03-29T01:00:00+01:00", result.startsAt)
        assertEquals("2026-03-29T04:00:00+02:00", result.endsAt)
        assertEquals(65, result.probMax)
    }

    @Test
    fun `DST day window is 12 elapsed hours ending at 12 local`() {
        val day = LocalDate.of(2026, 3, 29)
        val start = ZonedDateTime.of(day, java.time.LocalTime.of(0, 0), berlin)
        val hourly = (0 until 12).map { offset ->
            val instant = start.plusHours(offset.toLong())
            HourlyPrecipitation(
                timeMillis = instant.toInstant().toEpochMilli(),
                precipitationMm = if (offset == 11) 0.2 else 0.0,
                probabilityPercent = 20.0,
            )
        }
        val result = precipitationWindow(hourly, now("00:30", berlin, day), berlin)
        assertFalse(result.ongoing)
        assertEquals("2026-03-29T12:00:00+02:00", result.startsAt)
        assertNull(result.endsAt)
        assertEquals(
            Instant.parse("2026-03-29T10:00:00Z").toEpochMilli(),
            start.plusHours(11).toInstant().toEpochMilli(),
        )
    }

    /** One value every three hours from 09:00 on, [wetHours] with rain. */
    private fun threeHourSteps(nowTime: String, vararg wetHours: Int): PrecipWindow {
        val hours = (9..33 step 3).map { hour ->
            HourlyPrecipitation(
                timeMillis = now("00:00") + hour * 3_600_000L,
                precipitationMm = if (hour in wetHours) 1.0 else 0.0,
                probabilityPercent = if (hour in wetHours) 80.0 else 10.0,
            )
        }
        return precipitationWindow(hours, now(nowTime), berlin)
    }

    @Test
    fun `hours missing between three hour steps continue the rain`() {
        val from12 = threeHourSteps("12:30", 12, 15)
        assertTrue(from12.ongoing)
        assertEquals("2026-12-17T18:00:00+01:00", from12.endsAt)
        // Between two values the current hour is missing as well.
        for (time in listOf("13:10", "14:50")) {
            val between = threeHourSteps(time, 12, 15)
            assertTrue(time, between.ongoing)
            assertEquals(time, "2026-12-17T18:00:00+01:00", between.endsAt)
            assertEquals(time, 80, between.probMax)
        }
        val later = threeHourSteps("13:10", 18)
        assertFalse(later.ongoing)
        assertEquals("2026-12-17T18:00:00+01:00", later.startsAt)
        assertEquals("2026-12-17T21:00:00+01:00", later.endsAt)
    }

    @Test
    fun `a gap of more than three hours is unknown and does not end the rain`() {
        fun at(hour: Int, mm: Double) = HourlyPrecipitation(now("00:00") + hour * 3_600_000L, mm)
        val untilKnownDry = precipitationWindow(listOf(at(12, 1.0), at(20, 0.0)), now("12:30"), berlin)
        assertEquals("2026-12-17T20:00:00+01:00", untilKnownDry.endsAt)
        val neverDry = precipitationWindow(listOf(at(12, 1.0)), now("12:30"), berlin)
        assertTrue(neverDry.ongoing)
        assertNull(neverDry.endsAt)
        val tooOld = precipitationWindow(listOf(at(8, 1.0)), now("12:30"), berlin)
        assertFalse(tooOld.ongoing)
        assertNull(tooOld.startsAt)
    }

    @Test
    fun `an hour in the list without an amount stays dry`() {
        val result = window(startHour = 12, precipitation = mapOf(0 to 0.5))
        assertTrue(result.ongoing)
        assertEquals("2026-12-17T13:00:00+01:00", result.endsAt)
    }

    @Test
    fun `probability of the rain is separate from that of the window`() {
        val later = window(
            startHour = 12,
            precipitation = mapOf(3 to 0.4, 4 to 0.4, 5 to 0.0, 7 to 1.0),
            probability = mapOf(0 to 80.0, 3 to 20.0, 4 to 30.0, 5 to 60.0, 7 to 90.0),
        )
        assertEquals(90, later.probMax)
        assertEquals(30, later.runProbMax)
        val dry = window(startHour = 12, precipitation = mapOf(0 to 0.0), probability = mapOf(0 to 80.0))
        assertEquals(80, dry.probMax)
        assertNull(dry.runProbMax)
        val unknown = window(startHour = 12, precipitation = mapOf(3 to 0.4), probability = mapOf(0 to 80.0))
        assertNull(unknown.runProbMax)
    }

    @Test
    fun `slot probabilities are rounded and fill gaps like the slots`() {
        val hours = listOf(9, 12, 15).map { hour ->
            HourlyPrecipitation(
                timeMillis = now("00:00") + hour * 3_600_000L,
                precipitationMm = 0.5,
                probabilityPercent = when (hour) {
                    12 -> 54.6
                    15 -> 20.2
                    else -> 10.0
                },
            )
        }
        val result = precipitationWindow(hours, now("12:30"), berlin)
        assertEquals(
            listOf(55, 55, 55, 20, 20, 20, 20, null, null, null, null, null),
            result.slotProbabilities,
        )
    }

    @Test
    fun `window notes the end of the hours it was computed for`() {
        val result = window(startHour = 12, precipitation = mapOf(0 to 0.5), nowTime = "12:59")
        assertEquals("2026-12-18T00:00:00+01:00", result.validUntil)
    }
}
