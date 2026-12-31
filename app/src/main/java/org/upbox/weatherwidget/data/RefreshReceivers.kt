// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Reschedules periodic refresh and refreshes immediately after boot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                val placed = org.upbox.weatherwidget.WidgetConfigState(context)
                org.upbox.weatherwidget.BitweatherWidgetProvider.widgetIds(context)
                    .forEach(placed::markPlaced)
            }
            RefreshScheduler.schedulePeriodic(context)
            RefreshScheduler.enqueueImmediate(context)
        }
    }
}

/**
 * Optional integration with Breezy Weather's Data sharing broadcast
 * ("Breezy Weather Location Update Notifier"): refresh when Breezy updates.
 * Every app can send this broadcast, so it only asks; the scheduler limits how often.
 */
class BreezyUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in BREEZY_UPDATE_ACTIONS) {
            RefreshScheduler.enqueueAfterBreezyUpdate(context)
        }
    }

    companion object {
        val BREEZY_UPDATE_ACTIONS: Set<String> = setOf(
            "org.breezyweather.ACTION_UPDATE_NOTIFIER",
            "org.breezyweather.debug.ACTION_UPDATE_NOTIFIER",
        )
    }
}
