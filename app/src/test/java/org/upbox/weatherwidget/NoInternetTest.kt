// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.OpenMeteoSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NoInternetTest {

    @Test
    fun `test application is the app class`() {
        assertTrue(
            RuntimeEnvironment.getApplication() is BitweatherApplication,
        )
    }

    @Test
    fun `only localhost and the Robolectric repository host are allowed`() {
        val selector = ProxySelector.getDefault()
        val repoHost = URI(
            System.getProperty(
                "robolectric.dependency.repo.url",
                "https://repo1.maven.org/maven2",
            ),
        ).host
        assertNotNull("Robolectric repository URL has no host", repoHost)
        for (uri in listOf(
            URI("http://localhost/"),
            URI("http://127.0.0.1/"),
            URI("https://$repoHost/maven2/"),
        )) {
            assertEquals(
                "expected $uri allowed",
                listOf(Proxy.NO_PROXY),
                selector.select(uri),
            )
        }
        for (host in listOf("example.com", "api.open-meteo.com")) {
            val error = try {
                selector.select(URI("https://$host/"))
                null
            } catch (e: Throwable) {
                e
            }
            assertNotNull("$host was allowed", error)
            val message = error?.message.orEmpty()
            assertTrue(message, message.contains(host))
            assertTrue(
                message,
                message.contains("must not use the internet", ignoreCase = true),
            )
        }
    }

    @Test
    fun `foreign request is refused at once with the host named`() {
        val error = try {
            OpenMeteoSource.defaultClient()
                .newCall(Request.Builder().url("https://example.com/").build())
                .execute()
                .close()
            null
        } catch (e: Throwable) {
            e
        }
        assertNotNull("request to example.com was not refused", error)
        val messages = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" | ")
        assertTrue("host missing from refusal: $messages", messages.contains("example.com"))
        assertTrue(
            "refusal does not say tests must not use the internet: $messages",
            messages.contains("must not use the internet", ignoreCase = true),
        )
    }
}
