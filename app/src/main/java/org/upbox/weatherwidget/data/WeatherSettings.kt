// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class SourceMode {
    AUTO,
    BREEZY_ONLY,
    OPEN_METEO_ONLY,
}

interface WeatherSettings {
    var mode: SourceMode
    var manualLat: Double
    var manualLon: Double
    var lastBreezyPlace: Place?
    var lastError: String?
}

class SharedPrefsWeatherSettings(context: Context) : WeatherSettings {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override var mode: SourceMode
        get() = prefs.getString(KEY_MODE, null)
            ?.let { runCatching { SourceMode.valueOf(it) }.getOrNull() }
            ?: SourceMode.AUTO
        set(value) {
            prefs.edit().putString(KEY_MODE, value.name).apply()
        }

    override var manualLat: Double
        get() = prefs.getString(KEY_MANUAL_LAT, null)?.toDoubleOrNull() ?: DEFAULT_LAT
        set(value) {
            prefs.edit().putString(KEY_MANUAL_LAT, value.toString()).apply()
        }

    override var manualLon: Double
        get() = prefs.getString(KEY_MANUAL_LON, null)?.toDoubleOrNull() ?: DEFAULT_LON
        set(value) {
            prefs.edit().putString(KEY_MANUAL_LON, value.toString()).apply()
        }

    override var lastBreezyPlace: Place?
        get() = prefs.getString(KEY_LAST_BREEZY_PLACE, null)
            ?.let { runCatching { json.decodeFromString<Place>(it) }.getOrNull() }
        set(value) {
            val editor = prefs.edit()
            if (value == null) editor.remove(KEY_LAST_BREEZY_PLACE)
            else editor.putString(KEY_LAST_BREEZY_PLACE, json.encodeToString(value))
            editor.apply()
        }

    override var lastError: String?
        get() = prefs.getString(KEY_LAST_ERROR, null)
        set(value) {
            val editor = prefs.edit()
            if (value == null) editor.remove(KEY_LAST_ERROR)
            else editor.putString(KEY_LAST_ERROR, value)
            editor.apply()
        }

    companion object {
        const val PREFS_NAME = "weather_settings"
        const val DEFAULT_LAT = 52.52
        const val DEFAULT_LON = 13.41
        private const val KEY_MODE = "mode"
        private const val KEY_MANUAL_LAT = "manual_lat"
        private const val KEY_MANUAL_LON = "manual_lon"
        private const val KEY_LAST_BREEZY_PLACE = "last_breezy_place"
        private const val KEY_LAST_ERROR = "last_error"
    }
}
