// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@Serializable
private data class RawBreezyWeatherDatesDto(
    val daily: List<RawBreezyDailyDateDto?>? = null,
)

@Serializable
private data class RawBreezyDailyDateDto(
    val date: Long? = null,
)

/**
 * What Breezy is asked to open. [dailyIndex] counts in the list of [locationId],
 * Breezy's own id of that place (its `formattedId`). Without an id Breezy opens
 * its first place, so an index other than today never comes without one.
 */
data class BreezyForecastResolution(
    val variant: BreezyVariant,
    val dailyIndex: Int,
    val locationId: String? = null,
)

/**
 * Resolves one widget forecast ISO date to the index in Breezy's own raw
 * daily array at tap time.
 *
 * The raw provider JSON is read directly (no BreezyParser filtering): daily
 * entries that lack temperatures still occupy their index. Any unreadable or
 * incompatible provider or a missing date yields [TODAY], which Breezy's
 * DetailsViewModel maps to its today index.
 */
object BreezyForecastResolver {
    const val TODAY = -1

    /**
     * Blocks until Breezy's provider answers, which includes starting Breezy;
     * never call it on the main thread. Returns null if Breezy is not installed.
     */
    fun resolve(
        context: Context,
        targetDate: String,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? {
        val app = context.applicationContext
        val today = today(app, variants) ?: return null
        // The provider is unreadable without its dangerous read permission.
        if (!BreezyProviderAccess.hasPermission(app, today.variant)) return today
        return try {
            resolveNow(app, today, targetDate)
        } catch (_: Exception) {
            today
        }
    }

    /** Opens today without asking the provider; null if Breezy is not installed. */
    fun today(
        context: Context,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? {
        val app = context.applicationContext
        val installed = BreezyProviderAccess.installedVariants(app, variants)
        val variant = installed.firstOrNull { BreezyProviderAccess.hasPermission(app, it) }
            ?: installed.firstOrNull()
            ?: return null
        return BreezyForecastResolution(variant, TODAY)
    }

    private fun resolveNow(
        context: Context,
        today: BreezyForecastResolution,
        targetDate: String,
    ): BreezyForecastResolution {
        val variant = today.variant
        BreezyProviderAccess.requireCompatibleVersion(context, variant)
        val location = BreezyProviderAccess.queryPrimaryLocation(context, variant)
        if (location.id.isBlank()) return today
        val jsonText = BreezyProviderAccess.queryWeatherJson(context, variant, location.id)
        val rawDates = parseRawDailyDates(jsonText)
        // Breezy shows an empty page for a place without days, so do not ask for it.
        if (rawDates.isEmpty()) return today
        return today.copy(
            dailyIndex = indexForDate(rawDates, targetDate, location.timeZone),
            locationId = location.id,
        )
    }

    /** Reads raw `daily[].date` values in array order; entries are never dropped. */
    fun parseRawDailyDates(
        jsonText: String,
        json: Json = BreezyParser.defaultJson,
    ): List<Long?> = json.decodeFromString<RawBreezyWeatherDatesDto>(jsonText)
        .daily
        .orEmpty()
        .map { it?.date }

    /** Returns the first raw daily index whose local date is [targetDate], else [TODAY]. */
    fun indexForDate(
        rawDailyDates: List<Long?>,
        targetDate: String,
        timeZoneId: String,
    ): Int {
        val target = runCatching { LocalDate.parse(targetDate.trim()) }.getOrNull()
            ?: return TODAY
        val zone = zoneFor(timeZoneId)
        return rawDailyDates.indexOfFirst { millis ->
            millis != null &&
                Instant.ofEpochMilli(millis).atZone(zone).toLocalDate() == target
        }
    }

    fun localDate(millis: Long, timeZoneId: String): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zoneFor(timeZoneId)).toLocalDate()

    private fun zoneFor(timeZoneId: String): ZoneId = try {
        ZoneId.of(timeZoneId)
    } catch (_: DateTimeException) {
        ZoneOffset.UTC
    }
}
