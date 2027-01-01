// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One parsed value of a custom widget date format pattern. */
enum class WidgetDateToken {
    DAY,
    DAY_2,
    WEEKDAY_SHORT,
    WEEKDAY_LONG,
    MONTH,
    MONTH_2,
    MONTH_SHORT,
    MONTH_LONG,
    YEAR_2,
    YEAR_4,
}

sealed interface WidgetDatePatternPart {
    data class Literal(val text: String) : WidgetDatePatternPart
    data class Token(val token: WidgetDateToken) : WidgetDatePatternPart
}

/**
 * A validated custom date pattern. User text is stored only as [Literal]
 * parts and is never passed to a JDK date formatter as a pattern.
 */
class WidgetDatePattern private constructor(
    val parts: List<WidgetDatePatternPart>,
) {
    /** Formats [date] with this already validated pattern. */
    fun format(date: LocalDate, locale: Locale): String {
        val weekdayShort = shortWeekday(date, locale)
        val weekdayLong = DateTimeFormatter.ofPattern("EEEE", locale).format(date)
        val monthShort = DateTimeFormatter.ofPattern("MMM", locale).format(date)
        val monthLong = DateTimeFormatter.ofPattern("MMMM", locale).format(date)
        val out = StringBuilder()
        var previousShortWeekday = false
        for (part in parts) {
            when (part) {
                is WidgetDatePatternPart.Token -> {
                    val text = when (part.token) {
                        WidgetDateToken.DAY -> date.dayOfMonth.toString()
                        WidgetDateToken.DAY_2 -> twoDigits(date.dayOfMonth)
                        WidgetDateToken.WEEKDAY_SHORT -> weekdayShort
                        WidgetDateToken.WEEKDAY_LONG -> weekdayLong
                        WidgetDateToken.MONTH -> date.monthValue.toString()
                        WidgetDateToken.MONTH_2 -> twoDigits(date.monthValue)
                        WidgetDateToken.MONTH_SHORT -> monthShort
                        WidgetDateToken.MONTH_LONG -> monthLong
                        WidgetDateToken.YEAR_2 -> twoDigits(Math.floorMod(date.year, 100))
                        WidgetDateToken.YEAR_4 -> date.year.toString().padStart(4, '0')
                    }
                    out.append(text)
                    previousShortWeekday = part.token == WidgetDateToken.WEEKDAY_SHORT
                }
                is WidgetDatePatternPart.Literal -> {
                    var literal = part.text
                    if (previousShortWeekday && out.endsWith(".")) {
                        // German short weekdays already carry a dot ("Mi.").
                        // "ddd." must still show exactly one dot.
                        literal = literal.trimStart('.')
                    }
                    out.append(literal)
                    previousShortWeekday = false
                }
            }
        }
        return out.toString()
    }

    fun format(nowMillis: Long, locale: Locale, zoneId: ZoneId): String =
        format(Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate(), locale)

    internal fun withoutLongWeekday(): WidgetDatePattern = copyWith { part ->
        if (part is WidgetDatePatternPart.Token && part.token == WidgetDateToken.WEEKDAY_LONG) {
            WidgetDatePatternPart.Token(WidgetDateToken.WEEKDAY_SHORT)
        } else {
            part
        }
    }

    internal fun withoutFourDigitYear(): WidgetDatePattern = copyWith { part ->
        if (part is WidgetDatePatternPart.Token && part.token == WidgetDateToken.YEAR_4) {
            WidgetDatePatternPart.Token(WidgetDateToken.YEAR_2)
        } else {
            part
        }
    }

    internal fun withoutWeekday(): WidgetDatePattern {
        val result = ArrayList<WidgetDatePatternPart>()
        var afterRemovedWeekday = false
        for (part in parts) {
            if (part is WidgetDatePatternPart.Token &&
                (part.token == WidgetDateToken.WEEKDAY_SHORT || part.token == WidgetDateToken.WEEKDAY_LONG)
            ) {
                afterRemovedWeekday = true
                // Also remove punctuation and space that only separated the weekday.
                val last = result.lastOrNull()
                if (last is WidgetDatePatternPart.Literal) {
                    val trimmed = last.text.trimEnd(' ', ',', '.', ';', ':', '-')
                    if (trimmed.isEmpty()) result.removeAt(result.lastIndex) else {
                        result[result.lastIndex] = WidgetDatePatternPart.Literal(trimmed)
                    }
                }
                continue
            }
            if (part is WidgetDatePatternPart.Literal) {
                val text = if (afterRemovedWeekday) {
                    afterRemovedWeekday = false
                    part.text.trimStart(' ', ',', '.', ';', ':', '-')
                } else {
                    part.text
                }
                if (text.isNotEmpty()) result.add(WidgetDatePatternPart.Literal(text))
            } else {
                afterRemovedWeekday = false
                result.add(part)
            }
        }
        return create(result)
    }

    private fun copyWith(transform: (WidgetDatePatternPart) -> WidgetDatePatternPart): WidgetDatePattern =
        create(parts.map(transform))

    private fun shortWeekday(date: LocalDate, locale: Locale): String =
        DateTimeFormatter.ofPattern("EEE", locale).format(date)

    sealed class ParseResult {
        data class Valid(val pattern: WidgetDatePattern) : ParseResult()
        data class Invalid(val error: Error, val detail: String? = null) : ParseResult()
    }

    enum class Error {
        EMPTY,
        NO_TOKENS,
        TOO_LONG,
        UNKNOWN_TOKEN,
        UNSUPPORTED_CHARACTER,
        UNCLOSED_QUOTE,
    }

    companion object {
        const val MAX_LENGTH = 30
        const val DEFAULT_PATTERN = "ddd., dd.mm.yyyy"

        /**
         * Characters the original three bundled pixel fonts draw; newer fonts
         * map missing or double-width letters through their fallback lists.
         */
        private val DRAWABLE_RANGES = listOf(
            0x0020..0x007E,
            0x00A0..0x00A3,
            0x00A5..0x00A5,
            0x00A7..0x00AB,
            0x00AE..0x00B0,
            0x00B4..0x00B4,
            0x00B6..0x00B8,
            0x00BA..0x00BB,
            0x00BF..0x0107,
            0x010A..0x0113,
            0x0116..0x011B,
            0x011E..0x0123,
            0x0126..0x0127,
            0x012A..0x012B,
            0x012E..0x0133,
            0x0136..0x0137,
            0x0139..0x013E,
            0x0141..0x0148,
            0x014A..0x014D,
            0x0150..0x015B,
            0x015E..0x0161,
            0x0164..0x0165,
            0x016A..0x017E,
            0x021A..0x021B,
            0x02C6..0x02C7,
            0x02D8..0x02DD,
            0x0300..0x0301,
            0x0326..0x0326,
            0x2013..0x2014,
            0x2018..0x201A,
            0x201C..0x201E,
            0x2022..0x2022,
            0x2026..0x2026,
            0x2039..0x203A,
            0x20AC..0x20AC,
            0x2122..0x2122,
        )

        fun isDrawable(codePoint: Int): Boolean =
            DRAWABLE_RANGES.any { codePoint in it }

        fun isDrawable(char: Char): Boolean = isDrawable(char.code)

        private fun create(newParts: List<WidgetDatePatternPart>): WidgetDatePattern {
            val merged = ArrayList<WidgetDatePatternPart>()
            for (part in newParts) {
                if (part is WidgetDatePatternPart.Literal && part.text.isEmpty()) continue
                val last = merged.lastOrNull()
                if (part is WidgetDatePatternPart.Literal && last is WidgetDatePatternPart.Literal) {
                    merged[merged.lastIndex] = WidgetDatePatternPart.Literal(last.text + part.text)
                } else {
                    merged.add(part)
                }
            }
            return WidgetDatePattern(merged)
        }

        /** Line breaks and tabs in the field are spaces; checking is language-independent. */
        private fun normalizeWhitespaceInput(input: String): String {
            if (input.none { it == '\r' || it == '\n' || it == '\t' }) return input
            val out = StringBuilder(input.length)
            var index = 0
            while (index < input.length) {
                val char = input[index]
                when (char) {
                    '\r' -> {
                        out.append(' ')
                        if (index + 1 < input.length && input[index + 1] == '\n') index++
                    }
                    '\n', '\t' -> out.append(' ')
                    else -> out.append(char)
                }
                index++
            }
            return out.toString()
        }

        private fun isInvisibleCodePoint(codePoint: Int): Boolean {
            if (codePoint == ' '.code) return false
            if (codePoint == 0x00A0 || codePoint == 0x034F) return true
            if (codePoint in 0xFE00..0xFE0F || codePoint in 0xE0100..0xE01EF) return true
            val type = Character.getType(codePoint)
            return Character.isISOControl(codePoint) ||
                Character.isWhitespace(codePoint) ||
                Character.isSpaceChar(codePoint) ||
                type == Character.CONTROL.toInt() ||
                type == Character.FORMAT.toInt() ||
                type == Character.SURROGATE.toInt() ||
                type == Character.PRIVATE_USE.toInt() ||
                type == Character.UNASSIGNED.toInt()
        }

        @Suppress("UNUSED_PARAMETER")
        fun parse(input: String, locale: Locale): ParseResult {
            val normalizedInput = normalizeWhitespaceInput(input)
            if (normalizedInput.isEmpty()) return ParseResult.Invalid(Error.EMPTY)
            if (normalizedInput.codePointCount(0, normalizedInput.length) > MAX_LENGTH) {
                return ParseResult.Invalid(Error.TOO_LONG)
            }
            val parts = ArrayList<WidgetDatePatternPart>()
            val literal = StringBuilder()
            var tokens = 0

            fun appendLiteral(text: String): ParseResult.Invalid? {
                var charIndex = 0
                while (charIndex < text.length) {
                    val codePoint = text.codePointAt(charIndex)
                    val invisible = isInvisibleCodePoint(codePoint)
                    if (invisible || !isDrawable(codePoint)) {
                        val detail = if (invisible) {
                            String.format(Locale.ROOT, "U+%04X", codePoint)
                        } else {
                            String(Character.toChars(codePoint))
                        }
                        return ParseResult.Invalid(Error.UNSUPPORTED_CHARACTER, detail)
                    }
                    charIndex += Character.charCount(codePoint)
                }
                literal.append(text)
                return null
            }

            fun flushLiteral() {
                if (literal.isNotEmpty()) {
                    parts.add(WidgetDatePatternPart.Literal(literal.toString()))
                    literal.setLength(0)
                }
            }

            var index = 0
            while (index < normalizedInput.length) {
                val char = normalizedInput[index]
                when {
                    char == '\'' -> {
                        flushLiteral()
                        index++
                        var closed = false
                        val quoted = StringBuilder()
                        while (index < normalizedInput.length) {
                            val next = normalizedInput[index]
                            if (next == '\'') {
                                if (index + 1 < normalizedInput.length && normalizedInput[index + 1] == '\'') {
                                    quoted.append('\'')
                                    index += 2
                                    continue
                                }
                                closed = true
                                index++
                                break
                            }
                            quoted.append(next)
                            index++
                        }
                        if (!closed) return ParseResult.Invalid(Error.UNCLOSED_QUOTE)
                        appendLiteral(quoted.toString())?.let { return it }
                        flushLiteral()
                    }
                    char.isLetter() -> {
                        if (!isDrawable(char)) {
                            appendLiteral(char.toString())?.let { return it }
                            index++
                            continue
                        }
                        flushLiteral()
                        val start = index
                        val lower = char.lowercaseChar()
                        index++
                        while (index < normalizedInput.length &&
                            normalizedInput[index].isLetter() &&
                            normalizedInput[index].lowercaseChar() == lower
                        ) {
                            index++
                        }
                        val raw = normalizedInput.substring(start, index)
                        val token = tokenFor(raw.lowercase(Locale.ROOT))
                            ?: return ParseResult.Invalid(Error.UNKNOWN_TOKEN, raw)
                        parts.add(WidgetDatePatternPart.Token(token))
                        tokens++
                    }
                    else -> {
                        if (Character.isHighSurrogate(char) &&
                            index + 1 < normalizedInput.length &&
                            Character.isLowSurrogate(normalizedInput[index + 1])
                        ) {
                            appendLiteral(normalizedInput.substring(index, index + 2))?.let { return it }
                            index += 2
                        } else {
                            appendLiteral(char.toString())?.let { return it }
                            index++
                        }
                    }
                }
            }
            flushLiteral()
            if (tokens == 0) return ParseResult.Invalid(Error.NO_TOKENS)
            return ParseResult.Valid(create(parts))
        }

        /** Parses [input] or returns null when it is not a valid pattern; checking is language-independent. */
        fun parseOrNull(input: String?, locale: Locale): WidgetDatePattern? =
            input?.let { (parse(it, locale) as? ParseResult.Valid)?.pattern }

        private fun tokenFor(token: String): WidgetDateToken? = when (token) {
            "d" -> WidgetDateToken.DAY
            "dd" -> WidgetDateToken.DAY_2
            "ddd", "eee" -> WidgetDateToken.WEEKDAY_SHORT
            "dddd", "eeee" -> WidgetDateToken.WEEKDAY_LONG
            "m" -> WidgetDateToken.MONTH
            "mm" -> WidgetDateToken.MONTH_2
            "mmm" -> WidgetDateToken.MONTH_SHORT
            "mmmm" -> WidgetDateToken.MONTH_LONG
            "yy" -> WidgetDateToken.YEAR_2
            "yyyy" -> WidgetDateToken.YEAR_4
            "t" -> WidgetDateToken.DAY
            "tt" -> WidgetDateToken.DAY_2
            "ttt" -> WidgetDateToken.WEEKDAY_SHORT
            "tttt" -> WidgetDateToken.WEEKDAY_LONG
            "j", "jjjj" -> WidgetDateToken.YEAR_4
            "jj" -> WidgetDateToken.YEAR_2
            else -> null
        }

        private fun twoDigits(value: Int): String = value.toString().padStart(2, '0')
    }
}
