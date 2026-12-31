// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontEntry
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.Staleness
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.Executors

data class WidgetPreviewResult(
    val bitmap: Bitmap,
    val contentDescription: String,
    val usedExample: Boolean,
    val durationMs: Long,
    /** True when Large draws the same text steps as Standard in this widget size. */
    val largeMatchesStandard: Boolean = false,
)

/** Draws the real widget renderer over a simple day or night sky gradient. */
object WidgetPreviewRenderer {
    const val WIDTH_UNITS = 864
    const val HEIGHT_UNITS = 420

    /** Fixed Mon 2026-12-21 21:02 in Europe/Berlin for the example weather. */
    val EXAMPLE_NOW_MILLIS: Long =
        OffsetDateTime.parse("2026-12-21T21:02:00+01:00").toInstant().toEpochMilli()
    val EXAMPLE_ZONE: ZoneId = ZoneId.of("Europe/Berlin")

    val exampleSnapshot: WeatherSnapshot = WeatherSnapshot(
        place = Place("Berlin", 52.52, 13.41, "State of Berlin", "Germany"),
        current = Current(
            tempC = 8.0,
            condition = Condition.CLOUDY,
            isDay = false,
            feelsLikeC = 6.0,
            humidity = 72.0,
            windSpeedKmh = 18.0,
            windDirDeg = 225.0,
            pressureHpa = 1013.0,
            uv = 2.0,
        ),
        daily = listOf(
            Daily("2026-12-21", 9.0, 2.0, Condition.RAIN),
            Daily("2026-12-22", 7.0, 1.0, Condition.RAIN),
            Daily("2026-12-23", 4.0, -2.0, Condition.SNOW),
            Daily("2026-12-24", 6.0, 0.0, Condition.FOG),
            Daily("2026-12-25", 8.0, 3.0, Condition.CLOUDY),
            Daily("2026-12-26", 10.0, 5.0, Condition.CLEAR),
            Daily("2026-12-27", 5.0, 0.0, Condition.WIND),
        ),
        updatedAt = EXAMPLE_NOW_MILLIS,
        source = WeatherSource.OPEN_METEO,
        precip = PrecipWindow(
            probMax = 60,
            startsAt = "2026-12-21T23:00:00+01:00",
            endsAt = "2026-12-22T01:00:00+01:00",
            ongoing = false,
            runProbMax = 60,
        ),
    )

    private const val NIGHT_TOP = 0xFF071228.toInt()
    private const val NIGHT_BOTTOM = 0xFF1B3658.toInt()
    private const val LIGHT_TOP = 0xFFCBE4FA.toInt()
    private const val LIGHT_BOTTOM = 0xFFF5F4E8.toInt()

    private fun sameTextSteps(a: WidgetLayoutPlan, b: WidgetLayoutPlan): Boolean {
        fun detail(p: WidgetLayoutPlan) = p.detailSlots.firstNotNullOfOrNull { it.text?.multiple } ?: 0
        val forecastA = a.forecastColumns.firstOrNull()?.label?.multiple ?: 0
        val forecastB = b.forecastColumns.firstOrNull()?.label?.multiple ?: 0
        return a.clock.multiple == b.clock.multiple &&
            a.date.multiple == b.date.multiple &&
            a.placeTemp.multiple == b.placeTemp.multiple &&
            detail(a) == detail(b) &&
            forecastA == forecastB
    }

