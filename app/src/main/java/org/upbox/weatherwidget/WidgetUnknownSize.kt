// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.SizeF
import android.view.Display
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class WidgetSizeDp(val width: Float, val height: Float)

/**
 * Fills the widget while the launcher has not reported its size.
 *
 * Launcher3 loses the size when a widget is pinned through the system
 * permission dialog and reports it only after a restart or a resize. Until then
 * the widget sends several sizes and the launcher shows the largest one that
 * fits, see "Unknown widget size" in docs/DECISIONS.md.
 */
object WidgetUnknownSize {
    /**
     * The system rejects updates with more than 6 bytes of bitmaps per display
     * pixel, and then shows an empty widget. Bitmaps take 4 bytes per pixel, so
     * this uses half of the limit. The other half covers foldables, whose limit
     * can come from the smaller display.
     */
    private const val MAX_DISPLAY_SHARE = 0.75f

    private const val LARGE_SCREEN_DP = 600f

    /** Workspace margins, widget padding and a small reserve for other launchers. */
    private const val GRID_MARGIN_DP = 21f
    private const val WIDGET_MARGIN_DP = 13f

    /** Height Launcher3 keeps for status bar, search and dock in its 5x5 and 4x4 phone grids. */
    private const val RESERVED_FIVE_ROWS_DP = 426f
    private const val RESERVED_FOUR_ROWS_DP = 360f

    /** The whole display in its current rotation, the same size the system limit is based on. */
    @Suppress("DEPRECATION") // The replacement needs a context that belongs to a window.
    fun displaySize(context: Context): WidgetPixelSize {
        val size = Point()
        context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            .getRealSize(size)
        return WidgetPixelSize(size.x, size.y)
    }

    /** Sizes for a 4x2 widget, most important first, starting with the default size. */
    fun candidates(displayWidthDp: Float, displayHeightDp: Float): List<WidgetSizeDp> {
        val large = min(displayWidthDp, displayHeightDp) >= LARGE_SCREEN_DP
        // Phone home screens are upright, even when the app in front of them is not.
        val width = if (large) displayWidthDp else min(displayWidthDp, displayHeightDp)
        val height = if (large) displayHeightDp else max(displayWidthDp, displayHeightDp)
        fun span(columns: Int) = (width - GRID_MARGIN_DP) * 4 / columns - WIDGET_MARGIN_DP
        fun twoRows(rows: Int, reserved: Float) = max(
            (height - reserved) * 2 / rows - WIDGET_MARGIN_DP,
            WidgetSizing.DEFAULT_HEIGHT_DP.toFloat(),
        )

        val wanted = if (large) {
            listOf(
                WidgetSizeDp(450f, 290f),
                WidgetSizeDp(span(6), height * 0.18f),
                WidgetSizeDp(span(5), height * 0.18f),
                WidgetSizeDp(span(4), height * 0.18f),
                WidgetSizeDp(span(6), height * 0.28f),
            )
        } else {
            listOf(
                WidgetSizeDp(span(5), twoRows(5, RESERVED_FIVE_ROWS_DP)),
                WidgetSizeDp(span(4), twoRows(5, RESERVED_FIVE_ROWS_DP)),
                WidgetSizeDp(span(4), twoRows(4, RESERVED_FOUR_ROWS_DP)),
            )
        }
        val default = WidgetSizeDp(
            WidgetSizing.DEFAULT_WIDTH_DP.toFloat(),
            WidgetSizing.DEFAULT_HEIGHT_DP.toFloat(),
        )
        val sizes = mutableListOf(default)
        var free = width * height * MAX_DISPLAY_SHARE - default.width * default.height
        for (size in wanted.map { WidgetSizeDp(floor(it.width), floor(it.height)) }) {
            val area = size.width * size.height
            if (size.width < default.width || size.height < default.height || area > free) continue
            sizes += size
            free -= area
        }
        return sizes.distinct()
    }

    /**
     * Sends all [sizes] in one update. If that fails for any reason, for example
     * because of a lower memory limit, it tries again with fewer sizes, down to
     * the first one. Every variant gets the screen reader texts of the largest
     * one, so nothing visible is left out.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    fun send(
        sizes: List<WidgetSizeDp>,
        render: (WidgetSizeDp) -> WidgetRenderResult,
        build: (WidgetRenderResult) -> RemoteViews,
        update: (RemoteViews) -> Unit,
    ) {
        var count = sizes.size
        while (true) {
            val result = runCatching {
                val results = sizes.take(count).map { it to render(it) }
                val spoken = results.maxBy { (size, _) -> size.width * size.height }.second
                val variants = results.associate { (size, result) ->
                    SizeF(size.width, size.height) to build(
                        result.copy(
                            contentDescription = spoken.contentDescription,
                            tapDescriptions = spoken.tapDescriptions,
                        ),
                    )
                }
                update(RemoteViews(variants))
            }
            if (result.isSuccess) return
            if (count == 1) result.getOrThrow()
            count = (count + 1) / 2
        }
    }
}
