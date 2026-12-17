// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.DetailMetric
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
 * placed at a whole nearest-neighbour scale. The planner only uses monospace
 * character geometry (Press Start 2P advances exactly one em per glyph) and
 * reserves one physical pixel for the hard drop shadow, so a fit check means
 * the rendered pixels really stay inside their bounds.
 */
object WidgetLayoutPlanner {
    const val SHADOW_PX = 1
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

    private data class FittedText(
        val text: String,
        val px: Int,
        val multiple: Int,
        val width: Int,
        val height: Int,
        val truncated: Boolean,
    )

    private fun fitText(
        rawText: String,
        preferredMultiple: Int,
        maxWidth: Int,
        maxHeight: Int,
        nativePx: Int,
        minMultiple: Int = 1,
    ): FittedText? {
        if (rawText.isEmpty()) return null
        val preferred = preferredMultiple.coerceAtLeast(minMultiple)
        val safeMaxWidth = maxWidth.coerceAtLeast(0)
        val safeMaxHeight = maxHeight.coerceAtLeast(0)
        for (multiple in preferred downTo minMultiple) {
            val px = nativePx * multiple
            val w = rawText.length * px + SHADOW_PX
            val h = px + SHADOW_PX
            if (w <= safeMaxWidth && h <= safeMaxHeight) {
                return FittedText(rawText, px, multiple, w, h, truncated = false)
            }
        }
        val px = nativePx * minMultiple
        val h = px + SHADOW_PX
        if (h > safeMaxHeight) return null
        val maxChars = ((safeMaxWidth - SHADOW_PX) / px)
        if (maxChars <= 0) return null
        val display = ellipsize(rawText, maxChars)
        if (display.isEmpty()) return null
        return FittedText(
            text = display,
            px = px,
            multiple = minMultiple,
            width = display.length * px + SHADOW_PX,
            height = h,
            truncated = display != rawText,
        )
    }

    private fun ellipsize(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        if (maxChars <= 0) return ""
        if (maxChars == 1) return text.take(1)
        if (maxChars == 2) return ".."
        return text.take(maxChars - 2).trimEnd() + ".."
    }

    private fun placeText(
        fitted: FittedText,
        x: Int,
        rowTop: Int,
        rowHeight: Int,
    ): WidgetTextPlacement {
        val top = rowTop + (rowHeight - fitted.height) / 2
        return WidgetTextPlacement(
            text = fitted.text,
            x = x,
            top = top,
            width = fitted.width,
            height = fitted.height,
            textPx = fitted.px,
            multiple = fitted.multiple,
            baseline = top + fitted.px,
            truncated = fitted.truncated,
        )
    }

