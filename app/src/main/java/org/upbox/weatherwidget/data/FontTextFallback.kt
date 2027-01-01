// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/**
 * Replaces letters that a font cannot draw normally with base letters from the
 * same font before measuring and drawing. A font without a fallback list
 * returns the very same String instance.
 */
object FontTextFallback {
    fun apply(text: String, font: FontEntry): String {
        if (font.fallbacks.isEmpty() || text.isEmpty()) return text
        var out: StringBuilder? = null
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            val original = String(Character.toChars(codePoint))
            val replacement = font.fallbacks[original]
            if (replacement != null) {
                if (out == null) {
                    out = StringBuilder(text.length).append(text, 0, index)
                }
                out.append(replacement)
            } else if (out != null) {
                out.append(text, index, index + charCount)
            }
            index += charCount
        }
        return out?.toString() ?: text
    }
}
