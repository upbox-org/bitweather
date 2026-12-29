// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import androidx.work.Configuration
import androidx.work.WorkManager
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.Executor

/**
 * Application used by every Robolectric test (see robolectric.properties).
 *
 * WorkManager is initialized before any test runs, with an executor that never
 * starts a worker. Its task executor stays at the default so the database and
 * queued work remain usable. Tests that need a worker run it directly.
 *
 * Every HTTP request to a host other than localhost and Robolectric's Maven
 * repository host is refused at once by the default proxy selector that the
 * app's OkHttp clients use.
 */
class BitweatherTestApplication : BitweatherApplication() {
    override fun onCreate() {
        ProxySelector.setDefault(NoInternetProxySelector())
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(
                this,
                Configuration.Builder()
                    .setExecutor(Executor { /* Workers never run in tests. */ })
                    .build(),
            )
        }
        super.onCreate()
    }

    private class NoInternetProxySelector : ProxySelector() {
        private val robolectricRepoHost: String? = runCatching {
            URI(
                System.getProperty(
                    "robolectric.dependency.repo.url",
                    "https://repo1.maven.org/maven2",
                ),
            ).host?.lowercase()
        }.getOrNull()

        override fun select(uri: URI?): List<Proxy> {
            val host = uri?.host?.lowercase()
            // Robolectric downloads Android SDK jars after app start through URL.openConnection() and the default selector, so its repository host must stay allowed (its own proxy settings pass an explicit proxy and never ask this selector).
            if (
                host == null ||
                host == "localhost" ||
                host == "127.0.0.1" ||
                host == "::1" ||
                host == "[::1]" ||
                host == robolectricRepoHost
            ) {
                return listOf(Proxy.NO_PROXY)
            }
            throw IllegalArgumentException(
                "Tests must not use the internet: $host",
            )
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
    }
}
