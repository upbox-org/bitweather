// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import kotlin.math.max
import kotlin.math.min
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
    /** Same statement in less space, used before the text of the row shrinks. */
    val shortText: String = text,
    /** Must stay visible, even if other values have to go. */
    val essential: Boolean = false,
    /** Transparent columns at the right edge of the 8x8 icon. */
    val iconBlankColumns: Int = 0,
    /** Texts this value can show in any weather; they fix the row geometry. */
    val reference: List<String> = listOf(shortText),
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

    /**
     * Like [measure], but with the vertical extents of the drawn pixels of
     * [text] only. The descent is negative when all of them are above the
     * baseline, as for digits in Press Start 2P.
     */
    fun ink(text: String, textPx: Int): TextInkMetrics = measure(text, textPx)

    /**
     * Like [measure], but only as high as the letters of a text line are drawn:
     * from the degree sign or the accents of [text] down to the descenders.
     * Font files reserve different amounts of empty space around that.
     */
    fun letters(text: String, textPx: Int): TextInkMetrics {
        val line = ink(LINE_LETTERS, textPx)
        val own = ink(text, textPx)
        return measure(text, textPx).copy(
            ascent = max(line.ascent, own.ascent),
            descent = max(line.descent, own.descent),
        )
    }

    /** Empty pixels between the last drawn pixel of [text] and its end. */
    fun blankEnd(text: String, textPx: Int): Int = 0

    private companion object {
        const val LINE_LETTERS = "0°/gy"
    }
}

/**
 * Text steps of one row for the active font. A step is a whole multiple of the
 * font's nativePx.
 *
 * The rows are designed with Press Start 2P, whose digits are seven font cells
 * high. Other fonts have five or fifteen, so the same step looks smaller or
 * larger. [matched] is the step whose digits come closest to the height that
 * Press Start 2P has in this row, and never lower than the readable minimum.
 */
