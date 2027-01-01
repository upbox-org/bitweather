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
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FontEntry
import org.upbox.weatherwidget.data.FontTextFallback
import org.upbox.weatherwidget.data.IconPackFormat
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.Staleness
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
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
    val tapTarget: WeatherTapTarget =
        if (snapshot?.source == org.upbox.weatherwidget.data.WeatherSource.BREEZY) {
            WeatherTapTarget.BREEZY
        } else {
            WeatherTapTarget.OPEN_METEO_MAP
        },
)

/** Localized plain-text descriptions for every interactive tap zone. */
data class WidgetTapDescriptions(
    val clock: String,
    val date: String,
    val weather: String,
    val detail: String,
    val forecast: List<String>,
)

enum class WidgetInkKind { TEXT, ICON }

/** One pixel bitmask cropped to the element bounds (LSB-first row-major bits). */
data class WidgetInkMask(
    val width: Int,
    val height: Int,
    val bits: ByteArray,
)

/** Foreground-only ink mask of one text run or icon from the layout plan. */
data class WidgetInkElement(
    val kind: WidgetInkKind,
    val name: String,
    val bounds: RectI,
    val mask: WidgetInkMask,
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
    val tapDescriptions: WidgetTapDescriptions,
    val inkElements: List<WidgetInkElement> = emptyList(),
)

/** Resolves localized strings used inside the widget bitmap. */
object WidgetStringsFactory {
    fun fromContext(context: Context): WidgetStrings {
        val res = context.resources
        val conditions = Condition.entries.associateWith { condition ->
            res.getString(
                when (condition) {
                    Condition.CLEAR -> R.string.widget_condition_clear
                    Condition.PARTLY_CLOUDY -> R.string.widget_condition_partly_cloudy
                    Condition.CLOUDY -> R.string.widget_condition_cloudy
                    Condition.FOG -> R.string.widget_condition_fog
                    Condition.DRIZZLE -> R.string.widget_condition_drizzle
                    Condition.RAIN -> R.string.widget_condition_rain
                    Condition.HEAVY_RAIN -> R.string.widget_condition_heavy_rain
                    Condition.SNOW -> R.string.widget_condition_snow
                    Condition.SLEET -> R.string.widget_condition_sleet
                    Condition.HAIL -> R.string.widget_condition_hail
                    Condition.THUNDER -> R.string.widget_condition_thunder
                    Condition.WIND -> R.string.widget_condition_wind
                    Condition.UNKNOWN -> R.string.widget_condition_unknown
                },
            )
        }
        val metricLabels = DetailMetric.entries.associateWith { metric ->
            res.getString(
                when (metric) {
                    DetailMetric.FEELS_LIKE -> R.string.config_widget_metric_feels
                    DetailMetric.HUMIDITY -> R.string.config_widget_metric_humidity
                    DetailMetric.WIND -> R.string.config_widget_metric_wind
                    DetailMetric.PRECIPITATION -> R.string.config_widget_metric_precip
                    DetailMetric.PRESSURE -> R.string.config_widget_metric_pressure
                    DetailMetric.UV -> R.string.config_widget_metric_uv
                    DetailMetric.NONE -> R.string.config_widget_metric_none
                },
            )
        }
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
            conditions = conditions,
            metricLabels = metricLabels,
            precipitation = PrecipitationStrings(
                until = res.getString(R.string.widget_precip_until),
                from = res.getString(R.string.widget_precip_from),
                now = res.getString(R.string.widget_precip_now),
                hour24 = res.getString(R.string.widget_precip_hour_24),
                spokenChance = res.getString(R.string.widget_a11y_precip_chance),
                spokenUnknown = res.getString(R.string.widget_a11y_precip_unknown),
            ),
            a11yRoot = context.getString(R.string.widget_a11y_root),
            a11yTime = context.getString(R.string.widget_a11y_time),
            a11yDate = context.getString(R.string.widget_a11y_date),
            a11yWeather = context.getString(R.string.widget_a11y_weather),
            a11yDegrees = context.getString(R.string.widget_a11y_degrees),
            a11yForecast = context.getString(R.string.widget_a11y_forecast),
            a11yDetail = context.getString(R.string.widget_a11y_detail),
            a11yDetails = context.getString(R.string.widget_a11y_details),
            a11yStale = context.getString(R.string.widget_a11y_stale),
            a11yNoForecast = context.getString(R.string.widget_a11y_no_forecast),
            tapClock = context.getString(R.string.tap_clock_description),
            tapDate = context.getString(R.string.tap_date_description),
            tapBreezy = context.getString(R.string.tap_breezy_description),
            tapMap = context.getString(R.string.tap_map_description),
            tapBreezyMissing = context.getString(R.string.widget_breezy_missing),
            placeholder = WidgetLabels.PLACEHOLDER,
        )
    }
}

