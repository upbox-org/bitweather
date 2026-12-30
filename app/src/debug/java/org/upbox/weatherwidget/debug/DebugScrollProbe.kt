// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.debug

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import org.upbox.weatherwidget.ConfigActivity
import org.upbox.weatherwidget.R

/**
 * Debug-only sampler for the settings scroll position and content height.
 * Armed by a broadcast while the settings screen is in front; it starts on
 * the next resume and logs one line every 100 ms for 3 seconds to logcat.
 */
object DebugScrollProbe {
    const val TAG = "BitweatherScroll"
    private const val DURATION_MS = 3000L
    private const val INTERVAL_MS = 100L
    private val handler = Handler(Looper.getMainLooper())
    private var armed = false

    fun arm() {
        armed = true
    }

    fun onResumed(activity: ConfigActivity) {
        if (!armed) return
        armed = false
        val scroll = activity.findViewById<ScrollView>(R.id.config_scroll) ?: return
        val content = scroll.getChildAt(0) ?: return
        val caption = activity.findViewById<TextView>(R.id.config_preview_caption)
        val started = SystemClock.uptimeMillis()
        val runnable = object : Runnable {
            override fun run() {
                if (activity.isFinishing || activity.isDestroyed) return
                val elapsed = SystemClock.uptimeMillis() - started
                Log.i(
                    TAG,
                    "t=$elapsed scrollY=${scroll.scrollY} contentHeight=${content.height} " +
                        "viewportHeight=${scroll.height} caption=${caption?.visibility}",
                )
                if (elapsed < DURATION_MS) {
                    handler.postDelayed(this, INTERVAL_MS)
                }
            }
        }
        handler.post(runnable)
    }
}