internal class WidgetTextSteps(
    private val preferred: Int,
    /** Step Press Start 2P takes in this row. Icon outlines are never wider than its font cell. */
    val reference: Int,
    val matched: Int,
    /** Lowest step with readable digits. */
    val smallest: Int = 1,
    /** False for Press Start 2P itself, which keeps its steps. */
    val isMatched: Boolean = false,
    /** One step of this font is higher than one of Press Start 2P. */
    private val isCoarse: Boolean = false,
    /** Explicit step chosen for Compact or Large; null keeps the original preference rule. */
    private val fixedLargest: Int? = null,
) {
    val largest: Int get() = fixedLargest ?: max(preferred, matched)

    /** Fixes this row on [target] instead of stepping from the preference. */
    fun capped(target: Int): WidgetTextSteps = WidgetTextSteps(
        preferred = preferred,
        reference = reference,
        matched = matched,
        smallest = smallest,
        isMatched = isMatched,
        isCoarse = isCoarse,
        fixedLargest = target,
    )

    /** Keeps icon outlines at a chosen reference cell, never wider than the text step. */
    fun withIconReference(cell: Int): WidgetTextSteps = WidgetTextSteps(
        preferred = preferred,
        reference = cell,
        matched = matched,
        smallest = smallest,
        isMatched = isMatched,
        isCoarse = isCoarse,
        fixedLargest = fixedLargest,
    )

    /** Up to [matched] only the letters need room, a larger step also needs the font's own line height. */
    fun <T> height(multiple: Int, letters: T, line: T): T = if (multiple > matched) line else letters

    fun iconCell(multiple: Int): Int = WidgetLayoutPlanner.cellPx(minOf(multiple, reference))

    /** Lowest step a row may take only to make room for a gap or an icon: two thirds of [step], still readable. */
    fun givingWay(step: Int): Int = max(smallest, (step * 2 + 2) / 3)

    /** A coarse font has no step in between, so it may go down to the readable minimum. */
    fun givingWayToIcon(): Int = if (isCoarse) smallest else givingWay(matched)

    companion object {
        const val REFERENCE_CAP_CELLS = 7
        const val REFERENCE_LINE_CELLS = 8
    }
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
    /** Progressively shorter date texts tried before row 2 goes below its minimum text size. */
    val dateFallbackTexts: List<String> = emptyList(),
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
    /** Step the detail row geometry was planned with; stable across weather. */
    val detailGeometryMultiple: Int = 0,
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
    /**
     * Compact rows keep at least 7 dp cap height: about a 10 sp text. The
     * detail row's 5.1 dp general minimum is about 7 sp and read too small.
     */
    const val COMPACT_MIN_CAP_HEIGHT_DP = 7f

    private const val CURRENT_ICON_SIZE = 16
    private const val FORECAST_ICON_SIZE = 16
    private const val MAX_CURRENT_ICON_SCALE = 6
    private const val MAX_DETAIL_ICON_SCALE = 3
    private const val MAX_FORECAST_ICON_SCALE = 4

    /** Clear distance between date and place in digits. */
    private const val ROW2_GAP_CHARS = 2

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

    internal data class Decoration(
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
        /** Height with the empty space the font reserves above and below its letters. */
        val lineHeight: Int,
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

    internal fun decoration(outlineMode: OutlineMode, cell: Int): Decoration = when (outlineMode) {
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
        val ink = metrics.letters(text, px)
        val line = metrics.measure(text, px)
        val deco = decoration(outlineMode, cellPx(multiple))
        return MeasuredBox(
            width = deco.left + ink.left + ink.right + deco.right,
            height = deco.top + ink.ascent + ink.descent + deco.bottom,
            originOffsetX = deco.left + ink.left,
            baselineOffset = deco.top + ink.ascent,
            lineHeight = deco.top + line.ascent + line.descent + deco.bottom,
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
        steps: WidgetTextSteps,
        maxWidth: Int,
        maxHeight: Int,
        nativePx: Int,
        outlineMode: OutlineMode,
        metrics: WidgetTextMetrics,
        minMultiple: Int = 1,
    ): FittedText? {
        if (rawText.isEmpty()) return null
        val preferred = steps.largest.coerceAtLeast(minMultiple)
        val safeMaxWidth = maxWidth.coerceAtLeast(0)
        val safeMaxHeight = maxHeight.coerceAtLeast(0)
        for (multiple in preferred downTo minMultiple) {
            val px = nativePx * multiple
            val box = measureBox(rawText, px, multiple, outlineMode, metrics)
            val height = steps.height(multiple, box.height, box.lineHeight)
            if (box.width <= safeMaxWidth && height <= safeMaxHeight) {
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

    private data class PlanControl(
        val targets: Map<RowSlot, Int>,
        val detailIconScale: Int? = null,
        val forecastIconScale: Int? = null,
        val detailIconReference: Int? = null,
        val standardRows: Set<RowSlot> = emptySet(),
    )

    private const val FIT_ROW_HEIGHT = 1_000_000

    private data class PlaceTempParts(val place: String, val temperature: String?)

    private fun splitPlaceTemp(text: String): PlaceTempParts {
        val split = text.lastIndexOf(' ')
        if (split > 0) {
            val tail = text.substring(split + 1)
            if (tail.isNotEmpty() && tail.endsWith("°")) {
                return PlaceTempParts(text.substring(0, split), tail)
            }
        }
        return PlaceTempParts(text, null)
    }

    /** Compact and Large keep the stale marker small so it cannot change the clock step much. */
    private fun staleMarkerMaxWidth(
        staleText: String,
        row1AvailableWidth: Int,
        nativePx: Int,
        outlineMode: OutlineMode,
        metrics: WidgetTextMetrics,
        narrow: Boolean,
    ): Int {
        val normal = max(1, row1AvailableWidth * 35 / 100)
        if (!narrow) return normal
        val smallest = measureBox(staleText, nativePx, 1, outlineMode, metrics)
            .width.coerceAtLeast(1)
        val target = max(1, row1AvailableWidth * 15 / 100)
        return minOf(normal, max(target, smallest))
    }

    private fun textShowsAtLeast(
        candidate: WidgetTextPlacement,
        standard: WidgetTextPlacement,
    ): Boolean {
        if (standard.text.isEmpty()) return true
        if (candidate.text.isEmpty()) return false
        if (candidate.text == standard.text) return true
        val standardPrefix = standard.text.removeSuffix("..")
        val candidatePrefix = candidate.text.removeSuffix("..")
        return if (standard.truncated) {
            candidatePrefix.startsWith(standardPrefix) || candidatePrefix.length >= standardPrefix.length
        } else {
            false
        }
    }

    private fun dateShowsAtLeast(
        candidate: WidgetTextPlacement,
        standard: WidgetTextPlacement,
        forms: List<String>,
    ): Boolean {
        if (standard.text.isEmpty()) return true
        if (candidate.text.isEmpty()) return false
        if (candidate.text == standard.text) return true
        val standardIndex = forms.indexOf(standard.text)
        val candidateIndex = forms.indexOf(candidate.text)
        if (standardIndex >= 0 && candidateIndex >= 0) return candidateIndex <= standardIndex
        if (standard.truncated) {
            if (!candidate.truncated) return true
            val standardPrefix = standard.text.removeSuffix("..").trimEnd()
            val candidatePrefix = candidate.text.removeSuffix("..").trimEnd()
            return candidatePrefix.startsWith(standardPrefix) ||
                candidatePrefix.length >= standardPrefix.length
        }
        return false
    }

    private fun placeRetained(displayed: String, input: String): Int {
        val (place, temp) = splitPlaceTemp(input).let { it.place to it.temperature }
        if (temp != null) {
            if (!displayed.endsWith(temp)) return -1
            val body = displayed.removeSuffix(temp).trimEnd()
            return when {
                body == place -> place.length
                body.endsWith("..") -> (body.length - 2).coerceAtLeast(0)
                else -> body.length
            }
        }
        return when {
            displayed == input -> input.length
            displayed.endsWith("..") -> (displayed.length - 2).coerceAtLeast(0)
            else -> displayed.length
        }
    }

    /** Checks a Compact/Large plan against the Standard plan of the same input. */
    private fun ruleViolations(
        input: WidgetLayoutInput,
        standard: WidgetLayoutPlan,
        candidate: WidgetLayoutPlan,
    ): LinkedHashMap<RowSlot, MutableList<String>> {
        val problems = LinkedHashMap<RowSlot, MutableList<String>>()
        fun add(slot: RowSlot, message: String) {
            problems.getOrPut(slot) { ArrayList() }.add(message)
        }
        val whole = RectI(0, 0, candidate.widthPx, candidate.heightPx)
        fun inside(slot: RowSlot, label: String, rect: RectI) {
            if (!whole.contains(rect)) add(slot, "$label $rect outside $whole")
        }
        inside(RowSlot.CLOCK, "row1", candidate.row1)
        inside(RowSlot.DATE, "row2", candidate.row2)
        candidate.detailRow?.let { inside(RowSlot.DETAIL, "detailRow", it) }
        inside(RowSlot.FORECAST, "forecastRow", candidate.forecastRow)
        if (candidate.row1.overlaps(candidate.row2)) {
            add(RowSlot.CLOCK, "rows overlap")
            add(RowSlot.DATE, "rows overlap")
        }
        if (candidate.row2.overlaps(candidate.forecastRow)) {
            add(RowSlot.DATE, "rows overlap")
            add(RowSlot.FORECAST, "rows overlap")
        }
        candidate.detailRow?.let { detail ->
            if (detail.overlaps(candidate.row2)) {
                add(RowSlot.DETAIL, "rows overlap")
                add(RowSlot.DATE, "rows overlap")
            }
            if (detail.overlaps(candidate.forecastRow)) {
                add(RowSlot.DETAIL, "rows overlap")
                add(RowSlot.FORECAST, "rows overlap")
            }
        }
        if (candidate.clock.text.isNotEmpty()) inside(RowSlot.CLOCK, "clock", candidate.clock.bounds)
        candidate.stale?.let {
            if (it.text.isNotEmpty()) inside(RowSlot.CLOCK, "stale", it.bounds)
        }
        candidate.currentIcon?.let { inside(RowSlot.CLOCK, "current icon", it.bounds) }
        if (candidate.date.text.isNotEmpty()) inside(RowSlot.DATE, "date", candidate.date.bounds)
        if (candidate.placeTemp.text.isNotEmpty()) {
            inside(RowSlot.DATE, "placeTemp", candidate.placeTemp.bounds)
        }
        candidate.detailSlots.forEach { slot ->
            slot.text?.let { if (it.text.isNotEmpty()) inside(RowSlot.DETAIL, "detail ${slot.index}", it.bounds) }
            slot.icon?.let { inside(RowSlot.DETAIL, "detail ${slot.index} icon", it.bounds) }
        }
        candidate.forecastColumns.forEach { column ->
            inside(RowSlot.FORECAST, "forecast ${column.column} column", column.bounds)
            if (column.label.text.isNotEmpty()) {
                inside(RowSlot.FORECAST, "forecast ${column.column} label", column.label.bounds)
            }
            if (column.temperature.text.isNotEmpty()) {
                inside(RowSlot.FORECAST, "forecast ${column.column} temp", column.temperature.bounds)
            }
            column.icon?.let { inside(RowSlot.FORECAST, "forecast ${column.column} icon", it.bounds) }
        }

        if (standard.clock.text.isNotEmpty()) {
            if (candidate.clock.text.isEmpty()) {
                add(RowSlot.CLOCK, "clock text missing")
            } else if (!textShowsAtLeast(candidate.clock, standard.clock)) {
                add(RowSlot.CLOCK, "clock shorter '${candidate.clock.text}' than '${standard.clock.text}'")
            }
        }
        if (standard.currentIcon != null && candidate.currentIcon == null) {
            add(RowSlot.CLOCK, "current icon missing")
        }
        if (!standard.stale?.text.isNullOrEmpty() && candidate.stale?.text.isNullOrEmpty()) {
            add(RowSlot.CLOCK, "stale marker missing")
        }

        val dateForms = (listOf(input.dateText) + input.dateFallbackTexts).distinct()
        if (standard.date.text.isNotEmpty()) {
            if (candidate.date.text.isEmpty()) {
                add(RowSlot.DATE, "date missing")
            } else if (!dateShowsAtLeast(candidate.date, standard.date, dateForms)) {
                add(RowSlot.DATE, "date form shorter '${candidate.date.text}' than '${standard.date.text}'")
            }
        }
        if (standard.placeTemp.text.isNotEmpty()) {
            if (candidate.placeTemp.text.isEmpty()) {
                add(RowSlot.DATE, "place and temperature missing")
            } else {
                val standardPlace = placeRetained(standard.placeTemp.text, input.placeTempText)
                val candidatePlace = placeRetained(candidate.placeTemp.text, input.placeTempText)
                if (standardPlace >= 0 && candidatePlace < standardPlace) {
                    add(
                        RowSlot.DATE,
                        "place shortened more '${candidate.placeTemp.text}' than '${standard.placeTemp.text}'",
                    )
                }
            }
        }

        val standardDetailCount = standard.detailSlots.count { !it.text?.text.isNullOrEmpty() }
        val candidateDetailCount = candidate.detailSlots.count { !it.text?.text.isNullOrEmpty() }
        if (candidateDetailCount < standardDetailCount) {
            add(RowSlot.DETAIL, "detail values $candidateDetailCount < $standardDetailCount")
        }
        val candidateDetail = candidate.detailSlots.associateBy { it.index }
        standard.detailSlots.forEach { standardSlot ->
            if (!standardSlot.text?.text.isNullOrEmpty() &&
                candidateDetail[standardSlot.index]?.text?.text.isNullOrEmpty()
            ) {
                add(RowSlot.DETAIL, "detail value ${standardSlot.index} missing")
            }
            if (standardSlot.icon != null && candidateDetail[standardSlot.index]?.icon == null) {
                add(RowSlot.DETAIL, "detail icon ${standardSlot.index} missing")
            }
        }

        if (candidate.forecastColumns.size < standard.forecastColumns.size) {
            add(
                RowSlot.FORECAST,
                "forecast days ${candidate.forecastColumns.size} < ${standard.forecastColumns.size}",
            )
        }
        standard.forecastColumns.forEach { standardColumn ->
            val candidateColumn = candidate.forecastColumns.getOrNull(standardColumn.column)
            if (standardColumn.label.text.isNotEmpty()) {
                if (candidateColumn?.label?.text.isNullOrEmpty()) {
                    add(RowSlot.FORECAST, "forecast ${standardColumn.column} label missing")
                } else if (!textShowsAtLeast(candidateColumn.label, standardColumn.label)) {
                    add(RowSlot.FORECAST, "forecast ${standardColumn.column} label shortened")
                }
            }
            if (standardColumn.temperature.text.isNotEmpty()) {
                if (candidateColumn?.temperature?.text.isNullOrEmpty()) {
                    add(RowSlot.FORECAST, "forecast ${standardColumn.column} temperature missing")
                } else if (!textShowsAtLeast(candidateColumn.temperature, standardColumn.temperature)) {
                    add(RowSlot.FORECAST, "forecast ${standardColumn.column} temperature shortened")
                }
            }
            if (standardColumn.icon != null && candidateColumn?.icon == null) {
                add(RowSlot.FORECAST, "forecast ${standardColumn.column} icon missing")
            }
        }
        return problems
    }

    private fun planWithRuleFallback(
        input: WidgetLayoutInput,
        standard: WidgetLayoutPlan,
        control: PlanControl,
    ): WidgetLayoutPlan {
        var current = control
        while (true) {
            val planned = planLayout(input, current)
            val violations = ruleViolations(input, standard, planned)
            if (violations.isEmpty()) return planned
            val rows = violations.keys.filter { it !in current.standardRows }.toSet()
            if (rows.isEmpty()) break
            current = current.copy(standardRows = current.standardRows + rows)
        }
        return planLayout(input.copy(textSize = WidgetTextSize.STANDARD), control = null)
    }

    fun plan(input: WidgetLayoutInput): WidgetLayoutPlan {
        if (input.textSize == WidgetTextSize.STANDARD) return planLayout(input, control = null)
        val enabledRows = buildList {
            if (input.clockRowEnabled) add(RowSlot.CLOCK)
            if (input.dateRowEnabled) add(RowSlot.DATE)
            if (input.detailEnabled) add(RowSlot.DETAIL)
            if (input.forecastRowEnabled) add(RowSlot.FORECAST)
        }
        val hasDetailValues = input.detailSlots.any {
            it.metric != DetailMetric.NONE && it.text.isNotEmpty()
        }
        if (enabledRows.isEmpty() || (input.detailEnabled && !hasDetailValues)) {
            return planLayout(input, control = null)
        }
        val standard = planLayout(
            input.copy(textSize = WidgetTextSize.STANDARD, outlineMode = OutlineMode.OUTLINE),
            control = null,
        )
        return adjustedPlan(input, standard, enabledRows)
    }

    private data class RowCandidate(
        val target: Int,
        val tightHeight: Int,
        val feasible: Boolean,
    )

    private data class RowSize(
        val tightHeight: Int,
        val feasible: Boolean,
    )

    private fun adjustedPlan(
        input: WidgetLayoutInput,
        standard: WidgetLayoutPlan,
        enabledRows: List<RowSlot>,
    ): WidgetLayoutPlan {
        val width = input.widthPx.coerceAtLeast(1)
        val height = input.heightPx.coerceAtLeast(1)
        val density = if (input.density > 0f) input.density else 1f
        val nativePx = input.nativePx.coerceAtLeast(1)
        val measureOutline = OutlineMode.OUTLINE
        val metrics = input.metrics
        val prefsCurrent = preferences(input.textSize)
        val prefsStandard = preferences(WidgetTextSize.STANDARD)
        val prefsCompact = preferences(WidgetTextSize.COMPACT)
        val prefsLarge = preferences(WidgetTextSize.LARGE)

        val capCells = metrics.ink("0", nativePx).let { it.ascent + it.descent }
        val minCap = (WidgetDetailRowPlanner.MIN_CAP_HEIGHT_DP * density).roundToInt().coerceAtLeast(1)
        val smallest = if (capCells > 0) (minCap + capCells - 1) / capCells else 1
        val minIconScale = ((minCap + 7) / 8).coerceIn(1, MAX_DETAIL_ICON_SCALE)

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
        val detailEnabled = input.detailEnabled
        val forecastRow = input.forecastRowEnabled
        val usableHeight = (contentHeight - rowGap * (enabledRows.size - 1))
            .coerceAtLeast(enabledRows.size)
        val provisionalRowHeights = allocateRowHeights(
            rows = enabledRows,
            usableHeight = usableHeight,
            nativePx = nativePx,
            detailEnabled = detailEnabled,
        )

        /** The steps the row gets with plenty of height, as if the row had all the room. */
        fun settingSteps(preferred: Int): WidgetTextSteps {
            if (capCells <= 0 || capCells == WidgetTextSteps.REFERENCE_CAP_CELLS) {
                return WidgetTextSteps(
                    preferred = preferred,
                    reference = Int.MAX_VALUE,
                    matched = preferred,
                    smallest = smallest,
                )
            }
            val target = WidgetTextSteps.REFERENCE_CAP_CELLS * preferred
            val nearest = (target.toFloat() / capCells).roundToInt()
            return WidgetTextSteps(
                preferred = preferred,
                reference = preferred,
                matched = max(nearest, smallest),
                smallest = smallest,
                isMatched = true,
                isCoarse = capCells > WidgetTextSteps.REFERENCE_CAP_CELLS,
            )
        }

        fun stepsFor(preferred: Int, target: Int): WidgetTextSteps =
            settingSteps(preferred).capped(target)

        // ---- measurements shared by Compact and Large ----

        fun measureClock(target: Int, preferred: Int): RowSize {
            val clockSteps = stepsFor(preferred, target)
            val row1Cell = clockSteps.iconCell(clockSteps.largest)
            val deco = decoration(measureOutline, row1Cell)
            val iconBudget = provisionalRowHeights[RowSlot.CLOCK] ?: contentHeight
            var currentIconScale = minOf(
                MAX_CURRENT_ICON_SCALE,
                contentWidth / 5 / CURRENT_ICON_SIZE,
            ).let { if (it < 1) 1 else it }
            while (
                currentIconScale > 1 &&
                CURRENT_ICON_SIZE * currentIconScale + deco.top + deco.bottom > iconBudget
            ) {
                currentIconScale--
            }
            val iconOuterWidth = CURRENT_ICON_SIZE * currentIconScale + deco.left + deco.right
            val iconOuterHeight = CURRENT_ICON_SIZE * currentIconScale + deco.top + deco.bottom
            val iconOuterLeft = (contentRight - iconOuterWidth).coerceAtLeast(contentLeft)
            val leftOfIcon = iconOuterLeft - cellGap
            val row1AvailableWidth = (leftOfIcon - contentLeft).coerceAtLeast(1)
            val staleRaw = input.staleText.orEmpty()
            var staleWidth = 0
            var staleHeight = 0
            if (staleRaw.isNotEmpty()) {
                val staleSteps = settingSteps(prefsCurrent.stale)
                val fittedStale = fitText(
                    rawText = staleRaw,
                    steps = staleSteps,
                    maxWidth = staleMarkerMaxWidth(
                        staleRaw,
                        row1AvailableWidth,
                        nativePx,
                        measureOutline,
                        metrics,
                        narrow = true,
                    ),
                    maxHeight = FIT_ROW_HEIGHT,
                    nativePx = nativePx,
                    outlineMode = measureOutline,
                    metrics = metrics,
                )
                if (fittedStale != null) {
                    staleWidth = fittedStale.width
                    staleHeight = fittedStale.height
                }
            }
            val clockMaxWidth = if (staleWidth > 0) {
                (row1AvailableWidth - staleWidth - cellGap).coerceAtLeast(1)
            } else {
                row1AvailableWidth
            }
            val clockBox = if (input.clockText.isEmpty()) {
                null
            } else {
                measureBox(input.clockText, nativePx * target, target, measureOutline, metrics)
            }
            val feasible = clockBox == null || clockBox.width <= clockMaxWidth
            return RowSize(
                tightHeight = maxOf(clockBox?.height ?: 0, staleHeight, iconOuterHeight),
                feasible = feasible,
            )
        }

        fun measureDate(target: Int, preferred: Int): RowSize {
            val steps = stepsFor(preferred, target)
            val dateCandidates = (listOf(input.dateText) + input.dateFallbackTexts).distinct()
            fun boxAt(text: String, multiple: Int): MeasuredBox =
                measureBox(text, nativePx * multiple, multiple, measureOutline, metrics)
            fun fitsSideBySide(dateText: String, multiple: Int, apart: Boolean): Boolean {
                val dateBox = boxAt(dateText, multiple)
                val placeBox = boxAt(input.placeTempText, multiple)
                val gap = contentWidth - dateBox.width - placeBox.width
                if (gap < cellGap) return false
                val deco = decoration(measureOutline, cellPx(multiple))
                val visibleGap = gap + deco.right + deco.left + metrics.blankEnd(dateText, nativePx * multiple)
                return !apart || visibleGap >= ROW2_GAP_CHARS * metrics.measure("0", nativePx * multiple).right
            }
            fun sideBySide(candidate: String, lowest: Int): Int? =
                (steps.largest downTo lowest)
                    .firstOrNull { fitsSideBySide(candidate, it, apart = false) }
                    ?.let { step ->
                        (step downTo steps.givingWay(step))
                            .firstOrNull { fitsSideBySide(candidate, it, apart = true) } ?: step
                    }
            val minimumMultiple = steps.smallest.coerceIn(1, steps.largest.coerceAtLeast(1))
            var chosenDate: String? = null
            var row2Multiple: Int? = null
            for (candidate in dateCandidates) {
                val step = sideBySide(candidate, minimumMultiple) ?: continue
                chosenDate = candidate
                row2Multiple = step
                break
            }
            if (row2Multiple == null && input.dateFallbackTexts.isEmpty()) {
                for (candidate in dateCandidates) {
                    val step = sideBySide(candidate, 1) ?: continue
                    chosenDate = candidate
                    row2Multiple = step
                    break
                }
            }
            if (chosenDate != null && row2Multiple != null) {
                val dateBox = boxAt(chosenDate, row2Multiple)
                val placeBox = boxAt(input.placeTempText, row2Multiple)
                return RowSize(
                    tightHeight = max(dateBox.height, placeBox.height),
                    feasible = true,
                )
            }
            // The row can still use the same split fallback as the Standard plan.
            val parts = splitPlaceTemp(input.placeTempText)
            val fallbackSteps = WidgetTextSteps(1, reference = 1, matched = 1)
            val tempBox = parts.temperature?.let {
                measureBox(it, nativePx, 1, measureOutline, metrics)
            }
            val baseLeftShare = ((contentWidth - cellGap) * 55 / 100).coerceAtLeast(1)
            val baseRightShare = (contentWidth - cellGap - baseLeftShare).coerceAtLeast(1)
            val fallbackRight = maxOf(baseRightShare, tempBox?.width ?: 0)
                .coerceAtMost((contentWidth - cellGap).coerceAtLeast(1))
            val fallbackLeft = (contentWidth - cellGap - fallbackRight).coerceAtLeast(1)
            val fittedDate = fitText(
                dateCandidates.last(),
                steps = fallbackSteps,
                maxWidth = fallbackLeft,
                maxHeight = FIT_ROW_HEIGHT,
                nativePx = nativePx,
                outlineMode = measureOutline,
                metrics = metrics,
                minMultiple = if (input.dateFallbackTexts.isNotEmpty()) minimumMultiple else 1,
            )
            val oldFittedPlace = fitText(
                input.placeTempText,
                steps = fallbackSteps,
                maxWidth = fallbackRight,
                maxHeight = FIT_ROW_HEIGHT,
                nativePx = nativePx,
                outlineMode = measureOutline,
                metrics = metrics,
            )
            val temp = parts.temperature
            val fittedPlace = if (temp == null || oldFittedPlace == null ||
                (!oldFittedPlace.truncated && oldFittedPlace.text == input.placeTempText)
            ) {
                oldFittedPlace
            } else {
                var chosen: FittedText? = null
                for (maxChars in parts.place.length downTo 1) {
                    val shown = ellipsize(parts.place, maxChars)
                    if (shown.isEmpty()) continue
                    val box = measureBox("$shown $temp", nativePx, 1, measureOutline, metrics)
                    if (box.width <= fallbackRight) {
                        chosen = fitted("$shown $temp", nativePx, 1, box, truncated = shown != parts.place)
                        break
                    }
                }
                chosen ?: tempBox?.let { fitted(temp, nativePx, 1, it, truncated = true) }
            }
            val dateHeight = fittedDate?.height ?: 0
            val placeHeight = fittedPlace?.height ?: 0
            return RowSize(
                tightHeight = max(dateHeight, placeHeight),
                feasible = true,
            )
        }

        fun detailIconFor(target: Int, baseMultiple: Int, baseIcon: Int): Int {
            if (baseMultiple <= 0 || baseIcon <= 0) return minIconScale
            val raw = if (target == baseMultiple) {
                baseIcon
            } else {
                (baseIcon.toDouble() * target / baseMultiple).roundToInt().coerceAtLeast(1)
            }
            return raw.coerceIn(minIconScale, MAX_DETAIL_ICON_SCALE)
        }

        fun measureDetail(
            target: Int,
            iconScale: Int,
            preferred: Int,
        ): WidgetDetailRowPlanner.TargetMeasure? {
            val planner = WidgetDetailRowPlanner(
                row = RectI(contentLeft, 0, contentRight, 1),
                density = density,
                nativePx = nativePx,
                steps = stepsFor(preferred, target),
                preferredIconScale = iconScale,
                innerGap = innerGap,
                outlineMode = measureOutline,
                metrics = metrics,
                fixedMultiple = target,
                fixedIconScale = iconScale,
            )
            return planner.measureTarget(
                input.detailSlots,
                target,
                iconScale,
                centered = input.textSize == WidgetTextSize.LARGE,
            )
        }

        fun forecastIconFor(
            target: Int,
            baseMultiple: Int,
            baseIcon: Int,
        ): Int {
            if (baseIcon <= 0 || baseMultiple <= 0) return 0
            if (target == baseMultiple) return baseIcon
            val raw = if (target > baseMultiple) {
                kotlin.math.ceil(baseIcon.toDouble() * target / baseMultiple).toInt()
            } else {
                (baseIcon.toFloat() * target / baseMultiple).roundToInt()
            }
            return raw.coerceIn(1, MAX_FORECAST_ICON_SCALE)
        }

        fun measureForecast(
            target: Int,
            preferred: Int,
            iconScale: Int,
        ): RowSize {
            val columnCount = input.forecastColumns.size.coerceIn(1, WidgetForecast.COLUMNS)
            val columns = List(columnCount) { index ->
                input.forecastColumns.getOrNull(index)
                    ?: WidgetForecastColumnInput("--", "--", null)
            }
            val anyIcon = columns.any { it.iconKey != null }
            val steps = stepsFor(preferred, target)
            val cell = steps.iconCell(target)
            val deco = decoration(measureOutline, cell)
            val iconSize = if (anyIcon && iconScale > 0) FORECAST_ICON_SIZE * iconScale else 0
            val iconOuterHeight = if (iconSize > 0) iconSize + deco.top + deco.bottom else 0
            val lineGap = max(innerGap, cellPx(target))
            val px = nativePx * target
            var maxHeight = 0
            for (index in 0 until columnCount) {
                val left = contentLeft + contentWidth * index / columnCount
                val right = contentLeft + contentWidth * (index + 1) / columnCount
                val avail = right - left - cellGap
                if (avail <= 0) return RowSize(0, false)
                val labelBox = measureBox(columns[index].label, px, target, measureOutline, metrics)
                val tempBox = measureBox(columns[index].temperature, px, target, measureOutline, metrics)
                if (labelBox.width > avail || tempBox.width > avail) return RowSize(0, false)
                val total = if (iconSize > 0) {
                    labelBox.height + innerGap + iconOuterHeight + innerGap + tempBox.height
                } else {
                    labelBox.height + lineGap + tempBox.height
                }
                maxHeight = max(maxHeight, total)
            }
            return RowSize(tightHeight = maxHeight, feasible = true)
        }

        val baseClock = standard.clock.multiple
        val staleFreeClock = if (clockRow && !input.staleText.isNullOrEmpty()) {
            planLayout(
                input.copy(
                    textSize = WidgetTextSize.STANDARD,
                    outlineMode = OutlineMode.OUTLINE,
                    staleText = null,
                ),
                control = null,
            ).clock.multiple
        } else {
            baseClock
        }
        val baseDate = standard.date.multiple
        val baseDetailGeometry = standard.detailGeometryMultiple.takeIf { it > 0 }
            ?: standard.detailSlots.firstNotNullOfOrNull { it.text?.multiple }
            ?: prefsStandard.detail
        val baseDetailText = standard.detailSlots.firstNotNullOfOrNull { it.text?.multiple }
            ?: baseDetailGeometry
        val baseDetailIcon = standard.detailSlots.firstNotNullOfOrNull { it.icon?.scale }
            ?: minIconScale
        val baseDetailIconReference = standard.detailSlots.firstNotNullOfOrNull { it.icon?.decoration }
        val baseForecast = standard.forecastColumns.firstOrNull()?.label?.multiple
            ?: prefsStandard.forecast
        val baseForecastIcon = standard.forecastColumns.firstNotNullOfOrNull { it.icon?.scale } ?: 0

        if (input.textSize == WidgetTextSize.COMPACT) {
            val targets = LinkedHashMap<RowSlot, Int>()
            fun compactFloor(preferred: Int, steps: WidgetTextSteps): Int = when {
                capCells == WidgetTextSteps.REFERENCE_CAP_CELLS -> preferred
                capCells == 5 -> max(smallest, steps.matched)
                else -> smallest
            }
            fun keepLegibleCompact(proposed: Int, standardStep: Int): Int {
                var step = proposed.coerceAtMost(standardStep)
                while (
                    step < standardStep &&
                    capCells > 0 &&
                    capCells * step < WidgetLayoutPlanner.COMPACT_MIN_CAP_HEIGHT_DP * density
                ) {
                    step++
                }
                return step
            }
            val clockCeiling = min(staleFreeClock, baseClock)
            if (clockRow) {
                val steps = settingSteps(prefsCompact.clock)
                val proposed = max(
                    compactFloor(prefsCompact.clock, steps),
                    min(staleFreeClock - 1, steps.largest),
                ).coerceAtMost(staleFreeClock)
                targets[RowSlot.CLOCK] = keepLegibleCompact(proposed, clockCeiling)
            }
            if (dateRow) {
                val steps = settingSteps(prefsCompact.row2)
                val proposed = max(
                    compactFloor(prefsCompact.row2, steps),
                    min(baseDate - 1, steps.largest),
                ).coerceAtMost(baseDate)
                targets[RowSlot.DATE] = keepLegibleCompact(proposed, baseDate)
            }
            if (detailEnabled) {
                val upper = settingSteps(prefsCompact.detail).largest
                var proposed = max(smallest, min(baseDetailGeometry, upper))
                while (
                    capCells > 0 &&
                    capCells * proposed < WidgetLayoutPlanner.COMPACT_MIN_CAP_HEIGHT_DP * density
                ) {
                    proposed++
                }
                val standardBelowMin = capCells > 0 &&
                    capCells * baseDetailText < WidgetLayoutPlanner.COMPACT_MIN_CAP_HEIGHT_DP * density
                targets[RowSlot.DETAIL] = if (standardBelowMin || proposed >= baseDetailText) {
                    baseDetailGeometry
                } else {
                    proposed
                }
            }
            if (forecastRow) {
                val steps = settingSteps(prefsCompact.forecast)
                val proposed = max(
                    compactFloor(prefsCompact.forecast, steps),
                    min(baseForecast - 1, steps.largest),
                ).coerceAtMost(baseForecast)
                targets[RowSlot.FORECAST] = keepLegibleCompact(proposed, baseForecast)
            }
            val compactDetail = targets[RowSlot.DETAIL]
            val compactForecast = targets[RowSlot.FORECAST]
            if (
                compactDetail != null &&
                compactForecast != null &&
                baseForecast >= baseDetailText
            ) {
                val detailRequirement = if (compactDetail == baseDetailGeometry) baseDetailText else compactDetail
                if (compactForecast < detailRequirement) {
                    targets[RowSlot.FORECAST] = max(compactForecast, detailRequirement).coerceAtMost(baseForecast)
                }
            }
            val detailTarget = targets[RowSlot.DETAIL]
            val forecastTarget = targets[RowSlot.FORECAST]
            val control = PlanControl(
                targets = targets,
                detailIconScale = if (detailTarget != null) {
                    detailIconFor(detailTarget, baseDetailGeometry, baseDetailIcon)
                } else {
                    null
                },
                forecastIconScale = if (forecastTarget != null) {
                    forecastIconFor(forecastTarget, baseForecast, baseForecastIcon)
                } else {
                    null
                },
                detailIconReference = baseDetailIconReference,
            )
            return planWithRuleFallback(input, standard, control)
        }

        // Large: start at Standard, grow each row by whole steps while the tight blocks fit.
        val startClock = if (clockRow) staleFreeClock else 0
        val startDate = if (dateRow) baseDate else 0
        val startDetail = if (detailEnabled) baseDetailGeometry else 0
        val startForecast = if (forecastRow) baseForecast else 0
        val upperClock = if (clockRow) {
            max(startClock, settingSteps(prefsLarge.clock).largest)
        } else {
            startClock
        }
        val upperDate = if (dateRow) {
            max(startDate, settingSteps(prefsLarge.row2).largest)
        } else {
            startDate
        }
        val upperDetail = if (detailEnabled) {
            max(startDetail, settingSteps(prefsLarge.detail).largest)
        } else {
            startDetail
        }
        val upperForecast = if (forecastRow) {
            max(startForecast, settingSteps(prefsLarge.forecast).largest)
        } else {
            startForecast
        }

        val clockCandidates = (startClock..upperClock).associateWith { target ->
            val size = measureClock(target, prefsLarge.clock)
            RowCandidate(target, size.tightHeight, size.feasible)
        }
        val dateCandidates = (startDate..upperDate).associateWith { target ->
            val size = measureDate(target, prefsLarge.row2)
            RowCandidate(target, size.tightHeight, size.feasible)
        }
        val detailCandidates = (startDetail..upperDetail).associateWith { target ->
            val icon = detailIconFor(target, baseDetailGeometry, baseDetailIcon)
            val measure = measureDetail(target, icon, prefsLarge.detail)
            val feasible = measure != null &&
                measure.fitsWidth &&
                (target == startDetail || measure.fitsAllReferences)
            RowCandidate(target, measure?.height ?: 0, feasible)
        }
        val forecastCandidates = (startForecast..upperForecast).associateWith { target ->
            val icon = forecastIconFor(target, baseForecast, baseForecastIcon)
            val size = measureForecast(target, prefsLarge.forecast, icon)
            RowCandidate(target, size.tightHeight, size.feasible)
        }

        val starts = mapOf(
            RowSlot.CLOCK to startClock,
            RowSlot.DATE to startDate,
            RowSlot.DETAIL to startDetail,
            RowSlot.FORECAST to startForecast,
        )
        val candidateMaps = mapOf(
            RowSlot.CLOCK to clockCandidates,
            RowSlot.DATE to dateCandidates,
            RowSlot.DETAIL to detailCandidates,
            RowSlot.FORECAST to forecastCandidates,
        )
        val blockCount = enabledRows.size
        val gapCount = blockCount + 1
        val standardRows = buildList {
            if (clockRow) add(standard.row1)
            if (dateRow) add(standard.row2)
            if (detailEnabled) standard.detailRow?.let(::add)
            if (forecastRow) add(standard.forecastRow)
        }
        val standardMinGap = standardRows.zipWithNext { a, b -> b.top - a.bottom }
            .minOrNull() ?: 0
        val requiredLargeGap = if (standardRows.size >= 2 && standardMinGap > 0) {
            maxOf(1, (2 * standardMinGap + 2) / 3)
        } else {
            1
        }

        fun tightSumFor(combo: Map<RowSlot, Int>): Int =
            enabledRows.sumOf { slot ->
                val target = combo[slot] ?: starts.getValue(slot)
                candidateMaps.getValue(slot).getValue(target).tightHeight
            }
        fun gapOk(combo: Map<RowSlot, Int>): Boolean {
            val free = height - tightSumFor(combo)
            if (free <= 0) return false
            return free / gapCount >= requiredLargeGap
        }
        fun grownRows(combo: Map<RowSlot, Int>): Int =
            enabledRows.count { (combo[it] ?: 0) > (starts.getValue(it) ?: 0) }
        fun oldScore(combo: Map<RowSlot, Int>): List<Int> = listOf(
            grownRows(combo),
            enabledRows.sumOf { (combo[it] ?: 0) - (starts.getValue(it) ?: 0) },
            combo[RowSlot.CLOCK] ?: 0,
            combo[RowSlot.DATE] ?: 0,
            combo[RowSlot.FORECAST] ?: 0,
            combo[RowSlot.DETAIL] ?: 0,
        )
        fun betterScore(a: List<Int>, b: List<Int>): Boolean {
            for (index in a.indices) {
                if (a[index] != b[index]) return a[index] > b[index]
            }
            return false
        }

        var bestTargets: LinkedHashMap<RowSlot, Int>? = null
        var bestScore: List<Int>? = null
        val gapCombos = ArrayList<LinkedHashMap<RowSlot, Int>>()
        val current = LinkedHashMap<RowSlot, Int>()

        fun search(index: Int, tightSum: Int) {
            if (index == enabledRows.size) {
                if (height - tightSum < gapCount) return
                val combo = LinkedHashMap(current)
                val score = oldScore(combo)
                if (bestScore == null || betterScore(score, bestScore!!)) {
                    bestScore = score
                    bestTargets = combo
                }
                if (gapOk(combo)) gapCombos.add(combo)
                return
            }
            val slot = enabledRows[index]
            val map = candidateMaps.getValue(slot)
            for ((target, candidate) in map) {
                if (!candidate.feasible) continue
                if (tightSum + candidate.tightHeight > height) continue
                current[slot] = target
                search(index + 1, tightSum + candidate.tightHeight)
            }
        }
        search(0, 0)

        val initial = bestTargets ?: LinkedHashMap(starts.filterKeys { it in enabledRows })
        val clockEnabled = clockRow
        val clockGrown: (Map<RowSlot, Int>) -> Boolean = { combo ->
            !clockEnabled || (combo[RowSlot.CLOCK] ?: 0) > startClock
        }
        val withAnotherGrown: (Map<RowSlot, Int>) -> Boolean = { combo ->
            val dependencies = if (clockEnabled) grownRows(combo) >= 2 else grownRows(combo) >= 1
            dependencies
        }
        val bothGrownCombos = gapCombos.filter { clockGrown(it) && withAnotherGrown(it) }
        val clockGrownCombos = gapCombos.filter { clockGrown(it) }
        val eligible = when {
            bothGrownCombos.isNotEmpty() -> bothGrownCombos
            clockGrownCombos.isNotEmpty() -> clockGrownCombos
            else -> gapCombos
        }
        fun within(combo: Map<RowSlot, Int>, limits: Map<RowSlot, Int>): Boolean =
            enabledRows.all { (combo[it] ?: 0) <= (limits[it] ?: 0) }

        val chosen: LinkedHashMap<RowSlot, Int> = if (gapOk(initial)) {
            initial
        } else if (eligible.isNotEmpty() && eligible.any { within(it, initial) }) {
            // Clock first, then date row, then forecast; detail is not reduced here.
            var working = LinkedHashMap(initial)
            while (!gapOk(working)) {
                var changed = false
                for (slot in listOf(RowSlot.CLOCK, RowSlot.DATE, RowSlot.FORECAST)) {
                    if (slot !in enabledRows) continue
                    val value = working.getValue(slot)
                    val lower = candidateMaps.getValue(slot).entries
                        .filter { it.value.feasible && it.key < value }
                        .maxByOrNull { it.key }?.key ?: continue
                    val candidate = LinkedHashMap(working)
                    candidate[slot] = lower
                    if (eligible.any { within(it, candidate) }) {
                        working = candidate
                        changed = true
                        break
                    }
                }
                if (!changed) break
            }
            if (gapOk(working)) {
                working
            } else {
                eligible.filter { within(it, working) }
                    .maxWithOrNull { a, b -> if (betterScore(oldScore(a), oldScore(b))) 1 else -1 }
                    ?: eligible.maxWithOrNull { a, b -> if (betterScore(oldScore(a), oldScore(b))) 1 else -1 }
                    ?: initial
            }
        } else if (eligible.isNotEmpty()) {
            eligible.maxWithOrNull { a, b -> if (betterScore(oldScore(a), oldScore(b))) 1 else -1 } ?: initial
        } else {
            initial
        }
        val detailTarget = chosen[RowSlot.DETAIL]
        val forecastTarget = chosen[RowSlot.FORECAST]
        val control = PlanControl(
            targets = chosen,
            detailIconScale = if (detailTarget != null) {
                detailIconFor(detailTarget, baseDetailGeometry, baseDetailIcon)
            } else {
                null
            },
            forecastIconScale = if (forecastTarget != null) {
                forecastIconFor(forecastTarget, baseForecast, baseForecastIcon)
            } else {
                null
            },
            detailIconReference = baseDetailIconReference,
        )
        return planWithRuleFallback(input, standard, control)
    }

    private fun planLayout(input: WidgetLayoutInput, control: PlanControl?): WidgetLayoutPlan {
        val width = input.widthPx.coerceAtLeast(1)
        val height = input.heightPx.coerceAtLeast(1)
        val density = if (input.density > 0f) input.density else 1f
        val nativePx = input.nativePx.coerceAtLeast(1)
        val preferences = preferences(input.textSize)
        val standardPreferences = preferences(WidgetTextSize.STANDARD)
        val outlineMode = input.outlineMode
        val metrics = input.metrics

        // Digit height of the active font in font cells.
        val capCells = metrics.ink("0", nativePx).let { it.ascent + it.descent }
        val minCap = (WidgetDetailRowPlanner.MIN_CAP_HEIGHT_DP * density).roundToInt().coerceAtLeast(1)

        /** Steps for a row in which Press Start 2P may be as large as [fits] allows. */
        fun steps(preferred: Int, fits: (Int) -> Boolean): WidgetTextSteps {
            val smallest = if (capCells > 0) (minCap + capCells - 1) / capCells else 1
            if (capCells <= 0 || capCells == WidgetTextSteps.REFERENCE_CAP_CELLS) {
                return WidgetTextSteps(preferred, reference = Int.MAX_VALUE, matched = preferred, smallest = smallest)
            }
            val reference = (preferred downTo 1).firstOrNull(fits) ?: 1
            val target = WidgetTextSteps.REFERENCE_CAP_CELLS * reference
            val nearest = (target.toFloat() / capCells).roundToInt()
            return WidgetTextSteps(
                preferred = preferred,
                reference = reference,
                matched = max(nearest, smallest),
                smallest = smallest,
                isMatched = true,
                isCoarse = capCells > WidgetTextSteps.REFERENCE_CAP_CELLS,
            )
        }

        fun referenceLine(multiple: Int): Int = decoration(outlineMode, cellPx(multiple)).let {
            it.top + WidgetTextSteps.REFERENCE_LINE_CELLS * multiple + it.bottom
        }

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
            val brandSteps = steps(preferences.row2) { referenceLine(it) <= contentHeight }
            val brandStaleSteps = steps(preferences.stale) { referenceLine(it) <= contentHeight }
            var stalePlacement: WidgetTextPlacement? = null
            val staleRaw = input.staleText.orEmpty()
            if (staleRaw.isNotEmpty()) {
                val fittedStale = fitText(
                    rawText = staleRaw,
                    steps = brandStaleSteps,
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
                steps = brandSteps,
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
                    detailGeometryMultiple = 0,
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
                detailGeometryMultiple = 0,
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
        val provisionalRowHeights = allocateRowHeights(
            rows = enabledRows,
            usableHeight = usableHeight,
            nativePx = nativePx,
            detailEnabled = detailRowEnabled,
        )
        val rowHeights = if (control == null) {
            provisionalRowHeights
        } else {
            enabledRows.associateWith { FIT_ROW_HEIGHT }
        }
        val rowRects = HashMap<RowSlot, RectI>()
        var nextTop = contentTop
        for (slot in enabledRows) {
            val height = rowHeights.getValue(slot)
            val top = if (control == null) nextTop else contentTop
            rowRects[slot] = RectI(contentLeft, top, contentRight, top + height)
            if (control == null) nextTop += height + rowGap
        }
        val row1Top = rowRects[RowSlot.CLOCK]?.top ?: 0
        val row1H = rowRects[RowSlot.CLOCK]?.height ?: 0
        val row2Top = rowRects[RowSlot.DATE]?.top ?: 0
        val row2H = rowRects[RowSlot.DATE]?.height ?: 0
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
            val clockStandard = control != null && RowSlot.CLOCK in control.standardRows
            val clockRowHeight = if (clockStandard) {
                provisionalRowHeights[RowSlot.CLOCK] ?: row1H
            } else {
                row1H
            }
            val clockPrefs = if (clockStandard) standardPreferences else preferences
            val clockTarget = if (clockStandard) null else control?.targets?.get(RowSlot.CLOCK)
            val clockSteps = steps(clockPrefs.clock) { referenceLine(it) <= clockRowHeight }
                .let { if (clockTarget != null) it.capped(clockTarget) else it }
            val staleSteps = steps(clockPrefs.stale) { referenceLine(it) <= clockRowHeight }
            val row1Cell = clockSteps.iconCell(clockSteps.largest)
            val row1Deco = decoration(outlineMode, row1Cell)
            val iconRowHeight = if (control == null || clockStandard) {
                clockRowHeight
            } else {
                provisionalRowHeights[RowSlot.CLOCK] ?: row1H
            }
            var currentIconScale = minOf(
                MAX_CURRENT_ICON_SCALE,
                (contentWidth / 5 / CURRENT_ICON_SIZE),
            ).let { if (it < 1) 1 else it }
            while (
                currentIconScale > 1 &&
                CURRENT_ICON_SIZE * currentIconScale + row1Deco.top + row1Deco.bottom > iconRowHeight
            ) {
                currentIconScale--
            }
            val currentIconSize = CURRENT_ICON_SIZE * currentIconScale
            val iconOuterWidth = currentIconSize + row1Deco.left + row1Deco.right
            val iconOuterHeight = currentIconSize + row1Deco.top + row1Deco.bottom
            val iconOuterLeft = (contentRight - iconOuterWidth).coerceAtLeast(contentLeft)
            val iconOuterTop = row1Top + ((clockRowHeight - iconOuterHeight) / 2).coerceAtLeast(0)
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
                staleMarkerMaxWidth(
                    staleRaw,
                    row1AvailableWidth,
                    nativePx,
                    outlineMode,
                    metrics,
                    narrow = control != null && !clockStandard,
                )
            }
            if (staleRaw.isNotEmpty()) {
                val fittedStale = fitText(
                    rawText = staleRaw,
                    steps = staleSteps,
                    maxWidth = staleMaxWidth,
                    maxHeight = clockRowHeight,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                )
                if (fittedStale != null) {
                    val staleX = leftOfIcon - fittedStale.width
                    stalePlacement = placeFitted(fittedStale, staleX, row1Top, clockRowHeight)
                }
            }
            val clockMaxWidth = if (stalePlacement != null) {
                (stalePlacement.bounds.left - cellGap - contentLeft).coerceAtLeast(1)
            } else {
                row1AvailableWidth
            }
            val clockMinMultiple = if (clockTarget != null && !input.staleText.isNullOrEmpty()) {
                (clockTarget - 1).coerceAtLeast(1)
            } else {
                clockTarget ?: 1
            }
            val fittedClock = fitText(
                rawText = input.clockText,
                steps = clockSteps,
                maxWidth = clockMaxWidth,
                maxHeight = clockRowHeight,
                nativePx = nativePx,
                outlineMode = outlineMode,
                metrics = metrics,
                minMultiple = clockMinMultiple,
            ) ?: emptyFitted(nativePx)
            clockPlacement = placeFitted(fittedClock, contentLeft, row1Top, clockRowHeight)
            val actualCell = clockSteps.iconCell(clockPlacement.multiple)
            if (actualCell != row1Cell) {
                val actualDeco = decoration(outlineMode, actualCell)
                val actualOuterWidth = currentIconSize + actualDeco.left + actualDeco.right
                val actualOuterHeight = currentIconSize + actualDeco.top + actualDeco.bottom
                val actualOuterLeft = (contentRight - actualOuterWidth).coerceAtLeast(contentLeft)
                val actualOuterTop = row1Top + ((clockRowHeight - actualOuterHeight) / 2).coerceAtLeast(0)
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
            val dateStandard = control != null && RowSlot.DATE in control.standardRows
            val dateRowHeight = if (dateStandard) {
                provisionalRowHeights[RowSlot.DATE] ?: row2H
            } else {
                row2H
            }
            val datePrefs = if (dateStandard) standardPreferences else preferences
            val dateTarget = if (dateStandard) null else control?.targets?.get(RowSlot.DATE)
            val row2Steps = steps(datePrefs.row2) { referenceLine(it) <= dateRowHeight }
                .let { if (dateTarget != null) it.capped(dateTarget) else it }
            val dateCandidates = (listOf(input.dateText) + input.dateFallbackTexts).distinct()

            /** Whether date and place fit next to each other, [apart] or with the smallest gap. */
            fun fitsSideBySide(dateText: String, multiple: Int, apart: Boolean): Boolean {
                val px = nativePx * multiple
                val dateBox = measureBox(dateText, px, multiple, outlineMode, metrics)
                val placeBox = measureBox(input.placeTempText, px, multiple, outlineMode, metrics)
                val height = row2Steps.height(
                    multiple,
                    letters = max(dateBox.height, placeBox.height),
                    line = max(dateBox.lineHeight, placeBox.lineHeight),
                )
                val gap = contentWidth - dateBox.width - placeBox.width
                if (gap < cellGap || height > dateRowHeight) return false
                val deco = decoration(outlineMode, cellPx(multiple))
                val visibleGap = gap + deco.right + deco.left + metrics.blankEnd(dateText, px)
                return !apart || visibleGap >= ROW2_GAP_CHARS * metrics.measure("0", px).right
            }
            fun sideBySide(candidate: String, lowest: Int): Int? =
                (row2Steps.largest downTo lowest)
                    .firstOrNull { fitsSideBySide(candidate, it, apart = false) }
                    ?.let { step ->
                        (step downTo row2Steps.givingWay(step))
                            .firstOrNull { fitsSideBySide(candidate, it, apart = true) } ?: step
                    }
            // Shrink the text down to the existing minimum, but shorten the date step
            // by step before going below it.
            val minimumMultiple = row2Steps.smallest.coerceIn(1, row2Steps.largest.coerceAtLeast(1))
            var chosenDate: String? = null
            var row2Multiple: Int? = null
            for (candidate in dateCandidates) {
                val step = sideBySide(candidate, minimumMultiple) ?: continue
                chosenDate = candidate
                row2Multiple = step
                break
            }
            if (row2Multiple == null && input.dateFallbackTexts.isEmpty()) {
                // Existing formats keep the old fallback below the minimum.
                for (candidate in dateCandidates) {
                    val step = sideBySide(candidate, 1) ?: continue
                    chosenDate = candidate
                    row2Multiple = step
                    break
                }
            }
            if (row2Multiple != null && chosenDate != null) {
                val px = nativePx * row2Multiple
                fun whole(text: String) =
                    fitted(text, px, row2Multiple, measureBox(text, px, row2Multiple, outlineMode, metrics), false)
                val fittedPlace = whole(input.placeTempText)
                datePlacement = placeFitted(whole(chosenDate), contentLeft, row2Top, dateRowHeight)
                placePlacement = placeFitted(fittedPlace, contentRight - fittedPlace.width, row2Top, dateRowHeight)
            }
            if (datePlacement == null || placePlacement == null) {
                val parts = splitPlaceTemp(input.placeTempText)
                val fallbackSteps = WidgetTextSteps(1, reference = 1, matched = 1)
                val tempBoxNative = parts.temperature?.let {
                    measureBox(it, nativePx, 1, outlineMode, metrics)
                }
                val baseLeftShare = ((contentWidth - cellGap) * 55 / 100).coerceAtLeast(1)
                val baseRightShare = (contentWidth - cellGap - baseLeftShare).coerceAtLeast(1)
                val rightShare = maxOf(baseRightShare, tempBoxNative?.width ?: 0)
                    .coerceAtMost((contentWidth - cellGap).coerceAtLeast(1))
                val leftShare = (contentWidth - cellGap - rightShare).coerceAtLeast(1)
                val fittedDate = fitText(
                    dateCandidates.last(),
                    steps = WidgetTextSteps(1, reference = 1, matched = 1),
                    maxWidth = leftShare,
                    maxHeight = dateRowHeight,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                    minMultiple = if (input.dateFallbackTexts.isNotEmpty()) minimumMultiple else 1,
                ) ?: emptyFitted(nativePx)
                val oldFittedPlace = fitText(
                    input.placeTempText,
                    steps = fallbackSteps,
                    maxWidth = rightShare,
                    maxHeight = dateRowHeight,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                )
                val temp = parts.temperature
                val fittedPlace = if (temp == null || oldFittedPlace == null ||
                    (!oldFittedPlace.truncated && oldFittedPlace.text == input.placeTempText)
                ) {
                    oldFittedPlace ?: emptyFitted(nativePx)
                } else {
                    var chosen: FittedText? = null
                    for (maxChars in parts.place.length downTo 1) {
                        val shown = ellipsize(parts.place, maxChars)
                        if (shown.isEmpty()) continue
                        val combined = "$shown $temp"
                        val box = measureBox(combined, nativePx, 1, outlineMode, metrics)
                        if (box.width <= rightShare && box.height <= dateRowHeight) {
                            chosen = fitted(combined, nativePx, 1, box, truncated = shown != parts.place)
                            break
                        }
                    }
                    if (chosen == null) {
                        val box = tempBoxNative ?: measureBox(temp, nativePx, 1, outlineMode, metrics)
                        chosen = fitted(temp, nativePx, 1, box, truncated = true)
                    }
                    chosen
                }
                datePlacement = placeFitted(fittedDate, contentLeft, row2Top, dateRowHeight)
                placePlacement = placeFitted(
                    fittedPlace,
                    contentRight - fittedPlace.width,
                    row2Top,
                    dateRowHeight,
                )
            }
        }
        val date = datePlacement ?: emptyPlacement(nativePx)
        val placeTemp = placePlacement ?: emptyPlacement(nativePx)

        val detailPlan = detailRow?.let { row ->
            val detailStandard = control != null && RowSlot.DETAIL in control.standardRows
            val detailPlanRow = if (detailStandard) {
                RectI(
                    contentLeft,
                    row.top,
                    contentRight,
                    row.top + (provisionalRowHeights[RowSlot.DETAIL] ?: row.height),
                )
            } else {
                row
            }
            val detailPrefs = if (detailStandard) standardPreferences else preferences
            val detailTarget = if (detailStandard) null else control?.targets?.get(RowSlot.DETAIL)
            val detailSteps = steps(detailPrefs.detail) { referenceLine(it) <= detailPlanRow.height }
                .let { if (detailTarget != null) it.capped(detailTarget) else it }
                .let {
                    if (!detailStandard && control?.detailIconReference != null) {
                        it.withIconReference(control.detailIconReference)
                    } else {
                        it
                    }
                }
            WidgetDetailRowPlanner(
                row = detailPlanRow,
                density = density,
                nativePx = nativePx,
                steps = detailSteps,
                preferredIconScale = if (detailStandard) {
                    MAX_DETAIL_ICON_SCALE
                } else if (control != null) {
                    control.detailIconScale ?: MAX_DETAIL_ICON_SCALE
                } else {
                    when (input.textSize) {
                        WidgetTextSize.COMPACT -> 2
                        WidgetTextSize.STANDARD, WidgetTextSize.LARGE -> MAX_DETAIL_ICON_SCALE
                    }
                },
                innerGap = innerGap,
                outlineMode = outlineMode,
                metrics = metrics,
                fixedMultiple = detailTarget,
                fixedIconScale = if (!detailStandard && control != null) control.detailIconScale else null,
                centerVertically = !detailStandard && control != null && input.textSize == WidgetTextSize.LARGE,
                preferValueCount = control != null && !detailStandard,
            ).plan(input.detailSlots)
        }
        val detailSlots = detailPlan?.slots.orEmpty()

        // Forecast row: equal columns with label, integer-scaled icon and high/low.
        val columnCount = if (forecastRowEnabled) {
            input.forecastColumns.size.coerceIn(1, WidgetForecast.COLUMNS)
        } else {
            0
        }
        val forecastColumns = ArrayList<WidgetForecastColumnPlacement>(columnCount)
        if (columnCount > 0) {
            val forecastStandard = control != null && RowSlot.FORECAST in control.standardRows
            val forecastRowHeight = if (forecastStandard) {
                provisionalRowHeights[RowSlot.FORECAST] ?: forecastH
            } else {
                forecastH
            }
            val forecastPrefs = if (forecastStandard) standardPreferences else preferences
            val columns = List(columnCount) { index ->
                input.forecastColumns.getOrNull(index)
                    ?: WidgetForecastColumnInput("--", "--", null)
            }
            val columnBounds = List(columnCount) { index ->
                val left = contentLeft + contentWidth * index / columnCount
                val right = contentLeft + contentWidth * (index + 1) / columnCount
                RectI(left, forecastTop, right, forecastTop + forecastRowHeight)
            }
            val anyIcon = columns.any { it.iconKey != null }
            val forecastTarget = if (forecastStandard) null else control?.targets?.get(RowSlot.FORECAST)
            val forecastSteps = steps(forecastPrefs.forecast) { multiple ->
                val icon = decoration(outlineMode, cellPx(multiple)).let { it.top + FORECAST_ICON_SIZE + it.bottom }
                referenceLine(multiple) * 2 + innerGap * 2 + icon <= forecastRowHeight
            }.let { if (forecastTarget != null) it.capped(forecastTarget) else it }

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
                    val lineHeight = forecastSteps.height(
                        multiple,
                        letters = max(labelBox.height, tempBox.height),
                        line = max(labelBox.lineHeight, tempBox.lineHeight),
                    )
                    maxLineHeight = max(maxLineHeight, lineHeight)
                }
                val iconSize = if (anyIcon && includeIcon) FORECAST_ICON_SIZE else 0
                val cell = cellPx(multiple)
                val deco = decoration(outlineMode, forecastSteps.iconCell(multiple))
                val iconOuterHeight = if (iconSize > 0) iconSize + deco.top + deco.bottom else 0
                val lineGap = max(innerGap, cell)
                val totalHeight = if (iconOuterHeight > 0) {
                    maxLineHeight * 2 + innerGap * 2 + iconOuterHeight
                } else {
                    maxLineHeight * 2 + lineGap
                }
                return totalHeight <= forecastRowHeight
            }

            val minColumnContentWidth = columnBounds.minOfOrNull { it.width - cellGap }?.coerceAtLeast(1) ?: 1

            /** The largest icon that fits between two lines of this step. */
            fun iconScaleFor(multiple: Int): Int {
                val px = nativePx * multiple
                val maxLineHeight = columns.maxOf { column ->
                    max(
                        measureBox(column.label, px, multiple, outlineMode, metrics).height,
                        measureBox(column.temperature, px, multiple, outlineMode, metrics).height,
                    )
                }
                val deco = decoration(outlineMode, forecastSteps.iconCell(multiple))
                val availableForIcon = forecastRowHeight - maxLineHeight * 2 - innerGap * 2 - deco.top - deco.bottom
                return minOf(
                    MAX_FORECAST_ICON_SCALE,
                    availableForIcon / FORECAST_ICON_SIZE,
                    (minColumnContentWidth - deco.left - deco.right).coerceAtLeast(1) / FORECAST_ICON_SIZE,
                )
            }

            var forecastMultiple = 1
            var forecastIncludeIcon = false
            var forecastFound = false
            if (forecastTarget != null && control != null) {
                forecastMultiple = forecastTarget
                forecastIncludeIcon = anyIcon && (control.forecastIconScale ?: 0) > 0
                forecastFound = true
            }
            if (!forecastFound && anyIcon) {
                val largest = (forecastSteps.largest downTo 1).firstOrNull { forecastFits(it, includeIcon = true) }
                if (largest != null) {
                    // Text that was enlarged to match gives way before the icon shrinks to its smallest size.
                    val withLargerIcon = if (forecastSteps.isMatched) {
                        (largest downTo forecastSteps.givingWayToIcon())
                            .firstOrNull { it <= forecastSteps.matched && iconScaleFor(it) >= 2 }
                    } else {
                        null
                    }
                    forecastMultiple = if (largest > forecastSteps.matched) largest else withLargerIcon ?: largest
                    forecastIncludeIcon = true
                    forecastFound = true
                }
            }
            if (!forecastFound) {
                for (multiple in forecastSteps.largest downTo 1) {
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
            val forecastCell = forecastSteps.iconCell(forecastMultiple)
            val forecastDeco = decoration(outlineMode, forecastCell)
            val forecastDecoWidth = forecastDeco.left + forecastDeco.right
            val forecastDecoHeight = forecastDeco.top + forecastDeco.bottom
            val forecastIconScale = if (anyIcon && forecastIncludeIcon) {
                if (forecastTarget != null && control != null) {
                    (control.forecastIconScale ?: 0).coerceAtLeast(0)
                } else {
                    iconScaleFor(forecastMultiple).coerceAtLeast(0)
                }
            } else {
                0
            }
            val forecastIconSize = FORECAST_ICON_SIZE * forecastIconScale
            for (index in 0 until columnCount) {
                val bounds = columnBounds[index]
                val column = columns[index]
                val availWidth = (bounds.width - cellGap).coerceAtLeast(1)
                var fittedLabel = fitText(
                    rawText = column.label,
                    steps = WidgetTextSteps(forecastMultiple, forecastMultiple, forecastMultiple),
                    maxWidth = availWidth,
                    maxHeight = forecastRowHeight,
                    nativePx = nativePx,
                    outlineMode = outlineMode,
                    metrics = metrics,
                ) ?: emptyFitted(nativePx)
                var fittedTemp = fitText(
                    rawText = column.temperature,
                    steps = WidgetTextSteps(forecastMultiple, forecastMultiple, forecastMultiple),
                    maxWidth = availWidth,
                    maxHeight = forecastRowHeight,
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
                if (totalHeight > forecastRowHeight) {
                    columnIconSize = 0
                    totalHeight = fittedLabel.height + lineGap + fittedTemp.height
                }
                if (totalHeight > forecastRowHeight) {
                    fittedLabel = emptyFitted(nativePx)
                    fittedTemp = emptyFitted(nativePx)
                    columnIconSize = 0
                    totalHeight = 0
                }
                val forecastStartY = forecastTop + ((forecastRowHeight - totalHeight) / 2).coerceAtLeast(0)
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
                RowSlot.DETAIL -> listOfNotNull(detailPlan?.block)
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
            detailVisibleSlots = finalDetailSlots.size,
            forecastColumns = finalForecastColumns,
            textSize = input.textSize,
            nativePx = nativePx,
            clockRowVisible = clockRow,
            dateRowVisible = dateRow,
            forecastRowVisible = forecastRowEnabled,
            detailGeometryMultiple = detailPlan?.geometryMultiple ?: 0,
        )
    }
}
