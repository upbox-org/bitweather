// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

enum class SourceMode {
    AUTO,
    BREEZY_ONLY,
    OPEN_METEO_ONLY,
}

interface WeatherSettings {
    var mode: SourceMode
    var manualLat: Double
    var manualLon: Double
    var manualName: String
    var manualAdminArea: String?
    var manualCountry: String?

    /** Null until Breezy has named a real position; setting any other place changes nothing. */
    var lastBreezyPlace: Place?
    var lastError: String?
    var temperatureUnit: TemperatureUnit

    /** True once the user picked a place; legacy non-default places count as chosen. */
    var manualPlaceChosen: Boolean
}

fun WeatherSettings.manualPlace(): Place = Place(
    name = PlaceDisplay.displayName(manualName, manualLat, manualLon),
    lat = manualLat,
    lon = manualLon,
    adminArea = manualAdminArea,
    country = manualCountry,
)

/**
 * Place to ask Open-Meteo for: a chosen place wins in Open-Meteo-only mode or
 * when Breezy has never named a place; otherwise the remembered Breezy place
 * keeps automatic fallback in the same town; with neither, use the manual
 * place (default Berlin).
 */
fun WeatherSettings.placeForOpenMeteo(): Place {
    val manual = manualPlace()
    val breezyPlace = lastBreezyPlace
    if (manualPlaceChosen && (mode == SourceMode.OPEN_METEO_ONLY || breezyPlace == null)) {
        return manual
    }
    return breezyPlace ?: manual
}

class SharedPrefsWeatherSettings(context: Context) : WeatherSettings {

    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    init {
        migrateLegacyManualPlace()
    }

    private fun migrateLegacyManualPlace() {
        if (prefs.getBoolean(KEY_MANUAL_PLACE_MIGRATED, false)) return
        val hasLegacyCoordinates =
            prefs.contains(KEY_MANUAL_LAT) || prefs.contains(KEY_MANUAL_LON)
        val lat = prefs.getString(KEY_MANUAL_LAT, null)?.toDoubleOrNull()
            ?.takeIf { it in -90.0..90.0 } ?: DEFAULT_LAT
        val lon = prefs.getString(KEY_MANUAL_LON, null)?.toDoubleOrNull()
            ?.takeIf { it in -180.0..180.0 } ?: DEFAULT_LON
        val isDefaultBerlin = kotlin.math.abs(lat - DEFAULT_LAT) < 1e-6 &&
            kotlin.math.abs(lon - DEFAULT_LON) < 1e-6
        val editor = prefs.edit()
        if (!hasLegacyCoordinates || isDefaultBerlin) {
            if (!prefs.contains(KEY_MANUAL_NAME)) editor.putString(KEY_MANUAL_NAME, DEFAULT_NAME)
            if (!prefs.contains(KEY_MANUAL_ADMIN_AREA)) {
                editor.putString(KEY_MANUAL_ADMIN_AREA, DEFAULT_ADMIN_AREA)
            }
            if (!prefs.contains(KEY_MANUAL_COUNTRY)) {
                editor.putString(KEY_MANUAL_COUNTRY, DEFAULT_COUNTRY)
            }
        } else if (!prefs.contains(KEY_MANUAL_NAME)) {
            editor.putString(KEY_MANUAL_NAME, PlaceDisplay.coordinates(lat, lon))
        }
        editor.putBoolean(KEY_MANUAL_PLACE_MIGRATED, true)
        editor.apply()
    }

    override var mode: SourceMode
        get() = prefs.getString(KEY_MODE, null)
            ?.let { runCatching { SourceMode.valueOf(it) }.getOrNull() }
            ?: SourceMode.AUTO
        set(value) {
            prefs.edit().putString(KEY_MODE, value.name).apply()
            notifyChanged()
        }

    override var manualLat: Double
        get() = prefs.getString(KEY_MANUAL_LAT, null)?.toDoubleOrNull() ?: DEFAULT_LAT
        set(value) {
            prefs.edit().putString(KEY_MANUAL_LAT, value.toString()).apply()
            notifyChanged()
        }

    override var manualLon: Double
        get() = prefs.getString(KEY_MANUAL_LON, null)?.toDoubleOrNull() ?: DEFAULT_LON
        set(value) {
            prefs.edit().putString(KEY_MANUAL_LON, value.toString()).apply()
            notifyChanged()
        }

