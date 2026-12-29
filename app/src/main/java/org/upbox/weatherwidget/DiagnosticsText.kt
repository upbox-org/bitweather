// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

/** Plain text for the Copy diagnostics button; pure so it can be tested directly. */
object DiagnosticsText {
    data class Entry(val label: String, val value: String)

    fun build(
        appName: String,
        versionName: String,
        versionCode: Int,
        androidVersion: String,
        previewTime: String?,
        entries: List<Entry>,
    ): String = buildList {
        add(
            buildString {
                append("$appName $versionName ($versionCode), Android $androidVersion")
                if (!previewTime.isNullOrBlank()) append(", $previewTime")
            },
        )
        entries.forEach { entry ->
            add(entry.label)
            add(entry.value)
        }
    }.joinToString("\n")
}
