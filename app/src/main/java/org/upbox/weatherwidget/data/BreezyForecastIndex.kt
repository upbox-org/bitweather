// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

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
 * [startPage] asks for Breezy's normal start page instead. [mainPage] opens
 * Breezy's main page at [locationId] instead of a forecast day.
 */
data class BreezyForecastResolution(
    val variant: BreezyVariant,
    val dailyIndex: Int,
    val locationId: String? = null,
    val startPage: Boolean = false,
    val mainPage: Boolean = false,
)

/**
 * Resolves widget taps to Breezy's own pages at tap time.
 *
 * The raw provider JSON is read directly (no BreezyParser filtering): daily
 * entries that lack temperatures still occupy their index. Any unreadable or
 * incompatible provider or a missing date yields [TODAY], which Breezy's
 * DetailsViewModel maps to its today index.
 *
 * Weather from Open-Meteo belongs to a place of bitweather, not of Breezy. The
 * day or page then opens in Breezy's nearest place within [NEAR_PLACE_KM]. If
 * none is known, also without the read permission or an answer, Breezy's start
 * page opens: the page of a day does not say which place it shows.
 */
object BreezyForecastResolver {
    const val TODAY = -1
    const val NEAR_PLACE_KM = 30.0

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
        val withoutAnswer = withoutAnswer(app, variants) ?: return null
        // The provider is unreadable without its dangerous read permission.
        if (!BreezyProviderAccess.hasPermission(app, withoutAnswer.variant)) return withoutAnswer
        return try {
            resolveNow(app, withoutAnswer, targetDate)
        } catch (_: Exception) {
            withoutAnswer
        }
    }

    /** Resolves a place or current-weather tap to Breezy's main page at that place. */
    fun resolvePlace(
        context: Context,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? {
        val app = context.applicationContext
        val withoutAnswer = withoutAnswer(app, variants) ?: return null
        val start = withoutAnswer.copy(startPage = true, mainPage = true)
        if (!BreezyProviderAccess.hasPermission(app, withoutAnswer.variant)) return start
        return try {
            BreezyProviderAccess.requireCompatibleVersion(app, withoutAnswer.variant)
            val location = locationFor(app, withoutAnswer.variant)
            if (location == null || location.id.isBlank()) {
                start
            } else {
                BreezyForecastResolution(
                    variant = withoutAnswer.variant,
                    dailyIndex = TODAY,
                    locationId = location.id,
                    startPage = false,
                    mainPage = true,
                )
            }
        } catch (_: Exception) {
            start
        }
    }

    /** Resolves the detail row to Breezy's page of today for the widget's place. */
    fun resolveToday(
        context: Context,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? {
        val app = context.applicationContext
        val withoutAnswer = withoutAnswer(app, variants) ?: return null
        val fallback = withoutAnswer.copy(dailyIndex = TODAY, mainPage = false)
        if (!BreezyProviderAccess.hasPermission(app, withoutAnswer.variant)) return fallback
        return try {
            BreezyProviderAccess.requireCompatibleVersion(app, withoutAnswer.variant)
            val location = locationFor(app, withoutAnswer.variant)
            if (location == null || location.id.isBlank()) {
                fallback
            } else {
                BreezyForecastResolution(
                    variant = withoutAnswer.variant,
                    dailyIndex = TODAY,
                    locationId = location.id,
                    startPage = false,
                    mainPage = false,
                )
            }
        } catch (_: Exception) {
            fallback
        }
    }

    /** What to open when Breezy says nothing useful; null if Breezy is not installed. */
    fun withoutAnswer(
        context: Context,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? {
        val app = context.applicationContext
        val installed = BreezyProviderAccess.installedVariants(app, variants)
        val variant = installed.firstOrNull { BreezyProviderAccess.hasPermission(app, it) }
            ?: installed.firstOrNull()
            ?: return null
        return BreezyForecastResolution(variant, TODAY, startPage = openMeteoPlace(app) != null)
    }

    /** Place tap fallback used when the provider does not answer within the limit. */
    fun placeWithoutAnswer(
        context: Context,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? =
        withoutAnswer(context, variants)?.copy(startPage = true, mainPage = true)

    /** Detail tap fallback used when the provider does not answer within the limit. */
    fun todayWithoutAnswer(
        context: Context,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? =
        withoutAnswer(context, variants)?.copy(dailyIndex = TODAY, mainPage = false)

    /** The widget's place if its weather came from Open-Meteo, else null. */
    private fun openMeteoPlace(context: Context): Place? =
        FileWeatherCache.forContext(context).read()
            ?.takeIf { it.source == WeatherSource.OPEN_METEO }
            ?.place

    /** The place whose list the tapped day belongs to, or null if Breezy has none. */
    private fun locationFor(
        context: Context,
        variant: BreezyVariant,
    ): BreezyProviderAccess.LocationRow? {
        val place = openMeteoPlace(context)
            ?: return BreezyProviderAccess.queryPrimaryLocation(context, variant)
        fun distance(row: BreezyProviderAccess.LocationRow) =
            PlaceResolver.distanceKm(place.lat, place.lon, row.lat, row.lon)
        return BreezyProviderAccess.queryLocations(context, variant)
            .filter { distance(it) <= NEAR_PLACE_KM }
            .minByOrNull { distance(it) }
    }

    private fun resolveNow(
        context: Context,
        withoutAnswer: BreezyForecastResolution,
        targetDate: String,
    ): BreezyForecastResolution {
        val variant = withoutAnswer.variant
        BreezyProviderAccess.requireCompatibleVersion(context, variant)
        val location = locationFor(context, variant)
        if (location == null || location.id.isBlank()) return withoutAnswer
        val jsonText = BreezyProviderAccess.queryWeatherJson(context, variant, location.id)
        val rawDates = parseRawDailyDates(jsonText)
        // Breezy shows an empty page for a place without days, so do not ask for it.
        if (rawDates.isEmpty()) return withoutAnswer
        return withoutAnswer.copy(
            dailyIndex = indexForDate(rawDates, targetDate, location.timeZone),
            locationId = location.id,
            startPage = false,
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
        val zone = BreezyParser.zoneFor(timeZoneId)
        return rawDailyDates.indexOfFirst { millis ->
            millis != null &&
                Instant.ofEpochMilli(millis).atZone(zone).toLocalDate() == target
        }
    }

    fun localDate(millis: Long, timeZoneId: String): LocalDate =
        Instant.ofEpochMilli(millis).atZone(BreezyParser.zoneFor(timeZoneId)).toLocalDate()
}