    override var manualName: String
        get() = prefs.getString(KEY_MANUAL_NAME, null).orEmpty()
        set(value) {
            prefs.edit().putString(KEY_MANUAL_NAME, value).apply()
            notifyChanged()
        }

    override var manualAdminArea: String?
        get() = prefs.getString(KEY_MANUAL_ADMIN_AREA, null)
        set(value) {
            val editor = prefs.edit()
            if (value == null) editor.remove(KEY_MANUAL_ADMIN_AREA)
            else editor.putString(KEY_MANUAL_ADMIN_AREA, value)
            editor.apply()
            notifyChanged()
        }

    override var manualCountry: String?
        get() = prefs.getString(KEY_MANUAL_COUNTRY, null)
        set(value) {
            val editor = prefs.edit()
            if (value == null) editor.remove(KEY_MANUAL_COUNTRY)
            else editor.putString(KEY_MANUAL_COUNTRY, value)
            editor.apply()
            notifyChanged()
        }

    override var lastBreezyPlace: Place?
        get() = prefs.getString(KEY_LAST_BREEZY_PLACE, null)
            ?.let { runCatching { json.decodeFromString<Place>(it) }.getOrNull() }
            ?.takeIf { PlaceResolver.isLocated(it.lat, it.lon) }
            ?.let(PlaceResolver::sanitizePlace)
        set(value) {
            if (value != null && !PlaceResolver.isLocated(value.lat, value.lon)) return
            val editor = prefs.edit()
            if (value == null) {
                editor.remove(KEY_LAST_BREEZY_PLACE)
            } else {
                editor.putString(
                    KEY_LAST_BREEZY_PLACE,
                    json.encodeToString(PlaceResolver.sanitizePlace(value)),
                )
            }
            editor.apply()
            notifyChanged()
        }

    override var lastError: String?
        get() = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(prefs.getString(KEY_LAST_ERROR, null))
        set(value) {
            val editor = prefs.edit()
            if (value == null) {
                editor.remove(KEY_LAST_ERROR)
            } else {
                editor.putString(KEY_LAST_ERROR, ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(value) ?: "")
            }
            editor.apply()
            notifyChanged()
        }

    override var temperatureUnit: TemperatureUnit
        get() = prefs.getString(KEY_TEMPERATURE_UNIT, null)
            ?.let { runCatching { TemperatureUnit.valueOf(it) }.getOrNull() }
            ?: TemperatureUnit.CELSIUS
        set(value) {
            prefs.edit().putString(KEY_TEMPERATURE_UNIT, value.name).apply()
            notifyChanged()
        }

    override var manualPlaceChosen: Boolean
        get() = prefs.getBoolean(KEY_MANUAL_PLACE_CHOSEN, false) || storedPlaceIsNotDefault()
        set(value) {
            prefs.edit().putBoolean(KEY_MANUAL_PLACE_CHOSEN, value).apply()
            notifyChanged()
        }

    /**
     * Existing installs before the explicit flag have no way to distinguish a
     * deliberate Berlin choice from the untouched default. Any other stored
     * place is clearly user-chosen, so only default Berlin stays ambiguous.
     */
    private fun storedPlaceIsNotDefault(): Boolean {
        val name = prefs.getString(KEY_MANUAL_NAME, null)
        val admin = prefs.getString(KEY_MANUAL_ADMIN_AREA, null)
        val country = prefs.getString(KEY_MANUAL_COUNTRY, null)
        val lat = prefs.getString(KEY_MANUAL_LAT, null)?.toDoubleOrNull() ?: DEFAULT_LAT
        val lon = prefs.getString(KEY_MANUAL_LON, null)?.toDoubleOrNull() ?: DEFAULT_LON
        if (kotlin.math.abs(lat - DEFAULT_LAT) >= 1e-6) return true
        if (kotlin.math.abs(lon - DEFAULT_LON) >= 1e-6) return true
        if (name != null && name != DEFAULT_NAME) return true
        if (admin != null && admin != DEFAULT_ADMIN_AREA) return true
        if (country != null && country != DEFAULT_COUNTRY) return true
        return false
    }

    /** Selected id from the fixed font list (resolved with a default fallback). */
    var fontId: String
        get() = prefs.getString(KEY_FONT_ID, null)?.takeIf { it.isNotBlank() }
            ?: FontCatalog.DEFAULT_FONT_ID
        set(value) {
            prefs.edit().putString(KEY_FONT_ID, value).apply()
            notifyChanged()
        }

