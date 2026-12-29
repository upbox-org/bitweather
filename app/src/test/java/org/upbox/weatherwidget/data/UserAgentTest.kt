// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.upbox.weatherwidget.BuildConfig

class UserAgentTest {

    private val expected = "bitweather/${BuildConfig.VERSION_NAME} (Android)"

    private fun capturedRequest(call: (OkHttpClient) -> Unit): Request {
        val captured = mutableListOf<Request>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                captured += request
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("test")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()
        try {
            call(client)
        } catch (_: Exception) {
            // The interceptor answers 503, so the source fails after the request is captured.
        }
        assertEquals(1, captured.size)
        return captured.single()
    }

    @Test
    fun `user agent is the shared app name and current version only`() {
        assertEquals("bitweather/${BuildConfig.VERSION_NAME} (Android)", USER_AGENT)
    }

    @Test
    fun `geocoding and weather requests carry the current version name`() {
        val geocoding = capturedRequest { client ->
            GeocodingClient(client = client).search("Berlin", "en")
        }
        val weather = capturedRequest { client ->
            OpenMeteoSource(client = client).fetch(Place("Berlin", 52.52, 13.41))
        }

        assertEquals(expected, geocoding.header("User-Agent"))
        assertEquals(expected, weather.header("User-Agent"))
    }
}
