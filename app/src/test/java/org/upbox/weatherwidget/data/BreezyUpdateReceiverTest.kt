// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import android.content.Intent
import androidx.work.Configuration
import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.coroutines.EmptyCoroutineContext

/** Every app can send Breezy's update broadcast, so it must not decide how often we load. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BreezyUpdateReceiverTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val minute = 60_000L

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        WorkManager.getInstance(context).cancelAllWork().result.get()
        SharedPrefsWeatherSettings(context).mode = SourceMode.BREEZY_ONLY
    }

    private fun broadcast() = BreezyUpdateReceiver()
        .onReceive(context, Intent("org.breezyweather.ACTION_UPDATE_NOTIFIER"))

    private fun refreshNow() {
        val params = WorkerParameters::class.java.declaredConstructors.single().newInstance(
            UUID.randomUUID(), Data.EMPTY, emptySet<String>(), WorkerParameters.RuntimeExtras(), 0, 0,
            Executors.newSingleThreadExecutor(), EmptyCoroutineContext, null, null, null, null,
        ) as WorkerParameters
        RefreshWorker(context, params).doWork()
    }

    /** Refreshes asked for by broadcasts that were not cancelled. */
    private fun refreshes(): List<WorkInfo> = WorkManager.getInstance(context)
        .getWorkInfosByTag(RefreshWorker::class.java.name).get()
        .filter { it.state != WorkInfo.State.CANCELLED }

    private fun assertOnePostponed(name: String) {
        val waiting = refreshes().single()
        assertEquals(name, WorkInfo.State.ENQUEUED, waiting.state)
        assertTrue("$name: ${waiting.initialDelayMillis}", waiting.initialDelayMillis in 4 * minute..5 * minute)
    }

    @Test
    fun `broadcasts right after a refresh cause a single later one`() {
        refreshNow()
        repeat(20) { broadcast() }
        assertOnePostponed("many broadcasts")
    }

    @Test
    fun `update that arrives while a refresh runs is not lost`() {
        refreshNow()
        broadcast()
        val first = refreshes().single().id
        // The postponed refresh starts and has already read Breezy when the next update comes.
        Thread.sleep(5)
        refreshNow()
        broadcast()
        assertOnePostponed("second update")
        assertTrue("a new refresh, not the running one", refreshes().single().id != first)
    }

    @Test
    fun `broadcast long after the last refresh is answered at once`() {
        for (age in listOf(5 * minute, 40 * minute, -40 * minute)) {
            context.getSharedPreferences("bitweather_refresh", Context.MODE_PRIVATE).edit()
                .putLong("last_attempt", System.currentTimeMillis() - age).commit()
            WorkManager.getInstance(context).cancelAllWork().result.get()
            broadcast()
            assertEquals("$age", 0L, refreshes().last().initialDelayMillis)
        }
    }

    @Test
    fun `other broadcasts are ignored`() {
        BreezyUpdateReceiver().onReceive(context, Intent("org.example.OTHER"))
        assertTrue(refreshes().isEmpty())
    }
}
