// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/**
 * Own client-side constants for the Breezy Weather data-sharing ContentProvider.
 *
 * These values are interoperable contract facts documented in
 * docs/BREEZY_PROVIDER.md; no Breezy code is copied.
 */
data class BreezyVariant(
    val label: String,
    val packageName: String,
) {
    val authority: String
        get() = "$packageName.provider.weather"

    val readPermission: String
        get() = "$packageName.READ_PROVIDER"

    fun contentUri(path: String): String = "content://$authority/$path"
}

object BreezyContract {
    const val PACKAGE_STANDARD = "org.breezyweather"
    const val PACKAGE_DEBUG = "org.breezyweather.debug"

    /** Standard and freenet flavors share org.breezyweather; debug adds .debug. */
    val VARIANTS: List<BreezyVariant> = listOf(
        BreezyVariant("standard/freenet", PACKAGE_STANDARD),
        BreezyVariant("debug", PACKAGE_DEBUG),
    )

    const val PATH_VERSION = "version"
    const val PATH_LOCATIONS = "locations"
    const val PATH_WEATHER = "weather"

    const val COLUMN_ID = "id"
    const val COLUMN_LATITUDE = "latitude"
    const val COLUMN_LONGITUDE = "longitude"
    const val COLUMN_IS_CURRENT_POSITION = "is_current_position"
    const val COLUMN_TIMEZONE = "timezone"
    const val COLUMN_CUSTOM_NAME = "custom_name"
    const val COLUMN_CITY = "city"
    const val COLUMN_DISTRICT = "district"
    const val COLUMN_ADMIN1 = "admin1"
    const val COLUMN_ADMIN2 = "admin2"
    const val COLUMN_ADMIN3 = "admin3"
    const val COLUMN_ADMIN4 = "admin4"
    const val COLUMN_COUNTRY = "country"
    const val COLUMN_WEATHER = "weather"
    const val COLUMN_VERSION_MAJOR = "major"
    const val COLUMN_VERSION_MINOR = "minor"

    const val SUPPORTED_MAJOR_VERSION = 0
    const val LOCATIONS_LIMIT = 5

    /** Breezy WeatherCode ids from WeatherCode.kt at the documented commit. */
    val WEATHER_CODES: List<String> = listOf(
        "clear",
        "partly_cloudy",
        "cloudy",
        "rain",
        "snow",
        "wind",
        "fog",
        "haze",
        "sleet",
        "hail",
        "thunder",
        "thunderstorm",
    )
}