    var widgetDetailEnabled: Boolean
        get() = prefs.getBoolean(KEY_WIDGET_DETAIL_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WIDGET_DETAIL_ENABLED, value).apply()
            notifyChanged()
        }

    fun widgetSlot(index: Int): DetailMetric {
        if (index !in 0 until WidgetDisplaySettings.SLOT_COUNT) {
            return DetailMetric.NONE
        }
        val key = prefs.getString(widgetSlotKey(index), null)
        return DetailMetric.fromKey(key) ?: WIDGET_DEFAULT_SLOTS[index]
    }

    fun setWidgetSlot(index: Int, metric: DetailMetric) {
        if (index !in 0 until WidgetDisplaySettings.SLOT_COUNT) return
        prefs.edit().putString(widgetSlotKey(index), metric.key).apply()
        notifyChanged()
    }

    var widgetWindUnit: WindUnit
        get() = WindUnit.fromKey(prefs.getString(KEY_WIDGET_WIND_UNIT, null)) ?: WindUnit.KMH
        set(value) {
            prefs.edit().putString(KEY_WIDGET_WIND_UNIT, value.key).apply()
            notifyChanged()
        }

    var widgetTextSize: WidgetTextSize
        get() = WidgetTextSize.fromKey(prefs.getString(KEY_WIDGET_TEXT_SIZE, null))
            ?: WidgetTextSize.STANDARD
        set(value) {
            prefs.edit().putString(KEY_WIDGET_TEXT_SIZE, value.key).apply()
            notifyChanged()
        }

    var widgetTextColor: Int
        get() = WidgetColor.opaque(prefs.getInt(KEY_WIDGET_TEXT_COLOR, WidgetColor.WHITE))
        set(value) {
            prefs.edit().putInt(KEY_WIDGET_TEXT_COLOR, WidgetColor.opaque(value)).apply()
            notifyChanged()
        }

    var widgetIconColorMode: IconColorMode
        get() = IconColorMode.fromKey(prefs.getString(KEY_WIDGET_ICON_COLOR, null))
            ?: IconColorMode.ORIGINAL
        set(value) {
            prefs.edit().putString(KEY_WIDGET_ICON_COLOR, value.key).apply()
            notifyChanged()
        }

    var widgetOutlineMode: OutlineMode
        get() = OutlineMode.fromKey(prefs.getString(KEY_WIDGET_OUTLINE, null))
            ?: OutlineMode.OUTLINE
        set(value) {
            prefs.edit().putString(KEY_WIDGET_OUTLINE, value.key).apply()
            notifyChanged()
        }

    var widgetClockRowEnabled: Boolean
        get() = prefs.getBoolean(KEY_WIDGET_CLOCK_ROW_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WIDGET_CLOCK_ROW_ENABLED, value).apply()
            notifyChanged()
        }

    var widgetDateRowEnabled: Boolean
        get() = prefs.getBoolean(KEY_WIDGET_DATE_ROW_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WIDGET_DATE_ROW_ENABLED, value).apply()
            notifyChanged()
        }

    var widgetForecastRowEnabled: Boolean
        get() = prefs.getBoolean(KEY_WIDGET_FORECAST_ROW_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WIDGET_FORECAST_ROW_ENABLED, value).apply()
            notifyChanged()
        }

    var widgetForecastDays: Int
        get() = WidgetForecastLength.normalize(
            prefs.getInt(KEY_WIDGET_FORECAST_DAYS, WidgetForecastLength.DEFAULT),
        )
        set(value) {
            prefs.edit()
                .putInt(KEY_WIDGET_FORECAST_DAYS, WidgetForecastLength.normalize(value))
                .apply()
            notifyChanged()
        }

    var widgetDateFormat: WidgetDateFormat
        get() = WidgetDateFormat.fromKey(prefs.getString(KEY_WIDGET_DATE_FORMAT, null))
            ?: WidgetDateFormat.WEEKDAY_DAY_MONTH
        set(value) {
            prefs.edit().putString(KEY_WIDGET_DATE_FORMAT, value.key).apply()
            notifyChanged()
        }

    /** Custom date pattern; a missing or broken stored value falls back to the default pattern. */
    var widgetDateCustomPattern: String
        get() {
            val stored = prefs.getString(KEY_WIDGET_DATE_CUSTOM_PATTERN, null)
            return if (WidgetDatePattern.parseOrNull(stored, currentLocale()) != null) {
                stored!!
            } else {
                WidgetDatePattern.DEFAULT_PATTERN
            }
        }
        set(value) {
            if (WidgetDatePattern.parseOrNull(value, currentLocale()) == null) return
            prefs.edit().putString(KEY_WIDGET_DATE_CUSTOM_PATTERN, value).apply()
            notifyChanged()
        }

    var widgetTimeFormat: WidgetTimeFormat
        get() = WidgetTimeFormat.fromKey(prefs.getString(KEY_WIDGET_TIME_FORMAT, null))
            ?: WidgetTimeFormat.SYSTEM
        set(value) {
            prefs.edit().putString(KEY_WIDGET_TIME_FORMAT, value.key).apply()
            notifyChanged()
        }

    var widgetPressureUnit: PressureUnit
        get() = PressureUnit.fromKey(prefs.getString(KEY_WIDGET_PRESSURE_UNIT, null))
            ?: PressureUnit.HPA
        set(value) {
            prefs.edit().putString(KEY_WIDGET_PRESSURE_UNIT, value.key).apply()
            notifyChanged()
        }

    /** Flattened ComponentName of the chosen clock tap app, or null for the system default. */
    var widgetClockTapTarget: String?
        get() = prefs.getString(KEY_WIDGET_CLOCK_TAP_TARGET, null)
            ?.trim()?.takeIf { it.isNotEmpty() }
        set(value) {
            val editor = prefs.edit()
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
            if (normalized == null) {
                editor.remove(KEY_WIDGET_CLOCK_TAP_TARGET)
            } else {
                editor.putString(KEY_WIDGET_CLOCK_TAP_TARGET, normalized)
            }
            editor.apply()
            notifyChanged()
        }

    /** Flattened ComponentName of the chosen date tap app, or null for the system default. */
    var widgetDateTapTarget: String?
        get() = prefs.getString(KEY_WIDGET_DATE_TAP_TARGET, null)
            ?.trim()?.takeIf { it.isNotEmpty() }
        set(value) {
            val editor = prefs.edit()
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
            if (normalized == null) {
                editor.remove(KEY_WIDGET_DATE_TAP_TARGET)
            } else {
                editor.putString(KEY_WIDGET_DATE_TAP_TARGET, normalized)
            }
            editor.apply()
            notifyChanged()
        }

    fun widgetDisplaySettings(): WidgetDisplaySettings = WidgetDisplaySettings.fromStored(
        detailEnabled = widgetDetailEnabled,
        slotKeys = List(WidgetDisplaySettings.SLOT_COUNT) { index ->
            prefs.getString(widgetSlotKey(index), null)
        },
        windUnitKey = prefs.getString(KEY_WIDGET_WIND_UNIT, null),
        textSizeKey = prefs.getString(KEY_WIDGET_TEXT_SIZE, null),
        textColor = widgetTextColor,
        iconColorKey = prefs.getString(KEY_WIDGET_ICON_COLOR, null),
        outlineModeKey = prefs.getString(KEY_WIDGET_OUTLINE, null),
        clockRowEnabled = widgetClockRowEnabled,
        dateRowEnabled = widgetDateRowEnabled,
        forecastRowEnabled = widgetForecastRowEnabled,
        forecastDays = widgetForecastDays,
        dateFormatKey = prefs.getString(KEY_WIDGET_DATE_FORMAT, null),
        dateCustomPattern = prefs.getString(KEY_WIDGET_DATE_CUSTOM_PATTERN, null),
        timeFormatKey = prefs.getString(KEY_WIDGET_TIME_FORMAT, null),
        pressureUnitKey = prefs.getString(KEY_WIDGET_PRESSURE_UNIT, null),
        clockTapTarget = widgetClockTapTarget,
        dateTapTarget = widgetDateTapTarget,
        locale = currentLocale(),
    )

    private fun currentLocale(): Locale =
        appContext.resources.configuration.locales[0] ?: Locale.getDefault()

    /** Restores every widget display preference to its default without touching data settings. */
    fun resetWidgetDisplaySettings() {
        val editor = prefs.edit()
        WIDGET_DISPLAY_KEYS.forEach(editor::remove)
        repeat(WidgetDisplaySettings.SLOT_COUNT) { index ->
            editor.remove(widgetSlotKey(index))
        }
        editor.apply()
        notifyChanged()
    }

    private fun widgetSlotKey(index: Int): String = "${KEY_WIDGET_SLOT_PREFIX}${index + 1}"

    private fun notifyChanged() {
        WeatherDataProvider.notifyChanged(appContext)
        org.upbox.weatherwidget.BitweatherWidgetProvider.updateAllWidgets(appContext)
    }

    companion object {
        const val PREFS_NAME = "weather_settings"
        const val DEFAULT_LAT = 52.52
        const val DEFAULT_LON = 13.41
        const val DEFAULT_NAME = "Berlin"
        const val DEFAULT_ADMIN_AREA = "State of Berlin"
        const val DEFAULT_COUNTRY = "Germany"
        private const val KEY_MODE = "mode"
        private const val KEY_MANUAL_LAT = "manual_lat"
        private const val KEY_MANUAL_LON = "manual_lon"
        private const val KEY_MANUAL_NAME = "manual_name"
        private const val KEY_MANUAL_ADMIN_AREA = "manual_admin_area"
        private const val KEY_MANUAL_COUNTRY = "manual_country"
        private const val KEY_MANUAL_PLACE_MIGRATED = "manual_place_migrated_v1"
        private const val KEY_LAST_BREEZY_PLACE = "last_breezy_place"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_TEMPERATURE_UNIT = "temperature_unit"
        private const val KEY_MANUAL_PLACE_CHOSEN = "manual_place_chosen"
        private const val KEY_FONT_ID = "font_id"
        private const val KEY_WIDGET_DETAIL_ENABLED = "widget_detail_enabled"
        private const val KEY_WIDGET_SLOT_PREFIX = "widget_slot_"
        private const val KEY_WIDGET_WIND_UNIT = "widget_wind_unit"
        private const val KEY_WIDGET_TEXT_SIZE = "widget_text_size"
        private const val KEY_WIDGET_TEXT_COLOR = "widget_text_color"
        private const val KEY_WIDGET_ICON_COLOR = "widget_icon_color"
        private const val KEY_WIDGET_OUTLINE = "widget_outline"
        private const val KEY_WIDGET_CLOCK_ROW_ENABLED = "widget_clock_row_enabled"
        private const val KEY_WIDGET_DATE_ROW_ENABLED = "widget_date_row_enabled"
        private const val KEY_WIDGET_FORECAST_ROW_ENABLED = "widget_forecast_row_enabled"
        private const val KEY_WIDGET_FORECAST_DAYS = "widget_forecast_days"
        private const val KEY_WIDGET_DATE_FORMAT = "widget_date_format"
        private const val KEY_WIDGET_DATE_CUSTOM_PATTERN = "widget_date_custom_pattern"
        private const val KEY_WIDGET_TIME_FORMAT = "widget_time_format"
        private const val KEY_WIDGET_PRESSURE_UNIT = "widget_pressure_unit"
        private const val KEY_WIDGET_CLOCK_TAP_TARGET = "widget_clock_tap_target"
        private const val KEY_WIDGET_DATE_TAP_TARGET = "widget_date_tap_target"

        private val WIDGET_DISPLAY_KEYS = listOf(
            KEY_WIDGET_DETAIL_ENABLED,
            KEY_WIDGET_WIND_UNIT,
            KEY_WIDGET_TEXT_SIZE,
            KEY_WIDGET_TEXT_COLOR,
            KEY_WIDGET_ICON_COLOR,
            KEY_WIDGET_OUTLINE,
            KEY_WIDGET_CLOCK_ROW_ENABLED,
            KEY_WIDGET_DATE_ROW_ENABLED,
            KEY_WIDGET_FORECAST_ROW_ENABLED,
            KEY_WIDGET_FORECAST_DAYS,
            KEY_WIDGET_DATE_FORMAT,
            KEY_WIDGET_DATE_CUSTOM_PATTERN,
            KEY_WIDGET_TIME_FORMAT,
            KEY_WIDGET_PRESSURE_UNIT,
            KEY_WIDGET_CLOCK_TAP_TARGET,
            KEY_WIDGET_DATE_TAP_TARGET,
        )
    }
}
