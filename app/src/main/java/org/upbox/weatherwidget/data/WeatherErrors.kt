// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/** Typed data-source failures surfaced to the repository and debug screen. */
sealed class WeatherSourceException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class ProviderAbsentException(
    message: String = "Breezy Weather provider is not installed",
) : WeatherSourceException(message)

class PermissionMissingException(
    val permission: String,
    val packageName: String,
) : WeatherSourceException(
    "Breezy permission $permission for $packageName is not granted",
)

class BreezyDataSharingDisabledException(
    message: String = "Breezy Weather data sharing is disabled for this app",
) : WeatherSourceException(message)

class EmptyDataException(
    message: String,
    cause: Throwable? = null,
) : WeatherSourceException(message, cause)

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
