// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context

/**
 * Small per-widget state for telling the silent first configure call (widget
 * being added) from a later "Widget settings" call (widget already placed).
 * Lives in its own preferences file, never in the settings file.
 */
class WidgetConfigState(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun firstSeenKey(id: Int) = "first_seen_$id"
    private fun silentDoneKey(id: Int) = "silent_done_$id"

    /** Records when the provider saw this widget id first; never moves an existing time. */
    fun markSeenIfAbsent(id: Int, nowMillis: Long = System.currentTimeMillis()) {
        if (id <= 0) return
        val key = firstSeenKey(id)
        if (!prefs.contains(key)) {
            prefs.edit().putLong(key, nowMillis).apply()
        }
    }

    /**
     * Silent only if the silent first call has not happened yet and the id was
     * first seen less than 60 s ago or never. A clock set back (first seen in
     * the future) counts as long ago.
     */
    fun shouldBeSilent(id: Int, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (id <= 0) return false
        if (prefs.getBoolean(silentDoneKey(id), false)) return false
        if (!prefs.contains(firstSeenKey(id))) return true
        val elapsed = nowMillis - prefs.getLong(firstSeenKey(id), 0L)
        return elapsed >= 0L && elapsed < SILENT_WINDOW_MILLIS
    }

    fun markSilentDone(id: Int) {
        if (id <= 0) return
        prefs.edit().putBoolean(silentDoneKey(id), true).apply()
    }

    /** Marks a widget as placed (pin success callback, app update, later configure). */
    fun markPlaced(id: Int) {
        if (id <= 0) return
        prefs.edit().putBoolean(silentDoneKey(id), true).apply()
    }

    fun remove(ids: IntArray) {
        if (ids.isEmpty()) return
        val editor = prefs.edit()
        ids.forEach { id ->
            editor.remove(firstSeenKey(id))
            editor.remove(silentDoneKey(id))
        }
        editor.apply()
    }

    /** Moves state from restored old widget ids to their new ids. */
    fun restore(oldIds: IntArray, newIds: IntArray) {
        data class Restored(val newId: Int, val firstSeen: Long?, val silentDone: Boolean)

        val restored = ArrayList<Restored>()
        oldIds.forEachIndexed { index, oldId ->
            val newId = newIds.getOrNull(index) ?: return@forEachIndexed
            if (oldId <= 0 || newId <= 0) return@forEachIndexed
            val firstSeen = if (prefs.contains(firstSeenKey(oldId))) {
                prefs.getLong(firstSeenKey(oldId), 0L)
            } else {
                null
            }
            restored.add(Restored(newId, firstSeen, prefs.getBoolean(silentDoneKey(oldId), false)))
        }
        val editor = prefs.edit()
        oldIds.forEach { oldId ->
            if (oldId > 0) {
                editor.remove(firstSeenKey(oldId))
                editor.remove(silentDoneKey(oldId))
            }
        }
        restored.forEach { state ->
            state.firstSeen?.let { editor.putLong(firstSeenKey(state.newId), it) }
            if (state.silentDone) {
                editor.putBoolean(silentDoneKey(state.newId), true)
            }
        }
        editor.apply()
    }

    companion object {
        const val PREFS_NAME = "widget_config_state"
        const val SILENT_WINDOW_MILLIS = 60_000L
    }
}
