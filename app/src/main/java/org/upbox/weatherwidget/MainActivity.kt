// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast

/**
 * Minimal launcher entry point for the bootstrap build.
 *
 * The app is a widget project, but a small activity makes the font spike
 * discoverable and offers the platform widget-pinning request where the
 * launcher supports it.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.pin_widget_button).setOnClickListener {
            requestFontTestWidget()
        }
        findViewById<Button>(R.id.open_config_button).setOnClickListener {
            startActivity(Intent(this, ConfigActivity::class.java))
        }
    }

    private fun requestFontTestWidget() {
        val manager = getSystemService(AppWidgetManager::class.java)
        val provider = ComponentName(this, FontTestWidgetProvider::class.java)

        if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(provider, null, null)
            Toast.makeText(this, R.string.main_pin_requested, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, R.string.main_pin_unsupported, Toast.LENGTH_LONG).show()
        }
    }
}
