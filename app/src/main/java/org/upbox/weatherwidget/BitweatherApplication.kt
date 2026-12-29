// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Application
import android.content.res.Configuration

/**
 * Redraws placed widgets with the current locale/settings whenever the app
 * process starts or its configuration (for example an app-specific locale)
 * changes. Widget broadcasts also update directly; this closes the gap for
 * configuration-only changes delivered to the application process.
 */
open class BitweatherApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        refreshWidgetsIfPresent()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshWidgetsIfPresent()
    }

    private fun refreshWidgetsIfPresent() {
        if (WidgetClockTicker.isInteractive(this)) {
            BitweatherWidgetProvider.updateAllWidgets(this)
        } else {
            // Nobody looks: the first tick after switching the screen on draws.
            WidgetClockTicker.scheduleNextTick(this)
        }
    }
}
