// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class WidgetSizeDp(val width: Float, val height: Float) {
    fun scaled(factor: Float) = WidgetSizeDp(width * factor, height * factor)
}

/** One drawing for a cell of the home screen. It is smaller than [cell] only if the cell cannot be real. */
data class WidgetVariant(val cell: WidgetSizeDp, val drawing: WidgetSizeDp = cell)

/**
 * One drawing per size the launcher has reported, all in one update.
 *
 * The widget is also drawn while another app is in front, so the orientation of
 * the display says nothing about the home screen. The launcher picks the drawing
 * instead, see "Home screen size and the app in front" in docs/DECISIONS.md.
 */
object WidgetVariants {
    /**
     * The system allows 1.5 times the pixels of the display for all bitmaps
     * together. Above that it rejects the update and forgets the widget.
     */
    private const val MAX_DISPLAY_SHARE = 1.4f

    /**
     * If no size fits, Android shows the one with the smallest area, which can
     * be the one for the other orientation. Each drawing is therefore also
     * offered for cells up to this much smaller than reported.
     */
    private const val LOOSE_FIT = 0.85f

    /** Android takes 16 sizes, and every drawing is offered for two. */
    private const val MAX_SIZES = 8

    /** Sizes to draw, upright home screen first; empty while the launcher has not reported any. */
    fun reported(options: WidgetOptions, listed: List<WidgetSizeDp>): List<WidgetSizeDp> {
        val sizes = listed.filter { it.width > 0f && it.height > 0f }
            .distinctBy { it.width.roundToInt() to it.height.roundToInt() }
            .sortedBy { it.width }
            .take(MAX_SIZES)
        if (sizes.isNotEmpty() || WidgetSizing.isUnknown(options)) return sizes
        return listOf(false, true).map { landscape ->
            WidgetSizeDp(
                WidgetSizing.widthDp(options, landscape).toFloat(),
                WidgetSizing.heightDp(options, landscape).toFloat(),
            )
        }.distinct()
    }

    /** No drawing is larger than the display, and all together stay below the limit of the system. */
    fun fit(cells: List<WidgetSizeDp>, displayWidthDp: Float, displayHeightDp: Float): List<WidgetVariant> {
        val short = min(displayWidthDp, displayHeightDp)
        val long = max(displayWidthDp, displayHeightDp)
        val drawings = cells.map {
            val wide = it.width > it.height
            WidgetSizeDp(min(it.width, if (wide) long else short), min(it.height, if (wide) short else long))
        }
        val area = drawings.sumOf { it.width.toDouble() * it.height }
        val allowed = short.toDouble() * long * MAX_DISPLAY_SHARE
        val factor = if (area > allowed) sqrt(allowed / area).toFloat() else 1f
        return cells.zip(drawings) { cell, drawing ->
            WidgetVariant(cell, if (factor < 1f) drawing.scaled(factor) else drawing)
        }
    }

    /**
     * Sends all [variants] in one update. If that fails for any reason, for
     * example because of a lower memory limit, it tries again with fewer, down
     * to the first one, and at last with that one at half its size.
     *
     * With [exact] sizes every drawing has its own screen reader texts.
     * Otherwise the sizes are guesses, and all get the texts of the largest
     * one, so nothing visible is left out.
     */
    fun send(
        variants: List<WidgetVariant>,
        exact: Boolean,
        render: (WidgetSizeDp) -> WidgetRenderResult,
        build: (WidgetRenderResult) -> RemoteViews,
        update: (RemoteViews) -> Unit,
    ) {
        var count = variants.size
        var factor = 1f
        while (true) {
            val attempt = runCatching {
                val drawn = variants.take(count).map { it.cell to render(it.drawing.scaled(factor)) }
                val texts = drawn.maxBy { (cell, _) -> cell.width * cell.height }.second
                val results = if (exact) {
                    drawn
                } else {
                    drawn.map { (cell, result) ->
                        cell to result.copy(
                            contentDescription = texts.contentDescription,
                            tapDescriptions = texts.tapDescriptions,
                        )
                    }
                }
                update(combine(results, exact, build))
            }
            if (attempt.isSuccess) return
            when {
                count > 1 -> count = (count + 1) / 2
                factor == 1f -> factor = 0.5f
                else -> attempt.getOrThrow()
            }
        }
    }

    private fun combine(
        drawn: List<Pair<WidgetSizeDp, WidgetRenderResult>>,
        exact: Boolean,
        build: (WidgetRenderResult) -> RemoteViews,
    ): RemoteViews {
        if (drawn.size == 1) return build(drawn.single().second)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            // Two sizes at most, upright first: older versions have no list.
            return RemoteViews(build(drawn.last().second), build(drawn.first().second))
        }
        val views = LinkedHashMap<SizeF, RemoteViews>()
        for ((cell, result) in drawn) views[SizeF(cell.width, cell.height)] = build(result)
        if (exact) {
            for ((cell, result) in drawn) {
                val loose = cell.scaled(LOOSE_FIT)
                views.getOrPut(SizeF(loose.width, loose.height)) { build(result) }
            }
        }
        return RemoteViews(views)
    }
}