    fun plan(input: WidgetLayoutInput): WidgetLayoutPlan {
        val width = input.widthPx.coerceAtLeast(1)
        val height = input.heightPx.coerceAtLeast(1)
        val density = if (input.density > 0f) input.density else 1f
        val nativePx = input.nativePx.coerceAtLeast(1)
        val preferences = preferences(input.textSize)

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
            )
            if (fittedStale != null) {
                val staleX = leftOfIcon - fittedStale.width
                stalePlacement = placeText(fittedStale, staleX, row1Top, row1H)
            }
        }
        val clockMaxWidth = if (stalePlacement != null) {
            (stalePlacement.x - cellGap - contentLeft).coerceAtLeast(1)
        } else {
            row1AvailableWidth
        }
        val fittedClock = fitText(
            rawText = input.clockText,
            preferredMultiple = preferences.clock,
            maxWidth = clockMaxWidth,
            maxHeight = row1H,
            nativePx = nativePx,
        ) ?: FittedText(
            text = input.clockText,
            px = nativePx,
            multiple = 1,
            width = input.clockText.length * nativePx + SHADOW_PX,
            height = nativePx + SHADOW_PX,
            truncated = false,
        )
        val clock = placeText(fittedClock, contentLeft, row1Top, row1H)

        // Row 2: localized date left, place and current temperature right.
        var row2Multiple = 1
        var row2Chosen = false
        for (multiple in preferences.row2 downTo 1) {
            val px = nativePx * multiple
            val wDate = input.dateText.length * px + SHADOW_PX
            val wPlace = input.placeTempText.length * px + SHADOW_PX
            val lineHeight = px + SHADOW_PX
            if (wDate + wPlace + cellGap <= contentWidth && lineHeight <= row2H) {
                row2Multiple = multiple
                row2Chosen = true
                break
            }
        }
        val date: WidgetTextPlacement
        val placeTemp: WidgetTextPlacement
        if (row2Chosen) {
            val px = nativePx * row2Multiple
            val fittedDate = FittedText(
                input.dateText,
                px,
                row2Multiple,
                input.dateText.length * px + SHADOW_PX,
                px + SHADOW_PX,
                truncated = false,
            )
            val fittedPlace = FittedText(
                input.placeTempText,
                px,
                row2Multiple,
                input.placeTempText.length * px + SHADOW_PX,
                px + SHADOW_PX,
                truncated = false,
            )
            date = placeText(fittedDate, contentLeft, row2Top, row2H)
            placeTemp = placeText(
                fittedPlace,
                contentRight - fittedPlace.width,
                row2Top,
                row2H,
            )
        } else {
            val leftShare = ((contentWidth - cellGap) * 55 / 100).coerceAtLeast(1)
            val rightShare = (contentWidth - cellGap - leftShare).coerceAtLeast(1)
            val fittedDate = fitText(
                input.dateText,
                preferredMultiple = 1,
                maxWidth = leftShare,
                maxHeight = row2H,
                nativePx = nativePx,
            ) ?: FittedText(input.dateText.take(1), nativePx, 1, nativePx + SHADOW_PX, nativePx + SHADOW_PX, true)
            val fittedPlace = fitText(
                input.placeTempText,
                preferredMultiple = 1,
                maxWidth = rightShare,
                maxHeight = row2H,
                nativePx = nativePx,
            ) ?: FittedText(input.placeTempText.take(1), nativePx, 1, nativePx + SHADOW_PX, nativePx + SHADOW_PX, true)
            date = placeText(fittedDate, contentLeft, row2Top, row2H)
            placeTemp = placeText(fittedPlace, contentRight - fittedPlace.width, row2Top, row2H)
        }

        // Detail row: four fixed slots plus an optional fifth when all five fit.
        val detailSlots = ArrayList<WidgetDetailSlotPlacement>(5)
        var detailVisibleSlots = 0
        if (input.detailEnabled && detailRow != null) {
            val normalized = List(WidgetDisplaySettings.SLOT_COUNT) { index ->
                input.detailSlots.getOrNull(index)
                    ?: WidgetDetailSlotInput(DetailMetric.NONE, null, "")
            }
            val fifthActive = normalized[4].metric != DetailMetric.NONE

            fun fits(count: Int, px: Int, iconScale: Int): Boolean {
                val minSlotWidth = contentWidth / count
                val availableSlotWidth = minSlotWidth - cellGap
                if (availableSlotWidth <= 0) return false
                val textHeight = px + SHADOW_PX
                for (index in 0 until count) {
                    val slot = normalized[index]
                    if (slot.metric == DetailMetric.NONE) continue
                    val textWidth = if (slot.text.isEmpty()) 0 else slot.text.length * px + SHADOW_PX
                    val iconSize = if (slot.iconKey != null) METRIC_ICON_SIZE * iconScale else 0
                    val gap = if (iconSize > 0 && textWidth > 0) innerGap else 0
                    val requiredWidth = iconSize + gap + textWidth
                    val requiredHeight = max(textHeight, iconSize)
                    if (requiredWidth > availableSlotWidth || requiredHeight > detailH) return false
                }
                return true
            }

            var chosenMultiple = 1
            var chosenPx = nativePx
            var chosenIconScale = 1
            var found = false
            val preferredIconScale = when (input.textSize) {
                WidgetTextSize.COMPACT -> 2
                WidgetTextSize.STANDARD, WidgetTextSize.LARGE -> MAX_DETAIL_ICON_SCALE
            }
            val maxIconByHeight = (detailH / METRIC_ICON_SIZE)
                .coerceIn(1, preferredIconScale)
            outer@ for (multiple in preferences.detail downTo 1) {
                val px = nativePx * multiple
                for (iconScale in maxIconByHeight downTo 1) {
                    if (fits(WidgetDisplaySettings.FIXED_SLOT_COUNT, px, iconScale)) {
                        chosenMultiple = multiple
                        chosenPx = px
                        chosenIconScale = iconScale
                        found = true
                        break@outer
                    }
                }
            }
            if (!found) {
                chosenMultiple = 1
                chosenPx = nativePx
                chosenIconScale = 1
            }
            val visibleCount = if (
                fifthActive &&
                fits(WidgetDisplaySettings.SLOT_COUNT, chosenPx, chosenIconScale)
            ) {
                WidgetDisplaySettings.SLOT_COUNT
            } else {
                WidgetDisplaySettings.FIXED_SLOT_COUNT
            }
            detailVisibleSlots = visibleCount
            val iconSize = METRIC_ICON_SIZE * chosenIconScale
            for (index in 0 until visibleCount) {
                val slot = normalized[index]
                val slotLeft = contentLeft + contentWidth * index / visibleCount
                val slotRight = contentLeft + contentWidth * (index + 1) / visibleCount
                val slotWidth = (slotRight - slotLeft).coerceAtLeast(1)
                if (slot.metric == DetailMetric.NONE ||
                    (slot.text.isEmpty() && slot.iconKey == null)
                ) {
                    detailSlots.add(WidgetDetailSlotPlacement(index, slot.metric, null, null))
                    continue
                }
                val hasIcon = slot.iconKey != null
                val hasText = slot.text.isNotEmpty()
                val actualIconSize = if (hasIcon) iconSize else 0
                val textWidth = if (hasText) slot.text.length * chosenPx + SHADOW_PX else 0
                val textHeight = chosenPx + SHADOW_PX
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
                val text = if (hasText) {
                    val textX = startX + actualIconSize + gap
                    val top = detailTop + (detailH - textHeight) / 2
                    WidgetTextPlacement(
                        text = slot.text,
                        x = textX,
                        top = top,
                        width = textWidth,
                        height = textHeight,
                        textPx = chosenPx,
                        multiple = chosenMultiple,
                        baseline = top + chosenPx,
                        truncated = false,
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

        fun forecastFits(px: Int): Boolean {
            val textHeight = px + SHADOW_PX
            val minIcon = if (anyIcon) FORECAST_ICON_SIZE else 0
            if (textHeight * 2 + innerGap * 2 + minIcon > forecastH) return false
            return columns.indices.all { index ->
                val bounds = columnBounds[index]
                val avail = bounds.width - cellGap
                avail > 0 &&
                    columns[index].label.length * px + SHADOW_PX <= avail &&
                    columns[index].temperature.length * px + SHADOW_PX <= avail
            }
        }

        var forecastMultiple = 1
        var forecastFound = false
        for (multiple in preferences.forecast downTo 1) {
            val px = nativePx * multiple
            if (forecastFits(px)) {
                forecastMultiple = multiple
                forecastFound = true
                break
            }
        }
        if (!forecastFound) forecastMultiple = 1
        val forecastPx = nativePx * forecastMultiple
        val forecastTextHeight = forecastPx + SHADOW_PX
        val minColumnContentWidth = columnBounds.minOfOrNull { it.width - cellGap }?.coerceAtLeast(1) ?: 1
        val availableForIcon = forecastH - forecastTextHeight * 2 - innerGap * 2
        val forecastIconScale = if (anyIcon) {
            minOf(
                MAX_FORECAST_ICON_SCALE,
                availableForIcon / FORECAST_ICON_SIZE,
                minColumnContentWidth / FORECAST_ICON_SIZE,
            ).let { if (it < 1) 1 else it }
        } else {
            0
        }
        val forecastIconSize = FORECAST_ICON_SIZE * forecastIconScale
        val totalForecastHeight = forecastTextHeight * 2 + innerGap * 2 + forecastIconSize
        val forecastStartY = forecastTop + ((forecastH - totalForecastHeight) / 2).coerceAtLeast(0)
        val forecastColumns = ArrayList<WidgetForecastColumnPlacement>(WidgetForecast.COLUMNS)
        for (index in 0 until WidgetForecast.COLUMNS) {
            val bounds = columnBounds[index]
            val column = columns[index]
            val availWidth = (bounds.width - cellGap).coerceAtLeast(1)
            val fittedLabel = fitText(
                rawText = column.label,
                preferredMultiple = forecastMultiple,
                maxWidth = availWidth,
                maxHeight = forecastTextHeight,
                nativePx = nativePx,
            ) ?: FittedText(column.label.take(1), forecastPx, forecastMultiple, forecastPx + SHADOW_PX, forecastTextHeight, true)
            val fittedTemp = fitText(
                rawText = column.temperature,
                preferredMultiple = forecastMultiple,
                maxWidth = availWidth,
                maxHeight = forecastTextHeight,
                nativePx = nativePx,
            ) ?: FittedText(column.temperature.take(1), forecastPx, forecastMultiple, forecastPx + SHADOW_PX, forecastTextHeight, true)
            val labelX = bounds.left + (bounds.width - fittedLabel.width) / 2
            val labelTop = forecastStartY
            val label = WidgetTextPlacement(
                text = fittedLabel.text,
                x = labelX,
                top = labelTop,
                width = fittedLabel.width,
                height = fittedLabel.height,
                textPx = fittedLabel.px,
                multiple = fittedLabel.multiple,
                baseline = labelTop + fittedLabel.px,
                truncated = fittedLabel.truncated,
            )
            val iconTop = forecastStartY + forecastTextHeight + innerGap
            val icon = if (column.iconKey != null) {
                WidgetIconPlacement(
                    key = column.iconKey,
                    x = bounds.left + (bounds.width - forecastIconSize) / 2,
                    y = iconTop,
                    size = forecastIconSize,
                    scale = forecastIconScale,
                )
            } else {
                null
            }
            val tempTop = iconTop + forecastIconSize + innerGap
            val tempX = bounds.left + (bounds.width - fittedTemp.width) / 2
            val temperature = WidgetTextPlacement(
                text = fittedTemp.text,
                x = tempX,
                top = tempTop,
                width = fittedTemp.width,
                height = fittedTemp.height,
                textPx = fittedTemp.px,
                multiple = fittedTemp.multiple,
                baseline = tempTop + fittedTemp.px,
                truncated = fittedTemp.truncated,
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
