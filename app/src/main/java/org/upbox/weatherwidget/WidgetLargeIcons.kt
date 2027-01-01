// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

/**
 * Swaps 16x16 weather icons of a finished plan for the larger drawing of the
 * pack, for example 23x23 (icon pack format v2).
 *
 * The plan is made for 16x16 icons as always, so texts, rows and the detail row
 * are the same with every pack. An icon that got a box of 16 x s pixels takes
 * the largest whole factor of the larger drawing that stays between 85% and
 * 110% of that box. If there is none, or no room for the extra pixels, the
 * 16x16 drawing of the same pack stays.
 */
internal object WidgetLargeIcons {
    const val GRID = 16
    private const val SMALLEST_PERCENT = 85
    private const val LARGEST_PERCENT = 110

    /** Whole factor for a drawing of [size] pixels in a box of [box] pixels; 0 when none comes close. */
    fun factor(box: Int, size: Int): Int {
        val factor = box * LARGEST_PERCENT / (100 * size)
        return if (factor * size * 100 >= box * SMALLEST_PERCENT) factor else 0
    }

    fun apply(plan: WidgetLayoutPlan, size: Int, largeKey: (String) -> String?): WidgetLayoutPlan =
        forecast(current(plan, size, largeKey), size, largeKey)

    private fun resized(icon: WidgetIconPlacement, size: Int, x: Int, y: Int, key: String): WidgetIconPlacement {
        val factor = factor(icon.size, size)
        return icon.copy(key = key, x = x, y = y, size = factor * size, scale = factor)
    }

    /** Keeps the right edge and the middle line of the icon. */
    private fun current(plan: WidgetLayoutPlan, size: Int, largeKey: (String) -> String?): WidgetLayoutPlan {
        val icon = plan.currentIcon ?: return plan
        val key = icon.key?.let(largeKey) ?: return plan
        val factor = factor(icon.size, size)
        if (factor == 0) return plan
        val extra = factor * size - icon.size
        val large = resized(icon, size, icon.x - extra, icon.y - Math.floorDiv(extra, 2), key)
        val below = listOfNotNull(
            plan.row2.takeIf { plan.dateRowVisible },
            plan.detailRow,
            plan.forecastRow.takeIf { plan.forecastRowVisible },
        ).minOfOrNull { it.top } ?: plan.heightPx
        val left = listOfNotNull(plan.clock.bounds, plan.stale?.bounds).maxOf { it.right }
        val fits = extra <= 0 || large.bounds.let { it.top >= 0 && it.bottom < below && it.left > left }
        if (!fits) return plan
        return plan.copy(
            currentIcon = large,
            row1 = plan.row1.copy(
                top = minOf(plan.row1.top, large.bounds.top),
                bottom = maxOf(plan.row1.bottom, large.bounds.bottom),
            ),
        )
    }

    /** All days change together. Extra pixels push the day up and the temperatures down. */
    private fun forecast(plan: WidgetLayoutPlan, size: Int, largeKey: (String) -> String?): WidgetLayoutPlan {
        val icons = plan.forecastColumns.mapNotNull { it.icon }
        if (icons.isEmpty() || icons.any { it.key?.let(largeKey) == null }) return plan
        val factor = factor(icons.first().size, size)
        if (factor == 0) return plan
        val extra = factor * size - icons.first().size
        val up = if (extra > 0) extra / 2 else 0
        val down = if (extra > 0) extra - up else 0
        if (extra > 0) {
            val above = when {
                plan.detailRow != null -> plan.detailRow.bottom
                plan.dateRowVisible -> plan.row2.bottom
                plan.clockRowVisible -> plan.row1.bottom
                else -> 0
            }
            val room = plan.forecastRow.top - above >= 2 * up && plan.heightPx - plan.forecastRow.bottom >= 2 * down
            val wide = plan.forecastColumns.all { column ->
                val outline = column.icon?.let { it.bounds.width - it.size } ?: 0
                factor * size + outline < column.bounds.width
            }
            if (!room || !wide) return plan
        }
        fun taller(row: RectI) = row.copy(top = row.top - up, bottom = row.bottom + down)
        return plan.copy(
            forecastRow = taller(plan.forecastRow),
            forecastColumns = plan.forecastColumns.map { column ->
                column.copy(
                    bounds = taller(column.bounds),
                    label = column.label.copy(top = column.label.top - up, baseline = column.label.baseline - up),
                    temperature = column.temperature.copy(
                        top = column.temperature.top + down,
                        baseline = column.temperature.baseline + down,
                    ),
                    icon = column.icon?.let {
                        val shift = Math.floorDiv(extra, 2)
                        resized(it, size, it.x - shift, it.y - if (extra > 0) up else shift, largeKey(it.key!!)!!)
                    },
                )
            },
        )
    }
}
