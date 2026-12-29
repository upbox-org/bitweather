// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context

sealed class RefreshResult {
    data class Success(
        val snapshot: WeatherSnapshot,
        val usedFallback: Boolean,
        val errors: List<String>,
    ) : RefreshResult()

    data class Failure(
        val errors: List<String>,
        val cached: WeatherSnapshot?,
    ) : RefreshResult()

    val snapshotOrCached: WeatherSnapshot?
        get() = when (this) {
            is Success -> snapshot
            is Failure -> cached
        }
}

/** Picks Breezy and/or Open-Meteo, persists the last good snapshot and keeps it on failure. */
class WeatherRepository(
    private val breezy: WeatherDataSource,
    private val openMeteo: WeatherDataSource,
    private val cache: WeatherCache,
    private val settings: WeatherSettings,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Last good snapshot; always returned even when stale or refresh failed. */
    fun cachedSnapshot(): WeatherSnapshot? = cache.read()

    fun isStale(snapshot: WeatherSnapshot, nowMillis: Long = clock()): Boolean {
        return Staleness.isStale(snapshot, nowMillis)
    }

    fun refresh(): RefreshResult {
        val chain = when (settings.mode) {
            SourceMode.AUTO -> listOf(breezy, openMeteo)
            SourceMode.BREEZY_ONLY -> listOf(breezy)
            SourceMode.OPEN_METEO_ONLY -> listOf(openMeteo)
        }

        val errors = mutableListOf<String>()
        var notLocated = false
        for (dataSource in chain) {
            val requestedPlace = if (dataSource.source == WeatherSource.OPEN_METEO) {
                settings.placeForOpenMeteo()
            } else {
                null
            }

            try {
                val snapshot = PlaceResolver.sanitizeSnapshot(dataSource.fetch(requestedPlace))
                if (dataSource.source == WeatherSource.BREEZY) {
                    settings.lastBreezyPlace = snapshot.place
                }
                try {
                    cache.write(snapshot)
                } catch (e: Exception) {
                    val label = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Error"
                    val message = e.message?.takeIf { it.isNotBlank() } ?: label
                    errors += "$CACHE_WRITE_ERROR: $message"
                    settings.lastError = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(
                        errors.joinToString(ERROR_SEPARATOR),
                    )
                    return RefreshResult.Failure(
                        errors = safeErrors(errors),
                        cached = cache.read(),
                    )
                }
                // Nothing to do for the user while Open-Meteo stands in for a missing location.
                val errorText = errors.joinToString(ERROR_SEPARATOR)
                    .takeIf { it.isNotEmpty() && !notLocated }
                settings.lastError = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(errorText)
                return RefreshResult.Success(
                    snapshot = snapshot,
                    usedFallback = errors.isNotEmpty(),
                    errors = safeErrors(errors),
                )
            } catch (e: Exception) {
                // Breezy named the place, so Open-Meteo is asked for that one.
                if (dataSource.source == WeatherSource.BREEZY && e is WeatherSourceException) {
                    e.place?.let { settings.lastBreezyPlace = PlaceResolver.sanitizePlace(it) }
                }
                if (e is BreezyNotLocatedException) notLocated = true
                val label = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Error"
                val message = e.message?.takeIf { it.isNotBlank() } ?: label
                errors += "${dataSource.source.name}: $message"
            }
        }

        val errorText = errors.joinToString(ERROR_SEPARATOR)
        settings.lastError = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(errorText)
        return RefreshResult.Failure(
            errors = safeErrors(errors),
            cached = cache.read(),
        )
    }

    private fun safeErrors(errors: List<String>): List<String> =
        errors.map { ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(it).orEmpty() }

    companion object {
        const val CACHE_WRITE_ERROR = "CACHE_WRITE_FAILED"
        private const val ERROR_SEPARATOR = " | "

        fun create(context: Context): WeatherRepository {
            val app = context.applicationContext
            return WeatherRepository(
                breezy = BreezySource(app),
                openMeteo = OpenMeteoSource(),
                cache = FileWeatherCache.forContext(app),
                settings = SharedPrefsWeatherSettings(app),
            )
        }
    }
}
