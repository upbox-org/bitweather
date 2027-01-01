// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import org.upbox.weatherwidget.data.FontEntry
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Small pixel-font sample drawn at a whole-number multiple of the font's native size. */
class PixelFontSampleDrawable(
    context: Context,
    font: FontEntry,
    private val text: String = "21:02 8°",
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isSubpixelText = false
        isLinearText = false
        isFakeBoldText = false
        typeface = Typeface.createFromAsset(context.applicationContext.assets, font.file)
        color = context.getColor(R.color.app_text)
        textAlign = Paint.Align.LEFT
        textSize = font.nativePx.toFloat()
    }
    private val baseWidth = ceil(paint.measureText(text)).toInt().coerceAtLeast(1)
    private val baseTextBounds = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
    private val baseInkHeight = baseTextBounds.height().coerceAtLeast(1)
    private val targetInkHeight = dp(16, density)
    private val scale: Int =
        (targetInkHeight.toFloat() / baseInkHeight).roundToInt().coerceAtLeast(1)
    private val nativePx = font.nativePx

    override fun getIntrinsicWidth(): Int = baseWidth * scale

    override fun getIntrinsicHeight(): Int = baseInkHeight * scale

    override fun draw(canvas: Canvas) {
        paint.textSize = (nativePx * scale).toFloat()
        val ink = Rect()
        paint.getTextBounds(text, 0, text.length, ink)
        val baseline = bounds.top + (bounds.height() - ink.height()) / 2f - ink.top
        canvas.drawText(text, bounds.left.toFloat(), baseline, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun dp(value: Int, density: Float): Int = (value * density).toInt().coerceAtLeast(1)
}

/** Four pack icons (sun, clouds, rain, snow) at an exact integer nearest-neighbour scale. */
class IconPackSampleDrawable(
    context: Context,
    private val bitmaps: List<Bitmap>,
    private val lightPlate: Boolean,
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val iconPx = 16
    private val scale = PixelScaling.integerScale(
        sourceWidth = iconPx,
        sourceHeight = iconPx,
        targetWidth = dp(32, density),
        targetHeight = dp(32, density),
        maxScale = 4,
    )
    private val sourceSize = bitmaps.firstOrNull()?.width?.takeIf { it > 0 } ?: iconPx
    private val drawScale = if (sourceSize == iconPx) {
        scale
    } else {
        WidgetLargeIcons.factor(iconPx * scale, sourceSize).let { if (it > 0) it else 1 }
    }
    private val scaled = bitmaps.map { PixelScaling.upscaleNearest(it, drawScale) }
    private val scaledSize = sourceSize * drawScale
    private val gap = dp(4, density)
    private val platePadding = if (lightPlate) dp(4, density) else 0
    private val paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
    }

    override fun getIntrinsicWidth(): Int {
        if (scaled.isEmpty()) return 0
        val iconsWidth = scaled.size * scaledSize + (scaled.size - 1) * gap
        return iconsWidth + platePadding * 2
    }

    override fun getIntrinsicHeight(): Int = if (scaled.isEmpty()) 0 else scaledSize + platePadding * 2

    override fun draw(canvas: Canvas) {
        if (scaled.isEmpty()) return
        if (lightPlate) {
            paint.color = 0xFFEEF2F6.toInt()
            canvas.drawRect(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
                paint,
            )
        }
        val top = bounds.top + (bounds.height() - scaledSize) / 2
        scaled.forEachIndexed { index, bitmap ->
            val left = bounds.left + platePadding + index * (scaledSize + gap)
            canvas.drawBitmap(bitmap, left.toFloat(), top.toFloat(), paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun dp(value: Int, density: Float): Int = (value * density).toInt().coerceAtLeast(1)
}
