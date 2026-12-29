// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.FakeBreezyProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BreezyErrorMessageTest {

    private val context: Application = RuntimeEnvironment.getApplication()
    private val variant = BreezyContract.VARIANTS.first()
    private val leaked = "provider leaked 52.52437 13.41053"

    @Before
    fun setUp() {
        FakeBreezyProvider.reset()
        Robolectric.setupContentProvider(
            FakeBreezyProvider::class.java,
            "org.breezyweather.provider.weather",
        )
        Shadows.shadowOf(context).grantPermissions("org.breezyweather.READ_PROVIDER")
        Shadows.shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                packageName = "org.breezyweather"
                applicationInfo = ApplicationInfo().apply {
                    packageName = "org.breezyweather"
                    enabled = true
                }
            },
        )
    }

    @After
    fun tearDown() = FakeBreezyProvider.reset()

    private fun assertFixedMessage(name: String, expected: String, block: () -> Unit) {
        try {
            block()
            fail("$name did not fail")
        } catch (e: WeatherSourceException) {
            assertEquals(name, expected, e.message)
            assertFalse("$name leaks provider text: ${e.message}", e.message.orEmpty().contains("provider leaked"))
            assertFalse("$name leaks coordinates: ${e.message}", e.message.orEmpty().contains("52.52437"))
            assertNotNull("$name keeps the cause", e.cause)
            assertEquals(leaked, e.cause?.message)
        }
    }

    @Test
    fun `provider query exceptions become fixed messages with causes`() {
        FakeBreezyProvider.queryError = IllegalArgumentException(leaked)
        assertFixedMessage(
            "version",
            "Breezy provider org.breezyweather.provider.weather is not available (IllegalArgumentException)",
        ) {
            BreezyProviderAccess.requireCompatibleVersion(context, variant)
        }
        assertFixedMessage("locations", "Could not query Breezy locations (IllegalArgumentException)") {
            BreezyProviderAccess.queryLocations(context, variant)
        }
        assertFixedMessage("weather", "Could not query Breezy weather (IllegalArgumentException)") {
            BreezyProviderAccess.queryWeatherJson(context, variant, "loc")
        }
    }

    @Test
    fun `unexpected Breezy failure uses a fixed message and keeps its cause`() {
        val leakingCache = object : WeatherCache {
            override fun read(): WeatherSnapshot? = throw IllegalStateException(leaked)
            override fun write(snapshot: WeatherSnapshot) = Unit
        }
        val source = BreezySource(
            context,
            cache = leakingCache,
            settings = SharedPrefsWeatherSettings(context),
        )
        try {
            source.fetch(null)
            fail("fetch did not fail")
        } catch (e: EmptyDataException) {
            assertEquals("Failed to read Breezy Weather data (IllegalStateException)", e.message)
            assertFalse(e.message.orEmpty().contains("provider leaked"))
            assertFalse(e.message.orEmpty().contains("52.52437"))
            assertEquals(leaked, e.cause?.message)
        }
    }
}
