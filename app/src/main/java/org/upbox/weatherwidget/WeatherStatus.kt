// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.text.format.DateFormat
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Plain-language weather status shared by the main and settings screens. */
object WeatherStatus {

    /** Message of BreezyTooFewDaysException; Open-Meteo words its own differently. */
    private val TOO_FEW_BREEZY_DAYS = Regex("breezy weather has \\d+ daily entries")

    enum class FailureReason {
        NETWORK,
        SOURCE_UNREACHABLE,
        INVALID_DATA,
        CACHE_WRITE,
        BREEZY_NOT_INSTALLED,
        BREEZY_PERMISSION,
        BREEZY_SHARING_OFF,
        BREEZY_VERSION,
        BREEZY_TOO_FEW_DAYS,
        BREEZY_NOT_LOCATED,
        BREEZY_NO_WEATHER,
        BREEZY_OTHER,
        OTHER,
    }

    fun failureReason(lastError: String?): FailureReason? {
        val text = lastError?.takeIf { it.isNotBlank() } ?: return null
        val lower = text.lowercase(Locale.US)
        return when {
            WeatherRepository.CACHE_WRITE_ERROR in text -> FailureReason.CACHE_WRITE
            "network error" in lower ||
                "unable to resolve host" in lower ||
                "failed to connect" in lower ||
                "timeout" in lower ||
                "timed out" in lower -> FailureReason.NETWORK
            "no breezy weather installation" in lower ||
                "breezy weather provider is not installed" in lower ||
                "providerabsent" in lower -> FailureReason.BREEZY_NOT_INSTALLED
            "permissionmissing" in lower ||
                "read_provider" in lower -> FailureReason.BREEZY_PERMISSION
            "data sharing" in lower -> FailureReason.BREEZY_SHARING_OFF
            "breezyincompatible" in lower ||
                "not compatible" in lower ||
                "version" in lower && "breezy" in lower -> FailureReason.BREEZY_VERSION
            TOO_FEW_BREEZY_DAYS in lower -> FailureReason.BREEZY_TOO_FEW_DAYS
            "breezy weather has not located" in lower -> FailureReason.BREEZY_NOT_LOCATED
            "breezy weather has no weather" in lower -> FailureReason.BREEZY_NO_WEATHER
            "breezy" in lower -> FailureReason.BREEZY_OTHER
            "http " in lower -> FailureReason.SOURCE_UNREACHABLE
            "parse" in lower ||
                "invalid" in lower ||
                "empty" in lower -> FailureReason.INVALID_DATA
            else -> FailureReason.OTHER
        }
    }

    /**
     * Complete error text or the part to show. In automatic mode while Breezy
     * is not connected, Breezy's own errors are ignored because Settings
     * already explains Breezy's state with the Allow access button. Diagnostics
     * still read the stored [lastError] directly.
     */
    fun effectiveError(
        mode: SourceMode,
        lastError: String?,
        breezyConnected: Boolean,
    ): String? {
        val text = lastError?.takeIf { it.isNotBlank() } ?: return null
        if (mode != SourceMode.AUTO || breezyConnected) return text
        return text.split(" | ")
            .filterNot { it.trimStart().startsWith("BREEZY:", ignoreCase = true) }
            .joinToString(" | ")
            .takeIf { it.isNotBlank() }
    }

    fun failureSentence(context: Context, lastError: String?): String? {
        val reason = failureReason(lastError) ?: return null
        val resId = when (reason) {
            FailureReason.NETWORK -> R.string.failure_network
            FailureReason.SOURCE_UNREACHABLE -> R.string.failure_source_unreachable
            FailureReason.INVALID_DATA -> R.string.failure_invalid_data
            FailureReason.CACHE_WRITE -> R.string.failure_cache_write
            FailureReason.BREEZY_NOT_INSTALLED -> R.string.failure_breezy_not_installed
            FailureReason.BREEZY_PERMISSION -> R.string.failure_breezy_permission
            FailureReason.BREEZY_SHARING_OFF -> R.string.failure_breezy_sharing
            FailureReason.BREEZY_VERSION -> R.string.failure_breezy_version
            FailureReason.BREEZY_TOO_FEW_DAYS -> R.string.failure_breezy_too_few_days
            FailureReason.BREEZY_NOT_LOCATED -> R.string.failure_breezy_not_located
            FailureReason.BREEZY_NO_WEATHER -> R.string.failure_breezy_no_weather
            FailureReason.BREEZY_OTHER -> R.string.failure_breezy_other
            FailureReason.OTHER -> R.string.failure_other
        }
        return context.getString(resId)
    }

    fun searchFailureSentence(context: Context, error: Throwable): String {
        val technical = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        val resId = when (failureReason("OPEN_METEO: $technical")) {
            FailureReason.NETWORK -> R.string.failure_network
            FailureReason.SOURCE_UNREACHABLE -> R.string.failure_source_unreachable
            FailureReason.INVALID_DATA -> R.string.failure_invalid_data
            else -> R.string.config_place_search_failed
        }
        return context.getString(resId)
    }

    fun sourceLabel(context: Context, source: WeatherSource): String = when (source) {
        WeatherSource.BREEZY -> context.getString(R.string.main_source_breezy)
        WeatherSource.OPEN_METEO -> context.getString(R.string.main_source_open_meteo)
    }

    fun statusLine(
        context: Context,
        snapshot: WeatherSnapshot?,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (snapshot == null) return context.getString(R.string.main_no_weather)
        val place = PlaceDisplay.displayName(snapshot.place)
        val time = formatTime(context, snapshot.updatedAt)
        val source = sourceLabel(context, snapshot.source)
        val zone = ZoneId.systemDefault()
        val updatedDay = Instant.ofEpochMilli(snapshot.updatedAt).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        if (updatedDay == today) {
            return context.getString(R.string.main_weather_status, place, time, source)
        }
        val date = formatDate(context, snapshot.updatedAt)
        return context.getString(R.string.main_weather_status_dated, place, date, time, source)
    }

    fun formatDate(context: Context, millis: Long): String {
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        val pattern = DateFormat.getBestDateTimePattern(locale, "d MMM")
        val format = SimpleDateFormat(pattern, locale)
        format.timeZone = TimeZone.getDefault()
        return format.format(Date(millis))
    }

    fun formatTime(context: Context, millis: Long): String {
        val is24Hour = DateFormat.is24HourFormat(context)
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        val format = SimpleDateFormat(pattern, locale)
        format.timeZone = TimeZone.getDefault()
        return format.format(Date(millis))
    }
}
