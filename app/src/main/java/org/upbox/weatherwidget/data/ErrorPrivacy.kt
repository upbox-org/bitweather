// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/** Keeps request query parameters (which can hold coordinates) out of stored errors. */
object ErrorPrivacy {
    private val URL_WITH_QUERY = Regex("""(?i)(https?://[^\s"'<>?]+)\?[^\s"'<>]*""")

    fun cutUrlQueries(message: String?): String? {
        if (message == null) return null
        return URL_WITH_QUERY.replace(message) { it.groupValues[1] }
    }
}
