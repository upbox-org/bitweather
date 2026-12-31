// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Non-exported, invisible resolver for every widget tap zone that is resolved
 * at tap time (weather, place, detail, forecast and clock/date without a target).
 *
 * Receives the tap action; looks up Breezy Weather or the Open-Meteo map on its
 * own thread and keeps the home screen visible behind this transparent activity.
 * If the answer takes longer than [SIGN_MILLIS], a toast shows that the tap
 * counted. Breezy is only opened while this activity is in front: leaving it
 * with Back or Home, switching the screen off or tapping another zone drops the
 * lookup. Without an answer within [MAX_WAIT_MILLIS], Breezy opens its start
 * page (place) or today (day/detail). An index is never guessed.
 */
class BreezyForecastTapActivity : Activity() {

    /** Connects the lookup thread to the activity without leaking it. */
    private class Lookup(var activity: BreezyForecastTapActivity?)

    private val handler = Handler(Looper.getMainLooper())
    private var lookup: Lookup? = null
    private var inFront = false
    private var openWhenInFront: (() -> Unit)? = null
    private var openingToast: Toast? = null
    @Volatile
    private var openingSignAllowed = false
    private var action: WidgetTapAction? = null
    private var column = -1
    private var date: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        action = intent.getStringExtra(WidgetTapIntents.EXTRA_ACTION)
            ?.let { name -> runCatching { WidgetTapAction.valueOf(name) }.getOrNull() }
            ?: if (!intent.getStringExtra(WidgetTapIntents.EXTRA_DATE).isNullOrBlank()) {
                WidgetTapAction.FORECAST
            } else {
                null
            }
        val tapAction = action
        if (tapAction == null) {
            finish()
            return
        }
        if (tapAction == WidgetTapAction.CLOCK_MISSING) {
            showToast(R.string.widget_no_clock_found)
            finish()
            return
        }
        if (tapAction == WidgetTapAction.CALENDAR_MISSING) {
            showToast(R.string.widget_no_calendar_found)
            finish()
            return
        }
        column = intent.getIntExtra(WidgetTapIntents.EXTRA_COLUMN, -1)
        date = intent.getStringExtra(WidgetTapIntents.EXTRA_DATE)
        val app = applicationContext
        val current = Lookup(this)
        lookup = current
        val main = handler
        main.postDelayed(
            {
                val tap = current.activity ?: return@postDelayed
                tap.onAnswer(WidgetTapResolver.timeoutDecision(app, tapAction, tap.date))
            },
            MAX_WAIT_MILLIS,
        )
        main.postDelayed({ current.activity?.showOpening() }, SIGN_MILLIS)
        thread(isDaemon = true, name = "breezy-forecast-index") {
            val decision = WidgetTapResolver.resolve(app, tapAction, column, date) { target ->
                current.activity?.openingSignAllowed = WidgetTapResolver.openingSignAllowed(target)
            }
            main.post { current.activity?.onAnswer(decision) }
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
        // The user went somewhere else; nothing may pop up there later.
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
        if (!inFront || !openingSignAllowed) return
        openingToast = makeToast(R.string.widget_breezy_opening).apply { show() }
    }

    private fun makeToast(messageRes: Int): Toast =
        Toast.makeText(applicationContext, messageRes, Toast.LENGTH_SHORT)

    private fun showToast(messageRes: Int) {
        makeToast(messageRes).show()
    }

    private fun dropLookup() {
        openingToast?.cancel()
        openingToast = null
        handler.removeCallbacksAndMessages(null)
        lookup?.activity = null
        lookup = null
        openWhenInFront = null
    }

    private fun onAnswer(decision: WidgetTapDecision) {
        if (isFinishing) return
        dropLookup()
        val open = {
            openWhenInFront = null
            when (decision) {
                is WidgetTapDecision.Launch -> launch(decision)
                is WidgetTapDecision.Toast -> showToast(decision.messageRes)
            }
            finish()
        }
        if (inFront) open() else openWhenInFront = open
    }

    private fun launch(decision: WidgetTapDecision.Launch) {
        try {
            startActivity(decision.intent)
        } catch (_: ActivityNotFoundException) {
            decision.missingBrowserMessage?.let(::showToast)
        } catch (_: Exception) {
            // A widget tap must never crash bitweather.
        }
    }

    companion object {
        /** Android itself gives up on an app whose provider does not start within 10 s. */
        const val MAX_WAIT_MILLIS = 10_000L

        /** A shorter wait needs no sign; a longer one would feel like a dead tap. */
        const val SIGN_MILLIS = 800L
    }
}
