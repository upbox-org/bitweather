// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit

class RefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        // Before Breezy is read: an update that arrives from now on needs another refresh.
        RefreshAttempts.record(applicationContext)
        val retry = inputData.getBoolean(RefreshScheduler.INPUT_RETRY, false)
        val result = WeatherRepository.create(applicationContext).refresh()
        WeatherDataProvider.notifyChanged(applicationContext)
        org.upbox.weatherwidget.BitweatherWidgetProvider.updateAllWidgets(applicationContext)
        return when {
            result is RefreshResult.Success -> Result.success()
            result is RefreshResult.Failure && result.cached != null && !retry ->
                Result.success()
            else -> Result.retry()
        }
    }
}

/** When a [RefreshWorker] last started, successful or not. */
internal object RefreshAttempts {
    private const val PREFS_NAME = "bitweather_refresh"
    private const val KEY_LAST_ATTEMPT = "last_attempt"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun lastMillis(context: Context): Long = prefs(context).getLong(KEY_LAST_ATTEMPT, 0L)

    fun record(context: Context) =
        prefs(context).edit().putLong(KEY_LAST_ATTEMPT, System.currentTimeMillis()).apply()
}

object RefreshPolicy {
    const val PERIODIC_INTERVAL_MINUTES = 30L

    /** Broadcasts of other apps start at most one refresh in this time. */
    const val BROADCAST_GAP_MILLIS = 5 * 60_000L

    /** How long a refresh asked for by a broadcast has to wait after the last attempt. */
    fun broadcastDelayMillis(lastAttemptMillis: Long, nowMillis: Long): Long {
        val age = nowMillis - lastAttemptMillis
        // A negative age means that the clock was set back.
        return if (age in 0 until BROADCAST_GAP_MILLIS) BROADCAST_GAP_MILLIS - age else 0L
    }

    /** Only Open-Meteo-only mode requires WorkManager to wait for a network. */
    fun requiresNetworkConstraint(mode: SourceMode): Boolean {
        return mode == SourceMode.OPEN_METEO_ONLY
    }

    fun constraints(mode: SourceMode): Constraints {
        val builder = Constraints.Builder()
        if (requiresNetworkConstraint(mode)) {
            builder.setRequiredNetworkType(NetworkType.CONNECTED)
        }
        return builder.build()
    }

    /** Place changes need a network in automatic and Open-Meteo-only modes. */
    fun requiresNetworkConstraintAfterPlaceChange(mode: SourceMode): Boolean =
        mode != SourceMode.BREEZY_ONLY

    fun placeChangeConstraints(mode: SourceMode): Constraints {
        val builder = Constraints.Builder()
        if (requiresNetworkConstraintAfterPlaceChange(mode)) {
            builder.setRequiredNetworkType(NetworkType.CONNECTED)
        }
        return builder.build()
    }
}

object RefreshScheduler {
    const val PERIODIC_WORK_NAME = "bitweather_weather_refresh_periodic"
    const val IMMEDIATE_WORK_NAME = "bitweather_weather_refresh_immediate"
    const val PLACE_WORK_NAME = "bitweather_weather_refresh_place"
    const val BROADCAST_WORK_NAME = "bitweather_weather_refresh_broadcast"
    const val INPUT_RETRY = "retry"

    /** The attempt after which a refresh for broadcasts is already waiting. */
    @Volatile
    private var waitingAfterAttempt: Long? = null

    fun schedulePeriodic(context: Context, mode: SourceMode? = null) {
        val app = context.applicationContext
        val effectiveMode = mode ?: SharedPrefsWeatherSettings(app).mode
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(
            RefreshPolicy.PERIODIC_INTERVAL_MINUTES,
            TimeUnit.MINUTES,
        )
            .setConstraints(RefreshPolicy.constraints(effectiveMode))
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun enqueueImmediate(context: Context, mode: SourceMode? = null) {
        val app = context.applicationContext
        val effectiveMode = mode ?: SharedPrefsWeatherSettings(app).mode
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(RefreshPolicy.constraints(effectiveMode))
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /**
     * Refreshes because Breezy says that it has new weather. Shortly after another
     * attempt the refresh is postponed, never dropped. One that is already waiting
     * covers every update until it starts, because it reads Breezy only then.
     */
    fun enqueueAfterBreezyUpdate(context: Context) {
        val app = context.applicationContext
        val lastAttempt = RefreshAttempts.lastMillis(app)
        if (waitingAfterAttempt == lastAttempt) return
        val delay = RefreshPolicy.broadcastDelayMillis(lastAttempt, System.currentTimeMillis())
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(RefreshPolicy.constraints(SharedPrefsWeatherSettings(app).mode))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(
            BROADCAST_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        waitingAfterAttempt = lastAttempt
    }

    fun enqueueAfterPlaceChange(context: Context, delayMillis: Long): UUID {
        val app = context.applicationContext
        val mode = SharedPrefsWeatherSettings(app).mode
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(RefreshPolicy.placeChangeConstraints(mode))
            .setInputData(workDataOf(INPUT_RETRY to true))
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(
            PLACE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return request.id
    }

    fun cancelPlaceRetry(context: Context, id: UUID) {
        WorkManager.getInstance(context.applicationContext).cancelWorkById(id)
    }

    fun cancelImmediate(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(IMMEDIATE_WORK_NAME)
    }

    fun onSettingsChanged(context: Context) {
        schedulePeriodic(context)
        enqueueImmediate(context)
    }
}
