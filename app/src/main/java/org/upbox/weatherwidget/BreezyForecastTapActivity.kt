// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import org.upbox.weatherwidget.data.BreezyForecastResolver

/**
 * Non-exported, UI-less resolver for a forecast column tap.
 *
 * Receives the column's ISO date, resolves it against the raw daily dates of
 * Breezy's ContentProvider at tap time (at most one second), and forwards the
 * resulting DAILY_INDEX to Breezy. Provider failures and missing dates send
 * -1 (Breezy's today index); no guessed index is ever sent.
 */
class BreezyForecastTapActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val date = intent.getStringExtra(WidgetTapIntents.EXTRA_DATE)
        if (date.isNullOrBlank()) {
            finish()
            return
        }
        val resolution = BreezyForecastResolver.resolve(applicationContext, date)
        if (resolution == null) {
            // Breezy was uninstalled after the widget was rendered: preserve
            // the missing-Breezy toast and settings fallback.
            Toast.makeText(
                applicationContext,
                R.string.widget_breezy_missing,
                Toast.LENGTH_SHORT,
            ).show()
            try {
                startActivity(
                    WidgetTapIntents.configIntent(this).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    },
                )
            } catch (_: Exception) {
                // Do not crash a widget tap if no activity can be launched.
            }
            finish()
            return
        }
        val launch = Intent(BreezyForecastIntents.actionFor(resolution.variant.packageName)).apply {
            setPackage(resolution.variant.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(BreezyForecastIntents.KEY_DAILY_INDEX, resolution.dailyIndex)
        }
        try {
            startActivity(launch)
        } catch (_: Exception) {
            // The provider resolved but Breezy cannot be launched; never crash.
        }
        finish()
    }
}
