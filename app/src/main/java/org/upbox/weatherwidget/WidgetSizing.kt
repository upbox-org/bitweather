// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import kotlin.math.roundToInt

/** Widget size bounds in dp from AppWidgetManager options. */
data class WidgetOptions(
    val minWidthDp: Int,
    val maxWidthDp: Int,
    val minHeightDp: Int,
    val maxHeightDp: Int,
)

/**
 * Pixel geometry for one widget update. [widthPx] x [heightPx] is the scaled
 * weather bitmap; the padding centers it inside the widget box reported by the
 * launcher so the TextClock overlay rows line up with the bitmap grid.
 */
data class WidgetBitmapMetrics(
    val scale: Int,
    val widthPx: Int,
    val heightPx: Int,
    val padLeft: Int,
    val padTop: Int,
    val padRight: Int,
    val padBottom: Int,
)

/** Integer scaling and bitmap memory cap for the RemoteViews weather bitmap. */
object WidgetSizing {

    /** Native low-resolution design grid: 144 x 72 logical pixels. */
    const val BASE_WIDTH = 144
    const val BASE_HEIGHT = 72

    /**
     * Stay comfortably below the ~1 MB Binder transaction budget shared by
     * RemoteViews updates. 144x72 at scale 4 is 663,552 bytes; scale 5 would
     * be 1,036,800 bytes and is refused.
     */
    const val MAX_BITMAP_BYTES = 700 * 1024

    const val DEFAULT_WIDTH_DP = 250
    const val DEFAULT_HEIGHT_DP = 110
    const val MAX_SCALE = 6

    /**
     * Uses all four option bounds. The smaller positive width/height bound is
     * the guaranteed space, so the bitmap always fits portrait and landscape
     * option sets; MAX_* provides the fallback when a launcher omits MIN_*.
     */
    fun effectiveWidthDp(options: WidgetOptions): Int {
        return listOf(options.minWidthDp, options.maxWidthDp)
            .filter { it > 0 }
            .minOrNull()
            ?: DEFAULT_WIDTH_DP
    }

    fun effectiveHeightDp(options: WidgetOptions): Int {
        return listOf(options.minHeightDp, options.maxHeightDp)
            .filter { it > 0 }
            .minOrNull()
            ?: DEFAULT_HEIGHT_DP
    }

    fun maxScaleForMemory(
        baseWidth: Int = BASE_WIDTH,
        baseHeight: Int = BASE_HEIGHT,
        maxBytes: Int = MAX_BITMAP_BYTES,
    ): Int {
        if (baseWidth <= 0 || baseHeight <= 0) return 1
        var best = 1
        for (scale in 1..MAX_SCALE) {
            val bytes = baseWidth.toLong() * scale * baseHeight.toLong() * scale * 4L
            if (bytes <= maxBytes) best = scale else break
        }
        return best
    }

    fun metrics(
        options: WidgetOptions,
        density: Float,
        baseWidth: Int = BASE_WIDTH,
        baseHeight: Int = BASE_HEIGHT,
        maxBytes: Int = MAX_BITMAP_BYTES,
    ): WidgetBitmapMetrics {
        val safeDensity = if (density > 0f) density else 1f
        val targetWidth = (effectiveWidthDp(options) * safeDensity)
            .roundToInt()
            .coerceAtLeast(1)
        val targetHeight = (effectiveHeightDp(options) * safeDensity)
            .roundToInt()
            .coerceAtLeast(1)
        val memoryCap = maxScaleForMemory(baseWidth, baseHeight, maxBytes)
        val scale = PixelScaling.integerScale(
            sourceWidth = baseWidth,
            sourceHeight = baseHeight,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            maxScale = memoryCap,
        )
        val widthPx = baseWidth * scale
        val heightPx = baseHeight * scale
        val diffX = (targetWidth - widthPx).coerceAtLeast(0)
        val diffY = (targetHeight - heightPx).coerceAtLeast(0)
        val left = diffX / 2
        val top = diffY / 2
        val right = diffX - left
        val bottom = diffY - top
        return WidgetBitmapMetrics(
            scale = scale,
            widthPx = widthPx,
            heightPx = heightPx,
            padLeft = left,
            padTop = top,
            padRight = right,
            padBottom = bottom,
        )
    }
}
