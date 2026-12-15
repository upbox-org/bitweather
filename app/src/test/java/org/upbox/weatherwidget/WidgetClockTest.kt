// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetClockTest {

    @Test
    fun `german date pattern formats as Di 15 Dez with locale punctuation`() {
        val pattern = TextClockWidgetClock.datePattern(Locale.GERMAN).toString()
        val formatter = SimpleDateFormat(pattern, Locale.GERMAN).apply {
            timeZone = TimeZone.getTimeZone("Europe/Berlin")
        }
        val date = Calendar.getInstance(TimeZone.getTimeZone("Europe/Berlin")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 15, 12, 0)
        }.time
        assertEquals("Di., 15. Dez.", formatter.format(date))
    }

    @Test
    fun `english date pattern is locale ordered`() {
        val pattern = TextClockWidgetClock.datePattern(Locale.US).toString()
        val formatter = SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Europe/Berlin")
        }
        val date = Calendar.getInstance(TimeZone.getTimeZone("Europe/Berlin")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 15, 12, 0)
        }.time
        val formatted = formatter.format(date)
        assertTrue(formatted.contains("Tue"))
        assertTrue(formatted.contains("Dec"))
        assertTrue(formatted.contains("15"))
    }
}