/** Draws the standalone widget into an exact-size, pixel-crisp ARGB_8888 bitmap. */
object WidgetBitmapRenderer {
    const val TEXT_COLOR = 0xFFFFFFFF.toInt()
    const val STALE_COLOR = 0xFFFFD166.toInt()
    const val BRAND_TEXT = "bitweather"

    /** Marks the larger drawing of a weather/ file in an icon key. */
    private const val LARGE_KEY = "large:"

    private const val CURRENT_ICON_PLACEHOLDER = "weather/UNKNOWN_day.png"

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    /** Texts, layout and typeface of one widget, everything except the pixels. */
    private class Prepared(
        val plan: WidgetLayoutPlan,
        val typeface: Typeface,
        val clockText: String,
        val dateText: String,
        val placeName: String?,
        val placeTempText: String,
        val detailContents: List<WidgetDetailContent>,
        val today: LocalDate,
        val forecastSlots: List<WidgetForecastSlot?>,
        val forecastLabels: List<String>,
        val largeIcons: Map<String, Bitmap>,
    )

    /** The layout [render] draws, without drawing it. */
    internal fun plan(
        context: Context,
        state: WidgetRenderState,
        widthPx: Int,
        heightPx: Int,
        density: Float,
    ): WidgetLayoutPlan = prepare(context, state, widthPx, heightPx, density).plan

