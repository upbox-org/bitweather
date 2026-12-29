// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/** Keeps request query parameters and quoted JSON input out of stored errors. */
object ErrorPrivacy {
    private val URL_WITH_QUERY = Regex("""(?i)(https?://[^\s"'<>?]+)\?[^\s"'<>]*""")
    private val JSON_INPUT = Regex("""(?i)\s*JSON input:.*""", RegexOption.DOT_MATCHES_ALL)

    fun cutUrlQueries(message: String?): String? {
        if (message == null) return null
        val withoutJson = JSON_INPUT.replace(message, "").trimEnd()
        return URL_WITH_QUERY.replace(withoutJson) { it.groupValues[1] }
    }
}
