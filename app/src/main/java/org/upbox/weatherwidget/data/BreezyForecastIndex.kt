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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@Serializable
private data class RawBreezyWeatherDatesDto(
    val daily: List<RawBreezyDailyDateDto?>? = null,
)

@Serializable
private data class RawBreezyDailyDateDto(
    val date: Long? = null,
)

data class BreezyForecastResolution(
    val variant: BreezyVariant,
    val dailyIndex: Int,
)

/**
 * Resolves one widget forecast ISO date to the index in Breezy's own raw
 * daily array at tap time.
 *
 * The raw provider JSON is read directly (no BreezyParser filtering): daily
 * entries that lack temperatures still occupy their index. Any unreadable,
 * incompatible or slow (> [TIMEOUT_MILLIS]) provider or a missing date yields
 * -1, which Breezy's DetailsViewModel maps to its today index.
 */
object BreezyForecastResolver {
    const val TIMEOUT_MILLIS = 1000L

    fun resolve(
        context: Context,
        targetDate: String,
        timeoutMillis: Long = TIMEOUT_MILLIS,
        variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    ): BreezyForecastResolution? {
        val app = context.applicationContext
        val installed = BreezyProviderAccess.installedVariants(app, variants)
        if (installed.isEmpty()) return null
        val variant = installed.firstOrNull { BreezyProviderAccess.hasPermission(app, it) }
            ?: installed.first()
        if (!BreezyProviderAccess.hasPermission(app, variant)) {
            // Provider unreadable without its dangerous read permission.
            return BreezyForecastResolution(variant, -1)
        }

        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "breezy-forecast-index").apply { isDaemon = true }
        }
        val future = executor.submit<Int> {
            try {
                resolveNow(app, variant, targetDate)
            } catch (_: Exception) {
                -1
            }
        }
        val index = try {
            future.get(timeoutMillis.coerceAtLeast(1L), TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            -1
        } catch (_: Exception) {
            -1
        } finally {
            executor.shutdownNow()
        }
        return BreezyForecastResolution(variant, index)
    }

    private fun resolveNow(
        context: Context,
        variant: BreezyVariant,
        targetDate: String,
    ): Int {
        BreezyProviderAccess.requireCompatibleVersion(context, variant)
        val location = BreezyProviderAccess.queryPrimaryLocation(context, variant)
        val jsonText = BreezyProviderAccess.queryWeatherJson(context, variant, location.id)
        val rawDates = parseRawDailyDates(jsonText)
        return indexForDate(rawDates, targetDate, location.timeZone)
    }

    /** Reads raw `daily[].date` values in array order; entries are never dropped. */
    fun parseRawDailyDates(
        jsonText: String,
        json: Json = BreezyParser.defaultJson,
    ): List<Long?> = json.decodeFromString<RawBreezyWeatherDatesDto>(jsonText)
        .daily
        .orEmpty()
        .map { it?.date }

    /** Returns the first raw daily index whose local date is [targetDate], else -1. */
    fun indexForDate(
        rawDailyDates: List<Long?>,
        targetDate: String,
        timeZoneId: String,
    ): Int {
        val target = runCatching { LocalDate.parse(targetDate.trim()) }.getOrNull()
            ?: return -1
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
