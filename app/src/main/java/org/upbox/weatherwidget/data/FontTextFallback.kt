// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import java.text.Normalizer

/**
 * Replaces letters that a font cannot draw normally with base letters from the
 * same font before measuring and drawing. A font without a fallback list
 * returns the very same String instance.
 */
object FontTextFallback {
    fun apply(text: String, font: FontEntry): String {
        val fallbacks = font.fallbacks ?: return text
        val composed = Normalizer.normalize(text, Normalizer.Form.NFC)
        if (fallbacks.isEmpty()) return composed
        var out: StringBuilder? = null
        var index = 0
        while (index < composed.length) {
            val codePoint = composed.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            val original = String(Character.toChars(codePoint))
            val replacement = fallbacks[original]
            if (replacement != null) {
                if (out == null) {
                    out = StringBuilder(composed.length).append(composed, 0, index)
                }
                out.append(replacement)
            } else if (out != null) {
                out.append(composed, index, index + charCount)
            }
            index += charCount
        }
        return out?.toString() ?: composed
    }
}
