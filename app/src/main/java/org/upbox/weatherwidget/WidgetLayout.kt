// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import kotlin.math.max
import kotlin.math.roundToInt

/** Integer rectangle in bitmap pixels. */
data class RectI(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    fun contains(other: RectI): Boolean =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    fun overlaps(other: RectI): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}

data class WidgetTextPlacement(
    val text: String,
    val x: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val textPx: Int,
    val multiple: Int,
    val baseline: Int,
    val truncated: Boolean = false,
    val originX: Int = x,
) {
    val bounds: RectI get() = RectI(x, top, x + width, top + height)
}

data class WidgetIconPlacement(
    val key: String?,
    val x: Int,
    val y: Int,
    val size: Int,
    val scale: Int,
    val decoration: Int = 0,
    val decorationMode: OutlineMode = OutlineMode.OFF,
) {
    /** Foreground icon pixels, before any shadow or outline decoration. */
    val inkBounds: RectI get() = RectI(x, y, x + size, y + size)

    /** Full footprint including the one-cell hard-edged shadow or outline. */
    val bounds: RectI
        get() = when (decorationMode) {
            OutlineMode.OFF -> inkBounds
            OutlineMode.SHADOW -> RectI(x, y, x + size + decoration, y + size + decoration)
            OutlineMode.OUTLINE -> RectI(
                x - decoration,
                y - decoration,
                x + size + decoration,
                y + size + decoration,
            )
        }
}

data class WidgetDetailSlotInput(
    val metric: DetailMetric,
    val iconKey: String?,
    val text: String,
)

data class WidgetForecastColumnInput(
    val label: String,
    val temperature: String,
    val iconKey: String?,
)

/** Ink extents in whole bitmap pixels relative to the text origin and baseline. */
data class TextInkMetrics(
    val ascent: Int,
    val descent: Int,
    val left: Int,
    val right: Int,
)

/** Measures one string at a whole pixel text size with the active typeface. */
fun interface WidgetTextMetrics {
    fun measure(text: String, textPx: Int): TextInkMetrics
}

/**
 * Deterministic metrics for a monospace pixel font whose glyphs fill one
 * square cell per character (Press Start 2P: ascent = textPx, descent = 0).
 */
object MonospaceTextMetrics : WidgetTextMetrics {
    override fun measure(text: String, textPx: Int): TextInkMetrics = TextInkMetrics(
        ascent = textPx,
        descent = 0,
        left = 0,
        right = text.length * textPx,
    )
}

data class WidgetLayoutInput(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float,
    val nativePx: Int,
    val textSize: WidgetTextSize,
    val detailEnabled: Boolean,
    val clockText: String,
    val dateText: String,
    val placeTempText: String,
    val staleText: String?,
    val detailSlots: List<WidgetDetailSlotInput>,
    val forecastColumns: List<WidgetForecastColumnInput>,
    val outlineMode: OutlineMode = OutlineMode.SHADOW,
    val metrics: WidgetTextMetrics = MonospaceTextMetrics,
    val clockRowEnabled: Boolean = true,
    val dateRowEnabled: Boolean = true,
    val forecastRowEnabled: Boolean = true,
    val brandText: String = "bitweather",
)

data class WidgetDetailSlotPlacement(
    val index: Int,
    val metric: DetailMetric,
    val text: WidgetTextPlacement?,
    val icon: WidgetIconPlacement?,
)

data class WidgetForecastColumnPlacement(
    val column: Int,
    val bounds: RectI,
    val label: WidgetTextPlacement,
    val icon: WidgetIconPlacement?,
    val temperature: WidgetTextPlacement,
)

data class WidgetLayoutPlan(
    val widthPx: Int,
    val heightPx: Int,
    val row1: RectI,
    val row2: RectI,
    val detailRow: RectI?,
    val forecastRow: RectI,
    val clock: WidgetTextPlacement,
    val stale: WidgetTextPlacement?,
    val currentIcon: WidgetIconPlacement?,
    val date: WidgetTextPlacement,
    val placeTemp: WidgetTextPlacement,
    val detailSlots: List<WidgetDetailSlotPlacement>,
    val detailVisibleSlots: Int,
    val forecastColumns: List<WidgetForecastColumnPlacement>,
    val textSize: WidgetTextSize,
    val nativePx: Int,
    val clockRowVisible: Boolean = true,
    val dateRowVisible: Boolean = true,
    val forecastRowVisible: Boolean = true,
    val brand: WidgetTextPlacement? = null,
) {
    val allTextPlacements: List<WidgetTextPlacement>
        get() = buildList {
            if (clock.text.isNotEmpty()) add(clock)
            stale?.let(::add)
            brand?.let { if (it.text.isNotEmpty()) add(it) }
            if (date.text.isNotEmpty()) add(date)
            if (placeTemp.text.isNotEmpty()) add(placeTemp)
            detailSlots.forEach { slot -> slot.text?.let(::add) }
            forecastColumns.forEach { column ->
                add(column.label)
                add(column.temperature)
            }
        }

    val allIconPlacements: List<WidgetIconPlacement>
        get() = buildList {
            currentIcon?.let(::add)
            detailSlots.forEach { slot -> slot.icon?.let(::add) }
            forecastColumns.forEach { column -> column.icon?.let(::add) }
        }
}

/**
 * Deterministic integer layout for the standalone widget bitmap.
 *
 * Every text size is a whole multiple of the font's nativePx and every icon is
 * placed at a whole nearest-neighbour scale. Text widths and vertical ink
 * extents come from the active font's metrics, so proportional fonts and any
 * integer nativePx work without clipping. The selected outline mode reserves
 * exactly one scaled font cell: one cell on every side for an outline, and one
 * cell at the right/bottom for a drop shadow.
 */
object WidgetLayoutPlanner {
    private const val CURRENT_ICON_SIZE = 16
    private const val METRIC_ICON_SIZE = 8
    private const val FORECAST_ICON_SIZE = 16
    private const val MAX_CURRENT_ICON_SCALE = 6
    private const val MAX_DETAIL_ICON_SCALE = 3
    private const val MAX_FORECAST_ICON_SCALE = 4

