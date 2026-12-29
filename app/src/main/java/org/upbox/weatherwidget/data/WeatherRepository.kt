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

    private data class Question(
        val mode: SourceMode,
        val manualPlaceChosen: Boolean,
        val manualPlace: Place,
    )

    private sealed interface Attempt {
        data class Stored(val result: RefreshResult) : Attempt
        data object Restart : Attempt
    }

    /** Last good snapshot; always returned even when stale or refresh failed. */
    fun cachedSnapshot(): WeatherSnapshot? = cache.read()

    fun isStale(snapshot: WeatherSnapshot, nowMillis: Long = clock()): Boolean {
        return Staleness.isStale(snapshot, nowMillis)
    }

    fun refresh(): RefreshResult {
        repeat(MAX_ROUNDS) {
            when (val attempt = refreshRound()) {
                is Attempt.Stored -> return attempt.result
                Attempt.Restart -> Unit
            }
        }
        return RefreshResult.Failure(errors = emptyList(), cached = cache.read())
    }

    private fun refreshRound(): Attempt {
        val (question, startStored) = synchronized(STORE_LOCK) {
            Question(settings.mode, settings.manualPlaceChosen, settings.manualPlace()) to
                storedAnswers
        }
        val chain = when (question.mode) {
            SourceMode.AUTO -> listOf(breezy, openMeteo)
            SourceMode.BREEZY_ONLY -> listOf(breezy)
            SourceMode.OPEN_METEO_ONLY -> listOf(openMeteo)
        }

        val errors = mutableListOf<String>()
        var notLocated = false
        var lastOpenMeteoPlace: Place? = null
        for (dataSource in chain) {
            val stale = synchronized(STORE_LOCK) { !questionMatches(question, null) }
            if (stale) return Attempt.Restart
            val requestedPlace = if (dataSource.source == WeatherSource.OPEN_METEO) {
                settings.placeForOpenMeteo().also { lastOpenMeteoPlace = it }
            } else {
                null
            }

            try {
                val snapshot = PlaceResolver.sanitizeSnapshot(dataSource.fetch(requestedPlace))
                return synchronized(STORE_LOCK) {
                    if (!questionMatches(question, requestedPlace)) {
                        return@synchronized Attempt.Restart
                    }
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
                        return@synchronized Attempt.Stored(
                            RefreshResult.Failure(
                                errors = safeErrors(errors),
                                cached = cache.read(),
                            ),
                        )
                    }
                    storedAnswers++
                    // Nothing to do for the user while Open-Meteo stands in for a missing location.
                    val errorText = errors.joinToString(ERROR_SEPARATOR)
                        .takeIf { it.isNotEmpty() && !notLocated }
                    settings.lastError = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(errorText)
                    Attempt.Stored(
                        RefreshResult.Success(
                            snapshot = snapshot,
                            usedFallback = errors.isNotEmpty(),
                            errors = safeErrors(errors),
                        ),
                    )
                }
            } catch (e: Exception) {
                val failedPlace = if (
                    dataSource.source == WeatherSource.BREEZY && e is WeatherSourceException
                ) {
                    e.place?.let(PlaceResolver::sanitizePlace)
                } else {
                    null
                }
                val restart = synchronized(STORE_LOCK) {
                    if (!questionMatches(question, requestedPlace)) {
                        return@synchronized true
                    }
                    if (failedPlace != null) {
                        settings.lastBreezyPlace = failedPlace
                    }
                    false
                }
                if (restart) return Attempt.Restart
                if (e is BreezyNotLocatedException) notLocated = true
                val label = e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "Error"
                val message = e.message?.takeIf { it.isNotBlank() } ?: label
                errors += "${dataSource.source.name}: $message"
            }
        }

        return synchronized(STORE_LOCK) {
            if (!questionMatches(question, lastOpenMeteoPlace)) {
                return@synchronized Attempt.Restart
            }
            if (storedAnswers != startStored) {
                val cached = cache.read()
                if (cached != null) {
                    return@synchronized Attempt.Stored(
                        RefreshResult.Success(
                            snapshot = cached,
                            usedFallback = false,
                            errors = emptyList(),
                        ),
                    )
                }
            }
            val errorText = errors.joinToString(ERROR_SEPARATOR)
            settings.lastError = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(errorText)
            Attempt.Stored(
                RefreshResult.Failure(
                    errors = safeErrors(errors),
                    cached = cache.read(),
                ),
            )
        }
    }

    private fun questionMatches(
        question: Question,
        requestedOpenMeteoPlace: Place?,
    ): Boolean {
        val current = Question(settings.mode, settings.manualPlaceChosen, settings.manualPlace())
        if (current != question) return false
        return requestedOpenMeteoPlace == null ||
            settings.placeForOpenMeteo() == requestedOpenMeteoPlace
    }

    private fun safeErrors(errors: List<String>): List<String> =
        errors.map { ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(it).orEmpty() }

    companion object {
        const val CACHE_WRITE_ERROR = "CACHE_WRITE_FAILED"
        private const val ERROR_SEPARATOR = " | "
        private const val MAX_ROUNDS = 3

        private val STORE_LOCK = Any()
        private var storedAnswers = 0L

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
