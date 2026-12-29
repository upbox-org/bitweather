// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticsTextTest {

    private val entries = listOf(
        DiagnosticsText.Entry("Breezy Weather access", "com.breezyweather: installed, granted"),
        DiagnosticsText.Entry("Raw values (cached WeatherSnapshot JSON)", "{\n  \"place\": \"Berlin\"\n}"),
    )

    @Test
    fun `first line has app version code Android version and optional preview time`() {
        assertEquals(
            "bitweather 0.9.0 (12), Android 16, preview drawn in 322 ms\n" +
                "Breezy Weather access\n" +
                "com.breezyweather: installed, granted\n" +
                "Raw values (cached WeatherSnapshot JSON)\n" +
                "{\n  \"place\": \"Berlin\"\n}",
            DiagnosticsText.build(
                appName = "bitweather",
                versionName = "0.9.0",
                versionCode = 12,
                androidVersion = "16",
                previewTime = "preview drawn in 322 ms",
                entries = entries,
            ),
        )
    }

    @Test
    fun `preview time is left out when nothing has been drawn`() {
        assertEquals(
            "bitweather 0.9.0 (12), Android 16\n" +
                "Breezy Weather access\n" +
                "com.breezyweather: installed, granted\n" +
                "Raw values (cached WeatherSnapshot JSON)\n" +
                "{\n  \"place\": \"Berlin\"\n}",
            DiagnosticsText.build(
                appName = "bitweather",
                versionName = "0.9.0",
                versionCode = 12,
                androidVersion = "16",
                previewTime = null,
                entries = entries,
            ),
        )
    }
}
