// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class OpenMeteoSource(
    private val client: OkHttpClient = defaultClient(),
    private val clock: () -> Long = System::currentTimeMillis,
) : WeatherDataSource {

    override val source: WeatherSource = WeatherSource.OPEN_METEO

    override fun fetch(place: Place?): WeatherSnapshot {
        val target = place
            ?: throw EmptyDataException("No coordinates available for Open-Meteo")

        val request = Request.Builder()
            .url(buildUrl(target.lat, target.lon))
            .header("User-Agent", "bitweather/0.5 (Android)")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw HttpException(
                        response.code,
                        "Open-Meteo returned HTTP ${response.code}",
                    )
                }
                val body = response.body?.string()
                    ?: throw EmptyDataException("Open-Meteo returned an empty body")
                return OpenMeteoParser.parse(body, target, clock())
            }
        } catch (e: WeatherSourceException) {
            throw e
        } catch (e: IOException) {
            throw NetworkException("Open-Meteo network error: ${e.message}", e)
        }
    }

    companion object {
        const val BASE_URL = "https://api.open-meteo.com/v1/forecast"
        const val FORECAST_DAYS = 8

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        fun buildUrl(latitude: Double, longitude: Double): HttpUrl {
            return BASE_URL.toHttpUrl().newBuilder()
                .addQueryParameter("latitude", latitude.toString())
                .addQueryParameter("longitude", longitude.toString())
                .addQueryParameter(
                    "current",
                    "temperature_2m,weather_code,is_day,apparent_temperature," +
                        "relative_humidity_2m,wind_speed_10m,wind_direction_10m," +
                        "pressure_msl,uv_index",
                )
                .addQueryParameter(
                    "daily",
                    "temperature_2m_max,temperature_2m_min,weather_code",
                )
                .addQueryParameter("hourly", "precipitation,precipitation_probability")
                .addQueryParameter("wind_speed_unit", "kmh")
                .addQueryParameter("timezone", "auto")
                .addQueryParameter("timeformat", "unixtime")
                .addQueryParameter("forecast_days", FORECAST_DAYS.toString())
                .build()
        }
    }
}
