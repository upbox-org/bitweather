// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import java.util.Locale
import kotlin.math.roundToInt

/** Display unit for temperatures; the cached snapshot always stores Celsius. */
enum class TemperatureUnit {
    CELSIUS,
    FAHRENHEIT,
    ;

    fun fromCelsius(tempC: Double): Int = when (this) {
        CELSIUS -> tempC.roundToInt()
        FAHRENHEIT -> (tempC * 9.0 / 5.0 + 32.0).roundToInt()
    }

    /** Short unit symbol used in TalkBack descriptions, e.g. "°C". */
    val degreeSymbol: String
        get() = when (this) {
            CELSIUS -> "°C"
            FAHRENHEIT -> "°F"
        }

    /** Rounded display value plus degree sign, e.g. "3°" or "-2°". */
    fun formatDegree(tempC: Double, locale: Locale = Locale.getDefault()): String {
        return String.format(locale, "%d°", fromCelsius(tempC))
    }
}
