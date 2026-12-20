// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.graphics.Bitmap

/** Integer-only nearest-neighbour scaling helpers. */
object PixelScaling {

    /**
     * Largest integer factor at which a [sourceWidth] x [sourceHeight] asset
     * fits into the target box, clamped to 1..[maxScale].
     */
    fun integerScale(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        maxScale: Int = 6,
    ): Int {
        if (sourceWidth <= 0 || sourceHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) {
            return 1
        }
        val fit = minOf(targetWidth / sourceWidth, targetHeight / sourceHeight)
        return fit.coerceIn(1, maxScale.coerceAtLeast(1))
    }

    /** Scales a pixel array by an exact integer factor with nearest-neighbour sampling. */
    fun scaleNearestPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        scale: Int,
    ): IntArray {
        require(width > 0 && height > 0) { "source dimensions must be positive" }
        require(scale >= 1) { "scale must be at least 1" }
        require(pixels.size == width * height) { "pixel array size does not match dimensions" }
        if (scale == 1) return pixels.copyOf()
        val outWidth = width * scale
        val out = IntArray(outWidth * height * scale)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val color = pixels[y * width + x]
                val baseY = y * scale
                val baseX = x * scale
                for (dy in 0 until scale) {
                    val rowStart = (baseY + dy) * outWidth + baseX
                    for (dx in 0 until scale) {
                        out[rowStart + dx] = color
                    }
                }
            }
        }
        return out
    }

    /**
     * Recolours every non-transparent pixel to the RGB of [color] while keeping
     * its original alpha channel (transparent pixels stay alpha 0, opaque stay
     * 255). No new alpha values are introduced.
     */
    fun recolourOpaquePixels(pixels: IntArray, color: Int): IntArray {
        val rgb = color and 0x00FFFFFF
        val out = IntArray(pixels.size)
        for (index in pixels.indices) {
            val pixel = pixels[index]
            val alpha = (pixel ushr 24) and 0xFF
            out[index] = if (alpha == 0) 0 else (alpha shl 24) or rgb
        }
        return out
    }

    /** Returns a nearest-neighbour upscaled copy of [source]; scale 1 returns [source]. */
    fun upscaleNearest(source: Bitmap, scale: Int): Bitmap {
        require(scale >= 1) { "scale must be at least 1" }
        if (scale == 1) return source
        val width = source.width
        val height = source.height
        val sourcePixels = IntArray(width * height)
        source.getPixels(sourcePixels, 0, width, 0, 0, width, height)
        val scaled = scaleNearestPixels(sourcePixels, width, height, scale)
        return Bitmap.createBitmap(
            scaled,
            width * scale,
            height * scale,
            Bitmap.Config.ARGB_8888,
        )
    }
}
