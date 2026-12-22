// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

/**
 * Minimal launcher entry point: opens the weather settings and debug screen.
 * bitweather is a standalone app with a home-screen widget and also exposes an
 * optional contract v1 provider for third-party apps.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<TextView>(R.id.main_status).text =
            getString(R.string.main_status, BuildConfig.VERSION_NAME)

        findViewById<Button>(R.id.open_config_button).setOnClickListener {
            startActivity(Intent(this, ConfigActivity::class.java))
        }
        val pinButton = findViewById<Button>(R.id.pin_widget_button)
        val appWidgetManager = AppWidgetManager.getInstance(this)
        pinButton.isEnabled = appWidgetManager.isRequestPinAppWidgetSupported
        pinButton.setOnClickListener {
            if (appWidgetManager.isRequestPinAppWidgetSupported) {
                appWidgetManager.requestPinAppWidget(
                    ComponentName(this, BitweatherWidgetProvider::class.java),
                    null,
                    null,
                )
            }
        }
    }
}
