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
import org.robolectric.nativeruntime.DefaultNativeRuntimeLoader

/**
 * Application used by every Robolectric test (see robolectric.properties).
 *
 * WorkManager is initialized before any test runs, with an executor that never
 * starts a worker. Its task executor stays at the default so the database and
 * queued work remain usable. Tests that need a worker run it directly.
 *
 * Every HTTP request to a host other than localhost is refused at once by the
 * default proxy selector that the app's OkHttp clients use.
 */
class BitweatherTestApplication : BitweatherApplication() {
    override fun onCreate() {
        ProxySelector.setDefault(NoInternetProxySelector())
        // Load once on the test thread before WorkManager can open SQLite on a
        // background thread; otherwise another sandbox can open the same fonts
        // zip while this copy is still running.
        DefaultNativeRuntimeLoader.injectAndLoad()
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
        override fun select(uri: URI?): List<Proxy> {
            val host = uri?.host?.lowercase()
            if (
                host == null ||
                host == "localhost" ||
                host == "127.0.0.1" ||
                host == "::1" ||
                host == "[::1]"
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
