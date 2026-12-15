// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import java.time.ZoneId
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/** Read-only inputs for one weather bitmap render. */
data class WeatherRenderState(
    val snapshot: WeatherSnapshot?,
    val stale: Boolean,
    val temperatureUnit: TemperatureUnit,
    val opacityPercent: Int = 100,
    val nowMillis: Long = System.currentTimeMillis(),
    val locale: Locale = Locale.getDefault(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
)

/**
 * Draws the weather part of the widget (current icon, place/temperature,
 * five-day forecast, stale marker) into a low-resolution transparent bitmap
 * using the bundled pixel font and 16x16 icons, then upscales it by an
 * integer factor with nearest-neighbour sampling and antialiasing off.
 *
 * The clock and date are drawn separately by TextClock views behind
 * [WidgetClockBinder]; their overlay rows line up with the same 144x72 grid
 * constants used here (ROW1_HEIGHT / ROW2_HEIGHT / ROW3_TOP).
 */
object WeatherBitmapRenderer {

    const val NATIVE_WIDTH = WidgetSizing.BASE_WIDTH
    const val NATIVE_HEIGHT = WidgetSizing.BASE_HEIGHT

    const val ROW1_HEIGHT = 26
    const val ROW2_HEIGHT = 15
    const val ROW3_TOP = ROW1_HEIGHT + ROW2_HEIGHT // 41
    const val ROW3_HEIGHT = NATIVE_HEIGHT - ROW3_TOP // 31

    private const val ICON_SIZE = 16
    private const val ICON_MARGIN = 2
    private const val FORECAST_COLUMNS = 5
    private const val TEXT_COLOR = Color.WHITE
    private const val SHADOW_COLOR = 0xCC000000.toInt()
    private const val STALE_COLOR = 0xFFFFD166.toInt()

    private const val PLACE_TEXT_SIZE = 10f
    private const val PLACE_MIN_TEXT_SIZE = 6f
    private const val PLACE_BASELINE = 37f
    private const val PLACE_RIGHT = NATIVE_WIDTH - 2
    private const val PLACE_MAX_WIDTH = 62f

    private const val STALE_TEXT_SIZE = 6f
    private const val STALE_RIGHT = 123f
    private const val STALE_BASELINE = 19f

    private const val FORECAST_TEXT_SIZE = 8f
    private const val FORECAST_MIN_TEXT_SIZE = 5f
    private const val FORECAST_LABEL_BASELINE = 47f
    private const val FORECAST_ICON_Y = 49
    private const val FORECAST_TEMP_BASELINE = 71f

    /**
     * Draws the weather bitmap and returns the upscaled ARGB_8888 bitmap.
     * The returned bitmap has a fully transparent background.
     */
    fun render(context: Context, state: WeatherRenderState, scale: Int): Bitmap {
        val maxScale = WidgetSizing.maxScaleForMemory()
        val safeScale = scale.coerceIn(1, maxScale)
        val native = renderNative(context, state)
        val scaledWidth = NATIVE_WIDTH * safeScale
        val scaledHeight = NATIVE_HEIGHT * safeScale
        val output = Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.TRANSPARENT)
        val alpha = (state.opacityPercent.coerceIn(0, 100) * 255) / 100
        val paint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            isDither = false
            this.alpha = alpha
        }
        canvas.drawBitmap(
            native,
            null,
            Rect(0, 0, scaledWidth, scaledHeight),
            paint,
        )
        native.recycle()
        return output
    }

    /** The 144x72 native-resolution drawing before integer upscaling. */
    fun renderNative(context: Context, state: WeatherRenderState): Bitmap {
        val bitmap = Bitmap.createBitmap(NATIVE_WIDTH, NATIVE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val pixelFont = context.resources.getFont(R.font.press_start_2p)
        val textPaint = Paint().apply {
            isAntiAlias = false
            isDither = false
            isSubpixelText = false
            isLinearText = false
            typeface = pixelFont
            style = Paint.Style.FILL
            textAlign = Paint.Align.LEFT
        }
        val iconPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            isDither = false
        }

        val snapshot = state.snapshot
        if (snapshot == null) {
            drawNoData(context, canvas, textPaint, iconPaint)
            return bitmap
        }

        // Row 1 right: current condition icon (night variants only here).
        val currentIconId = WeatherIcons.current(
            snapshot.current.condition,
            snapshot.current.isDay,
        )
        drawIcon(
            context,
            canvas,
            iconPaint,
            currentIconId,
            NATIVE_WIDTH - ICON_SIZE - ICON_MARGIN,
            (ROW1_HEIGHT - ICON_SIZE) / 2,
        )

        // Small stale marker in the gap between the clock area and the icon.
        if (state.stale) {
            val marker = context.getString(R.string.widget_stale_marker)
            drawFittedText(
                canvas = canvas,
                paint = textPaint,
                text = marker,
                anchorX = STALE_RIGHT,
                baseline = STALE_BASELINE,
                initialSize = STALE_TEXT_SIZE,
                minSize = STALE_TEXT_SIZE,
                maxWidth = 26f,
                align = Align.RIGHT,
                color = STALE_COLOR,
            )
        }

        // Row 2 right: "<place> <temp>°".
        val placeLine = WeatherWidgetText.currentLine(
            snapshot,
            state.temperatureUnit,
            state.locale,
        )
        drawFittedText(
            canvas = canvas,
            paint = textPaint,
            text = placeLine,
            anchorX = PLACE_RIGHT.toFloat(),
            baseline = PLACE_BASELINE,
            initialSize = PLACE_TEXT_SIZE,
            minSize = PLACE_MIN_TEXT_SIZE,
            maxWidth = PLACE_MAX_WIDTH,
            align = Align.RIGHT,
            color = TEXT_COLOR,
        )

        // Row 3: five equal forecast columns using day icons only.
        val today = WeatherWidgetText.today(state.nowMillis, state.zoneId)
        val columnWidth = NATIVE_WIDTH.toFloat() / FORECAST_COLUMNS
        val maxTextWidth = floor(columnWidth).toInt() - 2f
        for (index in 0 until FORECAST_COLUMNS) {
            val columnLeft = index * columnWidth
            val centerX = columnLeft + columnWidth / 2f
            val daily = snapshot.daily.getOrNull(index)
            if (daily == null) {
                drawFittedText(
                    canvas = canvas,
                    paint = textPaint,
                    text = "—",
                    anchorX = centerX,
                    baseline = FORECAST_TEMP_BASELINE,
                    initialSize = FORECAST_TEXT_SIZE,
                    minSize = FORECAST_MIN_TEXT_SIZE,
                    maxWidth = maxTextWidth,
                    align = Align.CENTER,
                    color = TEXT_COLOR,
                )
                continue
            }
            val label = WeatherWidgetText.dayLabel(context, daily, today, state.locale)
            drawFittedText(
                canvas = canvas,
                paint = textPaint,
                text = label,
                anchorX = centerX,
                baseline = FORECAST_LABEL_BASELINE,
                initialSize = FORECAST_TEXT_SIZE,
                minSize = FORECAST_MIN_TEXT_SIZE,
                maxWidth = maxTextWidth,
                align = Align.CENTER,
                color = TEXT_COLOR,
            )
            val iconId = WeatherIcons.daily(daily.condition)
            val iconX = (centerX - ICON_SIZE / 2f).roundToInt()
            drawIcon(context, canvas, iconPaint, iconId, iconX, FORECAST_ICON_Y)
            val range = WeatherWidgetText.rangeLine(daily, state.temperatureUnit, state.locale)
            drawFittedText(
                canvas = canvas,
                paint = textPaint,
                text = range,
                anchorX = centerX,
                baseline = FORECAST_TEMP_BASELINE,
                initialSize = FORECAST_TEXT_SIZE,
                minSize = FORECAST_MIN_TEXT_SIZE,
                maxWidth = maxTextWidth,
                align = Align.CENTER,
                color = TEXT_COLOR,
            )
        }
        return bitmap
    }

    private fun drawNoData(
        context: Context,
        canvas: Canvas,
        textPaint: Paint,
        iconPaint: Paint,
    ) {
        drawIcon(
            context,
            canvas,
            iconPaint,
            WeatherIcons.current(org.upbox.weatherwidget.data.Condition.UNKNOWN, true),
            NATIVE_WIDTH - ICON_SIZE - ICON_MARGIN,
            (ROW1_HEIGHT - ICON_SIZE) / 2,
        )
        drawFittedText(
            canvas = canvas,
            paint = textPaint,
            text = context.getString(R.string.widget_no_data),
            anchorX = PLACE_RIGHT.toFloat(),
            baseline = PLACE_BASELINE,
            initialSize = PLACE_TEXT_SIZE,
            minSize = PLACE_MIN_TEXT_SIZE,
            maxWidth = PLACE_MAX_WIDTH,
            align = Align.RIGHT,
            color = TEXT_COLOR,
        )
        drawFittedText(
            canvas = canvas,
            paint = textPaint,
            text = context.getString(R.string.widget_no_weather_data),
            anchorX = NATIVE_WIDTH / 2f,
            baseline = ROW3_TOP + 18f,
            initialSize = FORECAST_TEXT_SIZE,
            minSize = FORECAST_MIN_TEXT_SIZE,
            maxWidth = NATIVE_WIDTH - 8f,
            align = Align.CENTER,
            color = TEXT_COLOR,
        )
    }

    private fun drawIcon(
        context: Context,
        canvas: Canvas,
        paint: Paint,
        iconRes: Int,
        x: Int,
        y: Int,
    ) {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val icon = BitmapFactory.decodeResource(context.resources, iconRes, options) ?: return
        canvas.drawBitmap(icon, x.toFloat(), y.toFloat(), paint)
        icon.recycle()
    }

    private enum class Align { LEFT, CENTER, RIGHT }

    private fun drawFittedText(
        canvas: Canvas,
        paint: Paint,
        text: String,
        anchorX: Float,
        baseline: Float,
        initialSize: Float,
        minSize: Float,
        maxWidth: Float,
        align: Align,
        color: Int,
    ) {
        if (text.isEmpty()) return
        paint.textSize = initialSize
        var size = initialSize
        while (size > minSize && paint.measureText(text) > maxWidth) {
            size -= 0.5f
            paint.textSize = size
        }
        var rendered = text
        if (paint.measureText(rendered) > maxWidth) {
            rendered = ellipsize(paint, rendered, maxWidth)
        }
        val width = paint.measureText(rendered)
        val x = when (align) {
            Align.LEFT -> anchorX
            Align.CENTER -> anchorX - width / 2f
            Align.RIGHT -> anchorX - width
        }
        val drawX = x.roundToInt().toFloat()
        val drawBaseline = baseline.roundToInt().toFloat()

        paint.color = SHADOW_COLOR
        canvas.drawText(rendered, drawX + 1f, drawBaseline + 1f, paint)
        paint.color = color
        canvas.drawText(rendered, drawX, drawBaseline, paint)
    }

    private fun ellipsize(paint: Paint, text: String, maxWidth: Float): String {
        val suffix = ".."
        if (paint.measureText(suffix) > maxWidth) return ""
        var end = text.length
        while (end > 1) {
            end -= 1
            val candidate = text.substring(0, end).trimEnd() + suffix
            if (paint.measureText(candidate) <= maxWidth) return candidate
        }
        return text.take(1)
    }
}
