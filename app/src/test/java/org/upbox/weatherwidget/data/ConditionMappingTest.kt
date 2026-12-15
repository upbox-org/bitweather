// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ConditionMappingTest {

    @Test
    fun `every documented WMO code maps to the expected condition`() {
        val expected = mapOf(
            0 to Condition.CLEAR,
            1 to Condition.CLEAR,
            2 to Condition.PARTLY_CLOUDY,
            3 to Condition.CLOUDY,
            45 to Condition.FOG,
            48 to Condition.FOG,
            51 to Condition.DRIZZLE,
            53 to Condition.DRIZZLE,
            55 to Condition.DRIZZLE,
            56 to Condition.SLEET,
            57 to Condition.SLEET,
            61 to Condition.RAIN,
            63 to Condition.RAIN,
            65 to Condition.HEAVY_RAIN,
            66 to Condition.SLEET,
            67 to Condition.SLEET,
            71 to Condition.SNOW,
            73 to Condition.SNOW,
            75 to Condition.SNOW,
            77 to Condition.SNOW,
            80 to Condition.RAIN,
            81 to Condition.RAIN,
            82 to Condition.HEAVY_RAIN,
            85 to Condition.SNOW,
            86 to Condition.SNOW,
            95 to Condition.THUNDER,
            96 to Condition.THUNDER,
            99 to Condition.THUNDER,
        )
        assertEquals(expected.keys, OpenMeteoMapping.DOCUMENTED_WMO_CODES.toSet())
        expected.forEach { (code, condition) ->
            assertEquals("WMO $code", condition, OpenMeteoMapping.conditionForWmo(code))
        }
    }

    @Test
    fun `all WMO codes from 0 to 99 map to a defined condition`() {
        (0..99).forEach { code ->
            OpenMeteoMapping.conditionForWmo(code)
            if (code !in OpenMeteoMapping.DOCUMENTED_WMO_CODES) {
                assertEquals("undocumented WMO $code", Condition.UNKNOWN, OpenMeteoMapping.conditionForWmo(code))
            }
        }
    }

    @Test
    fun `out of range WMO codes map to unknown`() {
        listOf(-1, 100, 999).forEach { code ->
            assertEquals(Condition.UNKNOWN, OpenMeteoMapping.conditionForWmo(code))
        }
    }

    @Test
    fun `every Breezy weather code maps to the expected condition`() {
        val expected = mapOf(
            "clear" to Condition.CLEAR,
            "partly_cloudy" to Condition.PARTLY_CLOUDY,
            "cloudy" to Condition.CLOUDY,
            "rain" to Condition.RAIN,
            "snow" to Condition.SNOW,
            "wind" to Condition.WIND,
            "fog" to Condition.FOG,
            "haze" to Condition.FOG,
            "sleet" to Condition.SLEET,
            "hail" to Condition.HAIL,
            "thunder" to Condition.THUNDER,
            "thunderstorm" to Condition.THUNDER,
        )
        assertEquals(expected.keys, BreezyContract.WEATHER_CODES.toSet())
        expected.forEach { (code, condition) ->
            assertEquals("Breezy $code", condition, BreezyMapping.condition(code))
        }
    }

    @Test
    fun `unknown and missing Breezy codes map to unknown`() {
        assertEquals(Condition.UNKNOWN, BreezyMapping.condition(null))
        assertEquals(Condition.UNKNOWN, BreezyMapping.condition(""))
        assertEquals(Condition.UNKNOWN, BreezyMapping.condition("drizzle"))
        assertEquals(Condition.UNKNOWN, BreezyMapping.condition("not_a_code"))
        assertEquals(Condition.CLEAR, BreezyMapping.condition(" CLEAR "))
    }
}
