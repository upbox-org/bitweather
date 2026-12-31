// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import kotlin.math.max
import kotlin.math.roundToInt

/** The visible detail values and the row block they are centred in. */
internal class WidgetDetailRowPlan(
    val slots: List<WidgetDetailSlotPlacement>,
    val block: RectI,
    val geometryMultiple: Int,
)

/**
 * Plans the detail row inside [row].
 *
 * Row height, icon size and icon outline come only from the widget size, the
 * font, the settings and the [WidgetDetailSlotInput.reference] texts. They are
 * the same in every weather, so neither the other rows nor the icon size
 * change with the weather.
 *
 * Every value gets the width it needs. When the row is too narrow, the optional
 * value goes first, then the shorter precipitation text is used, then the text
 * shrinks down to [MIN_CAP_HEIGHT_DP], and only then whole values are dropped
 * from the last slot forwards. Essential values (precipitation while it is on
 * or expected) stay.
 */
internal class WidgetDetailRowPlanner(
    private val row: RectI,
    private val density: Float,
    private val nativePx: Int,
    private val steps: WidgetTextSteps,
    private val preferredIconScale: Int,
    private val innerGap: Int,
    private val outlineMode: OutlineMode,
    private val metrics: WidgetTextMetrics,
    private val fixedMultiple: Int? = null,
    private val fixedIconScale: Int? = null,
    private val centerVertically: Boolean = false,
    private val preferValueCount: Boolean = false,
) {
    private class Value(val index: Int, val slot: WidgetDetailSlotInput)

    private class Shown(val value: Value, val text: String)

    /** Extents above and below the middle of the digits; icons are centred on the same line. */
    private class Geometry(val multiple: Int, val iconScale: Int, val above: Int, val below: Int) {
        val height: Int get() = above + below
    }

    private class Fit(val shown: List<Shown>, val multiple: Int)

    /** The minimum in whole pixels, there is nothing in between on a display. */
    private val minCap = (MIN_CAP_HEIGHT_DP * density).roundToInt().coerceAtLeast(1)

    /** A font without measurable digits keeps its preferred size. */
    private val minMultiple = (1..MAX_MULTIPLE).firstOrNull { cap(it) >= minCap } ?: steps.largest
    private val minIconScale = (minCap + ICON_SIZE - 1) / ICON_SIZE

    /** Geometry and width facts for one fixed text step and icon scale. */
    internal data class TargetMeasure(
        val height: Int,
        val fitsWidth: Boolean,
        val fitsAllReferences: Boolean,
    )

    private fun values(slots: List<WidgetDetailSlotInput>): List<Value> = slots
        .take(WidgetDisplaySettings.SLOT_COUNT)
        .mapIndexed(::Value)
        .filter { it.slot.metric != DetailMetric.NONE && it.slot.text.isNotEmpty() }

    fun plan(slots: List<WidgetDetailSlotInput>): WidgetDetailRowPlan? {
        val values = values(slots)
        if (values.isEmpty()) return null
        val geometry = if (fixedMultiple != null && fixedIconScale != null) {
            geometry(values, fixedMultiple.coerceAtLeast(1), fixedIconScale.coerceAtLeast(1))
        } else {
            chooseGeometry(values)
        }
        val fit = chooseValues(values, geometry)
        val verticalShift = if (centerVertically) {
            max(0, geometry.below - smallestDownExtent(geometry))
        } else {
            0
        }
        val blockHeight = geometry.height + verticalShift
        val top = row.top + (row.height - blockHeight) / 2
        val block = RectI(row.left, top, row.right, top + blockHeight)
        val middle = top + geometry.above + verticalShift
        return WidgetDetailRowPlan(
            slots = place(fit, geometry, middle),
            block = block,
            geometryMultiple = geometry.multiple,
        )
    }

    /** Measures one fixed step and icon scale without touching the current texts' fit. */
    internal fun measureTarget(
        slots: List<WidgetDetailSlotInput>,
        multiple: Int,
        iconScale: Int,
        centered: Boolean = false,
    ): TargetMeasure? {
        val values = values(slots)
        if (values.isEmpty()) return null
        val candidate = geometry(values, multiple, iconScale.coerceAtLeast(1))
        val fitsWidth = leastFavourableWidth(values, candidate) <= row.width
        val widestReference = values.sumOf { value ->
            val widest = value.slot.reference.maxOfOrNull { textWidth(it, multiple) } ?: 0
            textOffset(value.slot, candidate) + widest
        } + itemGap(multiple) * (values.size - 1)
        val shift = if (centered) max(0, candidate.below - smallestDownExtent(candidate)) else 0
        return TargetMeasure(
            height = candidate.height + shift,
            fitsWidth = fitsWidth,
            fitsAllReferences = widestReference <= row.width,
        )
    }

    /** Height of the digits without outline. */
    private fun cap(multiple: Int): Int =
        metrics.ink("0", nativePx * multiple).let { it.ascent + it.descent }

    /** Distance from the middle of the digits down to the baseline. */
    private fun baselineBelowMiddle(multiple: Int): Int =
        metrics.ink("0", nativePx * multiple).ascent - cap(multiple) / 2

    private fun decoration(multiple: Int) =
        WidgetLayoutPlanner.decoration(outlineMode, WidgetLayoutPlanner.cellPx(multiple))

    /** Icons keep the outline width they have with Press Start 2P, also next to coarser fonts. */
    private fun iconDecoration(geometryMultiple: Int) =
        WidgetLayoutPlanner.decoration(outlineMode, steps.iconCell(geometryMultiple))

    private fun geometry(values: List<Value>, multiple: Int, iconScale: Int): Geometry {
        val inks = values.flatMap { it.slot.reference }.distinct()
            .map { metrics.ink(it, nativePx * multiple) }
        val outline = decoration(multiple)
        val iconOutline = iconDecoration(multiple)
        val icon = ICON_SIZE * iconScale
        val baseline = baselineBelowMiddle(multiple)
        return Geometry(
            multiple = multiple,
            iconScale = iconScale,
            above = max(inks.maxOf { it.ascent } - baseline + outline.top, icon / 2 + iconOutline.top),
            below = max(inks.maxOf { it.descent } + baseline + outline.bottom, icon - icon / 2 + iconOutline.bottom),
        )
    }

    /** Lowest possible visible ink extent below the middle for digits and outline. */
    private fun smallestDownExtent(geometry: Geometry): Int {
        val multiple = geometry.multiple
        val outline = decoration(multiple)
        val iconOutline = iconDecoration(multiple)
        val px = nativePx * multiple
        val digit = metrics.ink("0", px)
        val textDown = baselineBelowMiddle(multiple) + digit.descent + outline.bottom
        val iconSize = ICON_SIZE * geometry.iconScale
        val iconDown = iconSize - iconSize / 2 + iconOutline.bottom
        return max(textDown, iconDown)
    }

    /** The largest icons, and with them the largest text, that have room in every weather. */
    private fun chooseGeometry(values: List<Value>): Geometry {
        val largest = (steps.largest downTo minMultiple).firstOrNull { multiple ->
            val px = nativePx * multiple
            val line = steps.height(multiple, metrics.letters("0", px), metrics.measure("0", px))
            val outline = decoration(multiple)
            outline.top + line.ascent + line.descent + outline.bottom <= row.height
        } ?: minMultiple
        val smallest = geometry(values, minMultiple, minIconScale)
        val budget = max(row.height, smallest.height)
        var fallback = smallest
        for (iconScale in max(preferredIconScale, minIconScale) downTo minIconScale) {
            val candidate = (largest downTo minMultiple)
                .map { geometry(values, it, iconScale) }
                .firstOrNull { it.height <= budget } ?: continue
            if (leastFavourableWidth(values, candidate) <= row.width) return candidate
            fallback = candidate
        }
        return fallback
    }

    /** Row width at the minimum text size with the widest reference text in every value. */
    private fun leastFavourableWidth(values: List<Value>, geometry: Geometry): Int {
        fun width(value: Value) = iconWidth(0, geometry) + itemGap(minMultiple) +
            value.slot.reference.maxOf { textWidth(it, minMultiple) }
        val withoutOptional = listOf(
            values - setOfNotNull(optionalValue(values) { false }),
            values - setOfNotNull(optionalValue(values) { it.slot.metric == DetailMetric.PRECIPITATION }),
        )
        return withoutOptional.maxOf { shown -> shown.sumOf(::width) } - itemGap(minMultiple)
    }

    /** The fifth value is optional. If it must stay, the last other value takes that role. */
    private fun optionalValue(values: List<Value>, essential: (Value) -> Boolean): Value? {
        val last = values.last()
        return when {
            last.index < WidgetDisplaySettings.FIXED_SLOT_COUNT -> null
            !essential(last) -> last
            values.size > WidgetDisplaySettings.FIXED_SLOT_COUNT -> values.lastOrNull { !essential(it) }
            else -> null
        }
    }

    private fun chooseValues(all: List<Value>, geometry: Geometry): Fit {
        fun full(values: List<Value>) = values.map { Shown(it, it.slot.text) }
        fun short(values: List<Value>) = values.map { Shown(it, it.slot.shortText) }
        fun largestFit(vararg candidates: List<Shown>): Fit? {
            for (multiple in geometry.multiple downTo minMultiple) {
                candidates.firstOrNull { rowWidth(it, multiple, geometry) <= row.width }
                    ?.let { return Fit(it, multiple) }
            }
            return null
        }

        var values = all - setOfNotNull(optionalValue(all) { it.slot.essential })
        var fit = if (preferValueCount) {
            largestFit(full(all), short(all), full(values), short(values))
        } else {
            largestFit(full(all), full(values), short(values))
        }
        while (fit == null && values.size > 1) {
            values = values - (values.lastOrNull { !it.slot.essential } ?: values.last())
            fit = largestFit(full(values), short(values))
        }
        return fit ?: Fit(short(values), minMultiple)
    }

    private fun rowWidth(shown: List<Shown>, multiple: Int, geometry: Geometry): Int =
        shown.sumOf { itemWidth(it, multiple, geometry) } + itemGap(multiple) * (shown.size - 1)

    private fun itemWidth(item: Shown, multiple: Int, geometry: Geometry): Int =
        textOffset(item.value.slot, geometry) + textWidth(item.text, multiple)

    private fun textOffset(slot: WidgetDetailSlotInput, geometry: Geometry): Int =
        if (slot.iconKey == null) 0 else iconWidth(slot.iconBlankColumns, geometry)

    /** Icon with outline and gap. Blank icon columns count as gap, so every gap looks equal. */
    private fun iconWidth(blankColumns: Int, geometry: Geometry): Int {
        val outline = iconDecoration(geometry.multiple)
        val columns = ICON_SIZE + (CLEAR_ICON_COLUMNS - blankColumns).coerceAtLeast(0)
        return outline.left + columns * geometry.iconScale + outline.right + innerGap
    }

    private fun textWidth(text: String, multiple: Int): Int {
        val line = metrics.measure(text, nativePx * multiple)
        val outline = decoration(multiple)
        return outline.left + line.left + line.right + outline.right
    }

    /** Values stand further apart than the words inside one value. */
    private fun itemGap(multiple: Int): Int = max(
        (4f * density).roundToInt(),
        metrics.measure(" ", nativePx * multiple).right + 2 * WidgetLayoutPlanner.cellPx(multiple),
    )

    /** Equal slots when every value fits one, otherwise the free width goes between the values. */
    private fun place(fit: Fit, geometry: Geometry, middle: Int): List<WidgetDetailSlotPlacement> {
        val widths = fit.shown.map { itemWidth(it, fit.multiple, geometry) }
        val count = widths.size
        val equalSlots = count == 1 || widths.all { it + itemGap(fit.multiple) <= row.width / count }
        val free = row.width - widths.sum()
        var used = 0
        return fit.shown.mapIndexed { index, item ->
            val x = row.left + if (equalSlots) {
                row.width * index / count + (row.width / count - widths[index]) / 2
            } else {
                used + free * index / (count - 1)
            }
            used += widths[index]
            WidgetDetailSlotPlacement(
                index = item.value.index,
                metric = item.value.slot.metric,
                text = placeText(item.text, fit.multiple, x + textOffset(item.value.slot, geometry), middle),
                icon = placeIcon(item.value.slot.iconKey, geometry, x, middle),
            )
        }
    }

    private fun placeIcon(key: String?, geometry: Geometry, x: Int, middle: Int): WidgetIconPlacement? {
        if (key == null) return null
        val size = ICON_SIZE * geometry.iconScale
        return WidgetIconPlacement(
            key = key,
            x = x + iconDecoration(geometry.multiple).left,
            y = middle - size / 2,
            size = size,
            scale = geometry.iconScale,
            decoration = steps.iconCell(geometry.multiple),
            decorationMode = outlineMode,
        )
    }

    private fun placeText(text: String, multiple: Int, x: Int, middle: Int): WidgetTextPlacement {
        val px = nativePx * multiple
        val ink = metrics.ink(text, px)
        val outline = decoration(multiple)
        val baseline = middle + baselineBelowMiddle(multiple)
        return WidgetTextPlacement(
            text = text,
            x = x,
            top = baseline - ink.ascent - outline.top,
            width = textWidth(text, multiple),
            height = outline.top + ink.ascent + ink.descent + outline.bottom,
            textPx = px,
            multiple = multiple,
            baseline = baseline,
            originX = x + outline.left + ink.left,
        )
    }

    companion object {
        /**
         * Minimum height of digits and capitals: 5.1 dp = 0.81 mm.
         *
         * 6.25 arc minutes (20/25 vision) x 1.3 at 34.2 cm, the mean of the
         * phone viewing distances measured by Bababekova et al. 2011. The factor
         * 1.3 for reading at a glance is an assumption, see docs/DECISIONS.md.
         */
        const val MIN_CAP_HEIGHT_DP = 5.1f

        private const val ICON_SIZE = 8

        /** Clear icon columns between every icon and its value, besides the outlines. */
        private const val CLEAR_ICON_COLUMNS = 2
        private const val MAX_MULTIPLE = 64
    }
}
