// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

interface WeatherDataSource {
    val source: WeatherSource

    /**
     * Blocking fetch. Breezy ignores [place] and uses its own primary/current
     * location; Open-Meteo uses [place] as the requested coordinates.
     */
    fun fetch(place: Place?): WeatherSnapshot
}