    private data class ScalePreferences(
        val clock: Int,
        val row2: Int,
        val detail: Int,
        val forecast: Int,
        val stale: Int,
    )

    private fun preferences(textSize: WidgetTextSize): ScalePreferences = when (textSize) {
        WidgetTextSize.COMPACT -> ScalePreferences(clock = 5, row2 = 3, detail = 2, forecast = 2, stale = 2)
        WidgetTextSize.STANDARD -> ScalePreferences(clock = 6, row2 = 4, detail = 3, forecast = 3, stale = 3)
        WidgetTextSize.LARGE -> ScalePreferences(clock = 8, row2 = 5, detail = 4, forecast = 4, stale = 3)
    }

    private data class Decoration(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    )

    private data class MeasuredBox(
        val width: Int,
        val height: Int,
        val originOffsetX: Int,
        val baselineOffset: Int,
    )

    private data class FittedText(
        val text: String,
        val px: Int,
        val multiple: Int,
        val width: Int,
        val height: Int,
        val originOffsetX: Int,
        val baselineOffset: Int,
        val truncated: Boolean,
    )

    private enum class RowSlot { CLOCK, DATE, DETAIL, FORECAST }

    /** One scaled font cell (one font pixel at the current text multiple). */
    fun cellPx(multiple: Int): Int = multiple.coerceAtLeast(1)

    /**
     * Allocates provisional fitting budgets over enabled rows. The full
     * four-row layout keeps the established 31/21/15/33 percentages; hidden
     * rows use the documented reference weights. The final visible row blocks
     * are tightened to their content and all free height is distributed as
     * equal vertical gaps around and between them.
     */
    private fun allocateRowHeights(
        rows: List<RowSlot>,
        usableHeight: Int,
        nativePx: Int,
        detailEnabled: Boolean,
    ): Map<RowSlot, Int> {
        if (rows.isEmpty()) return emptyMap()
        if (rows == listOf(RowSlot.CLOCK, RowSlot.DATE, RowSlot.DETAIL, RowSlot.FORECAST)) {
            val row1 = (usableHeight * 31 / 100).coerceAtLeast(1)
            val row2 = (usableHeight * 21 / 100).coerceAtLeast(1)
            val detail = (usableHeight * 15 / 100).coerceAtLeast(1)
            val forecast = (usableHeight - row1 - row2 - detail).coerceAtLeast(1)
            return mapOf(
                RowSlot.CLOCK to row1,
                RowSlot.DATE to row2,
                RowSlot.DETAIL to detail,
                RowSlot.FORECAST to forecast,
            )
        }
        val weights = if (detailEnabled) {
            mapOf(
                RowSlot.CLOCK to 31,
                RowSlot.DATE to 21,
                RowSlot.DETAIL to 15,
                RowSlot.FORECAST to 33,
            )
        } else {
            mapOf(
                RowSlot.CLOCK to 34,
                RowSlot.DATE to 24,
                RowSlot.FORECAST to 42,
            )
        }
        val totalWeight = rows.sumOf { weights[it] ?: 1 }
        val totalCells = usableHeight / nativePx
        val result = LinkedHashMap<RowSlot, Int>()
        if (totalCells >= rows.size) {
            val remaining = totalCells - rows.size
            val extra = IntArray(rows.size)
            val remainder = IntArray(rows.size)
            for (index in rows.indices) {
                val weight = weights[rows[index]] ?: 1
                val numerator = weight * remaining
                extra[index] = numerator / totalWeight
                remainder[index] = numerator % totalWeight
            }
            var leftover = totalCells - rows.size - extra.sum()
            val order = rows.indices.sortedWith(
                compareByDescending<Int> { remainder[it] }.thenBy { it },
            )
            var next = 0
            while (leftover > 0) {
                extra[order[next % order.size]]++
                leftover--
                next++
            }
            rows.forEachIndexed { index, slot ->
                result[slot] = (1 + extra[index]) * nativePx
            }
        } else {
            var used = 0
            rows.forEachIndexed { index, slot ->
                val weight = weights[slot] ?: 1
                val height = if (index == rows.lastIndex) {
                    (usableHeight - used).coerceAtLeast(1)
                } else {
                    max(1, usableHeight * weight / totalWeight)
                }
                result[slot] = height
                used += height
            }
        }
        return result
    }

    private fun decoration(outlineMode: OutlineMode, cell: Int): Decoration = when (outlineMode) {
        OutlineMode.OFF -> Decoration(0, 0, 0, 0)
        OutlineMode.SHADOW -> Decoration(0, 0, cell, cell)
        OutlineMode.OUTLINE -> Decoration(cell, cell, cell, cell)
    }

    private fun measureBox(
        text: String,
        px: Int,
        multiple: Int,
        outlineMode: OutlineMode,
        metrics: WidgetTextMetrics,
    ): MeasuredBox {
        val ink = metrics.measure(text, px)
        val deco = decoration(outlineMode, cellPx(multiple))
        return MeasuredBox(
            width = deco.left + ink.left + ink.right + deco.right,
            height = deco.top + ink.ascent + ink.descent + deco.bottom,
            originOffsetX = deco.left + ink.left,
            baselineOffset = deco.top + ink.ascent,
        )
    }

    private fun fitted(
        text: String,
        px: Int,
        multiple: Int,
        box: MeasuredBox,
        truncated: Boolean,
    ): FittedText = FittedText(
        text = text,
        px = px,
        multiple = multiple,
        width = box.width,
        height = box.height,
        originOffsetX = box.originOffsetX,
        baselineOffset = box.baselineOffset,
        truncated = truncated,
    )

    private fun emptyFitted(nativePx: Int): FittedText = FittedText(
        text = "",
        px = nativePx,
        multiple = 1,
        width = 0,
        height = 0,
        originOffsetX = 0,
        baselineOffset = 0,
        truncated = false,
    )

