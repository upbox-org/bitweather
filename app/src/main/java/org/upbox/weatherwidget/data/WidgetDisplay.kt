// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import java.util.Locale
import kotlin.math.roundToInt

/** Metrics that can be placed in one of the detail-row slots of the standalone widget. */
enum class DetailMetric(val key: String) {
    FEELS_LIKE("feels"),
    HUMIDITY("humidity"),
    WIND("wind"),
    PRECIPITATION("precip"),
    PRESSURE("pressure"),
    UV("uv"),
    NONE("none"),
    ;

    companion object {
        fun fromKey(key: String?): DetailMetric? = entries.firstOrNull { it.key == key }
    }
}

/** Wind-speed display unit for the widget detail row. */
enum class WindUnit(val key: String) {
    KMH("kmh"),
    BEAUFORT("beaufort"),
    ;

    companion object {
        fun fromKey(key: String?): WindUnit? = entries.firstOrNull { it.key == key }
    }
}

/** Text size preference for the standalone widget bitmap. */
enum class WidgetTextSize(val key: String) {
    COMPACT("compact"),
    STANDARD("standard"),
    LARGE("large"),
    ;

    companion object {
        fun fromKey(key: String?): WidgetTextSize? = entries.firstOrNull { it.key == key }
    }
}

/** Outline style of the widget text; all edges stay hard at alpha 0 or 255. */
enum class OutlineMode(val key: String) {
    OFF("off"),
    SHADOW("shadow"),
    OUTLINE("outline"),
    ;

    companion object {
        fun fromKey(key: String?): OutlineMode? = entries.firstOrNull { it.key == key }
    }
}

/** Whether icons keep the pack's own colours or are recoloured to the text colour. */
enum class IconColorMode(val key: String) {
    ORIGINAL("original"),
    TEXT("text"),
    ;

    companion object {
        fun fromKey(key: String?): IconColorMode? = entries.firstOrNull { it.key == key }
    }
}

/** Selectable date formats. The first three skeletons resolve with DateFormat.getBestDateTimePattern. */
enum class WidgetDateFormat(val key: String, val skeleton: String) {
    /** Weekday and day-month, e.g. "Thu, 17 Dec" / "Do., 17. Dez." (today's default). */
    WEEKDAY_DAY_MONTH("weekday", "EEE d MMM"),
    /** Day and month only, e.g. "17 Dec" / "17. Dez.". */
    DAY_MONTH("dayMonth", "d MMM"),
    /** Numeric day and month only, e.g. "12/17" / "17.12.". */
    NUMERIC("numeric", "Md"),
    /** Short weekday and numeric date with year, e.g. "Wed., 30.12.2026" / "Mi., 30.12.2026". */
    SHORT_WEEKDAY_NUMERIC("weekdayNumericShort", ""),
    /** Full weekday and numeric date with year, e.g. "Wednesday, 30.12.2026" / "Mittwoch, 30.12.2026". */
    FULL_WEEKDAY_NUMERIC("weekdayNumericFull", ""),
    /** User-defined pattern stored separately, validated by WidgetDatePattern. */
    CUSTOM("custom", ""),
    ;

    /** True for the three entries that still come from DateFormat.getBestDateTimePattern. */
    val usesBestPattern: Boolean
        get() = this == WEEKDAY_DAY_MONTH || this == DAY_MONTH || this == NUMERIC

    companion object {
        fun fromKey(key: String?): WidgetDateFormat? = entries.firstOrNull { it.key == key }
    }
}

/** Clock format preference; SYSTEM keeps the device 12/24-hour setting. */
enum class WidgetTimeFormat(val key: String) {
    SYSTEM("system"),
    HOUR_12("12h"),
    HOUR_24("24h"),
    ;

    fun resolveIs24Hour(systemIs24Hour: Boolean): Boolean = when (this) {
        SYSTEM -> systemIs24Hour
        HOUR_12 -> false
        HOUR_24 -> true
    }

    companion object {
        fun fromKey(key: String?): WidgetTimeFormat? = entries.firstOrNull { it.key == key }
    }
}

/** Pressure display unit for the detail row. The cache always stores hPa. */
enum class PressureUnit(val key: String) {
    HPA("hpa"),
    INHG("inhg"),
    MMHG("mmhg"),
    ;

    /** One pure conversion from cached hectopascals to this display unit. */
    fun convertFromHpa(hpa: Double): Double = when (this) {
        HPA -> hpa
        INHG -> hpa * 0.029529983071445
        MMHG -> hpa * 0.750061683
    }

