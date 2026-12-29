// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import okhttp3.Request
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
