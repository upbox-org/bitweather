// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Test
import org.upbox.weatherwidget.data.TemperatureUnit
import java.util.Locale

class TemperatureUnitTest {

    @Test
    fun `celsius rounds to nearest integer`() {
        assertEquals(4, TemperatureUnit.CELSIUS.fromCelsius(4.2))
        assertEquals(-1, TemperatureUnit.CELSIUS.fromCelsius(-1.4))
        assertEquals(-3, TemperatureUnit.CELSIUS.fromCelsius(-2.6))
        assertEquals("4°", TemperatureUnit.CELSIUS.formatDegree(4.2, Locale.US))
        assertEquals("-2°", TemperatureUnit.CELSIUS.formatDegree(-2.3, Locale.US))
    }

    @Test
    fun `fahrenheit converts and rounds`() {
        assertEquals(32, TemperatureUnit.FAHRENHEIT.fromCelsius(0.0))
        assertEquals(212, TemperatureUnit.FAHRENHEIT.fromCelsius(100.0))
        assertEquals(40, TemperatureUnit.FAHRENHEIT.fromCelsius(4.2))
        assertEquals(29, TemperatureUnit.FAHRENHEIT.fromCelsius(-1.4))
        assertEquals("40°", TemperatureUnit.FAHRENHEIT.formatDegree(4.2, Locale.US))
    }

    @Test
    fun `speech symbols distinguish units`() {
        assertEquals("°C", TemperatureUnit.CELSIUS.degreeSymbol)
        assertEquals("°F", TemperatureUnit.FAHRENHEIT.degreeSymbol)
    }
}