    /** Whether Large draws the same text steps as Standard for one widget size. */
    internal fun largeMatchesStandard(
        context: Context,
        snapshot: WeatherSnapshot?,
        display: WidgetDisplaySettings,
        font: FontEntry,
        temperatureUnit: TemperatureUnit,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        locale: Locale,
        is24Hour: Boolean,
        nowMillis: Long,
    ): Boolean {
        if (display.textSize != WidgetTextSize.LARGE) return false
        val usedExample = snapshot == null
        val renderSnapshot = snapshot ?: exampleSnapshot
        val effectiveNow = if (usedExample) EXAMPLE_NOW_MILLIS else nowMillis
        val zoneId = if (usedExample) EXAMPLE_ZONE else ZoneId.systemDefault()
        val state = WidgetRenderState(
            snapshot = renderSnapshot,
            nowMillis = effectiveNow,
            temperatureUnit = temperatureUnit,
            display = display,
            font = font,
            strings = WidgetStringsFactory.fromContext(context),
            locale = locale,
            zoneId = zoneId,
            is24Hour = is24Hour,
            stale = snapshot != null && Staleness.isStale(renderSnapshot, effectiveNow),
            tapTarget = WeatherTapPolicy.target(context, renderSnapshot),
        )
        val standardPlan = WidgetBitmapRenderer.plan(
            context = context,
            state = state.copy(display = display.copy(textSize = WidgetTextSize.STANDARD)),
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
        )
        val largePlan = WidgetBitmapRenderer.plan(
            context = context,
            state = state,
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
        )
        return sameTextSteps(largePlan, standardPlan)
    }

    fun heightForWidth(widthPx: Int): Int {
        if (widthPx <= 0) return 1
        return ((widthPx.toLong() * HEIGHT_UNITS) / WIDTH_UNITS).toInt().coerceAtLeast(1)
    }

    fun hasDarkText(display: WidgetDisplaySettings): Boolean =
        WidgetColor.contrastColor(WidgetColor.opaque(display.textColor)) == WidgetColor.WHITE

    fun render(
        context: Context,
        snapshot: WeatherSnapshot?,
        display: WidgetDisplaySettings,
        font: FontEntry,
        temperatureUnit: TemperatureUnit,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        locale: Locale,
        is24Hour: Boolean,
        nowMillis: Long,
    ): WidgetPreviewResult {
        val start = System.nanoTime()
        val usedExample = snapshot == null
        val renderSnapshot = snapshot ?: exampleSnapshot
        val effectiveNow = if (usedExample) EXAMPLE_NOW_MILLIS else nowMillis
        val zoneId = if (usedExample) EXAMPLE_ZONE else ZoneId.systemDefault()
        val state = WidgetRenderState(
            snapshot = renderSnapshot,
            nowMillis = effectiveNow,
            temperatureUnit = temperatureUnit,
            display = display,
            font = font,
            strings = WidgetStringsFactory.fromContext(context),
            locale = locale,
            zoneId = zoneId,
            is24Hour = is24Hour,
            stale = snapshot != null && Staleness.isStale(renderSnapshot, effectiveNow),
            tapTarget = WeatherTapPolicy.target(context, renderSnapshot),
        )
        val result = WidgetBitmapRenderer.render(
            context = context,
            state = state,
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
        )
        val largeMatchesStandard = if (display.textSize == WidgetTextSize.LARGE) {
            val standardPlan = WidgetBitmapRenderer.plan(
                context = context,
                state = state.copy(display = display.copy(textSize = WidgetTextSize.STANDARD)),
                widthPx = widthPx,
                heightPx = heightPx,
                density = density,
            )
            sameTextSteps(result.plan, standardPlan)
        } else {
            false
        }
        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        val darkText = hasDarkText(display)
        val backgroundPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            shader = LinearGradient(
                0f,
                0f,
                0f,
                heightPx.toFloat(),
                if (darkText) LIGHT_TOP else NIGHT_TOP,
                if (darkText) LIGHT_BOTTOM else NIGHT_BOTTOM,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, widthPx.toFloat(), heightPx.toFloat(), backgroundPaint)
        val bitmapPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
        }
        canvas.drawBitmap(result.bitmap, 0f, 0f, bitmapPaint)
        val durationMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(0L)
        return WidgetPreviewResult(
            bitmap = composed,
            contentDescription = result.contentDescription,
            usedExample = usedExample,
            durationMs = durationMs,
            largeMatchesStandard = largeMatchesStandard,
        )
    }
}

/**
 * Displays a preview bitmap one-to-one with hard pixels. It is deliberately
 * not clickable and exposes the widget's own accessibility description.
 */
class WidgetPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var previewBitmap: Bitmap? = null
    private var aspectWidth = WidgetPreviewRenderer.WIDTH_UNITS
    private var aspectHeight = WidgetPreviewRenderer.HEIGHT_UNITS

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable = false
        isFocusable = false
        isLongClickable = false
        setWillNotDraw(false)
    }

    internal fun previewBitmapForTest(): Bitmap? = previewBitmap

    fun setPreview(result: WidgetPreviewResult) {
        previewBitmap = result.bitmap
        aspectWidth = result.bitmap.width.coerceAtLeast(1)
        aspectHeight = result.bitmap.height.coerceAtLeast(1)
        contentDescription = result.contentDescription
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = when (MeasureSpec.getMode(widthMeasureSpec)) {
            MeasureSpec.EXACTLY, MeasureSpec.AT_MOST -> MeasureSpec.getSize(widthMeasureSpec)
            else -> resources.displayMetrics.widthPixels
        }.coerceAtLeast(1)
        val height = ((width.toLong() * aspectHeight) / aspectWidth).toInt().coerceAtLeast(1)
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = previewBitmap ?: return
        val paint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
        }
        val left = ((width - bitmap.width) / 2).toFloat()
        val top = ((height - bitmap.height) / 2).toFloat()
        canvas.drawBitmap(bitmap, left, top, paint)
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.ImageView"
}

/** Renders previews off the main thread and publishes the newest result only. */
class WidgetPreviewController(
    private val context: Context,
    private val view: WidgetPreviewView,
    private val caption: TextView,
    private val settingsProvider: () -> PreviewSettings,
    private val snapshotProvider: () -> WeatherSnapshot?,
) {
    data class PreviewSettings(
        val display: WidgetDisplaySettings,
        val font: FontEntry,
        val temperatureUnit: TemperatureUnit,
        val locale: Locale,
        val is24Hour: Boolean,
    )

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "widget-preview").apply { isDaemon = true }
    }
    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0
    private var layoutWidth = 0

    internal var nowMillisProvider: () -> Long = { System.currentTimeMillis() }

    var lastDurationMs: Long? = null
        private set
    var lastUsedExample: Boolean? = null
        private set
    internal var completedVersion: Int = 0
        private set
    var onRendered: ((WidgetPreviewResult) -> Unit)? = null

    init {
        view.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val width = right - left
            if (width > 0 && width != layoutWidth) {
                layoutWidth = width
                render()
            } else if (width == oldRight - oldLeft && bottom - top != oldBottom - oldTop) {
                // Height changed because the new bitmap has a different aspect.
                render()
            }
        }
    }

    fun render() {
        val width = view.width.takeIf { it > 0 } ?: return
        val height = WidgetPreviewRenderer.heightForWidth(width)
        layoutWidth = width
        val currentGeneration = ++generation
        val previewSettings = settingsProvider()
        val density = context.resources.displayMetrics.density
        val nowMillis = nowMillisProvider()
        // Show the loading line only for the first picture. A return to the
        // screen redraws in place; toggling the caption would change the
        // preview host height and move the settings scroll position.
        if (lastUsedExample == null) {
            caption.visibility = android.view.View.VISIBLE
            caption.text = context.getString(R.string.preview_loading)
        }
        executor.execute {
            val result = WidgetPreviewRenderer.render(
                context = context,
                snapshot = snapshotProvider(),
                display = previewSettings.display,
                font = previewSettings.font,
                temperatureUnit = previewSettings.temperatureUnit,
                widthPx = width,
                heightPx = height,
                density = density,
                locale = previewSettings.locale,
                is24Hour = previewSettings.is24Hour,
                nowMillis = nowMillis,
            )
            handler.post {
                if (currentGeneration != generation) return@post
                view.setPreview(result)
                lastDurationMs = result.durationMs
                lastUsedExample = result.usedExample
                completedVersion++
                if (result.usedExample) {
                    caption.visibility = android.view.View.VISIBLE
                    caption.text = context.getString(R.string.preview_example_caption)
                } else {
                    caption.visibility = android.view.View.GONE
                    caption.text = ""
                }
                onRendered?.invoke(result)
            }
        }
    }

    fun shutdown() {
        generation++
        executor.shutdownNow()
        handler.removeCallbacksAndMessages(null)
    }
}
