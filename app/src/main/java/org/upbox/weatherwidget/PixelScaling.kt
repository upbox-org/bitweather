// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import kotlin.math.min

/** Integer-only scaling helpers kept free of Android APIs for unit testing. */
object PixelScaling {

    /**
     * Largest integer factor at which a [sourceWidth] x [sourceHeight] bitmap
     * still fits into the target box, clamped to at least 1 and at most
     * [maxScale]. Invalid or too-small targets fall back to 1.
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
        val fit = min(targetWidth / sourceWidth, targetHeight / sourceHeight)
        return fit.coerceIn(1, maxScale.coerceAtLeast(1))
    }
}
