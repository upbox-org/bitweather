// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/** One city match returned by the Open-Meteo geocoding API. */
data class GeocodingResult(
    val name: String,
    val adminArea: String?,
    val country: String?,
    val lat: Double,
    val lon: Double,
) {
    fun toPlace(): Place = Place(
        name = name,
        lat = lat,
        lon = lon,
        adminArea = adminArea,
        country = country,
    )

    fun label(): String {
        val details = listOfNotNull(
            adminArea?.takeIf { it.isNotBlank() },
            country?.takeIf { it.isNotBlank() },
        ).joinToString(", ")
        return if (details.isEmpty()) name else "$name — $details"
    }
}

@Serializable
internal data class GeocodingResponseDto(
    val results: List<GeocodingResultDto>? = null,
)

@Serializable
internal data class GeocodingResultDto(
    val name: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("admin1") val adminArea: String? = null,
    val country: String? = null,
)

/** Parser for Open-Meteo geocoding responses (no API key required). */
object GeocodingParser {

    val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    fun parse(
        jsonText: String,
        json: Json = defaultJson,
    ): List<GeocodingResult> {
        val dto = try {
            json.decodeFromString<GeocodingResponseDto>(jsonText)
        } catch (e: Exception) {
            throw ParseException("Could not parse Open-Meteo geocoding JSON: ${e.message}", e)
        }
        return dto.results.orEmpty().mapNotNull { result ->
            val name = result.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val lat = result.latitude ?: return@mapNotNull null
            val lon = result.longitude ?: return@mapNotNull null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
            GeocodingResult(
                name = name,
                adminArea = result.adminArea?.takeIf { it.isNotBlank() },
                country = result.country?.takeIf { it.isNotBlank() },
                lat = lat,
                lon = lon,
            )
        }
    }
}

object GeocodingApi {
    const val BASE_URL = "https://geocoding-api.open-meteo.com/v1/search"
    const val DEFAULT_COUNT = 5

    fun buildUrl(
        query: String,
        language: String,
        count: Int = DEFAULT_COUNT,
    ): HttpUrl {
        return BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("name", query)
            .addQueryParameter("count", count.toString())
            .addQueryParameter("language", language)
            .addQueryParameter("format", "json")
            .build()
    }
}

/** Small blocking client for the Open-Meteo geocoding API. */
class GeocodingClient(
    private val client: OkHttpClient = OpenMeteoSource.defaultClient(),
    private val languageProvider: () -> String = {
        Locale.getDefault().language.takeIf { it.isNotBlank() } ?: "en"
    },
) {

    fun search(query: String, language: String = languageProvider()): List<GeocodingResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val request = Request.Builder()
            .url(GeocodingApi.buildUrl(trimmed, language.takeIf { it.isNotBlank() } ?: "en"))
            .header("User-Agent", "bitweather/0.4 (Android)")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw HttpException(
                        response.code,
                        "Open-Meteo geocoding returned HTTP ${response.code}",
                    )
                }
                val body = response.body?.string()
                    ?: throw EmptyDataException("Open-Meteo geocoding returned an empty body")
                return GeocodingParser.parse(body)
            }
        } catch (e: WeatherSourceException) {
            throw e
        } catch (e: IOException) {
            throw NetworkException("Open-Meteo geocoding network error: ${e.message}", e)
        }
    }
}
