// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/**
 * Keeps request query parameters, quoted JSON input and the device's own IP
 * address out of stored, shown and copied errors. Server addresses stay in
 * connection failures because they explain which address failed.
 */
object ErrorPrivacy {
    private val URL_WITH_QUERY = Regex("""(?i)(https?://[^\s"'<>?]+)\?[^\s"'<>]*""")
    private val JSON_INPUT = Regex("""(?i)\s*JSON input:.*""", RegexOption.DOT_MATCHES_ALL)
    private val OWN_ADDRESS = Regex(
        """(?i)[ \t]*\bfrom\b[ \t]+(?:[a-z0-9.-]+)?/(?:[0-9a-f:.]+)(?:%[0-9a-z_.-]+)?[ \t]+\(port[ \t]+\d+\)""",
    )

    fun removeUrlQueriesJsonAndOwnAddress(message: String?): String? {
        if (message == null) return null
        val withoutJson = JSON_INPUT.replace(message, "").trimEnd()
        val withoutQueries = URL_WITH_QUERY.replace(withoutJson) { it.groupValues[1] }
        return OWN_ADDRESS.replace(withoutQueries, "")
    }
}
