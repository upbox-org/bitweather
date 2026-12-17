// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.format.DateFormat
import org.upbox.weatherwidget.data.FontEntry
import org.upbox.weatherwidget.data.IconPackFormat
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.Staleness
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** All inputs needed to draw one widget bitmap. */
data class WidgetRenderState(
    val snapshot: WeatherSnapshot?,
    val nowMillis: Long,
    val temperatureUnit: TemperatureUnit,
    val display: WidgetDisplaySettings,
    val font: FontEntry,
    val strings: WidgetStrings,
    val locale: Locale = Locale.getDefault(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
    val is24Hour: Boolean = true,
    val stale: Boolean = snapshot != null && Staleness.isStale(snapshot, nowMillis),
)

data class WidgetRenderResult(
    val bitmap: Bitmap,
    val plan: WidgetLayoutPlan,
    val clockText: String,
    val dateText: String,
    val placeTempText: String,
    val detailTexts: List<String>,
    val forecastLabels: List<String>,
    val contentDescription: String,
)

/** Resolves localized strings used inside the widget bitmap. */
object WidgetStringsFactory {
    fun fromContext(context: Context): WidgetStrings {
        val res = context.resources
        return WidgetStrings(
            today = context.getString(R.string.widget_today),
            stale = context.getString(R.string.widget_stale),
            noData = context.getString(R.string.widget_no_data),
            noWeatherData = context.getString(R.string.widget_no_weather_data),
            directions = listOf(
                res.getString(R.string.widget_dir_n),
                res.getString(R.string.widget_dir_ne),
                res.getString(R.string.widget_dir_e),
                res.getString(R.string.widget_dir_se),
                res.getString(R.string.widget_dir_s),
                res.getString(R.string.widget_dir_sw),
                res.getString(R.string.widget_dir_w),
                res.getString(R.string.widget_dir_nw),
            ),
            placeholder = WidgetLabels.PLACEHOLDER,
        )
    }
}

/** Draws the standalone widget into an exact-size, pixel-crisp ARGB_8888 bitmap. */
object WidgetBitmapRenderer {
    const val TEXT_COLOR = Color.WHITE
    const val STALE_COLOR = 0xFFFFD166.toInt()
    const val SHADOW_COLOR = 0xCC000000.toInt()

    private const val CURRENT_ICON_PLACEHOLDER = "weather/UNKNOWN_day.png"

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun render(
        context: Context,
        state: WidgetRenderState,
        widthPx: Int,
        heightPx: Int,
        density: Float,
    ): WidgetRenderResult {
        val safeWidth = widthPx.coerceAtLeast(1)
        val safeHeight = heightPx.coerceAtLeast(1)
        val nativePx = state.font.nativePx.coerceAtLeast(1)

        val now = Instant.ofEpochMilli(state.nowMillis).atZone(state.zoneId)
        val clockText = WidgetLabels.formatClock(
            hour = now.hour,
            minute = now.minute,
            locale = state.locale,
            is24Hour = state.is24Hour,
        )
        val datePattern = DateFormat.getBestDateTimePattern(
            state.locale,
            WidgetLabels.DATE_SKELETON,
        )
        val dateText = WidgetLabels.formatDate(
            nowMillis = state.nowMillis,
            locale = state.locale,
            bestPattern = datePattern,
            zoneId = state.zoneId,
        )
        val snapshot = state.snapshot
        val placeTempText = if (snapshot != null) {
            WidgetLabels.currentLine(
                placeName = PlaceDisplay.displayName(snapshot.place),
                tempC = snapshot.current.tempC,
                unit = state.temperatureUnit,
                locale = state.locale,
            )
        } else {
            state.strings.noData
        }

        val detailContents = WidgetDetail.contents(
            snapshot = snapshot,
            settings = state.display,
            temperatureUnit = state.temperatureUnit,
            directionLabels = state.strings.directions,
            is24Hour = state.is24Hour,
            locale = state.locale,
        )
        val detailInputs = detailContents.map { content ->
            WidgetDetailSlotInput(
                metric = content.metric,
                iconKey = content.iconName?.let(IconPackFormat::metricFile),
                text = content.text,
            )
        }

        val today = WidgetForecast.localDate(state.nowMillis, state.zoneId)
        val forecastSlots = WidgetForecast.slots(snapshot?.daily.orEmpty(), today)
        val forecastInputs = forecastSlots.map { slot ->
            if (slot == null) {
                WidgetForecastColumnInput(
                    label = state.strings.placeholder,
                    temperature = state.strings.placeholder,
                    iconKey = null,
                )
            } else {
                WidgetForecastColumnInput(
                    label = WidgetLabels.dayLabel(
                        date = slot.daily.date,
                        today = today,
                        locale = state.locale,
                        todayLabel = state.strings.today,
                    ),
                    temperature = WidgetLabels.tempRange(
                        maxC = slot.daily.maxC,
                        minC = slot.daily.minC,
                        unit = state.temperatureUnit,
                        locale = state.locale,
                    ),
                    iconKey = WeatherIcons.dailyFile(slot.daily.condition),
                )
            }
        }

        val staleText = if (state.stale) state.strings.stale else null
        val layoutInput = WidgetLayoutInput(
            widthPx = safeWidth,
            heightPx = safeHeight,
            density = density,
            nativePx = nativePx,
            textSize = state.display.textSize,
            detailEnabled = state.display.detailEnabled,
            clockText = clockText,
            dateText = dateText,
            placeTempText = placeTempText,
            staleText = staleText,
            detailSlots = detailInputs,
            forecastColumns = forecastInputs,
        )
        val basePlan = WidgetLayoutPlanner.plan(layoutInput)
        val currentKey = if (snapshot != null) {
            WeatherIcons.currentFile(snapshot.current.condition, snapshot.current.isDay)
        } else {
            CURRENT_ICON_PLACEHOLDER
        }
        val plan = basePlan.copy(
            currentIcon = basePlan.currentIcon?.copy(key = currentKey),
        )

        val bitmap = Bitmap.createBitmap(safeWidth, safeHeight, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)

        val typeface = loadTypeface(context, state.font.file)
        val textPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            isSubpixelText = false
            isLinearText = false
            isFakeBoldText = false
            this.typeface = typeface
            style = Paint.Style.FILL
            textAlign = Paint.Align.LEFT
        }
        val iconPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
        }
        val store = IconPackStore(context)
        val iconCache = HashMap<String, Bitmap?>()

        fun loadIcon(key: String?): Bitmap? {
            if (key == null) return null
            if (iconCache.containsKey(key)) return iconCache[key]
            val bytes = store.readActiveFile(key)
            val decoded = if (bytes == null) {
                null
            } else {
                val options = BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                runCatching {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                }.getOrNull()
            }
            iconCache[key] = decoded
            return decoded
        }

        fun drawIcon(placement: WidgetIconPlacement) {
            val source = loadIcon(placement.key) ?: return
            val scaled = PixelScaling.upscaleNearest(source, placement.scale)
            canvas.drawBitmap(scaled, placement.x.toFloat(), placement.y.toFloat(), iconPaint)
        }

        fun drawText(placement: WidgetTextPlacement, color: Int) {
            if (placement.text.isEmpty()) return
            textPaint.textSize = placement.textPx.toFloat()
            textPaint.color = SHADOW_COLOR
            canvas.drawText(
                placement.text,
                (placement.x + WidgetLayoutPlanner.SHADOW_PX).toFloat(),
                (placement.baseline + WidgetLayoutPlanner.SHADOW_PX).toFloat(),
                textPaint,
            )
            textPaint.color = color
            canvas.drawText(
                placement.text,
                placement.x.toFloat(),
                placement.baseline.toFloat(),
                textPaint,
            )
        }

        plan.currentIcon?.let(::drawIcon)
        plan.detailSlots.forEach { slot ->
            slot.icon?.let(::drawIcon)
            slot.text?.let { drawText(it, TEXT_COLOR) }
        }
        plan.forecastColumns.forEach { column ->
            column.icon?.let(::drawIcon)
            drawText(column.label, TEXT_COLOR)
            drawText(column.temperature, TEXT_COLOR)
        }
        drawText(plan.clock, TEXT_COLOR)
        plan.stale?.let { drawText(it, STALE_COLOR) }
        drawText(plan.date, TEXT_COLOR)
        drawText(plan.placeTemp, TEXT_COLOR)

        val description = buildContentDescription(
            state = state,
            clockText = clockText,
            dateText = dateText,
            placeTempText = placeTempText,
            detailContents = detailContents,
            forecastInputs = forecastInputs,
        )

        return WidgetRenderResult(
            bitmap = bitmap,
            plan = plan,
            clockText = clockText,
            dateText = dateText,
            placeTempText = placeTempText,
            detailTexts = detailContents.map { it.text },
            forecastLabels = forecastInputs.map { it.label },
            contentDescription = description,
        )
    }

    private fun loadTypeface(context: Context, fontFile: String): Typeface {
        return typefaceCache.getOrPut(fontFile) {
            Typeface.createFromAsset(context.applicationContext.assets, fontFile)
        }
    }

    private fun buildContentDescription(
        state: WidgetRenderState,
        clockText: String,
        dateText: String,
        placeTempText: String,
        detailContents: List<WidgetDetailContent>,
        forecastInputs: List<WidgetForecastColumnInput>,
    ): String {
        val parts = ArrayList<String>()
        if (clockText.isNotEmpty()) parts.add(clockText)
        if (dateText.isNotEmpty()) parts.add(dateText)
        if (state.snapshot == null) {
            parts.add(state.strings.noWeatherData)
        } else {
            if (placeTempText.isNotEmpty()) parts.add(placeTempText)
            if (state.display.detailEnabled) {
                detailContents.forEach { item ->
                    if (item.text.isNotEmpty()) parts.add(item.text)
                }
            }
            forecastInputs.forEach { column ->
                if (column.label != state.strings.placeholder ||
                    column.temperature != state.strings.placeholder
                ) {
                    parts.add("${column.label} ${column.temperature}")
                }
            }
            if (state.stale) parts.add(state.strings.stale)
        }
        return parts.joinToString(", ")
    }
}
