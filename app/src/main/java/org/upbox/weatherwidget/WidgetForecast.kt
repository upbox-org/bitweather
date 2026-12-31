// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.Daily
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One visible forecast column with its snapshot date. */
data class WidgetForecastSlot(
    val column: Int,
    val daily: Daily,
    val date: LocalDate,
)

/** Pure filtering and date mapping for the five forecast columns. */
object WidgetForecast {
    const val COLUMNS = 5

    fun localDate(nowMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()

    /**
     * Drops every daily entry before [today] and keeps the first [count] remaining entries
     * (3, 4 or 5; defaults to all five columns).
     */
    fun slots(
        daily: List<Daily>,
        today: LocalDate,
        count: Int = COLUMNS,
    ): List<WidgetForecastSlot?> {
        val columns = count.coerceIn(1, COLUMNS)
        val visible = ArrayList<WidgetForecastSlot>(columns)
        for (entry in daily) {
            val date = WidgetLabels.parseDate(entry.date) ?: continue
            if (date.isBefore(today)) continue
            visible.add(WidgetForecastSlot(visible.size, entry, date))
            if (visible.size == columns) break
        }
        return List(columns) { index -> visible.getOrNull(index) }
    }
}

/** A visible forecast column identified by its snapshot ISO date for tap-time resolution. */
data class BreezyForecastTarget(
    val column: Int,
    val date: String,
)

/** Mapping of visible forecast columns to Breezy Weather daily forecast intents. */
object BreezyForecastIntents {
    const val PACKAGE = "org.breezyweather"
    const val DEBUG_PACKAGE = "org.breezyweather.debug"
    val PACKAGES: List<String> = listOf(PACKAGE, DEBUG_PACKAGE)

    const val ACTION_SUFFIX = ".ACTION_SHOW_DAILY_FORECAST"
    const val MAIN_ACTION_SUFFIX = ".Main"
    const val KEY_DAILY_INDEX = "DAILY_INDEX"

    /** Place the index belongs to; Breezy opens its first place without it. */
    const val KEY_LOCATION_ID = "MAIN_ACTIVITY_LOCATION_FORMATTED_ID"

    /** Request codes are distinct per forecast column so PendingIntents are never reused. */
    const val REQUEST_CODE_BASE = 0x4257

    fun actionFor(packageName: String): String = packageName + ACTION_SUFFIX

    fun mainActionFor(packageName: String): String = packageName + MAIN_ACTION_SUFFIX

    /** Prefers org.breezyweather and falls back to org.breezyweather.debug when installed. */
    fun resolvePackage(isInstalled: (String) -> Boolean): String? =
        PACKAGES.firstOrNull(isInstalled)

    fun requestCodeForColumn(column: Int): Int {
        require(column in 0 until WidgetForecast.COLUMNS) { "invalid column $column" }
        return REQUEST_CODE_BASE + column
    }

    /**
     * Maps every visible column to its snapshot ISO date; placeholder columns
     * map to null. The Breezy index is resolved at tap time from the provider.
     */
    fun targets(
        daily: List<Daily>,
        today: LocalDate,
        count: Int = WidgetForecast.COLUMNS,
    ): List<BreezyForecastTarget?> =
        WidgetForecast.slots(daily, today, count).map { slot ->
            if (slot == null) {
                null
            } else {
                BreezyForecastTarget(
                    column = slot.column,
                    date = slot.date.toString(),
                )
            }
        }

    fun targetForColumn(
        daily: List<Daily>,
        today: LocalDate,
        column: Int,
        count: Int = WidgetForecast.COLUMNS,
    ): BreezyForecastTarget? = targets(daily, today, count).getOrNull(column)
}
