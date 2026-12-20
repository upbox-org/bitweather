// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.Instant
import kotlin.math.round
import kotlin.math.roundToInt

/** Constants and snapshot JSON encoding for the optional third-party provider v1. */
object WeatherDataContract {
    const val AUTHORITY = "org.upbox.weatherwidget.data"
    const val PERMISSION_READ_WEATHER = "org.upbox.weatherwidget.permission.READ_WEATHER"

    const val VERSION = 1
    const val FONT_NATIVE_PX = 8

    const val COLUMN_JSON = "json"

    const val SOURCE_BREEZY = "breezy"
    const val SOURCE_OPEN_METEO = "open-meteo"
    const val UNIT_CELSIUS = "C"
    const val UNIT_FAHRENHEIT = "F"

    const val PATH_V1 = "v1"
    const val PATH_SNAPSHOT = "snapshot"
    const val PATH_FONT = "font"
    const val PATH_ICON = "icon"
    const val PATH_METRIC = "metric"
    const val VARIANT_DAY = "day"
    const val VARIANT_NIGHT = "night"

    val METRIC_NAMES: List<String> = IconPackFormat.METRIC_NAMES

    val BASE_URI: Uri = Uri.parse("content://$AUTHORITY/$PATH_V1")
    val SNAPSHOT_URI: Uri = Uri.parse("content://$AUTHORITY/$PATH_V1/$PATH_SNAPSHOT")
    val FONT_URI: Uri = Uri.parse("content://$AUTHORITY/$PATH_V1/$PATH_FONT")

    fun iconUri(condition: Condition, variant: String): Uri {
        return Uri.parse("content://$AUTHORITY/$PATH_V1/$PATH_ICON/${condition.name}/$variant")
    }

    fun metricIconUri(name: String): Uri {
        return Uri.parse("content://$AUTHORITY/$PATH_V1/$PATH_ICON/$PATH_METRIC/$name")
    }

    fun sourceValue(source: WeatherSource): String = when (source) {
        WeatherSource.BREEZY -> SOURCE_BREEZY
        WeatherSource.OPEN_METEO -> SOURCE_OPEN_METEO
    }

    fun unitValue(unit: TemperatureUnit): String = when (unit) {
        TemperatureUnit.CELSIUS -> UNIT_CELSIUS
        TemperatureUnit.FAHRENHEIT -> UNIT_FAHRENHEIT
    }
}

@Serializable
internal data class ProviderSnapshotJson(
    val version: Int,
    val place: String,
    val updatedAt: String,
    val stale: Boolean,
    val source: String,
    val unit: String,
    val current: ProviderCurrentJson,
    val precip: JsonObject? = null,
    val daily: List<ProviderDailyJson>,
    val font: ProviderFontJson,
)

@Serializable
internal data class ProviderCurrentJson(
    val temp: Int,
    val condition: String,
    val isDay: Boolean,
    val feelsLike: Int? = null,
    val humidity: Int? = null,
    val windSpeed: Double? = null,
    val windDir: Int? = null,
    val pressure: Double? = null,
    val uv: Double? = null,
)

@Serializable
internal data class ProviderDailyJson(
    val date: String,
    val max: Int,
    val min: Int,
    val condition: String,
)

@Serializable
internal data class ProviderFontJson(
    val nativePx: Int,
    val id: String? = null,
    val monospace: Boolean? = null,
)

/** Builds the exact v1 snapshot JSON from the shared cache/repository model. */
object WeatherDataJson {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(
        snapshot: WeatherSnapshot,
        unit: TemperatureUnit,
        nowMillis: Long,
    ): String = encode(
        snapshot,
        unit,
        nowMillis,
        ProviderFontJson(WeatherDataContract.FONT_NATIVE_PX),
    )

    internal fun encode(
        snapshot: WeatherSnapshot,
        unit: TemperatureUnit,
        nowMillis: Long,
        activeFont: FontEntry,
    ): String = encode(
        snapshot,
        unit,
        nowMillis,
        ProviderFontJson(
            nativePx = activeFont.nativePx,
            id = activeFont.id,
            monospace = activeFont.monospace,
        ),
    )

    private fun encode(
        snapshot: WeatherSnapshot,
        unit: TemperatureUnit,
        nowMillis: Long,
        font: ProviderFontJson,
    ): String {
        val dto = ProviderSnapshotJson(
            version = WeatherDataContract.VERSION,
            place = PlaceDisplay.displayName(snapshot.place),
            updatedAt = Instant.ofEpochMilli(snapshot.updatedAt).toString(),
            stale = Staleness.isStale(snapshot, nowMillis),
            source = WeatherDataContract.sourceValue(snapshot.source),
            unit = WeatherDataContract.unitValue(unit),
            current = ProviderCurrentJson(
                temp = unit.fromCelsius(snapshot.current.tempC),
                condition = snapshot.current.condition.name,
                isDay = snapshot.current.isDay,
                feelsLike = snapshot.current.feelsLikeC?.let { unit.fromCelsius(it) },
                humidity = snapshot.current.humidity?.roundToInt(),
                windSpeed = snapshot.current.windSpeedKmh?.let(::round1),
                windDir = snapshot.current.windDirDeg?.let(::normalizeDirection),
                pressure = snapshot.current.pressureHpa?.let(::round1),
                uv = snapshot.current.uv?.let(::round1),
            ),
            precip = snapshot.precip?.let { precip ->
                buildJsonObject {
                    precip.probMax?.let { probMax ->
                        put("probMax", JsonPrimitive(probMax))
                    }
                    put("startsAt", precip.startsAt?.let(::JsonPrimitive) ?: JsonNull)
                    put("endsAt", precip.endsAt?.let(::JsonPrimitive) ?: JsonNull)
                    put("ongoing", JsonPrimitive(precip.ongoing))
                }
            },
            daily = snapshot.daily.map { daily ->
                ProviderDailyJson(
                    date = daily.date,
                    max = unit.fromCelsius(daily.maxC),
                    min = unit.fromCelsius(daily.minC),
                    condition = daily.condition.name,
                )
            },
            font = font,
        )
        return json.encodeToString(dto)
    }

    private fun round1(value: Double): Double {
        val rounded = round(value * 10.0) / 10.0
        return if (rounded == 0.0) 0.0 else rounded
    }

    private fun normalizeDirection(value: Double): Int {
        return ((value.roundToInt() % 360) + 360) % 360
    }
}
