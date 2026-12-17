// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class ForecastLengthTest {

    @Test
    fun `open meteo requests eight forecast days`() {
        assertEquals(8, OpenMeteoSource.FORECAST_DAYS)
        val url = OpenMeteoSource.buildUrl(52.52, 13.41)
        assertEquals("8", url.queryParameter("forecast_days"))
    }

    @Test
    fun `parser keeps all eight daily entries`() {
        val times = (0 until 8).joinToString(",") { "\"2026-12-${15 + it}\"" }
        val json = """
            {
              "current":{"temperature_2m":2.0,"weather_code":0,"is_day":1},
              "daily":{
                "time":[$times],
                "temperature_2m_max":[5.0,5.0,5.0,5.0,5.0,5.0,5.0,5.0],
                "temperature_2m_min":[1.0,1.0,1.0,1.0,1.0,1.0,1.0,1.0],
                "weather_code":[0,0,0,0,0,0,0,0]
              }
            }
        """.trimIndent()
        val snapshot = OpenMeteoParser.parse(
            json,
            Place("Berlin", 52.52, 13.41),
            Instant.parse("2026-12-15T02:00:00Z").toEpochMilli(),
        )
        assertEquals(8, snapshot.daily.size)
        assertEquals("2026-12-15", snapshot.daily.first().date)
        assertEquals("2026-12-22", snapshot.daily.last().date)
    }
}
