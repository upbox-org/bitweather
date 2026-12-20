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
) {
    val bounds: RectI get() = RectI(x, y, x + size, y + size)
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
) {
    val allTextPlacements: List<WidgetTextPlacement>
        get() = buildList {
            add(clock)
            stale?.let(::add)
            add(date)
            add(placeTemp)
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

    /** One scaled font cell (one font pixel at the current text multiple). */
    fun cellPx(multiple: Int): Int = multiple.coerceAtLeast(1)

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

        val rowCount = if (input.detailEnabled) 4 else 3
        val usableHeight = (contentHeight - rowGap * (rowCount - 1)).coerceAtLeast(rowCount)
        val row1H: Int
        val row2H: Int
        val detailH: Int
        val forecastH: Int
        if (input.detailEnabled) {
            row1H = (usableHeight * 31 / 100).coerceAtLeast(1)
            row2H = (usableHeight * 21 / 100).coerceAtLeast(1)
            detailH = (usableHeight * 15 / 100).coerceAtLeast(1)
            forecastH = (usableHeight - row1H - row2H - detailH).coerceAtLeast(1)
        } else {
            row1H = (usableHeight * 34 / 100).coerceAtLeast(1)
            row2H = (usableHeight * 24 / 100).coerceAtLeast(1)
            detailH = 0
            forecastH = (usableHeight - row1H - row2H).coerceAtLeast(1)
        }

        val row1Top = contentTop
        val row2Top = row1Top + row1H + rowGap
        val detailTop = row2Top + row2H + rowGap
        val forecastTop = if (input.detailEnabled) detailTop + detailH + rowGap else detailTop
        val row1 = RectI(contentLeft, row1Top, contentRight, row1Top + row1H)
        val row2 = RectI(contentLeft, row2Top, contentRight, row2Top + row2H)
        val detailRow = if (input.detailEnabled) {
            RectI(contentLeft, detailTop, contentRight, detailTop + detailH)
        } else {
            null
        }
        val forecastRow = RectI(contentLeft, forecastTop, contentRight, forecastTop + forecastH)

        // Row 1: clock left, optional stale marker, current icon right.
        val currentIconScale = minOf(
            MAX_CURRENT_ICON_SCALE,
            (row1H / CURRENT_ICON_SIZE),
            (contentWidth / 5 / CURRENT_ICON_SIZE),
        ).let { if (it < 1) 1 else it }
        val currentIconSize = CURRENT_ICON_SIZE * currentIconScale
        val currentIconX = (contentRight - currentIconSize).coerceAtLeast(contentLeft)
        val currentIconY = row1Top + (row1H - currentIconSize) / 2
        val currentIcon = WidgetIconPlacement(
            key = null,
            x = currentIconX,
            y = currentIconY,
            size = currentIconSize,
            scale = currentIconScale,
        )
        val leftOfIcon = currentIconX - cellGap
        val row1AvailableWidth = (leftOfIcon - contentLeft).coerceAtLeast(1)

        var stalePlacement: WidgetTextPlacement? = null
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
        val clock = placeFitted(fittedClock, contentLeft, row1Top, row1H)

        // Row 2: localized date left, place and current temperature right.
        var datePlacement: WidgetTextPlacement? = null
        var placePlacement: WidgetTextPlacement? = null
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
        val date = datePlacement
        val placeTemp = placePlacement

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
                val textWidth = textBox?.width ?: 0
                val gap = if (iconSize > 0 && textWidth > 0) innerGap else 0
                return SlotRequirement(
                    width = iconSize + gap + textWidth,
                    height = max(textBox?.height ?: 0, iconSize),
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
                val textBox = req.textBox
                val textWidth = textBox?.width ?: 0
                val gap = if (actualIconSize > 0 && textWidth > 0) innerGap else 0
                val totalWidth = actualIconSize + gap + textWidth
                val startX = slotLeft + ((slotWidth - totalWidth) / 2).coerceAtLeast(0)
                val icon = if (hasIcon) {
                    WidgetIconPlacement(
                        key = slot.iconKey,
                        x = startX,
                        y = detailTop + (detailH - actualIconSize) / 2,
                        size = actualIconSize,
                        scale = chosenIconScale,
                    )
                } else {
                    null
                }
                val text = if (hasText && textBox != null) {
                    val textX = startX + actualIconSize + gap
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

        // Forecast row: five equal columns with label, integer-scaled icon and high/low.
        val columns = List(WidgetForecast.COLUMNS) { index ->
            input.forecastColumns.getOrNull(index)
                ?: WidgetForecastColumnInput("--", "--", null)
        }
        val columnBounds = List(WidgetForecast.COLUMNS) { index ->
            val left = contentLeft + contentWidth * index / WidgetForecast.COLUMNS
            val right = contentLeft + contentWidth * (index + 1) / WidgetForecast.COLUMNS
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
            val totalHeight = if (iconSize > 0) {
                maxLineHeight * 2 + innerGap * 2 + iconSize
            } else {
                maxLineHeight * 2 + innerGap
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
        val minColumnContentWidth = columnBounds.minOfOrNull { it.width - cellGap }?.coerceAtLeast(1) ?: 1
        var forecastIconScale = 0
        if (anyIcon && forecastIncludeIcon) {
            val maxLineHeight = columns.maxOf { column ->
                max(
                    measureBox(column.label, forecastPx, forecastMultiple, outlineMode, metrics).height,
                    measureBox(column.temperature, forecastPx, forecastMultiple, outlineMode, metrics).height,
                )
            }
            val availableForIcon = forecastH - maxLineHeight * 2 - innerGap * 2
            val scale = minOf(
                MAX_FORECAST_ICON_SCALE,
                availableForIcon / FORECAST_ICON_SIZE,
                minColumnContentWidth / FORECAST_ICON_SIZE,
            )
            if (scale >= 1) forecastIconScale = scale
        }
        val forecastIconSize = FORECAST_ICON_SIZE * forecastIconScale
        val forecastColumns = ArrayList<WidgetForecastColumnPlacement>(WidgetForecast.COLUMNS)
        for (index in 0 until WidgetForecast.COLUMNS) {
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
            var columnIconSize = forecastIconSize
            var totalHeight = if (columnIconSize > 0) {
                fittedLabel.height + innerGap + columnIconSize + innerGap + fittedTemp.height
            } else {
                fittedLabel.height + innerGap + fittedTemp.height
            }
            if (totalHeight > forecastH) {
                columnIconSize = 0
                totalHeight = fittedLabel.height + innerGap + fittedTemp.height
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
            val iconTop = forecastStartY + fittedLabel.height + if (columnIconSize > 0) innerGap else 0
            val icon = if (column.iconKey != null && columnIconSize > 0) {
                WidgetIconPlacement(
                    key = column.iconKey,
                    x = bounds.left + (bounds.width - columnIconSize) / 2,
                    y = iconTop,
                    size = columnIconSize,
                    scale = forecastIconScale,
                )
            } else {
                null
            }
            val tempTop = if (columnIconSize > 0) {
                iconTop + columnIconSize + innerGap
            } else {
                forecastStartY + fittedLabel.height + innerGap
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

        return WidgetLayoutPlan(
            widthPx = width,
            heightPx = height,
            row1 = row1,
            row2 = row2,
            detailRow = detailRow,
            forecastRow = forecastRow,
            clock = clock,
            stale = stalePlacement,
            currentIcon = currentIcon,
            date = date,
            placeTemp = placeTemp,
            detailSlots = detailSlots,
            detailVisibleSlots = detailVisibleSlots,
            forecastColumns = forecastColumns,
            textSize = input.textSize,
            nativePx = nativePx,
        )
    }
}