    private fun prepare(
        context: Context,
        state: WidgetRenderState,
        widthPx: Int,
        heightPx: Int,
        density: Float,
    ): Prepared {
        val safeWidth = widthPx.coerceAtLeast(1)
        val safeHeight = heightPx.coerceAtLeast(1)
        val nativePx = state.font.nativePx.coerceAtLeast(1)

        val now = Instant.ofEpochMilli(state.nowMillis).atZone(state.zoneId)
        val is24Hour = state.display.timeFormat.resolveIs24Hour(state.is24Hour)
        val clockText = WidgetLabels.formatClock(
            hour = now.hour,
            minute = now.minute,
            locale = state.locale,
            is24Hour = is24Hour,
        )
        val dateText = WidgetLabels.formatWidgetDate(
            nowMillis = state.nowMillis,
            locale = state.locale,
            format = state.display.dateFormat,
            customPattern = state.display.dateCustomPattern,
            zoneId = state.zoneId,
            bestPattern = DateFormat::getBestDateTimePattern,
        )
        val dateFallbackTexts = WidgetLabels.dateFallbackTexts(
            nowMillis = state.nowMillis,
            locale = state.locale,
            format = state.display.dateFormat,
            customPattern = state.display.dateCustomPattern,
            zoneId = state.zoneId,
        )
        val snapshot = state.snapshot
        val placeName = snapshot?.let { PlaceDisplay.displayName(it.place) }
        val placeTempText = if (snapshot != null) {
            WidgetLabels.currentLine(
                placeName = placeName,
                tempC = snapshot.current.tempC,
                unit = state.temperatureUnit,
                locale = state.locale,
            )
        } else {
            state.strings.noData
        }

        val store = IconPackStore(context)
        val detailContents = WidgetDetail.contents(
            snapshot = snapshot,
            settings = state.display,
            temperatureUnit = state.temperatureUnit,
            directionLabels = state.strings.directions,
            is24Hour = is24Hour,
            nowMillis = state.nowMillis,
            zoneId = state.zoneId,
            precipitationStrings = state.strings.precipitation,
            locale = state.locale,
            pressureUnit = state.display.pressureUnit,
        )
        val detailInputs = detailContents.map { content ->
            val iconKey = content.iconName?.let(IconPackFormat::metricFile)
            WidgetDetailSlotInput(
                metric = content.metric,
                iconKey = iconKey,
                text = content.text,
                shortText = content.shortText,
                essential = content.essential,
                iconBlankColumns = iconKey?.let { blankColumnsRight(readIcon(store, it)) } ?: 0,
                reference = content.reference,
            )
        }

        val today = WidgetForecast.localDate(state.nowMillis, state.zoneId)
        val forecastDays = state.display.normalizedForecastDays
        val forecastSlots = WidgetForecast.slots(snapshot?.daily.orEmpty(), today, forecastDays)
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
        val typeface = loadTypeface(context, state.font.file)
        val textMetrics = AndroidTextMetrics(typeface)
        fun layoutText(text: String): String = FontTextFallback.apply(text, state.font)
        val layoutDetailInputs = detailInputs.map { input ->
            input.copy(
                text = layoutText(input.text),
                shortText = layoutText(input.shortText),
                reference = input.reference.map { layoutText(it) },
            )
        }
        val layoutForecastInputs = forecastInputs.map { input ->
            input.copy(
                label = layoutText(input.label),
                temperature = layoutText(input.temperature),
            )
        }
        val layoutInput = WidgetLayoutInput(
            widthPx = safeWidth,
            heightPx = safeHeight,
            density = density,
            nativePx = nativePx,
            textSize = state.display.textSize,
            detailEnabled = state.display.detailEnabled,
            clockText = layoutText(clockText),
            dateText = layoutText(dateText),
            dateFallbackTexts = dateFallbackTexts.map { layoutText(it) },
            placeTempText = layoutText(placeTempText),
            staleText = staleText?.let { layoutText(it) },
            detailSlots = layoutDetailInputs,
            forecastColumns = layoutForecastInputs,
            outlineMode = state.display.outlineMode,
            metrics = textMetrics,
            clockRowEnabled = state.display.clockRowEnabled,
            dateRowEnabled = state.display.dateRowEnabled,
            forecastRowEnabled = state.display.forecastRowEnabled,
            brandText = layoutText(BRAND_TEXT),
        )
        val basePlan = WidgetLayoutPlanner.plan(layoutInput)
        val currentKey = if (snapshot != null) {
            WeatherIcons.currentFile(snapshot.current.condition, snapshot.current.isDay)
        } else {
            CURRENT_ICON_PLACEHOLDER
        }
        val smallPlan = basePlan.copy(
            currentIcon = basePlan.currentIcon?.copy(key = currentKey),
        )
        val largeSize = store.activeLargeWeatherSize()
        val largeCache = HashMap<String, Bitmap?>()
        fun largeKey(key: String): String? {
            val bitmap = if (largeCache.containsKey(key)) {
                largeCache[key]
            } else {
                readLargeIcon(store, key, largeSize).also { largeCache[key] = it }
            }
            return if (bitmap != null) LARGE_KEY + key else null
        }
        val plan = if (largeSize == 0) {
            smallPlan
        } else {
            WidgetLargeIcons.apply(smallPlan, largeSize, ::largeKey)
        }
        val largeIcons = largeCache.entries.mapNotNull { (key, bitmap) ->
            bitmap?.let { key to it }
        }.toMap()
        return Prepared(
            plan = plan,
            typeface = typeface,
            clockText = clockText,
            dateText = dateText,
            placeName = placeName,
            placeTempText = placeTempText,
            detailContents = detailContents,
            today = today,
            forecastSlots = forecastSlots,
            forecastLabels = forecastInputs.map { it.label },
            largeIcons = largeIcons,
        )
    }

