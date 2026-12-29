// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.upbox.weatherwidget.data.RefreshResult
import org.upbox.weatherwidget.data.WeatherDataProvider
import org.upbox.weatherwidget.data.WeatherRepository
import java.util.concurrent.Executors

/**
 * Runs one foreground refresh for either screen. The started request finishes
 * even when the screen is destroyed: shared updates always use the application
 * context, and [onFinished] is only called for views that still exist.
 */
class WeatherRefresher(
    context: Context,
    private val repositoryProvider: () -> WeatherRepository,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun refresh(onFinished: (RefreshResult) -> Unit) {
        executor.execute {
            val result = repositoryProvider().refresh()
            WeatherDataProvider.notifyChanged(appContext)
            BitweatherWidgetProvider.updateAllWidgets(appContext)
            mainHandler.post { onFinished(result) }
        }
    }

    /** Lets an already started refresh finish; later refreshes are rejected. */
    fun shutdown() {
        executor.shutdown()
    }
}