    /** Formats a cached hPa value in this unit: whole numbers for hPa/mmHg, 2 decimals for inHg. */
    fun formatFromHpa(hpa: Double, locale: Locale = Locale.US): String = when (this) {
        HPA, MMHG -> convertFromHpa(hpa).roundToInt().toString()
        INHG -> String.format(locale, "%.2f", convertFromHpa(hpa))
    }

    companion object {
        fun fromKey(key: String?): PressureUnit? = entries.firstOrNull { it.key == key }
    }
}

/** Forecast column count setting: 3, 4 or 5 days (default 5). */
object WidgetForecastLength {
    const val MIN = 3
    const val MAX = 5
    const val DEFAULT = 5

    fun normalize(days: Int): Int = if (days in MIN..MAX) days else DEFAULT
}

/** Colour presets offered for widget text, plus parsing and contrast helpers. */
enum class WidgetTextColorPreset(val key: String, val argb: Int) {
    WHITE("white", 0xFFFFFFFF.toInt()),
    BLACK("black", 0xFF000000.toInt()),
    AMBER("amber", 0xFFFFD166.toInt()),
    GREEN("green", 0xFF4ADE80.toInt()),
    CYAN("cyan", 0xFF22D3EE.toInt()),
    PINK("pink", 0xFFF472B6.toInt()),
}

object WidgetColor {
    const val WHITE: Int = 0xFFFFFFFF.toInt()
    const val BLACK: Int = 0xFF000000.toInt()

