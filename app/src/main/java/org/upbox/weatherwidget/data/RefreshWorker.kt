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
import java.util.concurrent.TimeUnit

class RefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val result = WeatherRepository.create(applicationContext).refresh()
        org.upbox.weatherwidget.WeatherWidgetProvider.updateAllWidgets(applicationContext)
        WeatherDataProvider.notifyChanged(applicationContext)
        return when {
            result is RefreshResult.Success -> Result.success()
            result is RefreshResult.Failure && result.cached != null -> Result.success()
            else -> Result.retry()
        }
    }
}

object RefreshPolicy {
    const val PERIODIC_INTERVAL_MINUTES = 30L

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
}

object RefreshScheduler {
    const val PERIODIC_WORK_NAME = "bitweather_weather_refresh_periodic"
    const val IMMEDIATE_WORK_NAME = "bitweather_weather_refresh_immediate"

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

    fun onWidgetAdded(context: Context) {
        schedulePeriodic(context)
        enqueueImmediate(context)
    }

    fun onSettingsChanged(context: Context) {
        schedulePeriodic(context)
        enqueueImmediate(context)
    }
}
