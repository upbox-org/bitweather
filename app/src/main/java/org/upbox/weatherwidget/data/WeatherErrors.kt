// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/** Typed data-source failures surfaced to the repository and debug screen. */
sealed class WeatherSourceException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** The place the source had already named when it failed, or null. */
    var place: Place? = null
}

class ProviderAbsentException(
    message: String = "Breezy Weather provider is not installed",
    cause: Throwable? = null,
) : WeatherSourceException(message, cause)

class PermissionMissingException(
    val permission: String,
    val packageName: String,
) : WeatherSourceException(
    "Breezy permission $permission for $packageName is not granted",
)

class BreezyDataSharingDisabledException(
    message: String = "Breezy Weather data sharing is disabled for this app",
) : WeatherSourceException(message)

open class EmptyDataException(
    message: String,
    cause: Throwable? = null,
) : WeatherSourceException(message, cause)

/** Breezy knows the place, but its weather service forecasts too few days for the widget. */
class BreezyTooFewDaysException(
    days: Int,
    needed: Int,
) : EmptyDataException("Breezy weather has $days daily entries (need at least $needed)")

/** Breezy lists its first place, but has not found the phone yet. */
class BreezyNotLocatedException :
    EmptyDataException("Breezy Weather has not located this place yet")

/** Breezy knows the place, but has never loaded weather for it. */
class BreezyNoWeatherException :
    EmptyDataException("Breezy Weather has no weather for this place yet")

class BreezyIncompatibleException(
    val major: Int,
    val minor: Int?,
) : WeatherSourceException(
    "Breezy provider version $major.${minor ?: "?"} is not compatible (expected major 0)",
)

class NetworkException(
    message: String,
    cause: Throwable? = null,
) : WeatherSourceException(message, cause)

class HttpException(
    val statusCode: Int,
    message: String = "HTTP $statusCode",
) : WeatherSourceException(message)

class ParseException(
    message: String,
    cause: Throwable? = null,
) : WeatherSourceException(message, cause)
