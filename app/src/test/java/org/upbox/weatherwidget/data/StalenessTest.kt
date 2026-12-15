// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StalenessTest {

    private val now = 1_800_000_000_000L

    @Test
    fun `fresh until three hours have elapsed`() {
        assertFalse(Staleness.isStale(now, now))
        assertFalse(Staleness.isStale(now - 60_000L, now))
        assertFalse(Staleness.isStale(now - Staleness.STALE_AFTER_MILLIS, now))
    }

    @Test
    fun `stale after three hours`() {
        assertTrue(Staleness.isStale(now - Staleness.STALE_AFTER_MILLIS - 1L, now))
        assertTrue(Staleness.isStale(now - 24L * 60L * 60L * 1000L, now))
    }

    @Test
    fun `future timestamp is not stale`() {
        assertFalse(Staleness.isStale(now + 60_000L, now))
    }

    @Test
    fun `three hour constant is 10800000 ms`() {
        assertTrue(Staleness.STALE_AFTER_MILLIS == 10_800_000L)
    }
}
