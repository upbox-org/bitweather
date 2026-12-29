// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import kotlin.math.ceil
import kotlin.math.max

/**
 * Measures text with the same non-antialiased Paint settings used to draw the
 * widget. Widths and vertical ink extents are rounded outwards to whole pixels
 * so layout boxes never cut off a glyph.
 */
class AndroidTextMetrics(typeface: Typeface) : WidgetTextMetrics {
    private val paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isSubpixelText = false
        isLinearText = false
        isFakeBoldText = false
        this.typeface = typeface
        style = Paint.Style.FILL
        textAlign = Paint.Align.LEFT
    }
    private val cache = HashMap<Pair<String, Int>, TextInkMetrics>()
    private val inkCache = HashMap<Pair<String, Int>, TextInkMetrics>()
    private val bounds = Rect()

    override fun measure(text: String, textPx: Int): TextInkMetrics {
        if (text.isEmpty()) return TextInkMetrics(ascent = 0, descent = 0, left = 0, right = 0)
        return cache.getOrPut(text to textPx) {
            paint.textSize = textPx.toFloat()
            val metrics = paint.fontMetrics
            paint.getTextBounds(text, 0, text.length, bounds)
            val widths = FloatArray(text.length)
            paint.getTextWidths(text, widths)
            var advance = 0f
            for (width in widths) advance += width
            val measured = max(paint.measureText(text), advance)
            TextInkMetrics(
                ascent = max(ceil(-metrics.ascent.toDouble()).toInt(), max(0, -bounds.top)),
                descent = max(ceil(metrics.descent.toDouble()).toInt(), max(0, bounds.bottom)),
                left = max(0, -bounds.left),
                right = max(ceil(measured.toDouble()).toInt(), bounds.right),
            )
        }
    }

    override fun ink(text: String, textPx: Int): TextInkMetrics {
        if (text.isEmpty()) return measure(text, textPx)
        return inkCache.getOrPut(text to textPx) {
            val line = measure(text, textPx)
            paint.textSize = textPx.toFloat()
            paint.getTextBounds(text, 0, text.length, bounds)
            line.copy(ascent = -bounds.top, descent = bounds.bottom)
        }
    }

    override fun blankEnd(text: String, textPx: Int): Int {
        val line = measure(text, textPx)
        paint.textSize = textPx.toFloat()
        paint.getTextBounds(text, 0, text.length, bounds)
        return line.right - bounds.right
    }
}
