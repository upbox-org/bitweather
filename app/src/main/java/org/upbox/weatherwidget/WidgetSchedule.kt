// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

/** Wall-clock scheduling math kept free of Android APIs for unit testing. */
object WidgetSchedule {

    const val MINUTE_MILLIS = 60_000L
    private const val SETTLE_MILLIS = 500L

    /**
     * Epoch millis for the next full minute plus a short settle delay, so the
     * bitmap is redrawn after the TextClock has switched to the new minute.
     */
    fun nextMinuteTrigger(nowMillis: Long): Long {
        val currentMinuteStart = nowMillis - Math.floorMod(nowMillis, MINUTE_MILLIS)
        return currentMinuteStart + MINUTE_MILLIS + SETTLE_MILLIS
    }
}