    private fun emptyPlacement(nativePx: Int): WidgetTextPlacement = WidgetTextPlacement(
        text = "",
        x = 0,
        top = 0,
        width = 0,
        height = 0,
        textPx = nativePx,
        multiple = 1,
        baseline = 0,
        truncated = false,
        originX = 0,
    )

    private fun ellipsize(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        if (maxChars <= 0) return ""
        if (maxChars == 1) return text.take(1)
        if (maxChars == 2) return ".."
        return text.take(maxChars - 2).trimEnd() + ".."
    }

    private fun fitText(
        rawText: String,
        preferredMultiple: Int,
        maxWidth: Int,
        maxHeight: Int,
        nativePx: Int,
        outlineMode: OutlineMode,
        metrics: WidgetTextMetrics,
        minMultiple: Int = 1,
    ): FittedText? {
        if (rawText.isEmpty()) return null
        val preferred = preferredMultiple.coerceAtLeast(minMultiple)
        val safeMaxWidth = maxWidth.coerceAtLeast(0)
        val safeMaxHeight = maxHeight.coerceAtLeast(0)
        for (multiple in preferred downTo minMultiple) {
            val px = nativePx * multiple
            val box = measureBox(rawText, px, multiple, outlineMode, metrics)
            if (box.width <= safeMaxWidth && box.height <= safeMaxHeight) {
                return fitted(rawText, px, multiple, box, truncated = false)
            }
        }
        val multiple = minMultiple
        val px = nativePx * multiple
        if (measureBox(rawText.take(1), px, multiple, outlineMode, metrics).height > safeMaxHeight) {
            return null
        }
        for (maxChars in rawText.length - 1 downTo 1) {
            val display = ellipsize(rawText, maxChars)
            if (display.isEmpty()) continue
            val box = measureBox(display, px, multiple, outlineMode, metrics)
            if (box.width <= safeMaxWidth && box.height <= safeMaxHeight) {
                return fitted(display, px, multiple, box, truncated = true)
            }
        }
        return null
    }

    private fun placeFitted(
        fittedText: FittedText,
        x: Int,
        rowTop: Int,
        rowHeight: Int,
    ): WidgetTextPlacement {
        val top = rowTop + ((rowHeight - fittedText.height) / 2).coerceAtLeast(0)
        return WidgetTextPlacement(
            text = fittedText.text,
            x = x,
            top = top,
            width = fittedText.width,
            height = fittedText.height,
            textPx = fittedText.px,
            multiple = fittedText.multiple,
            baseline = top + fittedText.baselineOffset,
            truncated = fittedText.truncated,
            originX = x + fittedText.originOffsetX,
        )
    }

