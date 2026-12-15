// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the clock text with the bundled pixel font into a bitmap.
 *
 * Antialiasing and filtering are off, and the intermediate bitmap is enlarged
 * by an integer factor only, so every font pixel stays a crisp square.
 */
object PixelClockRenderer {

    private const val BASE_TEXT_SIZE_PX = 16f
    private const val MAX_UPSCALE = 6

    fun render(context: Context, text: String, targetWidth: Int, targetHeight: Int): Bitmap {
        val width = targetWidth.coerceAtLeast(1)
        val height = targetHeight.coerceAtLeast(1)

        val paint = Paint().apply {
            isAntiAlias = false
            isDither = false
            isSubpixelText = false
            isLinearText = false
            textSize = BASE_TEXT_SIZE_PX
            typeface = context.resources.getFont(R.font.press_start_2p)
            color = context.getColor(R.color.widget_text)
            style = Paint.Style.FILL
        }

        val metrics = paint.fontMetrics
        val baseWidth = max(1, ceil(paint.measureText(text)).toInt() + 2)
        val baseHeight = max(1, ceil(metrics.descent - metrics.ascent).toInt() + 2)
        val base = Bitmap.createBitmap(baseWidth, baseHeight, Bitmap.Config.ARGB_8888)
        Canvas(base).apply {
            drawColor(Color.TRANSPARENT)
            drawText(text, 1f, 1f - metrics.ascent, paint)
        }

        val scale = PixelScaling.integerScale(
            sourceWidth = base.width,
            sourceHeight = base.height,
            targetWidth = width,
            targetHeight = height,
            maxScale = MAX_UPSCALE,
        )
        val scaledWidth = base.width * scale
        val scaledHeight = base.height * scale
        val scaled = Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.ARGB_8888)
        Canvas(scaled).apply {
            drawColor(Color.TRANSPARENT)
            drawBitmap(
                base,
                null,
                Rect(0, 0, scaledWidth, scaledHeight),
                Paint().apply {
                    isAntiAlias = false
                    isFilterBitmap = false
                    isDither = false
                },
            )
        }

        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(output).apply {
            drawColor(Color.TRANSPARENT)
            drawBitmap(
                scaled,
                ((width - min(width, scaledWidth)) / 2f).roundToInt().toFloat(),
                ((height - min(height, scaledHeight)) / 2f).roundToInt().toFloat(),
                null,
            )
        }
        return output
    }
}
