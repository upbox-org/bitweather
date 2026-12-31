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
 * Android 12 widget-bind permission flow). The first configure call right
 * after adding the widget returns the widget id unchanged and stays silent;
 * a later configure call from the launcher's "Widget settings" button returns
 * RESULT_OK as well and opens bitweather's ConfigActivity. Back from there
 * leads to the home screen because this trampoline has already finished.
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
        if (widgetId <= 0) {
            finish()
            return
        }
        val state = WidgetConfigState(this)
        val now = System.currentTimeMillis()
        if (state.shouldBeSilent(widgetId, now)) {
            state.markSilentDone(widgetId)
        } else {
            state.markPlaced(widgetId)
            startActivity(Intent(this, ConfigActivity::class.java))
        }
        finish()
    }
}
