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

data class WidgetPixelSize(
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Converts launcher size options into an exact bitmap pixel size.
 *
 * Launcher3 unions all supported device profile sizes into one rect:
 * portrait is the narrower/taller combination (minWidth, maxHeight) and
 * landscape the wider/shorter one (maxWidth, minHeight). When a launcher only
 * reports one size, both bounds are equal.
 */
object WidgetSizing {
    const val DEFAULT_WIDTH_DP = 250
    const val DEFAULT_HEIGHT_DP = 110

    /** True when the launcher has not told the width or the height yet. */
    fun isUnknown(options: WidgetOptions): Boolean =
        firstPositive(options.minWidthDp, options.maxWidthDp) == null ||
            firstPositive(options.minHeightDp, options.maxHeightDp) == null

    fun widthDp(options: WidgetOptions, landscape: Boolean): Int {
        val portrait = firstPositive(options.minWidthDp, options.maxWidthDp)
        val landscapeWidth = firstPositive(options.maxWidthDp, options.minWidthDp)
        return (if (landscape) landscapeWidth else portrait) ?: DEFAULT_WIDTH_DP
    }

    fun heightDp(options: WidgetOptions, landscape: Boolean): Int {
        val portrait = firstPositive(options.maxHeightDp, options.minHeightDp)
        val landscapeHeight = firstPositive(options.minHeightDp, options.maxHeightDp)
        return (if (landscape) landscapeHeight else portrait) ?: DEFAULT_HEIGHT_DP
    }

    fun pixelSize(
        options: WidgetOptions,
        density: Float,
        landscape: Boolean = false,
    ): WidgetPixelSize {
        val safeDensity = if (density > 0f) density else 1f
        val width = (widthDp(options, landscape) * safeDensity).roundToInt().coerceAtLeast(1)
        val height = (heightDp(options, landscape) * safeDensity).roundToInt().coerceAtLeast(1)
        return WidgetPixelSize(width, height)
    }

    private fun firstPositive(vararg values: Int): Int? = values.firstOrNull { it > 0 }
}
