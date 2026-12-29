// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

/** Same texts as strings.xml, for tests without resources; [WidgetStringsTest] compares them. */
internal object TestPrecipitationStrings {
    val EN = PrecipitationStrings(
        until = "until %1\$s",
        from = "from %1\$s",
        now = "now",
        hour24 = "%1\$02d:00",
        spokenChance = "probability %1\$d percent",
        spokenUnknown = "unknown",
    )
    val DE = PrecipitationStrings(
        until = "bis %1\$s",
        from = "ab %1\$s",
        now = "jetzt",
        hour24 = "%1\$d Uhr",
        spokenChance = "zu %1\$d Prozent wahrscheinlich",
        spokenUnknown = "unbekannt",
    )
}
