// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import androidx.work.Configuration
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.coroutines.EmptyCoroutineContext
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RefreshWorkerRetryTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        SharedPrefsWeatherSettings(context).mode = SourceMode.BREEZY_ONLY
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Berlin", 52.52, 13.41),
                current = Current(8.0, Condition.CLOUDY, false),
                daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.RAIN)),
                updatedAt = 1_797_883_320_000L,
                source = WeatherSource.OPEN_METEO,
            ),
        )
    }

    private fun worker(inputData: Data): RefreshWorker {
        val params = WorkerParameters::class.java.declaredConstructors.single().newInstance(
            UUID.randomUUID(),
            inputData,
            emptySet<String>(),
            WorkerParameters.RuntimeExtras(),
            0,
            0,
            Executors.newSingleThreadExecutor(),
            EmptyCoroutineContext,
            null,
            null,
            null,
            null,
        ) as WorkerParameters
        return RefreshWorker(context, params)
    }

    @Test
    fun `cached failure retries only when retry input is set`() {
        val normal = worker(Data.EMPTY).doWork()
        assertTrue("cached failure without retry should finish", normal is ListenableWorker.Result.Success)
        val retryData = Data.Builder().putBoolean("retry", true).build()
        val retried = worker(retryData).doWork()
        assertTrue("cached failure with retry should retry", retried is ListenableWorker.Result.Retry)
    }
}
