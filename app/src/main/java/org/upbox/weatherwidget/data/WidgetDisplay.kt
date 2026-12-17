// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

/** Metrics that can be placed in one of the detail-row slots of the standalone widget. */
enum class DetailMetric(val key: String) {
    FEELS_LIKE("feels"),
    HUMIDITY("humidity"),
    WIND("wind"),
    PRECIPITATION("precip"),
    PRESSURE("pressure"),
    UV("uv"),
    NONE("none"),
    ;

    companion object {
        fun fromKey(key: String?): DetailMetric? = entries.firstOrNull { it.key == key }
    }
}

/** Wind-speed display unit for the widget detail row. */
enum class WindUnit(val key: String) {
    KMH("kmh"),
    BEAUFORT("beaufort"),
    ;

    companion object {
        fun fromKey(key: String?): WindUnit? = entries.firstOrNull { it.key == key }
    }
}

/** Text size preference for the standalone widget bitmap. */
enum class WidgetTextSize(val key: String) {
    COMPACT("compact"),
    STANDARD("standard"),
    LARGE("large"),
    ;

    companion object {
        fun fromKey(key: String?): WidgetTextSize? = entries.firstOrNull { it.key == key }
    }
}

val WIDGET_DEFAULT_SLOTS: List<DetailMetric> = listOf(
    DetailMetric.FEELS_LIKE,
    DetailMetric.HUMIDITY,
    DetailMetric.WIND,
    DetailMetric.PRECIPITATION,
    DetailMetric.PRESSURE,
)

/** Display settings of the standalone home-screen widget. */
data class WidgetDisplaySettings(
    val detailEnabled: Boolean = true,
    val slots: List<DetailMetric> = WIDGET_DEFAULT_SLOTS,
    val windUnit: WindUnit = WindUnit.KMH,
    val textSize: WidgetTextSize = WidgetTextSize.STANDARD,
) {
    fun slot(index: Int): DetailMetric =
        slots.getOrElse(index) { WIDGET_DEFAULT_SLOTS.getOrElse(index) { DetailMetric.NONE } }

    fun normalizedSlots(): List<DetailMetric> =
        List(SLOT_COUNT) { slot(it) }

    companion object {
        const val FIXED_SLOT_COUNT = 4
        const val SLOT_COUNT = 5

        fun defaults(): WidgetDisplaySettings = WidgetDisplaySettings()

        /** Builds settings from stored strings, falling back per slot to the documented defaults. */
        fun fromStored(
            detailEnabled: Boolean,
            slotKeys: List<String?>,
            windUnitKey: String?,
            textSizeKey: String?,
        ): WidgetDisplaySettings {
            val slots = List(SLOT_COUNT) { index ->
                slotKeys.getOrNull(index)?.let(DetailMetric::fromKey)
                    ?: WIDGET_DEFAULT_SLOTS[index]
            }
            return WidgetDisplaySettings(
                detailEnabled = detailEnabled,
                slots = slots,
                windUnit = WindUnit.fromKey(windUnitKey) ?: WindUnit.KMH,
                textSize = WidgetTextSize.fromKey(textSizeKey) ?: WidgetTextSize.STANDARD,
            )
        }
    }
}
