// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.Condition

/**
 * Maps weather conditions to file names inside an icon pack (format v1).
 *
 * Forecast icons must always use the day variant; only the current-condition
 * icon may use a night variant, and only for CLEAR and PARTLY_CLOUDY. The
 * provider keeps that contract v1 rule even though every pack contains night
 * files for all conditions.
 */
object WeatherIcons {

    fun currentFile(condition: Condition, isDay: Boolean): String {
        if (!isDay && (condition == Condition.CLEAR || condition == Condition.PARTLY_CLOUDY)) {
            return weatherFile(condition, "night")
        }
        return dailyFile(condition)
    }

    /** Forecast icons always use the day variant, even at night. */
    fun dailyFile(condition: Condition): String = weatherFile(condition, "day")

    fun weatherFile(condition: Condition, variant: String): String =
        "weather/${condition.name}_$variant.png"
}