    fun plan(input: WidgetLayoutInput): WidgetLayoutPlan {
        val width = input.widthPx.coerceAtLeast(1)
        val height = input.heightPx.coerceAtLeast(1)
        val density = if (input.density > 0f) input.density else 1f
        val nativePx = input.nativePx.coerceAtLeast(1)
        val preferences = preferences(input.textSize)
        val outlineMode = input.outlineMode
        val metrics = input.metrics

        val basePad = max(4, (4f * density).roundToInt())
        val padX = basePad.coerceAtMost(max(0, (width - 1) / 2))
        val padY = basePad.coerceAtMost(max(0, (height - 1) / 2))
        val rowGap = max(2, (2f * density).roundToInt())
        val cellGap = max(2, (2f * density).roundToInt())
        val innerGap = max(2, (1f * density).roundToInt())
        val contentLeft = padX
        val contentRight = width - padX
        val contentWidth = (contentRight - contentLeft).coerceAtLeast(1)
        val contentTop = padY
        val contentBottom = height - padY
        val contentHeight = (contentBottom - contentTop).coerceAtLeast(1)

        val clockRow = input.clockRowEnabled
        val dateRow = input.dateRowEnabled
        val detailRowEnabled = input.detailEnabled
        val forecastRowEnabled = input.forecastRowEnabled
        val enabledRowCount = listOf(clockRow, dateRow, detailRowEnabled, forecastRowEnabled)
            .count { it }

        if (enabledRowCount == 0) {
            var stalePlacement: WidgetTextPlacement? = null
            val staleRaw = input.staleText.orEmpty()
            if (staleRaw.isNotEmpty()) {
                val fittedStale = fitText(
                    rawText = staleRaw,
                    preferredMultiple = preferences.stale,
                    maxWidth = max(1, contentWidth * 35 / 100),
                    maxHeight = contentHeight,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                )
                if (fittedStale != null) {
                    stalePlacement = placeFitted(
                        fittedStale,
                        contentRight - fittedStale.width,
                        contentTop,
                        contentHeight,
                    )
                }
            }
            val brandMaxWidth = if (stalePlacement != null) {
                (stalePlacement.bounds.left - cellGap - contentLeft).coerceAtLeast(1)
            } else {
                contentWidth
            }
            val fittedBrand = fitText(
                rawText = input.brandText,
                preferredMultiple = preferences.row2,
                maxWidth = brandMaxWidth,
                maxHeight = contentHeight,
                nativePx = nativePx,
                outlineMode = outlineMode,
                metrics = metrics,
            ) ?: emptyFitted(nativePx)
            var brand = placeFitted(fittedBrand, contentLeft, contentTop, contentHeight)
            val lineBounds = listOfNotNull(
                brand.bounds.takeIf { brand.text.isNotEmpty() },
                stalePlacement?.bounds,
            )
            if (lineBounds.isNotEmpty()) {
                val tightTop = lineBounds.minOf { it.top }
                val tightBottom = lineBounds.maxOf { it.bottom }
                val blockHeight = (tightBottom - tightTop).coerceAtLeast(1)
                val free = (height - blockHeight).coerceAtLeast(0)
                val topGap = free - free / 2
                val delta = topGap - tightTop
                brand = brand.copy(
                    top = brand.top + delta,
                    baseline = brand.baseline + delta,
                )
                stalePlacement = stalePlacement?.let {
                    it.copy(top = it.top + delta, baseline = it.baseline + delta)
                }
                val lineRect = RectI(contentLeft, topGap, contentRight, topGap + blockHeight)
                val empty = emptyPlacement(nativePx)
                return WidgetLayoutPlan(
                    widthPx = width,
                    heightPx = height,
                    row1 = lineRect,
                    row2 = RectI(0, 0, 0, 0),
                    detailRow = null,
                    forecastRow = RectI(0, 0, 0, 0),
                    clock = empty,
                    stale = stalePlacement,
                    currentIcon = null,
                    date = empty,
                    placeTemp = empty,
                    detailSlots = emptyList(),
                    detailVisibleSlots = 0,
                    forecastColumns = emptyList(),
                    textSize = input.textSize,
                    nativePx = nativePx,
                    clockRowVisible = false,
                    dateRowVisible = false,
                    forecastRowVisible = false,
                    brand = brand,
                )
            }
            val contentRect = RectI(contentLeft, contentTop, contentRight, contentBottom)
            val empty = emptyPlacement(nativePx)
            return WidgetLayoutPlan(
                widthPx = width,
                heightPx = height,
                row1 = contentRect,
                row2 = RectI(0, 0, 0, 0),
                detailRow = null,
                forecastRow = RectI(0, 0, 0, 0),
                clock = empty,
                stale = stalePlacement,
                currentIcon = null,
                date = empty,
                placeTemp = empty,
                detailSlots = emptyList(),
                detailVisibleSlots = 0,
                forecastColumns = emptyList(),
                textSize = input.textSize,
                nativePx = nativePx,
                clockRowVisible = false,
                dateRowVisible = false,
                forecastRowVisible = false,
                brand = brand,
            )
        }

        val enabledRows = buildList {
            if (clockRow) add(RowSlot.CLOCK)
            if (dateRow) add(RowSlot.DATE)
            if (detailRowEnabled) add(RowSlot.DETAIL)
            if (forecastRowEnabled) add(RowSlot.FORECAST)
        }
        val usableHeight = (contentHeight - rowGap * (enabledRows.size - 1))
            .coerceAtLeast(enabledRows.size)
        val rowHeights = allocateRowHeights(
            rows = enabledRows,
            usableHeight = usableHeight,
            nativePx = nativePx,
            detailEnabled = detailRowEnabled,
        )
        val rowRects = HashMap<RowSlot, RectI>()
        var nextTop = contentTop
        for (slot in enabledRows) {
            val height = rowHeights.getValue(slot)
            rowRects[slot] = RectI(contentLeft, nextTop, contentRight, nextTop + height)
            nextTop += height + rowGap
        }
        val row1Top = rowRects[RowSlot.CLOCK]?.top ?: 0
        val row1H = rowRects[RowSlot.CLOCK]?.height ?: 0
        val row2Top = rowRects[RowSlot.DATE]?.top ?: 0
        val row2H = rowRects[RowSlot.DATE]?.height ?: 0
        val detailTop = rowRects[RowSlot.DETAIL]?.top ?: 0
        val detailH = rowRects[RowSlot.DETAIL]?.height ?: 0
        val forecastTop = rowRects[RowSlot.FORECAST]?.top ?: 0
        val forecastH = rowRects[RowSlot.FORECAST]?.height ?: 0
        val row1 = rowRects[RowSlot.CLOCK] ?: RectI(0, 0, 0, 0)
        val row2 = rowRects[RowSlot.DATE] ?: RectI(0, 0, 0, 0)
        val detailRow = rowRects[RowSlot.DETAIL]
        val forecastRow = rowRects[RowSlot.FORECAST] ?: RectI(0, 0, 0, 0)

        // Row 1: clock left, optional stale marker, current icon right.
        var currentIconPlacement: WidgetIconPlacement? = null
        var stalePlacement: WidgetTextPlacement? = null
        var clockPlacement: WidgetTextPlacement = emptyPlacement(nativePx)
        if (clockRow) {
            val row1Cell = cellPx(preferences.clock)
            val row1Deco = decoration(outlineMode, row1Cell)
            var currentIconScale = minOf(
                MAX_CURRENT_ICON_SCALE,
                (contentWidth / 5 / CURRENT_ICON_SIZE),
            ).let { if (it < 1) 1 else it }
            while (
                currentIconScale > 1 &&
                CURRENT_ICON_SIZE * currentIconScale + row1Deco.top + row1Deco.bottom > row1H
            ) {
                currentIconScale--
            }
            val currentIconSize = CURRENT_ICON_SIZE * currentIconScale
            val iconOuterWidth = currentIconSize + row1Deco.left + row1Deco.right
            val iconOuterHeight = currentIconSize + row1Deco.top + row1Deco.bottom
            val iconOuterLeft = (contentRight - iconOuterWidth).coerceAtLeast(contentLeft)
            val iconOuterTop = row1Top + ((row1H - iconOuterHeight) / 2).coerceAtLeast(0)
            currentIconPlacement = WidgetIconPlacement(
                key = null,
                x = iconOuterLeft + row1Deco.left,
                y = iconOuterTop + row1Deco.top,
                size = currentIconSize,
                scale = currentIconScale,
                decoration = row1Cell,
                decorationMode = outlineMode,
            )
            val leftOfIcon = iconOuterLeft - cellGap
            val row1AvailableWidth = (leftOfIcon - contentLeft).coerceAtLeast(1)

            val staleRaw = input.staleText.orEmpty()
            val staleMaxWidth = if (staleRaw.isEmpty()) {
                0
            } else {
                max(1, row1AvailableWidth * 35 / 100)
            }
            if (staleRaw.isNotEmpty()) {
                val fittedStale = fitText(
                    rawText = staleRaw,
                    preferredMultiple = preferences.stale,
                    maxWidth = staleMaxWidth,
                    maxHeight = row1H,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                )
                if (fittedStale != null) {
                    val staleX = leftOfIcon - fittedStale.width
                    stalePlacement = placeFitted(fittedStale, staleX, row1Top, row1H)
                }
            }
            val clockMaxWidth = if (stalePlacement != null) {
                (stalePlacement.bounds.left - cellGap - contentLeft).coerceAtLeast(1)
            } else {
                row1AvailableWidth
            }
            val fittedClock = fitText(
                rawText = input.clockText,
                preferredMultiple = preferences.clock,
                maxWidth = clockMaxWidth,
                maxHeight = row1H,
                nativePx = nativePx,
                outlineMode = outlineMode,
                metrics = metrics,
            ) ?: emptyFitted(nativePx)
            clockPlacement = placeFitted(fittedClock, contentLeft, row1Top, row1H)
            val actualCell = cellPx(clockPlacement.multiple.coerceAtLeast(1))
            if (actualCell != row1Cell) {
                val actualDeco = decoration(outlineMode, actualCell)
                val actualOuterWidth = currentIconSize + actualDeco.left + actualDeco.right
                val actualOuterHeight = currentIconSize + actualDeco.top + actualDeco.bottom
                val actualOuterLeft = (contentRight - actualOuterWidth).coerceAtLeast(contentLeft)
                val actualOuterTop = row1Top + ((row1H - actualOuterHeight) / 2).coerceAtLeast(0)
                currentIconPlacement = WidgetIconPlacement(
                    key = null,
                    x = actualOuterLeft + actualDeco.left,
                    y = actualOuterTop + actualDeco.top,
                    size = currentIconSize,
                    scale = currentIconScale,
                    decoration = actualCell,
                    decorationMode = outlineMode,
                )
            }
        }
        val currentIcon = currentIconPlacement
        val clock = clockPlacement

        // Row 2: localized date left, place and current temperature right.
        var datePlacement: WidgetTextPlacement? = null
        var placePlacement: WidgetTextPlacement? = null
        if (dateRow) {
            for (multiple in preferences.row2 downTo 1) {
                val px = nativePx * multiple
                val dateBox = measureBox(input.dateText, px, multiple, outlineMode, metrics)
                val placeBox = measureBox(input.placeTempText, px, multiple, outlineMode, metrics)
                if (dateBox.width + placeBox.width + cellGap <= contentWidth &&
                    max(dateBox.height, placeBox.height) <= row2H
                ) {
                    val fittedDate = fitted(input.dateText, px, multiple, dateBox, false)
                    val fittedPlace = fitted(input.placeTempText, px, multiple, placeBox, false)
                    datePlacement = placeFitted(fittedDate, contentLeft, row2Top, row2H)
                    placePlacement = placeFitted(
                        fittedPlace,
                        contentRight - fittedPlace.width,
                        row2Top,
                        row2H,
                    )
                    break
                }
            }
            if (datePlacement == null || placePlacement == null) {
                val leftShare = ((contentWidth - cellGap) * 55 / 100).coerceAtLeast(1)
                val rightShare = (contentWidth - cellGap - leftShare).coerceAtLeast(1)
                val fittedDate = fitText(
                    input.dateText,
                    preferredMultiple = 1,
                    maxWidth = leftShare,
                    maxHeight = row2H,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                ) ?: emptyFitted(nativePx)
                val fittedPlace = fitText(
                    input.placeTempText,
                    preferredMultiple = 1,
                    maxWidth = rightShare,
                    maxHeight = row2H,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                ) ?: emptyFitted(nativePx)
                datePlacement = placeFitted(fittedDate, contentLeft, row2Top, row2H)
                placePlacement = placeFitted(
                    fittedPlace,
                    contentRight - fittedPlace.width,
                    row2Top,
                    row2H,
                )
            }
        }
        val date = datePlacement ?: emptyPlacement(nativePx)
        val placeTemp = placePlacement ?: emptyPlacement(nativePx)

        // Detail row: four fixed slots plus an optional fifth when all five fit.
        val detailSlots = ArrayList<WidgetDetailSlotPlacement>(5)
        var detailVisibleSlots = 0
        if (input.detailEnabled && detailRow != null) {
            val normalized = List(WidgetDisplaySettings.SLOT_COUNT) { index ->
                input.detailSlots.getOrNull(index)
                    ?: WidgetDetailSlotInput(DetailMetric.NONE, null, "")
            }
            val fifthActive = normalized[4].metric != DetailMetric.NONE

            data class SlotRequirement(
                val width: Int,
                val height: Int,
                val textBox: MeasuredBox?,
            )

            fun requirement(slot: WidgetDetailSlotInput, px: Int, multiple: Int, iconScale: Int): SlotRequirement {
                val hasText = slot.text.isNotEmpty()
                val hasIcon = slot.iconKey != null
                if (slot.metric == DetailMetric.NONE || (!hasText && !hasIcon)) {
                    return SlotRequirement(0, 0, null)
                }
                val textBox = if (hasText) {
                    measureBox(slot.text, px, multiple, outlineMode, metrics)
                } else {
                    null
                }
                val iconSize = if (hasIcon) METRIC_ICON_SIZE * iconScale else 0
                val cell = cellPx(multiple)
                val deco = decoration(outlineMode, cell)
                val iconOuterWidth = if (hasIcon) iconSize + deco.left + deco.right else 0
                val iconOuterHeight = if (hasIcon) iconSize + deco.top + deco.bottom else 0
                val textWidth = textBox?.width ?: 0
                val gap = if (iconSize > 0 && textWidth > 0) innerGap else 0
                return SlotRequirement(
                    width = iconOuterWidth + gap + textWidth,
                    height = max(textBox?.height ?: 0, iconOuterHeight),
                    textBox = textBox,
                )
            }

            fun fits(count: Int, multiple: Int, iconScale: Int): Boolean {
                val px = nativePx * multiple
                val minSlotWidth = contentWidth / count
                val availableSlotWidth = minSlotWidth - cellGap
                if (availableSlotWidth <= 0) return false
                for (index in 0 until count) {
                    val slot = normalized[index]
                    val req = requirement(slot, px, multiple, iconScale)
                    if (slot.metric == DetailMetric.NONE || (slot.text.isEmpty() && slot.iconKey == null)) {
                        continue
                    }
                    if (req.width > availableSlotWidth || req.height > detailH) return false
                }
                return true
            }

            var chosenMultiple = 1
            var chosenIconScale = 1
            var found = false
            val preferredIconScale = when (input.textSize) {
                WidgetTextSize.COMPACT -> 2
                WidgetTextSize.STANDARD, WidgetTextSize.LARGE -> MAX_DETAIL_ICON_SCALE
            }
            val maxIconByHeight = (detailH / METRIC_ICON_SIZE)
                .coerceIn(1, preferredIconScale)
            outer@ for (multiple in preferences.detail downTo 1) {
                for (iconScale in maxIconByHeight downTo 1) {
                    if (fits(WidgetDisplaySettings.FIXED_SLOT_COUNT, multiple, iconScale)) {
                        chosenMultiple = multiple
                        chosenIconScale = iconScale
                        found = true
                        break@outer
                    }
                }
            }
            if (!found) {
                chosenMultiple = 1
                chosenIconScale = 1
            }
            val visibleCount = if (
                fifthActive &&
                fits(WidgetDisplaySettings.SLOT_COUNT, chosenMultiple, chosenIconScale)
            ) {
                WidgetDisplaySettings.SLOT_COUNT
            } else {
                WidgetDisplaySettings.FIXED_SLOT_COUNT
            }
            detailVisibleSlots = visibleCount
            val chosenPx = nativePx * chosenMultiple
            val chosenCell = cellPx(chosenMultiple)
            val chosenDeco = decoration(outlineMode, chosenCell)
            val iconSize = METRIC_ICON_SIZE * chosenIconScale
            for (index in 0 until visibleCount) {
                val slot = normalized[index]
                val slotLeft = contentLeft + contentWidth * index / visibleCount
                val slotRight = contentLeft + contentWidth * (index + 1) / visibleCount
                val slotWidth = (slotRight - slotLeft).coerceAtLeast(1)
                val availableSlotWidth = slotWidth - cellGap
                val req = requirement(slot, chosenPx, chosenMultiple, chosenIconScale)
                if (slot.metric == DetailMetric.NONE ||
                    (slot.text.isEmpty() && slot.iconKey == null) ||
                    availableSlotWidth <= 0 ||
                    req.width > availableSlotWidth ||
                    req.height > detailH
                ) {
                    detailSlots.add(WidgetDetailSlotPlacement(index, slot.metric, null, null))
                    continue
                }
                val hasIcon = slot.iconKey != null
                val hasText = slot.text.isNotEmpty()
                val actualIconSize = if (hasIcon) iconSize else 0
                val iconOuterWidth = if (hasIcon) {
                    actualIconSize + chosenDeco.left + chosenDeco.right
                } else {
                    0
                }
                val iconOuterHeight = if (hasIcon) {
                    actualIconSize + chosenDeco.top + chosenDeco.bottom
                } else {
                    0
                }
                val textBox = req.textBox
                val textWidth = textBox?.width ?: 0
                val gap = if (actualIconSize > 0 && textWidth > 0) innerGap else 0
                val totalWidth = iconOuterWidth + gap + textWidth
                val startX = slotLeft + ((slotWidth - totalWidth) / 2).coerceAtLeast(0)
                val icon = if (hasIcon) {
                    val iconOuterTop = detailTop + ((detailH - iconOuterHeight) / 2).coerceAtLeast(0)
                    WidgetIconPlacement(
                        key = slot.iconKey,
                        x = startX + chosenDeco.left,
                        y = iconOuterTop + chosenDeco.top,
                        size = actualIconSize,
                        scale = chosenIconScale,
                        decoration = chosenCell,
                        decorationMode = outlineMode,
                    )
                } else {
                    null
                }
                val text = if (hasText && textBox != null) {
                    val textX = startX + iconOuterWidth + gap
                    val top = detailTop + ((detailH - textBox.height) / 2).coerceAtLeast(0)
                    WidgetTextPlacement(
                        text = slot.text,
                        x = textX,
                        top = top,
                        width = textBox.width,
                        height = textBox.height,
                        textPx = chosenPx,
                        multiple = chosenMultiple,
                        baseline = top + textBox.baselineOffset,
                        truncated = false,
                        originX = textX + textBox.originOffsetX,
                    )
                } else {
                    null
                }
                detailSlots.add(WidgetDetailSlotPlacement(index, slot.metric, text, icon))
            }
        }

        // Forecast row: equal columns with label, integer-scaled icon and high/low.
        val columnCount = if (forecastRowEnabled) {
            input.forecastColumns.size.coerceIn(1, WidgetForecast.COLUMNS)
        } else {
            0
        }
        val forecastColumns = ArrayList<WidgetForecastColumnPlacement>(columnCount)
        if (columnCount > 0) {
            val columns = List(columnCount) { index ->
                input.forecastColumns.getOrNull(index)
                    ?: WidgetForecastColumnInput("--", "--", null)
            }
            val columnBounds = List(columnCount) { index ->
                val left = contentLeft + contentWidth * index / columnCount
                val right = contentLeft + contentWidth * (index + 1) / columnCount
                RectI(left, forecastTop, right, forecastTop + forecastH)
            }
            val anyIcon = columns.any { it.iconKey != null }

            fun forecastFits(multiple: Int, includeIcon: Boolean): Boolean {
                val px = nativePx * multiple
                var maxLineHeight = 0
                for (index in columns.indices) {
                    val bounds = columnBounds[index]
                    val avail = bounds.width - cellGap
                    if (avail <= 0) return false
                    val labelBox = measureBox(columns[index].label, px, multiple, outlineMode, metrics)
                    val tempBox = measureBox(columns[index].temperature, px, multiple, outlineMode, metrics)
                    if (labelBox.width > avail || tempBox.width > avail) return false
                    maxLineHeight = max(maxLineHeight, max(labelBox.height, tempBox.height))
                }
                val iconSize = if (anyIcon && includeIcon) FORECAST_ICON_SIZE else 0
                val cell = cellPx(multiple)
                val deco = decoration(outlineMode, cell)
                val iconOuterHeight = if (iconSize > 0) iconSize + deco.top + deco.bottom else 0
                val lineGap = max(innerGap, cell)
                val totalHeight = if (iconOuterHeight > 0) {
                    maxLineHeight * 2 + innerGap * 2 + iconOuterHeight
                } else {
                    maxLineHeight * 2 + lineGap
                }
                return totalHeight <= forecastH
            }

            var forecastMultiple = 1
            var forecastIncludeIcon = false
            var forecastFound = false
            if (anyIcon) {
                for (multiple in preferences.forecast downTo 1) {
                    if (forecastFits(multiple, includeIcon = true)) {
                        forecastMultiple = multiple
                        forecastIncludeIcon = true
                        forecastFound = true
                        break
                    }
                }
            }
            if (!forecastFound) {
                for (multiple in preferences.forecast downTo 1) {
                    if (forecastFits(multiple, includeIcon = false)) {
                        forecastMultiple = multiple
                        forecastIncludeIcon = false
                        forecastFound = true
                        break
                    }
                }
            }
            if (!forecastFound) {
                forecastMultiple = 1
                forecastIncludeIcon = false
            }
            val forecastPx = nativePx * forecastMultiple
            val forecastCell = cellPx(forecastMultiple)
            val forecastDeco = decoration(outlineMode, forecastCell)
            val forecastDecoWidth = forecastDeco.left + forecastDeco.right
            val forecastDecoHeight = forecastDeco.top + forecastDeco.bottom
            val minColumnContentWidth = columnBounds.minOfOrNull { it.width - cellGap }?.coerceAtLeast(1) ?: 1
            var forecastIconScale = 0
            if (anyIcon && forecastIncludeIcon) {
                val maxLineHeight = columns.maxOf { column ->
                    max(
                        measureBox(column.label, forecastPx, forecastMultiple, outlineMode, metrics).height,
                        measureBox(column.temperature, forecastPx, forecastMultiple, outlineMode, metrics).height,
                    )
                }
                val availableForIcon =
                    forecastH - maxLineHeight * 2 - innerGap * 2 - forecastDecoHeight
                val scale = minOf(
                    MAX_FORECAST_ICON_SCALE,
                    availableForIcon / FORECAST_ICON_SIZE,
                    (minColumnContentWidth - forecastDecoWidth).coerceAtLeast(1) / FORECAST_ICON_SIZE,
                )
                if (scale >= 1) forecastIconScale = scale
            }
            val forecastIconSize = FORECAST_ICON_SIZE * forecastIconScale
            for (index in 0 until columnCount) {
                val bounds = columnBounds[index]
                val column = columns[index]
                val availWidth = (bounds.width - cellGap).coerceAtLeast(1)
                var fittedLabel = fitText(
                    rawText = column.label,
                    preferredMultiple = forecastMultiple,
                    maxWidth = availWidth,
                    maxHeight = forecastH,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                ) ?: emptyFitted(nativePx)
                var fittedTemp = fitText(
                    rawText = column.temperature,
                    preferredMultiple = forecastMultiple,
                    maxWidth = availWidth,
                    maxHeight = forecastH,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                ) ?: emptyFitted(nativePx)
                val lineGap = max(innerGap, cellPx(maxOf(fittedLabel.multiple, fittedTemp.multiple)))
                var columnIconSize = forecastIconSize
                val columnOuterIconHeight = if (columnIconSize > 0) {
                    columnIconSize + forecastDecoHeight
                } else {
                    0
                }
                var totalHeight = if (columnIconSize > 0) {
                    fittedLabel.height + innerGap + columnOuterIconHeight + innerGap + fittedTemp.height
                } else {
                    fittedLabel.height + lineGap + fittedTemp.height
                }
                if (totalHeight > forecastH) {
                    columnIconSize = 0
                    totalHeight = fittedLabel.height + lineGap + fittedTemp.height
                }
                if (totalHeight > forecastH) {
                    fittedLabel = emptyFitted(nativePx)
                    fittedTemp = emptyFitted(nativePx)
                    columnIconSize = 0
                    totalHeight = 0
                }
                val forecastStartY = forecastTop + ((forecastH - totalHeight) / 2).coerceAtLeast(0)
                val labelX = (bounds.left + (bounds.width - fittedLabel.width) / 2).coerceAtLeast(bounds.left)
                val labelTop = forecastStartY
                val label = WidgetTextPlacement(
                    text = fittedLabel.text,
                    x = labelX,
                    top = labelTop,
                    width = fittedLabel.width,
                    height = fittedLabel.height,
                    textPx = fittedLabel.px,
                    multiple = fittedLabel.multiple,
                    baseline = labelTop + fittedLabel.baselineOffset,
                    truncated = fittedLabel.truncated,
                    originX = labelX + fittedLabel.originOffsetX,
                )
                val iconOuterTop = forecastStartY + fittedLabel.height + if (columnIconSize > 0) innerGap else 0
                val iconOuterWidth = if (columnIconSize > 0) columnIconSize + forecastDecoWidth else 0
                val iconOuterLeft = bounds.left + (bounds.width - iconOuterWidth) / 2
                val icon = if (column.iconKey != null && columnIconSize > 0) {
                    WidgetIconPlacement(
                        key = column.iconKey,
                        x = iconOuterLeft + forecastDeco.left,
                        y = iconOuterTop + forecastDeco.top,
                        size = columnIconSize,
                        scale = forecastIconScale,
                        decoration = forecastCell,
                        decorationMode = outlineMode,
                    )
                } else {
                    null
                }
                val tempTop = if (columnIconSize > 0) {
                    iconOuterTop + columnOuterIconHeight + innerGap
                } else {
                    forecastStartY + fittedLabel.height + lineGap
                }
                val tempX = (bounds.left + (bounds.width - fittedTemp.width) / 2).coerceAtLeast(bounds.left)
                val temperature = WidgetTextPlacement(
                    text = fittedTemp.text,
                    x = tempX,
                    top = tempTop,
                    width = fittedTemp.width,
                    height = fittedTemp.height,
                    textPx = fittedTemp.px,
                    multiple = fittedTemp.multiple,
                    baseline = tempTop + fittedTemp.baselineOffset,
                    truncated = fittedTemp.truncated,
                    originX = tempX + fittedTemp.originOffsetX,
                )
                forecastColumns.add(
                    WidgetForecastColumnPlacement(
                        column = index,
                        bounds = bounds,
                        label = label,
                        icon = icon,
                        temperature = temperature,
                    ),
                )
            }
        }

        // Distribute all free vertical height equally into the gaps around and
        // between the tight visible row blocks. Internal gaps are identical;
        // any integer remainder goes to the outer margins. When there is no
        // free height the layout is full and rows may touch the bitmap edge.
        data class RowBlock(val slot: RowSlot, val tightTop: Int, val height: Int)

        val rowBlocks = enabledRows.map { slot ->
            val rect = rowRects.getValue(slot)
            val bounds = when (slot) {
                RowSlot.CLOCK -> listOfNotNull(
                    clockPlacement.bounds.takeIf { clockPlacement.text.isNotEmpty() },
                    stalePlacement?.bounds,
                    currentIconPlacement?.bounds,
                )
                RowSlot.DATE -> listOfNotNull(
                    datePlacement?.takeIf { it.text.isNotEmpty() }?.bounds,
                    placePlacement?.takeIf { it.text.isNotEmpty() }?.bounds,
                )
                RowSlot.DETAIL -> detailSlots.flatMap { detail ->
                    listOfNotNull(detail.text?.bounds, detail.icon?.bounds)
                }
                RowSlot.FORECAST -> forecastColumns.flatMap { column ->
                    listOfNotNull(
                        column.label.bounds.takeIf { column.label.text.isNotEmpty() },
                        column.icon?.bounds,
                        column.temperature.bounds.takeIf { column.temperature.text.isNotEmpty() },
                    )
                }
            }
            val tightTop = bounds.minOfOrNull { it.top } ?: rect.top
            val tightBottom = bounds.maxOfOrNull { it.bottom } ?: rect.bottom
            RowBlock(
                slot = slot,
                tightTop = tightTop,
                height = (tightBottom - tightTop).coerceAtLeast(1),
            )
        }
        val totalBlockHeight = rowBlocks.sumOf { it.height }
        val freeHeight = height - totalBlockHeight
        val gapCount = rowBlocks.size + 1
        val baseGap = if (freeHeight > 0) freeHeight / gapCount else 0
        val remainder = if (freeHeight > 0) freeHeight % gapCount else 0
        val topExtra = if (freeHeight > 0) (remainder + 1) / 2 else 0
        val rowTargets = LinkedHashMap<RowSlot, RectI>()
        var cursor = baseGap + topExtra
        for (block in rowBlocks) {
            rowTargets[block.slot] = RectI(
                contentLeft,
                cursor,
                contentRight,
                cursor + block.height,
            )
            cursor += block.height + baseGap
        }
        val tightTops = rowBlocks.associate { it.slot to it.tightTop }
        fun deltaFor(slot: RowSlot): Int =
            rowTargets[slot]?.let { it.top - tightTops.getValue(slot) } ?: 0

        fun shiftText(text: WidgetTextPlacement, slot: RowSlot): WidgetTextPlacement {
            if (text.text.isEmpty()) return text
            val delta = deltaFor(slot)
            return text.copy(
                top = text.top + delta,
                baseline = text.baseline + delta,
            )
        }

        fun shiftIcon(icon: WidgetIconPlacement, slot: RowSlot): WidgetIconPlacement {
            val delta = deltaFor(slot)
            return icon.copy(y = icon.y + delta)
        }

        val finalClock = shiftText(clock, RowSlot.CLOCK)
        val finalStale = stalePlacement?.let { shiftText(it, RowSlot.CLOCK) }
        val finalCurrentIcon = currentIcon?.let { shiftIcon(it, RowSlot.CLOCK) }
        val finalDate = shiftText(date, RowSlot.DATE)
        val finalPlaceTemp = shiftText(placeTemp, RowSlot.DATE)
        val finalDetailSlots = if (rowTargets.containsKey(RowSlot.DETAIL)) {
            detailSlots.map { slot ->
                slot.copy(
                    text = slot.text?.let { shiftText(it, RowSlot.DETAIL) },
                    icon = slot.icon?.let { shiftIcon(it, RowSlot.DETAIL) },
                )
            }
        } else {
            detailSlots
        }
        val finalForecastColumns = if (rowTargets.containsKey(RowSlot.FORECAST)) {
            val target = rowTargets.getValue(RowSlot.FORECAST)
            forecastColumns.map { column ->
                column.copy(
                    bounds = RectI(column.bounds.left, target.top, column.bounds.right, target.bottom),
                    label = shiftText(column.label, RowSlot.FORECAST),
                    icon = column.icon?.let { shiftIcon(it, RowSlot.FORECAST) },
                    temperature = shiftText(column.temperature, RowSlot.FORECAST),
                )
            }
        } else {
            forecastColumns
        }
        val finalRow1 = rowTargets[RowSlot.CLOCK] ?: row1
        val finalRow2 = rowTargets[RowSlot.DATE] ?: row2
        val finalDetailRow = rowTargets[RowSlot.DETAIL]
        val finalForecastRow = rowTargets[RowSlot.FORECAST] ?: forecastRow

        return WidgetLayoutPlan(
            widthPx = width,
            heightPx = height,
            row1 = finalRow1,
            row2 = finalRow2,
            detailRow = finalDetailRow,
            forecastRow = finalForecastRow,
            clock = finalClock,
            stale = finalStale,
            currentIcon = finalCurrentIcon,
            date = finalDate,
            placeTemp = finalPlaceTemp,
            detailSlots = finalDetailSlots,
            detailVisibleSlots = detailVisibleSlots,
            forecastColumns = finalForecastColumns,
            textSize = input.textSize,
            nativePx = nativePx,
            clockRowVisible = clockRow,
            dateRowVisible = dateRow,
            forecastRowVisible = forecastRowEnabled,
        )
    }
}
