// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.ConfigActivity
import org.upbox.weatherwidget.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ParseErrorDiagnosticsTest {

    private val context: Application get() = RuntimeEnvironment.getApplication()
    private val latitude = "52.52"
    private val longitude = "13.41"

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        Robolectric.setupContentProvider(
            BadBlobProvider::class.java,
            "org.breezyweather.provider.weather",
        )
    }

    private fun textOf(view: View): String = buildString {
        fun visit(node: View) {
            if (node is TextView) {
                append(node.text?.toString().orEmpty()).append('\n')
            }
            if (node is ViewGroup) {
                for (index in 0 until node.childCount) visit(node.getChildAt(index))
            }
        }
        visit(view)
    }

    @Test
    fun `breezy truncated and malformed blobs use a fixed parse error`() {
        val json = """{"latitude":$latitude,"longitude":$longitude,"current":{}}"""
        val compressed = Gzip.compress(json)
        val blobs = listOf(
            compressed.copyOf(compressed.size / 2),
            json.toByteArray(Charsets.UTF_8),
        )
        for (blob in blobs) {
            BadBlobProvider.blob = blob
            val error = try {
                BreezyProviderAccess.queryWeatherJson(
                    context,
                    BreezyContract.VARIANTS.first(),
                    "loc",
                )
                fail("expected ParseException")
                return
            } catch (e: ParseException) {
                e
            }
            assertEquals("Could not parse the Breezy Weather data", error.message)
            assertNotNull("Breezy blob parse error must keep its cause", error.cause)
            assertFalse(error.message.orEmpty().contains(latitude))
            assertFalse(error.message.orEmpty().contains(longitude))
        }
    }

    @Test
    fun `old stored parse error is cut on read and in diagnostics`() {
        val oldError =
            """OPEN_METEO: Could not parse Open-Meteo JSON: Unexpected JSON token JSON input: {"latitude":$latitude,"longitude":$longitude}"""
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("last_error", oldError).commit()

        val read = SharedPrefsWeatherSettings(context).lastError.orEmpty()
        assertTrue("prefix should remain: $read", read.startsWith("OPEN_METEO: Could not parse Open-Meteo JSON:"))
        assertFalse("JSON input must be cut on read: $read", read.contains("JSON input"))
        assertFalse("latitude leaked on read: $read", read.contains(latitude))
        assertFalse("longitude leaked on read: $read", read.contains(longitude))

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val panelText = textOf(activity.findViewById(R.id.diagnostics_panel))
        assertFalse("diagnostics panel leaks JSON input:\n$panelText", panelText.contains("JSON input"))
        assertFalse("diagnostics panel leaks latitude:\n$panelText", panelText.contains(latitude))
        assertFalse("diagnostics panel leaks longitude:\n$panelText", panelText.contains(longitude))
        controller.pause().stop().destroy()
    }

    class BadBlobProvider : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor = MatrixCursor(arrayOf(BreezyContract.COLUMN_WEATHER)).apply {
            addRow(arrayOf<Any>(blob))
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0

        companion object {
            var blob: ByteArray = ByteArray(0)
        }
    }
}
