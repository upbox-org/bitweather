// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button

/**
 * Minimal launcher entry point: opens the weather settings and debug screen.
 * bitweather is a standalone app with a home-screen widget and also exposes an
 * optional contract v1 provider for third-party apps.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.open_config_button).setOnClickListener {
            startActivity(Intent(this, ConfigActivity::class.java))
        }
    }
}
