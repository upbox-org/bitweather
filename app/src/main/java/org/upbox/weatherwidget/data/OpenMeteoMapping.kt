// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/** Maps Open-Meteo WMO weather interpretation codes to bitweather conditions. */
object OpenMeteoMapping {

    /** All WMO codes documented by Open-Meteo; other codes become UNKNOWN. */
    fun conditionForWmo(code: Int): Condition = when (code) {
        0, 1 -> Condition.CLEAR
        2 -> Condition.PARTLY_CLOUDY
        3 -> Condition.CLOUDY
        45, 48 -> Condition.FOG
        51, 53, 55 -> Condition.DRIZZLE
        56, 57 -> Condition.SLEET
        61, 63 -> Condition.RAIN
        65 -> Condition.HEAVY_RAIN
        66, 67 -> Condition.SLEET
        71, 73, 75, 77 -> Condition.SNOW
        80, 81 -> Condition.RAIN
        82 -> Condition.HEAVY_RAIN
        85, 86 -> Condition.SNOW
        95 -> Condition.THUNDER
        96, 99 -> Condition.THUNDER
        else -> Condition.UNKNOWN
    }

    val DOCUMENTED_WMO_CODES: List<Int> = listOf(
        0, 1, 2, 3,
        45, 48,
        51, 53, 55, 56, 57,
        61, 63, 65, 66, 67,
        71, 73, 75, 77,
        80, 81, 82,
        85, 86,
        95, 96, 99,
    )
}