    /** Parses a 6-digit RGB hex colour (#RRGGBB or RRGGBB); alpha is always 0xFF. */
    fun parseHex(input: String): Int? {
        val raw = input.trim()
        val digits = raw.removePrefix("#")
        if (digits.length != 6) return null
        if (!digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val rgb = digits.toIntOrNull(16) ?: return null
        return 0xFF000000.toInt() or rgb
    }

    /** Formats an ARGB colour as #RRGGBB (alpha is intentionally ignored). */
    fun toHex(argb: Int): String = String.format("#%06X", argb and 0x00FFFFFF)

    /** Forces an opaque colour (alpha 0xFF). */
    fun opaque(argb: Int): Int = 0xFF000000.toInt() or (argb and 0x00FFFFFF)

    /** Relative luminance of an opaque sRGB colour (0.0 black .. 1.0 white). */
    fun relativeLuminance(argb: Int): Double {
        fun linear(channel: Int): Double {
            val s = channel / 255.0
            return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        val r = linear((argb shr 16) and 0xFF)
        val g = linear((argb shr 8) and 0xFF)
        val b = linear(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** Picks pure white or pure black for the highest WCAG contrast against [textColor]. */
    fun contrastColor(textColor: Int): Int {
        val luminance = relativeLuminance(textColor)
        val contrastWithWhite = 1.05 / (luminance + 0.05)
        val contrastWithBlack = (luminance + 0.05) / 0.05
        return if (contrastWithWhite >= contrastWithBlack) WHITE else BLACK
    }

    /**
     * Picks pure white or pure black that maximises the worst-case WCAG
     * contrast over all opaque [colors] of a multi-colour icon.
     */
    fun contrastColorFor(colors: Collection<Int>): Int {
        if (colors.isEmpty()) return BLACK
        var worstWithWhite = Double.MAX_VALUE
        var worstWithBlack = Double.MAX_VALUE
        for (color in colors) {
            val luminance = relativeLuminance(color)
            val contrastWithWhite = 1.05 / (luminance + 0.05)
            val contrastWithBlack = (luminance + 0.05) / 0.05
            if (contrastWithWhite < worstWithWhite) worstWithWhite = contrastWithWhite
            if (contrastWithBlack < worstWithBlack) worstWithBlack = contrastWithBlack
        }
        return if (worstWithWhite >= worstWithBlack) WHITE else BLACK
    }
}

val WIDGET_DEFAULT_SLOTS: List<DetailMetric> = listOf(
    DetailMetric.FEELS_LIKE,
    DetailMetric.HUMIDITY,
    DetailMetric.WIND,
    DetailMetric.PRECIPITATION,
    DetailMetric.PRESSURE,
)

/** Display settings of the standalone home-screen widget. */
data class WidgetDisplaySettings(
    val detailEnabled: Boolean = true,
    val slots: List<DetailMetric> = WIDGET_DEFAULT_SLOTS,
    val windUnit: WindUnit = WindUnit.KMH,
    val textSize: WidgetTextSize = WidgetTextSize.STANDARD,
    val textColor: Int = WidgetColor.WHITE,
    val iconColorMode: IconColorMode = IconColorMode.ORIGINAL,
    val outlineMode: OutlineMode = OutlineMode.OUTLINE,
    val clockRowEnabled: Boolean = true,
    val dateRowEnabled: Boolean = true,
    val forecastRowEnabled: Boolean = true,
    val forecastDays: Int = WidgetForecastLength.DEFAULT,
    val dateFormat: WidgetDateFormat = WidgetDateFormat.WEEKDAY_DAY_MONTH,
    val dateCustomPattern: String = WidgetDatePattern.DEFAULT_PATTERN,
    val timeFormat: WidgetTimeFormat = WidgetTimeFormat.SYSTEM,
    val pressureUnit: PressureUnit = PressureUnit.HPA,
    val clockTapTarget: String? = null,
    val dateTapTarget: String? = null,
) {
    fun slot(index: Int): DetailMetric =
        slots.getOrElse(index) { WIDGET_DEFAULT_SLOTS.getOrElse(index) { DetailMetric.NONE } }

    fun normalizedSlots(): List<DetailMetric> =
        List(SLOT_COUNT) { slot(it) }

    val normalizedForecastDays: Int get() = WidgetForecastLength.normalize(forecastDays)

    fun allRowsEnabled(): Boolean =
        clockRowEnabled && dateRowEnabled && detailEnabled && forecastRowEnabled

    companion object {
        const val FIXED_SLOT_COUNT = 4
        const val SLOT_COUNT = 5

        fun defaults(): WidgetDisplaySettings = WidgetDisplaySettings()

        /** Builds settings from stored strings, falling back per field to the documented defaults. */
        fun fromStored(
            detailEnabled: Boolean,
            slotKeys: List<String?>,
            windUnitKey: String?,
            textSizeKey: String?,
            textColor: Int? = null,
            iconColorKey: String? = null,
            outlineModeKey: String? = null,
            clockRowEnabled: Boolean = true,
            dateRowEnabled: Boolean = true,
            forecastRowEnabled: Boolean = true,
            forecastDays: Int = WidgetForecastLength.DEFAULT,
            dateFormatKey: String? = null,
            dateCustomPattern: String? = null,
            timeFormatKey: String? = null,
            pressureUnitKey: String? = null,
            clockTapTarget: String? = null,
            dateTapTarget: String? = null,
            locale: Locale = Locale.getDefault(),
        ): WidgetDisplaySettings {
            val slots = List(SLOT_COUNT) { index ->
                slotKeys.getOrNull(index)?.let(DetailMetric::fromKey)
                    ?: WIDGET_DEFAULT_SLOTS[index]
            }
            return WidgetDisplaySettings(
                detailEnabled = detailEnabled,
                slots = slots,
                windUnit = WindUnit.fromKey(windUnitKey) ?: WindUnit.KMH,
                textSize = WidgetTextSize.fromKey(textSizeKey) ?: WidgetTextSize.STANDARD,
                textColor = textColor?.let(WidgetColor::opaque) ?: WidgetColor.WHITE,
                iconColorMode = IconColorMode.fromKey(iconColorKey) ?: IconColorMode.ORIGINAL,
                outlineMode = OutlineMode.fromKey(outlineModeKey) ?: OutlineMode.OUTLINE,
                clockRowEnabled = clockRowEnabled,
                dateRowEnabled = dateRowEnabled,
                forecastRowEnabled = forecastRowEnabled,
                forecastDays = WidgetForecastLength.normalize(forecastDays),
                dateFormat = WidgetDateFormat.fromKey(dateFormatKey)
                    ?: WidgetDateFormat.WEEKDAY_DAY_MONTH,
                dateCustomPattern = WidgetDatePattern.parseOrNull(dateCustomPattern, locale)
                    ?.let { dateCustomPattern }
                    ?: WidgetDatePattern.DEFAULT_PATTERN,
                timeFormat = WidgetTimeFormat.fromKey(timeFormatKey)
                    ?: WidgetTimeFormat.SYSTEM,
                pressureUnit = PressureUnit.fromKey(pressureUnitKey) ?: PressureUnit.HPA,
                clockTapTarget = clockTapTarget?.trim()?.takeIf { it.isNotEmpty() },
                dateTapTarget = dateTapTarget?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
    }
}
