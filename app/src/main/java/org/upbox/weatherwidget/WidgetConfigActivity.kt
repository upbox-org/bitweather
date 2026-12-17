// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle

/**
 * Invisible widget configuration trampoline.
 *
 * Having a configuration activity makes Launcher3 call
 * AppWidgetManager.updateAppWidgetOptions after the add flow, so the widget
 * receives its real cell size on the very first placement (including the
 * Android 12 widget-bind permission flow). It immediately returns the widget
 * id unchanged; display settings live in bitweather's ConfigActivity.
 */
class WidgetConfigActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        setResult(
            RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
        )
        finish()
    }
}
