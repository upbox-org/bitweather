// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import org.upbox.weatherwidget.data.BreezyForecastResolution
import org.upbox.weatherwidget.data.BreezyForecastResolver
import kotlin.concurrent.thread

/**
 * Non-exported, invisible resolver for a forecast column tap.
 *
 * Receives the column's ISO date, looks it up in Breezy's own daily list and
 * opens Breezy on exactly that day. If Breezy is not running, Android has to
 * start it before its ContentProvider answers, which takes noticeably longer
 * than a second on a busy phone. The lookup therefore runs on its own thread
 * and the home screen stays visible behind this transparent activity. If the
 * answer takes longer than [SIGN_MILLIS], a toast shows that the tap counted.
 *
 * Breezy is only opened while this activity is in front: leaving it with Back
 * or Home, switching the screen off or tapping another day drops the lookup.
 * Without an answer within [MAX_WAIT_MILLIS], and for an unreadable provider
 * or a missing date, Breezy opens on today (index -1), or on its start page if
 * the widget's weather came from Open-Meteo. An index is never guessed.
 */
class BreezyForecastTapActivity : Activity() {

    /** Connects the lookup thread to the activity without leaking it. */
    private class Lookup(var activity: BreezyForecastTapActivity?)

    private val handler = Handler(Looper.getMainLooper())
    private var lookup: Lookup? = null
    private var inFront = false
    private var openWhenInFront: (() -> Unit)? = null
    private var openingToast: Toast? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val date = intent.getStringExtra(WidgetTapIntents.EXTRA_DATE)
        if (date.isNullOrBlank()) {
            finish()
            return
        }
        val app = applicationContext
        val current = Lookup(this)
        lookup = current
        val main = handler
        main.postDelayed(
            { current.activity?.onAnswer(BreezyForecastResolver.withoutAnswer(app)) },
            MAX_WAIT_MILLIS,
        )
        main.postDelayed({ current.activity?.showOpening() }, SIGN_MILLIS)
        thread(isDaemon = true, name = "breezy-forecast-index") {
            val resolution = BreezyForecastResolver.resolve(app, date)
            main.post { current.activity?.onAnswer(resolution) }
        }
    }

    override fun onResume() {
        super.onResume()
        inFront = true
        openWhenInFront?.invoke()
    }

    override fun onPause() {
        inFront = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // The user went somewhere else; Breezy must not pop up there later.
        if (!isChangingConfigurations) {
            dropLookup()
            finish()
        }
    }

    override fun onDestroy() {
        dropLookup()
        super.onDestroy()
    }

    private fun showOpening() {
        if (!inFront) return
        openingToast = Toast.makeText(
            applicationContext,
            R.string.widget_breezy_opening,
            Toast.LENGTH_SHORT,
        ).apply { show() }
    }

    private fun dropLookup() {
        openingToast?.cancel()
        openingToast = null
        handler.removeCallbacksAndMessages(null)
        lookup?.activity = null
        lookup = null
        openWhenInFront = null
    }

    private fun onAnswer(resolution: BreezyForecastResolution?) {
        if (isFinishing) return
        dropLookup()
        val open = {
            openWhenInFront = null
            if (resolution == null) openSettings() else openBreezy(resolution)
            finish()
        }
        if (inFront) open() else openWhenInFront = open
    }

    private fun openBreezy(resolution: BreezyForecastResolution) {
        val packageName = resolution.variant.packageName
        val startPage = if (resolution.startPage) {
            packageManager.getLaunchIntentForPackage(packageName)
        } else {
            null
        }
        val launch = startPage ?: Intent(BreezyForecastIntents.actionFor(packageName)).apply {
            setPackage(packageName)
            putExtra(BreezyForecastIntents.KEY_DAILY_INDEX, resolution.dailyIndex)
            resolution.locationId?.let { putExtra(BreezyForecastIntents.KEY_LOCATION_ID, it) }
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (BuildConfig.DEBUG) Log.d(TAG, describe(launch))
        try {
            startActivity(launch)
        } catch (_: Exception) {
            // The provider resolved but Breezy cannot be launched; never crash.
        }
    }

    /**
     * What Breezy is sent, for measurements with a debug build: Android hides the
     * extras of an intent. Breezy's place ids can hold coordinates, so only
     * whether there is one.
     */
    private fun describe(launch: Intent): String {
        val key = BreezyForecastIntents.KEY_DAILY_INDEX
        val index = if (launch.hasExtra(key)) launch.getIntExtra(key, 0).toString() else "none"
        return "day tap: date ${intent.getStringExtra(WidgetTapIntents.EXTRA_DATE)}, index $index, " +
            "place id ${if (launch.hasExtra(BreezyForecastIntents.KEY_LOCATION_ID)) "sent" else "none"}"
    }

    /** Breezy was uninstalled after the widget was drawn. */
    private fun openSettings() {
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
    }

    companion object {
        private const val TAG = "bitweather"

        /** Android itself gives up on an app whose provider does not start within 10 s. */
        const val MAX_WAIT_MILLIS = 10_000L

        /** A shorter wait needs no sign; a longer one would feel like a dead tap. */
        const val SIGN_MILLIS = 800L
    }
}
