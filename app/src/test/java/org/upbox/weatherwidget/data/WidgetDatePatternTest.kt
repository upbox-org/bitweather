// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDatePatternTest {
    private val date = LocalDate.of(2026, 12, 30)

    private fun parse(input: String, locale: Locale = Locale.US): WidgetDatePattern =
        when (val result = WidgetDatePattern.parse(input, locale)) {
            is WidgetDatePattern.ParseResult.Valid -> result.pattern
            is WidgetDatePattern.ParseResult.Invalid ->
                throw AssertionError("expected valid pattern, got ${result.error} (${result.detail})")
        }

    private fun error(input: String, locale: Locale = Locale.US): WidgetDatePattern.ParseResult.Invalid =
        when (val result = WidgetDatePattern.parse(input, locale)) {
            is WidgetDatePattern.ParseResult.Invalid -> result
            is WidgetDatePattern.ParseResult.Valid ->
                throw AssertionError("expected invalid pattern for '$input'")
        }

    @Test
    fun `all English tokens format day month weekday and year`() {
        val expected = mapOf(
            "d" to "30",
            "dd" to "30",
            "ddd" to "Wed",
            "dddd" to "Wednesday",
            "m" to "12",
            "mm" to "12",
            "mmm" to "Dec",
            "mmmm" to "December",
            "yy" to "26",
            "yyyy" to "2026",
            "EEE" to "Wed",
            "EEEE" to "Wednesday",
        )
        for ((token, text) in expected) {
            assertEquals(token, text, parse(token).format(date, Locale.US))
        }
    }

    @Test
    fun `all German tokens including T and J format correctly`() {
        val expected = mapOf(
            "d" to "30",
            "dd" to "30",
            "ddd" to "Mi.",
            "dddd" to "Mittwoch",
            "m" to "12",
            "mm" to "12",
            "mmm" to "Dez.",
            "mmmm" to "Dezember",
            "yy" to "26",
            "yyyy" to "2026",
            "EEE" to "Mi.",
            "EEEE" to "Mittwoch",
            "T" to "30",
            "TT" to "30",
            "TTT" to "Mi.",
            "TTTT" to "Mittwoch",
            "J" to "2026",
            "JJ" to "26",
            "JJJJ" to "2026",
        )
        for ((token, text) in expected) {
            assertEquals(token, text, parse(token, Locale.GERMAN).format(date, Locale.GERMAN))
        }
        assertEquals(
            "30.12.2026",
            parse("tt.mm.jjjj", Locale.GERMAN).format(date, Locale.GERMAN),
        )
    }

    @Test
    fun `tokens are case insensitive and EEE works as short weekday`() {
        assertEquals("30.12.2026", parse("DD.MM.YYYY").format(date, Locale.US))
        assertEquals("30 30 Mi. Mi.", parse("t tt ttt eee", Locale.GERMAN).format(date, Locale.GERMAN))
        assertEquals("Wednesday", parse("eeee").format(date, Locale.US))
    }

    @Test
    fun `literal dots and quoted text are not tokens`() {
        assertEquals(
            "Mi., 30.12.2026",
            parse(WidgetDatePattern.DEFAULT_PATTERN, Locale.GERMAN).format(date, Locale.GERMAN),
        )
        assertEquals(
            "Wed., 30.12.2026",
            parse(WidgetDatePattern.DEFAULT_PATTERN, Locale.US).format(date, Locale.US),
        )
        assertEquals("Mi.", parse("ddd.", Locale.GERMAN).format(date, Locale.GERMAN))
        assertEquals(
            "30. mm 2026",
            parse("dd. 'mm' yyyy").format(date, Locale.US),
        )
        assertEquals(
            "30 o'clock 12",
            parse("dd 'o''clock' mm").format(date, Locale.US),
        )
        assertEquals(
            "Wochen Mittwoch, 30.12.2026",
            parse("'Wochen' dddd, dd.mm.yyyy").format(date, Locale.GERMAN),
        )
    }

    @Test
    fun `invalid patterns report clear errors`() {
        assertEquals(WidgetDatePattern.Error.EMPTY, error("").error)
        assertEquals(WidgetDatePattern.Error.NO_TOKENS, error("30.12.2026").error)
        assertEquals(WidgetDatePattern.Error.NO_TOKENS, error("'abc'").error)
        assertEquals(WidgetDatePattern.Error.TOO_LONG, error("dd.mm.yyyy " + "x".repeat(20)).error)
        assertEquals(WidgetDatePattern.Error.UNKNOWN_TOKEN, error("dd.mm.yyyy h").error)
        assertEquals("h", error("dd.mm.yyyy h").detail)
        assertEquals(WidgetDatePattern.Error.UNKNOWN_TOKEN, error("ddddy").error)
        assertEquals(WidgetDatePattern.Error.UNKNOWN_TOKEN, error("dd.mm.yyyy q").error)
        assertEquals("30.12.2026 30", parse("dd.mm.yyyy T").format(date, Locale.US))
        assertEquals(WidgetDatePattern.Error.UNCLOSED_QUOTE, error("dd 'offen").error)
        assertEquals("U+200B", error("dd\u200Bmm").detail)
        assertEquals("U+200D", error("dd\u200Dmm").detail)
        assertEquals("U+FE0F", error("dd\uFE0Fmm").detail)
        assertEquals("U+00A0", error("dd\u00A0mm").detail)
        assertEquals("U+0001", error("dd\u0001mm").detail)
        val emoji = error("dd 😀")
        assertEquals(WidgetDatePattern.Error.UNSUPPORTED_CHARACTER, emoji.error)
        assertEquals("😀", emoji.detail)
        assertEquals(WidgetDatePattern.Error.UNSUPPORTED_CHARACTER, error("dd 中").error)
        assertEquals(WidgetDatePattern.Error.UNSUPPORTED_CHARACTER, error("dd '\u2603'").error)
        assertTrue(WidgetDatePattern.parseOrNull("dd.mm.yyyy", Locale.US) != null)
        assertNull(WidgetDatePattern.parseOrNull("dd.mm.yyyy h", Locale.US))
    }
}