    private fun decodeIcon(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }.getOrNull()
    }

    private fun readIcon(store: IconPackStore, key: String): Bitmap? {
        val bytes = store.readActiveFile(key) ?: return null
        return decodeIcon(bytes)
    }

    /** A missing, damaged or wrongly sized larger drawing falls back to the 16x16 icon. */
    private fun readLargeIcon(store: IconPackStore, key: String, expectedSize: Int): Bitmap? {
        val bytes = store.readActiveLargeWeather(key) ?: return null
        val bitmap = decodeIcon(bytes) ?: return null
        if (bitmap.width != expectedSize || bitmap.height != expectedSize) return null
        return bitmap
    }

    /** Fully transparent columns at the right edge of [icon]; 0 for a missing or empty icon. */
    private fun blankColumnsRight(icon: Bitmap?): Int {
        if (icon == null) return 0
        val lastInk = (icon.width - 1 downTo 0).firstOrNull { x ->
            (0 until icon.height).any { y -> Color.alpha(icon.getPixel(x, y)) != 0 }
        } ?: return 0
        return icon.width - 1 - lastInk
    }

    fun render(
        context: Context,
        state: WidgetRenderState,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        collectInkMasks: Boolean = false,
    ): WidgetRenderResult {
        val prepared = prepare(context, state, widthPx, heightPx, density)
        val plan = prepared.plan
        val typeface = prepared.typeface

        val bitmap = Bitmap.createBitmap(plan.widthPx, plan.heightPx, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)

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
        val tintCache = HashMap<String, Bitmap>()
        val textColor = WidgetColor.opaque(state.display.textColor)
        val contrastColor = WidgetColor.contrastColor(textColor)
        val outlineMode = state.display.outlineMode

        val iconDecorationCache = HashMap<String, Pair<Int, Bitmap>>()
        val inkElements = ArrayList<WidgetInkElement>()

        fun recordIconInk(name: String, placement: WidgetIconPlacement, drawn: Bitmap?) {
            if (!collectInkMasks) return
            val bounds = placement.bounds
            val w = bounds.width.coerceAtLeast(0)
            val h = bounds.height.coerceAtLeast(0)
            if (w <= 0 || h <= 0) return
            val bits = ByteArray((w * h + 7) / 8)
            if (drawn != null) {
                val pixels = IntArray(drawn.width * drawn.height)
                drawn.getPixels(pixels, 0, drawn.width, 0, 0, drawn.width, drawn.height)
                val offX = placement.x - bounds.left
                val offY = placement.y - bounds.top
                for (dy in 0 until drawn.height) {
                    for (dx in 0 until drawn.width) {
                        if (((pixels[dy * drawn.width + dx] ushr 24) and 0xFF) == 0) continue
                        val mx = offX + dx
                        val my = offY + dy
                        if (mx !in 0 until w || my !in 0 until h) continue
                        val bit = my * w + mx
                        bits[bit / 8] = (bits[bit / 8].toInt() or (1 shl (bit % 8))).toByte()
                    }
                }
            }
            inkElements.add(
                WidgetInkElement(
                    kind = WidgetInkKind.ICON,
                    name = name,
                    bounds = bounds,
                    mask = WidgetInkMask(w, h, bits),
                ),
            )
        }

        fun recordTextInk(name: String, placement: WidgetTextPlacement) {
            if (!collectInkMasks) return
            val bounds = placement.bounds
            val w = bounds.width
            val h = bounds.height
            if (w <= 0 || h <= 0) return
            val maskBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val maskCanvas = Canvas(maskBitmap)
            val paint = Paint(textPaint).apply { color = Color.WHITE }
            paint.textSize = placement.textPx.toFloat()
            maskCanvas.drawText(
                placement.text,
                (placement.originX - bounds.left).toFloat(),
                (placement.baseline - bounds.top).toFloat(),
                paint,
            )
            val pixels = IntArray(w * h)
            maskBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val bits = ByteArray((w * h + 7) / 8)
            for (index in pixels.indices) {
                if (((pixels[index] ushr 24) and 0xFF) != 0) {
                    bits[index / 8] =
                        (bits[index / 8].toInt() or (1 shl (index % 8))).toByte()
                }
            }
            maskBitmap.recycle()
            inkElements.add(
                WidgetInkElement(
                    kind = WidgetInkKind.TEXT,
                    name = name,
                    bounds = bounds,
                    mask = WidgetInkMask(w, h, bits),
                ),
            )
        }

        fun loadIcon(key: String?): Bitmap? {
            if (key == null) return null
            if (iconCache.containsKey(key)) return iconCache[key]
            val bitmap = if (key.startsWith(LARGE_KEY)) {
                prepared.largeIcons[key.removePrefix(LARGE_KEY)]
            } else {
                readIcon(store, key)
            }
            return bitmap.also { iconCache[key] = it }
        }

        fun tintIfNeeded(key: String, scaled: Bitmap): Bitmap {
            if (state.display.iconColorMode != IconColorMode.TEXT) return scaled
            val cacheKey = "$key@${scaled.width}x${scaled.height}@$textColor"
            return tintCache.getOrPut(cacheKey) {
                val pixels = IntArray(scaled.width * scaled.height)
                scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                val recoloured = PixelScaling.recolourOpaquePixels(pixels, textColor)
                Bitmap.createBitmap(
                    recoloured,
                    scaled.width,
                    scaled.height,
                    Bitmap.Config.ARGB_8888,
                )
            }
        }

        fun decorationFor(key: String, drawn: Bitmap): Pair<Int, Bitmap> {
            val cacheKey = "$key@${drawn.width}x${drawn.height}@$textColor@${state.display.iconColorMode}"
            return iconDecorationCache.getOrPut(cacheKey) {
                val pixels = IntArray(drawn.width * drawn.height)
                drawn.getPixels(pixels, 0, drawn.width, 0, 0, drawn.width, drawn.height)
                val opaqueColors = HashSet<Int>()
                for (pixel in pixels) {
                    if (((pixel ushr 24) and 0xFF) != 0) {
                        opaqueColors.add(0xFF000000.toInt() or (pixel and 0x00FFFFFF))
                    }
                }
                val contrast = WidgetColor.contrastColorFor(opaqueColors)
                val mask = IntArray(pixels.size)
                for (index in pixels.indices) {
                    if (((pixels[index] ushr 24) and 0xFF) != 0) {
                        mask[index] = contrast
                    }
                }
                contrast to Bitmap.createBitmap(
                    mask,
                    drawn.width,
                    drawn.height,
                    Bitmap.Config.ARGB_8888,
                )
            }
        }

        fun drawIcon(placement: WidgetIconPlacement, name: String) {
            val source = loadIcon(placement.key)
            if (source == null) {
                recordIconInk(name, placement, null)
                return
            }
            val scaled = PixelScaling.upscaleNearest(source, placement.scale)
            val key = placement.key ?: return
            val drawn = tintIfNeeded(key, scaled)
            recordIconInk(name, placement, drawn)
            val cell = placement.decoration
            when {
                placement.decorationMode == OutlineMode.OFF || cell <= 0 -> Unit
                placement.decorationMode == OutlineMode.SHADOW -> {
                    val mask = decorationFor(key, drawn).second
                    canvas.drawBitmap(
                        mask,
                        (placement.x + cell).toFloat(),
                        (placement.y + cell).toFloat(),
                        iconPaint,
                    )
                }
                placement.decorationMode == OutlineMode.OUTLINE -> {
                    val mask = decorationFor(key, drawn).second
                    val step = minOf(placement.scale, cell).coerceAtLeast(1)
                    val offsetsList = ArrayList<Int>()
                    var offset = -cell
                    while (offset <= cell) {
                        offsetsList.add(offset)
                        offset += step
                    }
                    if (offsetsList.last() != cell) offsetsList.add(cell)
                    if (0 !in offsetsList) {
                        offsetsList.add(0)
                        offsetsList.sort()
                    }
                    val offsets = offsetsList.toIntArray()
                    var iy = 0
                    while (iy < offsets.size) {
                        val dy = offsets[iy]
                        var ix = 0
                        while (ix < offsets.size) {
                            val dx = offsets[ix]
                            if (dx != 0 || dy != 0) {
                                canvas.drawBitmap(
                                    mask,
                                    (placement.x + dx).toFloat(),
                                    (placement.y + dy).toFloat(),
                                    iconPaint,
                                )
                            }
                            ix++
                        }
                        iy++
                    }
                }
            }
            canvas.drawBitmap(drawn, placement.x.toFloat(), placement.y.toFloat(), iconPaint)
        }

        fun drawText(placement: WidgetTextPlacement, name: String) {
            if (placement.text.isEmpty()) return
            val cell = WidgetLayoutPlanner.cellPx(placement.multiple)
            textPaint.textSize = placement.textPx.toFloat()
            recordTextInk(name, placement)
            val originX = placement.originX
            when (outlineMode) {
                OutlineMode.OFF -> {
                    textPaint.color = textColor
                    canvas.drawText(
                        placement.text,
                        originX.toFloat(),
                        placement.baseline.toFloat(),
                        textPaint,
                    )
                }
                OutlineMode.SHADOW -> {
                    textPaint.color = contrastColor
                    canvas.drawText(
                        placement.text,
                        (originX + cell).toFloat(),
                        (placement.baseline + cell).toFloat(),
                        textPaint,
                    )
                    textPaint.color = textColor
                    canvas.drawText(
                        placement.text,
                        originX.toFloat(),
                        placement.baseline.toFloat(),
                        textPaint,
                    )
                }
                OutlineMode.OUTLINE -> {
                    textPaint.color = contrastColor
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            canvas.drawText(
                                placement.text,
                                (originX + dx * cell).toFloat(),
                                (placement.baseline + dy * cell).toFloat(),
                                textPaint,
                            )
                        }
                    }
                    textPaint.color = textColor
                    canvas.drawText(
                        placement.text,
                        originX.toFloat(),
                        placement.baseline.toFloat(),
                        textPaint,
                    )
                }
            }
        }

        plan.currentIcon?.let { drawIcon(it, "currentIcon") }
        plan.detailSlots.forEach { slot ->
            slot.icon?.let { drawIcon(it, "detail[${slot.index}].icon") }
            slot.text?.let { drawText(it, "detail[${slot.index}].text") }
        }
        plan.forecastColumns.forEach { column ->
            column.icon?.let { drawIcon(it, "forecast[${column.column}].icon") }
            drawText(column.label, "forecast[${column.column}].label")
            drawText(column.temperature, "forecast[${column.column}].temperature")
        }
        drawText(plan.clock, "clock")
        plan.stale?.let { drawText(it, "stale") }
        plan.brand?.let { drawText(it, "brand") }
        drawText(plan.date, "date")
        drawText(plan.placeTemp, "placeTemp")

        val accessibility = buildAccessibility(
            state = state,
            prepared = prepared,
        )

        return WidgetRenderResult(
            bitmap = bitmap,
            plan = plan,
            clockText = prepared.clockText,
            dateText = prepared.dateText,
            placeTempText = prepared.placeTempText,
            detailTexts = prepared.detailContents.map { it.text },
            forecastLabels = prepared.forecastLabels,
            contentDescription = accessibility.root,
            tapDescriptions = accessibility.taps,
            inkElements = if (collectInkMasks) inkElements else emptyList(),
        )
    }

    private fun loadTypeface(context: Context, fontFile: String): Typeface {
        return typefaceCache.getOrPut(fontFile) {
            Typeface.createFromAsset(context.applicationContext.assets, fontFile)
        }
    }

    private data class AccessibilityResult(
        val root: String,
        val taps: WidgetTapDescriptions,
    )

    private fun buildAccessibility(
        state: WidgetRenderState,
        prepared: Prepared,
    ): AccessibilityResult {
        val plan = prepared.plan
        val forecastSlots = prepared.forecastSlots
        val strings = state.strings
        val locale = state.locale
        fun degrees(tempC: Double): String =
            String.format(locale, strings.a11yDegrees, state.temperatureUnit.fromCelsius(tempC))
        fun forecastDescription(index: Int): String {
            val slot = forecastSlots.getOrNull(index) ?: return strings.a11yNoForecast
            val dayLabel = if (slot.date == prepared.today) {
                strings.today
            } else {
                DateTimeFormatter.ofPattern("EEEE", locale).format(slot.date)
            }
            return String.format(
                locale,
                strings.a11yForecast,
                dayLabel,
                degrees(slot.daily.maxC),
                degrees(slot.daily.minC),
                strings.conditionLabel(slot.daily.condition),
            )
        }

        val timeText = String.format(locale, strings.a11yTime, prepared.clockText)
        val dateDescription = String.format(locale, strings.a11yDate, prepared.dateText)
        val weatherBase = if (state.snapshot != null) {
            String.format(
                locale,
                strings.a11yWeather,
                prepared.placeName ?: strings.placeholder,
                degrees(state.snapshot.current.tempC),
                strings.conditionLabel(state.snapshot.current.condition),
            )
        } else {
            strings.noWeatherData
        }
        val detailItems = if (state.display.detailEnabled) {
            plan.detailSlots.mapNotNull { slot ->
                val shown = slot.text?.text ?: return@mapNotNull null
                val content = prepared.detailContents[slot.index]
                String.format(
                    locale,
                    strings.a11yDetail,
                    strings.metricLabel(slot.metric),
                    if (shown == content.text) content.spoken else content.spokenShort,
                )
            }
        } else {
            emptyList()
        }
        val detailsBase = if (detailItems.isNotEmpty()) {
            String.format(locale, strings.a11yDetails, detailItems.joinToString(", "))
        } else {
            String.format(locale, strings.a11yDetails, strings.noData)
        }
        val forecastBases = if (plan.forecastRowVisible) {
            List(forecastSlots.size) { index -> forecastDescription(index) }
        } else {
            emptyList()
        }
        val rootParts = ArrayList<String>()
        rootParts.add(timeText)
        rootParts.add(dateDescription)
        rootParts.add(weatherBase)
        if (state.stale) rootParts.add(strings.a11yStale)
        if (detailItems.isNotEmpty()) rootParts.add(detailsBase)
        if (plan.forecastRowVisible) {
            forecastBases.forEach(rootParts::add)
        }
        val root = String.format(locale, strings.a11yRoot, rootParts.joinToString(". "))
        val weatherWithStale = if (state.stale) {
            "$weatherBase. ${strings.a11yStale}"
        } else {
            weatherBase
        }
        val tapTarget = when (state.tapTarget) {
            WeatherTapTarget.BREEZY -> strings.tapBreezy
            WeatherTapTarget.OPEN_METEO_MAP -> strings.tapMap
            WeatherTapTarget.BREEZY_MISSING -> strings.tapBreezyMissing
        }
        return AccessibilityResult(
            root = root,
            taps = WidgetTapDescriptions(
                clock = "$timeText. ${strings.tapClock}",
                date = "$dateDescription. ${strings.tapDate}",
                weather = "$weatherWithStale. $tapTarget",
                detail = "$detailsBase. $tapTarget",
                forecast = forecastBases.map { "$it. $tapTarget" },
            ),
        )
    }
}
