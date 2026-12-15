// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetScheduleTest {

    @Test
    fun `schedules shortly after the next minute boundary`() {
        assertEquals(60_500L, WidgetSchedule.nextMinuteTrigger(0L))
        assertEquals(60_500L, WidgetSchedule.nextMinuteTrigger(1L))
        assertEquals(60_500L, WidgetSchedule.nextMinuteTrigger(59_999L))
    }

    @Test
    fun `advances when already on a boundary`() {
        assertEquals(120_500L, WidgetSchedule.nextMinuteTrigger(60_000L))
    }

    @Test
    fun `trigger is always in the future`() {
        val samples = longArrayOf(0L, 1L, 999L, 60_000L, 60_001L, 1_700_000_000_123L)
        samples.forEach { now ->
            assertTrue(
                "trigger for $now must be in the future",
                WidgetSchedule.nextMinuteTrigger(now) > now,
            )
        }
    }
}
