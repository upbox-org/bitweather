// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import android.content.Intent
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BootReceiverTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        WorkManager.getInstance(context).cancelAllWork().result.get()
        // The network constraint keeps the immediate request ENQUEUED. In
        // BREEZY_ONLY it has no constraint, and the test application's executor
        // only blocks the worker, not WorkManager marking it RUNNING first.
        SharedPrefsWeatherSettings(context).mode = SourceMode.OPEN_METEO_ONLY
    }

    private fun receive(action: String) =
        BootReceiver().onReceive(context, Intent(action))

    private fun activeWork(name: String): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()
            .filter { it.state != WorkInfo.State.CANCELLED }

    @Test
    fun `package replaced schedules one immediate refresh and keeps periodic work`() {
        receive(Intent.ACTION_MY_PACKAGE_REPLACED)
        val periodic = activeWork(RefreshScheduler.PERIODIC_WORK_NAME)
        assertEquals("one periodic refresh after an app update", 1, periodic.size)
        assertEquals(WorkInfo.State.ENQUEUED, periodic.single().state)
        val immediate = activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME)
        assertEquals("one immediate refresh after an app update", 1, immediate.size)
        assertEquals(WorkInfo.State.ENQUEUED, immediate.single().state)
    }

    @Test
    fun `boot completed still schedules one immediate refresh and periodic work`() {
        receive(Intent.ACTION_BOOT_COMPLETED)
        assertEquals(1, activeWork(RefreshScheduler.PERIODIC_WORK_NAME).size)
        assertEquals(1, activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME).size)
    }

    @Test
    fun `unknown action does nothing`() {
        receive("org.example.OTHER")
        assertTrue(activeWork(RefreshScheduler.PERIODIC_WORK_NAME).isEmpty())
        assertTrue(activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME).isEmpty())
    }

    @Test
    fun `merged manifest registers package replaced for BootReceiver`() {
        val packageManager = context.packageManager
        val matches = packageManager.queryBroadcastReceivers(
            Intent(Intent.ACTION_MY_PACKAGE_REPLACED).setPackage(context.packageName),
            0,
        )
        assertTrue(
            "MY_PACKAGE_REPLACED must reach BootReceiver: $matches",
            matches.any { it.activityInfo?.name == BootReceiver::class.java.name },
        )
        val boot = packageManager.queryBroadcastReceivers(
            Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(context.packageName),
            0,
        )
        assertTrue(
            "BOOT_COMPLETED must reach BootReceiver: $boot",
            boot.any { it.activityInfo?.name == BootReceiver::class.java.name },
        )
    }
}
