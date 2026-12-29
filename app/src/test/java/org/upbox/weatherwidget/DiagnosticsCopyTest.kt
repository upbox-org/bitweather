// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.NetworkException
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherCache
import org.upbox.weatherwidget.data.WeatherDataSource
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiagnosticsCopyTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.AUTO
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
            manualPlaceChosen = false
        }
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Berlin", 52.52, 13.41, "State of Berlin", "Germany"),
                current = Current(
                    tempC = 8.0,
                    condition = Condition.CLOUDY,
                    isDay = false,
                    humidity = 72.0,
                    pressureHpa = 1013.0,
                ),
                daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.RAIN)),
                updatedAt = 1_797_883_320_000L,
                source = WeatherSource.OPEN_METEO,
            ),
        )
    }

    @After
    fun tearDown() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }

    private fun findWithText(root: View, text: String): View? {
        if (root is TextView && root.text?.toString() == text) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findWithText(root.getChildAt(index), text)?.let { return it }
            }
        }
        return null
    }

    private fun layoutActivity(activity: ConfigActivity, heightDp: Int = 470) {
        val width = context.resources.displayMetrics.widthPixels
        val height = (heightDp * context.resources.displayMetrics.density).toInt()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, width, height)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitForPreview(activity: ConfigActivity) {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (activity.previewController.completedVersion >= 1) return
            Thread.sleep(10)
        }
        error("preview did not render")
    }

    private fun clipboardText(activity: ConfigActivity): String {
        val clipboard =
            activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    }


    private fun snapshotFor(place: Place, source: WeatherSource) = WeatherSnapshot(
        place = place,
        current = Current(
            tempC = 8.0,
            condition = Condition.CLOUDY,
            isDay = false,
            humidity = 72.0,
            pressureHpa = 1013.0,
        ),
        daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.RAIN)),
        updatedAt = 1_797_883_320_000L,
        source = source,
    )

    private fun copyDiagnostics(activity: ConfigActivity): String {
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val copy = findWithText(activity.window.decorView, "Copy diagnostics") as? Button
        assertNotNull("Copy diagnostics button missing", copy)
        copy!!.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return clipboardText(activity)
    }

    @Test
    fun `diagnostics panel has no preview draw time and copy includes preview in first line`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        layoutActivity(activity)
        waitForPreview(activity)
        assertNotNull(activity.previewController.lastDurationMs)

        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(
            "Preview draw time row must be gone",
            findWithText(activity.findViewById(R.id.diagnostics_panel), "Preview draw time"),
        )
        val copy = findWithText(activity.window.decorView, "Copy diagnostics") as? Button
        assertNotNull("Copy diagnostics button missing", copy)
        val content = activity.findViewById<ViewGroup>(R.id.config_content)
        val privacy = activity.findViewById<View>(R.id.diagnostics_privacy_note)
        assertEquals(
            "Copy diagnostics must be directly below the privacy note",
            content.indexOfChild(privacy) + 1,
            content.indexOfChild(copy!!),
        )
        copy.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val text = clipboardText(activity)
        val firstLine = text.lineSequence().first()
        val expectedHeader = Regex(
            "^bitweather ${Regex.escape(BuildConfig.VERSION_NAME)} " +
                "\\(${BuildConfig.VERSION_CODE}\\), Android " +
                "${Regex.escape(Build.VERSION.RELEASE)}, preview drawn in \\d+ ms$",
        )
        assertTrue("unexpected first line: $firstLine", expectedHeader.matches(firstLine))
        for (label in listOf(
            R.string.config_breezy_access_label,
            R.string.config_active_source_label,
            R.string.config_updated_at_label,
            R.string.config_current_details_label,
            R.string.config_last_error_label,
            R.string.config_last_search_error_label,
            R.string.config_raw_values_label,
        )) {
            assertTrue(
                "missing label ${activity.getString(label)} in:\n$text",
                text.contains(activity.getString(label)),
            )
        }
        for (id in listOf(
            R.id.breezy_access_status,
            R.id.active_source,
            R.id.updated_at,
            R.id.current_details,
            R.id.last_error,
            R.id.last_search_error,
            R.id.raw_values,
        )) {
            val value = activity.findViewById<TextView>(id).text.toString()
            assertTrue("missing panel value for id $id in:\n$text", text.contains(value))
        }
        assertFalse(text.contains("Preview draw time"))
        assertNull("No toast on Android 13+", ShadowToast.getLatestToast())
        controller.pause().stop().destroy()
    }

    @Test
    fun `copied last search error and last error pass the privacy filter`() {
        SharedPrefsWeatherSettings(context).lastError =
            "OPEN_METEO: Open-Meteo network error: https://api.open-meteo.com/v1/forecast" +
                "?latitude=-45.16&longitude=-135.68"
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.placeSearch = {
            throw NetworkException(
                "Open-Meteo geocoding network error: https://geocoding-api.open-meteo.com/v1/search" +
                    "?name=Berlin&latitude=52.52&longitude=13.41",
            )
        }
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        input.setText("Berlin")
        activity.findViewById<Button>(R.id.place_search_button).performClick()
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val status = activity.findViewById<TextView>(R.id.place_search_status).text.toString()
            if (status == "No internet connection.") break
            Thread.sleep(10)
        }
        assertEquals(
            "No internet connection.",
            activity.findViewById<TextView>(R.id.place_search_status).text.toString(),
        )
        val copy = findWithText(activity.window.decorView, "Copy diagnostics") as? Button
        assertNotNull("Copy diagnostics button missing", copy)
        copy!!.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val text = clipboardText(activity)
        assertTrue(text.contains(activity.getString(R.string.config_last_search_error_label)))
        assertTrue(text.contains(activity.getString(R.string.config_last_error_label)))
        assertTrue(text.contains("https://geocoding-api.open-meteo.com/v1/search"))
        assertTrue(text.contains("https://api.open-meteo.com/v1/forecast"))
        for (secret in listOf("name=Berlin", "latitude=", "longitude=", "-45.16", "-135.68")) {
            assertFalse("copied text exposes $secret:\n$text", text.contains(secret))
        }
        assertFalse("copied text leaks a query string:\n$text", text.contains("?"))
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [32], qualifiers = "de")
    fun `German diagnostics copy shows a toast below Android 13`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val copy = findWithText(activity.window.decorView, "Diagnose kopieren") as? Button
        assertNotNull("Diagnose kopieren button missing", copy)
        copy!!.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals("Kopiert", ShadowToast.getTextOfLatestToast())
        val text = clipboardText(activity)
        for (label in listOf(
            R.string.config_breezy_access_label,
            R.string.config_active_source_label,
            R.string.config_updated_at_label,
            R.string.config_current_details_label,
            R.string.config_last_error_label,
            R.string.config_last_search_error_label,
            R.string.config_raw_values_label,
        )) {
            assertTrue(
                "missing German label ${activity.getString(label)} in:\n$text",
                text.contains(activity.getString(label)),
            )
        }
        assertFalse(text.contains("Preview draw time"))
        assertFalse(text.contains("Zeit für die Vorschau"))
        controller.pause().stop().destroy()
    }

    @Test
    fun `opening diagnostics scrolls its heading to the top and closing leaves scroll`() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        layoutActivity(activity)
        val scroll = activity.findViewById<ScrollView>(R.id.config_scroll)
        val heading = activity.findViewById<View>(R.id.config_diagnostics_heading)
        assertEquals(0, scroll.scrollY)

        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        layoutActivity(activity)
        assertTrue(
            "diagnostics heading did not scroll to the top (scrollY=${scroll.scrollY}, " +
                "headingTop=${heading.top})",
            scroll.scrollY > 0,
        )
        assertEquals(heading.top, scroll.scrollY)
        val openedScroll = scroll.scrollY

        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        layoutActivity(activity)
        val maxScroll = (scroll.getChildAt(0).height - scroll.height).coerceAtLeast(0)
        assertEquals(
            "Closing diagnostics must not scroll beyond the layout clamp",
            minOf(openedScroll, maxScroll),
            scroll.scrollY,
        )
        assertTrue("Closing must not jump back to the top", scroll.scrollY > 0)
        controller.pause().stop().destroy()
    }
    @Test
    fun `copied diagnostics remove own address but keep server address through real path`() {
        val ipv6 = "failed to connect to api.open-meteo.com/2001:db8::2 (port 443) " +
            "from /2001:db8::23%wlan0 (port 48238) after 10000ms: " +
            "isConnected failed: ECONNREFUSED (Connection refused)"
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val failing = object : WeatherDataSource {
            override val source: WeatherSource = WeatherSource.OPEN_METEO
            override fun fetch(place: Place?): WeatherSnapshot = throw java.io.IOException(ipv6)
        }
        val cache = object : WeatherCache {
            override fun read(): WeatherSnapshot? = null
            override fun write(snapshot: WeatherSnapshot) = Unit
        }
        val result = WeatherRepository(failing, failing, cache, settings).refresh()
        assertTrue(result is org.upbox.weatherwidget.data.RefreshResult.Failure)
        val errors = (result as org.upbox.weatherwidget.data.RefreshResult.Failure)
            .errors.joinToString("\n")
        assertFalse(errors.contains("2001:db8::23"))
        assertFalse(errors.contains("%wlan0"))
        assertTrue(errors.contains("api.open-meteo.com/2001:db8::2 (port 443)"))
        val stored = settings.lastError.orEmpty()
        assertFalse("settings.lastError exposes own address: $stored", stored.contains("2001:db8::23"))
        assertFalse(stored.contains("%wlan0"))
        assertTrue(stored.contains("api.open-meteo.com/2001:db8::2 (port 443)"))
        val raw = context.getSharedPreferences(
            SharedPrefsWeatherSettings.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString("last_error", null).orEmpty()
        assertFalse("raw stored value exposes own address: $raw", raw.contains("2001:db8::23"))
        assertFalse(raw.contains("%wlan0"))
        assertTrue(raw.contains("api.open-meteo.com/2001:db8::2 (port 443)"))

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val copy = findWithText(activity.window.decorView, "Copy diagnostics") as? Button
        assertNotNull("Copy diagnostics button missing", copy)
        copy!!.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val text = clipboardText(activity)
        assertFalse("copied diagnostics expose own address:\n$text", text.contains("2001:db8::23"))
        assertFalse(text.contains("%wlan0"))
        assertTrue(text.contains("api.open-meteo.com/2001:db8::2 (port 443)"))
        assertTrue(text.contains("after 10000ms"))
        controller.pause().stop().destroy()
    }

    @Test
    fun `diagnostics uses rounded coordinates when a place has no real name`() {
        val cases = listOf(
            Triple(
                "saved coordinates with empty name",
                Place("48.21, 16.37", 48.21, 16.37),
                WeatherSource.OPEN_METEO,
            ) to Pair("48.2, 16.4", listOf("48.21", "16.37")),
            Triple(
                "Breezy place without a name",
                Place("48.21, 16.37", 48.21, 16.37),
                WeatherSource.BREEZY,
            ) to Pair("48.2, 16.4", listOf("48.21", "16.37")),
            Triple(
                "negative coordinates without a name",
                Place("-48.21, -16.37", -48.21, -16.37),
                WeatherSource.OPEN_METEO,
            ) to Pair("-48.2, -16.4", listOf("-48.21", "-16.37")),
        )
        for ((input, expected) in cases) {
            val (label, place, source) = input
            val settings = SharedPrefsWeatherSettings(context)
            if (label == "saved coordinates with empty name") {
                settings.mode = SourceMode.OPEN_METEO_ONLY
                settings.manualName = ""
                settings.manualAdminArea = null
                settings.manualCountry = null
                settings.manualLat = 48.21
                settings.manualLon = 16.37
                settings.manualPlaceChosen = true
            }
            FileWeatherCache.forContext(context).write(snapshotFor(place, source))
            val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
            val activity = controller.get()
            activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val raw = activity.findViewById<TextView>(R.id.raw_values).text.toString()
            assertTrue("$label: raw values missing ${expected.first}: $raw", raw.contains(expected.first))
            for (fine in expected.second) {
                assertFalse("$label: raw values expose $fine: $raw", raw.contains(fine))
            }
            val copied = clipboardTextAfter(activity)
            assertTrue("$label: copied text missing ${expected.first}:\n$copied", copied.contains(expected.first))
            for (fine in expected.second) {
                assertFalse("$label: copied text exposes $fine:\n$copied", copied.contains(fine))
            }
            controller.pause().stop().destroy()
        }
    }

    private fun clipboardTextAfter(activity: ConfigActivity): String {
        val copy = findWithText(activity.window.decorView, "Copy diagnostics") as? Button
        assertNotNull("Copy diagnostics button missing", copy)
        copy!!.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return clipboardText(activity)
    }

    @Test
    fun `diagnostics keeps a real place name and rounds its coordinates`() {
        FileWeatherCache.forContext(context).write(
            snapshotFor(
                Place("Berlin", 52.52, 13.41, "State of Berlin", "Germany"),
                WeatherSource.OPEN_METEO,
            ),
        )
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val copied = copyDiagnostics(activity)
        assertTrue(copied.contains("\"name\": \"Berlin\""))
        assertTrue(copied.contains("\"lat\": 52.5"))
        assertTrue(copied.contains("\"lon\": 13.4"))
        for (fine in listOf("52.52", "13.41")) {
            assertFalse("real-name copy exposes fine coordinate $fine:\n$copied", copied.contains(fine))
        }
        controller.pause().stop().destroy()
    }

}
