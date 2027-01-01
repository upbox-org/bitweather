// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.widget.ImageView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.work.Configuration
import androidx.work.WorkManager
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowPackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.Current
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FakePackTree
import org.upbox.weatherwidget.data.EndlessInputStream
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.GeocodingResult
import org.upbox.weatherwidget.data.HttpException
import org.upbox.weatherwidget.data.IconPackInstallResult
import org.upbox.weatherwidget.data.NetworkException
import org.upbox.weatherwidget.data.RefreshScheduler
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.PackTestSupport
import org.upbox.weatherwidget.data.ParseException
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherDataSource
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import java.io.File
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConfigActivityTest {

    private val context = RuntimeEnvironment.getApplication()
    private val placeWorkName = RefreshScheduler.PLACE_WORK_NAME
    private lateinit var previousTimeZone: TimeZone

    private fun activeWork(name: String): List<androidx.work.WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()
            .filter {
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                    it.state == androidx.work.WorkInfo.State.RUNNING
            }

    @Before
    fun setUp() {
        previousTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "iconpacks").deleteRecursively()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        SharedPrefsWeatherSettings(context).apply {
            mode = SourceMode.BREEZY_ONLY
            manualName = "Berlin"
            manualAdminArea = "State of Berlin"
            manualCountry = "Germany"
            manualLat = 52.52
            manualLon = 13.41
        }
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousTimeZone)
    }

    @Test
    fun `config activity shows debug screen, place search and advanced fields`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.temperatureUnit = TemperatureUnit.FAHRENHEIT

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity.findViewById<TextView>(R.id.active_source))
        assertNotNull(activity.findViewById<TextView>(R.id.updated_at))
        assertNotNull(activity.findViewById<TextView>(R.id.current_details))
        assertNotNull(activity.findViewById<TextView>(R.id.last_error))
        assertNotNull(activity.findViewById<TextView>(R.id.raw_values))
        assertNotNull(activity.findViewById<Button>(R.id.refresh_now_button))
        assertNotNull(activity.findViewById<Button>(R.id.grant_breezy_button))
        assertNotNull(activity.findViewById<EditText>(R.id.place_search_input))
        assertNotNull(activity.findViewById<Button>(R.id.place_search_button))
        assertNotNull(activity.findViewById<LinearLayout>(R.id.place_search_results))
        assertNotNull(activity.findViewById<EditText>(R.id.manual_name))
        val fontGroup = activity.findViewById<RadioGroup>(R.id.font_group)
        assertEquals(9, fontGroup.childCount)
        val fontOption = fontGroup.getChildAt(0) as RadioButton
        assertEquals("Press Start 2P", fontOption.text.toString())
        assertTrue(fontOption.isChecked)
        assertEquals("press-start-2p", fontOption.tag)
        assertNotNull("font sample missing", fontOption.compoundDrawablesRelative[2])
        assertNotNull(activity.findViewById<TextView>(R.id.icon_pack_status))
        assertEquals(View.GONE, activity.findViewById<TextView>(R.id.icon_pack_status).visibility)
        assertNotNull(activity.findViewById<TextView>(R.id.icon_pack_errors))
        assertEquals(View.GONE, activity.findViewById<TextView>(R.id.icon_pack_errors).visibility)
        assertNotNull(activity.findViewById<Button>(R.id.choose_icon_pack_button))
        val iconPackGroup = activity.findViewById<RadioGroup>(R.id.icon_pack_group)
        assertEquals(4, iconPackGroup.childCount)
        val monoOption = iconPackGroup.getChildAt(1) as RadioButton
        assertEquals("Light, one colour", monoOption.text.toString())
        assertNotNull("icon pack sample missing", monoOption.compoundDrawablesRelative[2])
        assertEquals("Colour", (iconPackGroup.getChildAt(0) as RadioButton).text.toString())
        assertEquals("Dark, one colour", (iconPackGroup.getChildAt(2) as RadioButton).text.toString())
        assertEquals(
            "Pixel icons, based on Syed Sarib",
            (iconPackGroup.getChildAt(3) as RadioButton).text.toString(),
        )
        assertEquals("Slot 1", activity.findViewById<TextView>(R.id.widget_slot_label_1).text.toString())
        assertEquals(
            "Slot 5, only if there is room",
            activity.findViewById<TextView>(R.id.widget_slot_label_5).text.toString(),
        )
        assertEquals("Berlin", activity.findViewById<TextView>(R.id.current_place).text.toString())

        assertTrue(activity.findViewById<RadioButton>(R.id.unit_fahrenheit).isChecked)
        assertEquals(SourceMode.BREEZY_ONLY, settings.mode)
        assertEquals("Berlin", activity.findViewById<EditText>(R.id.manual_name).text.toString())

        activity.findViewById<RadioButton>(R.id.unit_celsius).performClick()
        assertEquals(TemperatureUnit.CELSIUS, settings.temperatureUnit)

        val name = activity.findViewById<EditText>(R.id.manual_name)
        val lat = activity.findViewById<EditText>(R.id.manual_lat)
        val lon = activity.findViewById<EditText>(R.id.manual_lon)
        name.setText("München")
        lat.setText("48.1372")
        lon.setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertEquals("München", settings.manualName)
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)
        assertEquals(null, settings.manualAdminArea)
        assertEquals(null, settings.manualCountry)
        controller.pause().stop().destroy()
    }

    @Test
    fun `debug screen shows extra current values and precipitation window`() {
        val daily = (15..19).map { day ->
            Daily("2026-12-$day", 6.0, -1.0, Condition.CLOUDY)
        }
        FileWeatherCache.forContext(context).write(
            WeatherSnapshot(
                place = Place("Berlin", 52.52, 13.41),
                current = Current(
                    tempC = 4.2,
                    condition = Condition.RAIN,
                    isDay = false,
                    feelsLikeC = 0.9,
                    humidity = 89.0,
                    windSpeedKmh = 10.8,
                    windDirDeg = 195.0,
                    pressureHpa = 1015.4,
                    uv = 0.0,
                ),
                daily = daily,
                updatedAt = 1_800_000_000_000L,
                source = WeatherSource.OPEN_METEO,
                precip = PrecipWindow(
                    probMax = 60,
                    startsAt = "2026-12-17T15:00:00+01:00",
                    endsAt = "2026-12-17T17:00:00+01:00",
                    ongoing = false,
                ),
            ),
        )

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val details = activity.findViewById<TextView>(R.id.current_details).text.toString()
        assertTrue(details.contains("feelsLike=0.9"))
        assertTrue(details.contains("humidity=89.0"))
        assertTrue(details.contains("windSpeed=10.8"))
        assertTrue(details.contains("windDir=195.0"))
        assertTrue(details.contains("pressure=1015.4"))
        assertTrue(details.contains("uv=0.0"))
        assertTrue(details.contains("probMax=60"))
        assertTrue(details.contains("ongoing=false"))
        val raw = activity.findViewById<TextView>(R.id.raw_values).text.toString()
        assertTrue(raw.contains("feelsLikeC"))
        assertTrue(raw.contains("precip"))
        controller.pause().stop().destroy()
    }

    @Test
    fun `icon pack setting lists built-ins installed pack and switches between them`() {
        val store = IconPackStore(context)
        val files = PackTestSupport.loadAssetPack(context)
        files["pack.json"] = PackTestSupport.packJson("Example Pack")
        assertTrue(store.install(files) is IconPackInstallResult.Success)

        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val statusView = activity.findViewById<TextView>(R.id.icon_pack_status)
        assertEquals(View.VISIBLE, statusView.visibility)
        assertTrue(statusView.text.toString().contains("Installed pack: Example Pack"))
        assertTrue(statusView.text.toString().contains("upbox-org"))
        assertTrue(statusView.text.toString().contains("GPL-3.0-or-later"))
        val group = activity.findViewById<RadioGroup>(R.id.icon_pack_group)
        assertEquals(5, group.childCount)
        val labels = (0 until group.childCount)
            .map { (group.getChildAt(it) as RadioButton).text.toString() }
        assertEquals(
            listOf(
                "Colour",
                "Light, one colour",
                "Dark, one colour",
                "Pixel icons, based on Syed Sarib",
                "Example Pack",
            ),
            labels,
        )

        val mono = activity.findViewById<RadioButton>(R.id.icon_pack_mono)
        mono.performClick()
        assertEquals("mono", store.activeSelection())
        assertTrue(
            "installed pack details stay visible",
            activity.findViewById<TextView>(R.id.icon_pack_status).text.toString()
                .contains("Example Pack"),
        )

        val installed = activity.findViewById<RadioButton>(R.id.icon_pack_custom)
        installed.performClick()
        assertTrue(activity.findViewById<TextView>(R.id.icon_pack_status).text.toString().contains("Example Pack"))
        assertEquals("custom", store.activeSelection())
        controller.pause().stop().destroy()
    }

    @Test
    fun `icon pack preview samples use the larger drawings and fall back together`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val v1 = activity.loadIconPackSamples("default")
        assertEquals(4, v1.size)
        assertTrue(v1.all { it.width == 16 && it.height == 16 })
        val large = activity.loadIconPackSamples("syed")
        assertEquals(4, large.size)
        assertTrue(large.all { it.width == 23 && it.height == 23 })

        val files = PackTestSupport.loadAssetPack(context, "iconpack-syed")
        files.remove("weather-large/RAIN_day.png")
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        val fallback = activity.loadIconPackSamples("custom")
        assertEquals(4, fallback.size)
        assertTrue("one missing larger file must fall back for all four", fallback.all { it.width == 16 && it.height == 16 })
        controller.pause().stop().destroy()
    }

    @Test
    fun `stored pack with overlong name opens settings without the long text`() {
        val files = PackTestSupport.loadAssetPack(context)
        files["pack.json"] = PackTestSupport.packJson("W".repeat(2000))
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("active", "custom").commit()
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val status = activity.findViewById<TextView>(R.id.icon_pack_status)
        val lines = status.text.toString().lines()
        assertEquals(
            "The installed icon pack breaks a rule. The widget shows the built-in icons.",
            lines[0],
        )
        assertEquals(
            "You can send these details to the person or the AI that made the pack:",
            lines[1],
        )
        assertTrue(lines[2].startsWith("• pack.json: name has 2000 characters; the maximum is 60."))
        assertTrue(status.text.toString().contains("Fix: shorten \"name\""))
        assertFalse(status.text.toString().contains("The icon pack could not be read."))
        val customOption = activity.findViewById<RadioButton>(R.id.icon_pack_custom)
        assertNotNull(customOption)
        assertTrue(
            "radio label kept the long name: ${customOption.text.length} chars",
            customOption.text.length <= 30,
        )
        val iconPath = "weather/RAIN_day.png"
        val served = IconPackStore(context).readActiveFile(iconPath)
        val defaultBytes = PackTestSupport.loadAssetPack(context).getValue(iconPath)
        assertNotNull("widget icon must fall back to the built-in default pack", served)
        assertTrue(served!!.contentEquals(defaultBytes))

        activity.findViewById<RadioButton>(R.id.icon_pack_mono).performClick()
        val builtinText = status.text.toString()
        assertTrue(
            builtinText.lines()[0] == "The installed icon pack breaks a rule.",
        )
        assertFalse(builtinText.contains("widget shows"))
        assertTrue(builtinText.contains("name has 2000 characters"))
        controller.pause().stop().destroy()
    }

    @Test
    fun `stored oversized pack json shows the size reason`() {
        val files = PackTestSupport.loadAssetPack(context)
        files["pack.json"] = " ".repeat(70_000).toByteArray()
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("active", "custom").commit()
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val status = controller.get().findViewById<TextView>(R.id.icon_pack_status)
        val text = status.text.toString()
        assertTrue(text.startsWith(
            "The installed icon pack breaks a rule. The widget shows the built-in icons.\n",
        ))
        assertTrue(text.contains("pack.json is larger than the limit of 65536 bytes (64 KB)."))
        controller.pause().stop().destroy()
    }

    @Test
    fun `unreadable installed pack keeps the old sentence`() {
        val files = PackTestSupport.loadAssetPack(context)
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        val packJson = File(custom, "pack.json")
        assertTrue(packJson.setReadable(false))
        try {
            context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString("active", "custom").commit()
            val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
            val status = controller.get().findViewById<TextView>(R.id.icon_pack_status)
            assertEquals("The icon pack could not be read.", status.text.toString())
            controller.pause().stop().destroy()
        } finally {
            packJson.setReadable(true)
        }
    }

    @Test
    @Config(qualifiers = "de")
    fun `stored broken pack shows German heading with and without widget sentence`() {
        val files = PackTestSupport.loadAssetPack(context)
        files["pack.json"] = PackTestSupport.packJson("Ok", author = "A\\nB")
        val custom = File(context.filesDir, "iconpacks/custom")
        for ((path, bytes) in files) {
            val target = File(custom, path)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        context.getSharedPreferences(IconPackStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("active", "custom").commit()
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val status = activity.findViewById<TextView>(R.id.icon_pack_status)
        val lines = status.text.toString().lines()
        assertEquals(
            "Das installierte Symbolpaket verstößt gegen eine Regel. Das Widget zeigt die eingebauten Symbole.",
            lines[0],
        )
        assertEquals(
            "Die Details sind auf Englisch, damit du sie der Person oder der KI schicken kannst, die das Paket gebaut hat:",
            lines[1],
        )
        assertTrue(lines[2].startsWith("• pack.json: author contains a line break or control character."))
        activity.findViewById<RadioButton>(R.id.icon_pack_dark).performClick()
        val builtinLines = status.text.toString().lines()
        assertEquals(
            "Das installierte Symbolpaket verstößt gegen eine Regel.",
            builtinLines[0],
        )
        assertFalse(status.text.toString().contains("Widget"))
        controller.pause().stop().destroy()
    }

    private fun pickTree(
        activity: ConfigActivity,
        treeUri: android.net.Uri,
        uncaught: java.util.concurrent.atomic.AtomicReference<Throwable?>,
    ): TextView {
        val method = ConfigActivity::class.java.getDeclaredMethod(
            "onActivityResult",
            Int::class.java,
            Int::class.java,
            android.content.Intent::class.java,
        ).apply { isAccessible = true }
        method.invoke(
            activity,
            4202,
            android.app.Activity.RESULT_OK,
            android.content.Intent().setData(treeUri),
        )
        val button = activity.findViewById<Button>(R.id.choose_icon_pack_button)
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline &&
            !button.isEnabled && uncaught.get() == null
        ) {
            Thread.sleep(20)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return activity.findViewById(R.id.icon_pack_errors)
    }

    @Test
    fun `config activity survives endless stream, nested json and wrong folder`() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        val activity = Robolectric.buildActivity(ConfigActivity::class.java).setup().get()
        val uncaught = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught.set(error) }
        try {
            val endlessTree = FakePackTree.fromAssetPack(context)
            val endless = EndlessInputStream()
            endlessTree.file("LICENSE", { endless })
            val endlessErrors = pickTree(activity, endlessTree.install(context), uncaught)
            assertEquals(null, uncaught.get())
            assertTrue(activity.findViewById<Button>(R.id.choose_icon_pack_button).isEnabled)
            assertEquals(View.VISIBLE, endlessErrors.visibility)
            assertTrue(endlessErrors.text.toString().contains("LICENSE"))
            assertTrue(endlessErrors.text.toString().contains("65536"))
            assertTrue("read ${endless.bytesRead} bytes", endless.bytesRead <= 65537)

            val deepTree = FakePackTree.fromAssetPack(context)
            deepTree.file("pack.json", "[".repeat(1000).toByteArray())
            val deepErrors = pickTree(activity, deepTree.install(context), uncaught)
            assertEquals(null, uncaught.get())
            assertTrue(activity.findViewById<Button>(R.id.choose_icon_pack_button).isEnabled)
            assertTrue(deepErrors.text.toString().contains("nested too deeply"))
            assertTrue(deepErrors.text.toString().contains("16"))

            val parentTree = FakePackTree()
            for ((path, bytes) in PackTestSupport.loadAssetPack(context)) {
                parentTree.file("My pack/$path", bytes)
            }
            val parentErrors = pickTree(activity, parentTree.install(context), uncaught)
            assertEquals(null, uncaught.get())
            assertTrue(activity.findViewById<Button>(R.id.choose_icon_pack_button).isEnabled)
            val parentText = parentErrors.text.toString()
            assertEquals(
                "The icon pack was not installed. The previous pack is still in use.\n" +
                    "This folder has no pack.json. Choose the folder that contains pack.json directly.",
                parentText,
            )
            assertFalse(parentText.contains("• "))
            assertFalse(parentText.contains("details"))
            assertEquals(listOf("root"), parentTree.queries)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
        assertEquals(null, uncaught.get())
    }

    @Test
    fun `refused pack shows at most ten problems, more line and selectable text`() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        val tree = FakePackTree.fromAssetPack(context)
        for (index in 0 until 12) {
            tree.file("extra$index.txt", "x".toByteArray())
        }
        val activity = Robolectric.buildActivity(ConfigActivity::class.java).setup().get()
        val uncaught = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught.set(error) }
        val errors = try {
            pickTree(activity, tree.install(context), uncaught)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
        assertEquals(null, uncaught.get())
        val text = errors.text.toString()
        val lines = text.lines()
        assertEquals(View.VISIBLE, errors.visibility)
        assertEquals("The icon pack was not installed. The previous pack is still in use.", lines[0])
        assertEquals(
            "You can send these details to the person or the AI that made the pack:",
            lines[1],
        )
        assertTrue(lines[2].startsWith("• "))
        assertEquals(10, text.lines().count { it.startsWith("• ") })
        assertTrue(text.contains("• extra0.txt:"))
        assertEquals("and 2 more", lines.last())
        assertTrue("error text must be selectable", errors.isTextSelectable)
    }

    @Test
    fun `long file name in refusal is shortened to 80 characters`() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        val longName = "x".repeat(120) + ".txt"
        val tree = FakePackTree.fromAssetPack(context)
        tree.file(longName, "x".toByteArray())
        val activity = Robolectric.buildActivity(ConfigActivity::class.java).setup().get()
        val uncaught = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught.set(error) }
        val errors = try {
            pickTree(activity, tree.install(context), uncaught)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
        assertEquals(null, uncaught.get())
        val text = errors.text.toString()
        assertTrue(text.contains("x".repeat(80) + "…"))
        assertFalse(text.contains("x".repeat(81)))
    }

    @Test
    @Config(qualifiers = "de")
    fun `German refusal uses localized first lines, wrong folder and und weitere`() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        val activity = Robolectric.buildActivity(ConfigActivity::class.java).setup().get()
        val uncaught = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught.set(error) }
        try {
            val manyTree = FakePackTree.fromAssetPack(context)
            for (index in 0 until 12) {
                manyTree.file("extra$index.txt", "x".toByteArray())
            }
            val manyErrors = pickTree(activity, manyTree.install(context), uncaught)
            val manyText = manyErrors.text.toString()
            val manyLines = manyText.lines()
            assertEquals(
                "Das Symbolpaket wurde nicht installiert. Das vorherige Paket bleibt aktiv.",
                manyLines[0],
            )
            assertEquals(
                "Die Details sind auf Englisch, damit du sie der Person oder der KI schicken kannst, die das Paket gebaut hat:",
                manyLines[1],
            )
            assertTrue(manyLines[2].startsWith("• "))
            assertEquals("und 2 weitere", manyLines.last())
            assertFalse(manyText.contains("and 2 more"))
            assertEquals(10, manyText.lines().count { it.startsWith("• ") })

            val parentTree = FakePackTree()
            for ((path, bytes) in PackTestSupport.loadAssetPack(context)) {
                parentTree.file("My pack/$path", bytes)
            }
            val parentErrors = pickTree(activity, parentTree.install(context), uncaught)
            val parentText = parentErrors.text.toString()
            assertEquals(
                "Das Symbolpaket wurde nicht installiert. Das vorherige Paket bleibt aktiv.\n" +
                    "In diesem Ordner fehlt pack.json. Wähle den Ordner, in dem pack.json direkt liegt.",
                parentText,
            )
            assertFalse(parentText.contains("• "))
            assertFalse(parentText.contains("Englisch"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
        assertEquals(null, uncaught.get())
    }

    private class FakeSource(
        override val source: WeatherSource,
    ) : WeatherDataSource {
        val requestedPlaces = mutableListOf<Place?>()
        var result: () -> WeatherSnapshot = { error("fake result not configured") }

        override fun fetch(place: Place?): WeatherSnapshot {
            requestedPlaces += place
            return result()
        }
    }

    private fun snapshot(source: WeatherSource, place: Place) = WeatherSnapshot(
        place = place,
        current = Current(8.0, Condition.CLOUDY, false),
        daily = listOf(Daily("2026-12-21", 9.0, 2.0, Condition.CLOUDY)),
        updatedAt = 1_797_883_320_000L,
        source = source,
    )

    private fun installBreezy(packageName: String) {
        val info = PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                enabled = true
            }
        }
        (Shadows.shadowOf(context.packageManager) as ShadowPackageManager).installPackage(info)
    }

    @Test
    fun `advanced save with empty display name falls back to coordinates`() {
        val settings = SharedPrefsWeatherSettings(context)
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.findViewById<EditText>(R.id.manual_name).setText("")
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertEquals("", settings.manualName)
        assertEquals("48.14, 11.58", activity.findViewById<TextView>(R.id.current_place).text.toString())
        controller.pause().stop().destroy()
    }
    private fun awaitStatus(activity: ConfigActivity, text: String) {
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity.findViewById<TextView>(R.id.config_weather_status).text.toString() != text
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `open meteo only pick replaces remembered Breezy place and requests it`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        settings.lastBreezyPlace = Place("Hamburg", 53.55, 9.99, "Hamburg", "Germany")
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val source = BlockingSource(WeatherSource.OPEN_METEO)
        val picked = Place("München", 48.1372, 11.5756, null, "Germany")
        source.result = snapshot(WeatherSource.OPEN_METEO, picked)
        activity.repository = WeatherRepository(
            source,
            source,
            FileWeatherCache.forContext(context),
            settings,
        )
        val previewBefore = activity.previewController.completedVersion

        activity.selectGeocodingResult(
            GeocodingResult("München", null, "Germany", 48.1372, 11.5756),
        )
        assertEquals(
            "Refreshing…",
            activity.findViewById<TextView>(R.id.config_weather_status).text.toString(),
        )
        assertTrue("foreground refresh did not start", source.started.await(5, TimeUnit.SECONDS))
        assertNull(settings.lastBreezyPlace)
        source.release.countDown()
        assertTrue("refresh did not finish", source.finished.await(5, TimeUnit.SECONDS))
        awaitStatus(activity, "München, updated on Dec 21 at 21:02, from Open-Meteo")
        assertEquals(
            "München, updated on Dec 21 at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.config_weather_status).text.toString(),
        )
        val requested = source.requestedPlaces.single()!!
        assertEquals("München", requested.name)
        assertEquals(48.1372, requested.lat, 0.0001)
        assertEquals(11.5756, requested.lon, 0.0001)
        assertTrue(
            activity.findViewById<TextView>(R.id.current_place).text.toString()
                .startsWith("München"),
        )
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity.previewController.completedVersion <= previewBefore
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(activity.previewController.completedVersion > previewBefore)
        controller.pause().stop().destroy()
    }

    @Test
    fun `open meteo only place line keeps remembered Breezy place without a choice`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        settings.lastBreezyPlace = Place("Hamburg", 53.55, 9.99, "Hamburg", "Germany")
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(
            activity.findViewById<TextView>(R.id.current_place).text.toString()
                .startsWith("Hamburg"),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `Breezy place note follows mode and access`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.AUTO
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val note = activity.findViewById<TextView>(R.id.config_place_breezy_note)
        assertEquals(View.GONE, note.visibility)

        activity.findViewById<RadioButton>(R.id.mode_breezy).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, note.visibility)
        assertEquals(
            "The place comes from Breezy Weather. To use your own choice, " +
                "set the source to “Open-Meteo only”.",
            note.text.toString(),
        )

        activity.findViewById<RadioButton>(R.id.mode_auto).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, note.visibility)

        val breezy = FakeSource(WeatherSource.BREEZY)
        val openMeteo = FakeSource(WeatherSource.OPEN_METEO)
        val berlin = Place("Berlin", 52.52, 13.41)
        breezy.result = { throw org.upbox.weatherwidget.data.ProviderAbsentException() }
        openMeteo.result = { snapshot(WeatherSource.OPEN_METEO, berlin) }
        activity.repository = WeatherRepository(
            breezy,
            openMeteo,
            FileWeatherCache.forContext(context),
            settings,
        )
        installBreezy("org.breezyweather")
        Shadows.shadowOf(context as Application)
            .grantPermissions("org.breezyweather.READ_PROVIDER")
        activity.onRequestPermissionsResult(
            4201,
            arrayOf("org.breezyweather.READ_PROVIDER"),
            intArrayOf(PackageManager.PERMISSION_GRANTED),
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("connected but no Breezy place yet", View.GONE, note.visibility)

        settings.lastBreezyPlace = Place("Hamburg", 53.55, 9.99, "Hamburg", "Germany")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, note.visibility)

        activity.findViewById<RadioButton>(R.id.mode_open_meteo).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, note.visibility)
        controller.pause().stop().destroy()
    }

    @Test
    fun `automatic Breezy note appears with a known place or Breezy weather`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.AUTO
        installBreezy("org.breezyweather")
        Shadows.shadowOf(context as Application)
            .grantPermissions("org.breezyweather.READ_PROVIDER")
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val note = activity.findViewById<TextView>(R.id.config_place_breezy_note)
        assertEquals(View.GONE, note.visibility)

        settings.lastBreezyPlace = Place("Hamburg", 53.55, 9.99, "Hamburg", "Germany")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, note.visibility)

        settings.lastBreezyPlace = null
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, note.visibility)

        FileWeatherCache.forContext(context).write(
            snapshot(WeatherSource.BREEZY, Place("Hamburg", 53.55, 9.99)),
        )
        org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(context)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, note.visibility)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `German Breezy place note uses the localized source name`() {
        SharedPrefsWeatherSettings(context).mode = SourceMode.BREEZY_ONLY
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val note = controller.get().findViewById<TextView>(R.id.config_place_breezy_note)
        assertEquals(View.VISIBLE, note.visibility)
        assertEquals(
            "Der Ort kommt aus Breezy Weather. Soll deine eigene Wahl gelten, " +
                "stell die Quelle auf „Nur Open-Meteo“.",
            note.text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `automatic mode hides Breezy absence in settings but diagnostics keep it`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.AUTO
        settings.lastError =
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found"
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.config_weather_error).visibility)
        assertTrue(
            activity.findViewById<TextView>(R.id.last_error).text.toString()
                .contains("BREEZY: ProviderAbsentException"),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `automatic mode shows Open-Meteo failure in settings when Breezy is absent`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.AUTO
        settings.lastError =
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found | " +
            "OPEN_METEO: HttpException: Open-Meteo returned HTTP 500"
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val error = activity.findViewById<TextView>(R.id.config_weather_error)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals("The weather service did not answer.", error.text.toString())
        controller.pause().stop().destroy()
    }

    @Test
    fun `Breezy only keeps the Breezy absence error`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.BREEZY_ONLY
        settings.lastError =
            "BREEZY: ProviderAbsentException: No Breezy Weather installation found"
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val error = activity.findViewById<TextView>(R.id.config_weather_error)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals("Breezy Weather is not installed.", error.text.toString())
        controller.pause().stop().destroy()
    }

    private class BlockingSource(override val source: WeatherSource) : WeatherDataSource {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val requestedPlaces = mutableListOf<Place?>()
        lateinit var result: WeatherSnapshot
        var resultProvider: ((Place?) -> WeatherSnapshot)? = null
        var error: Exception? = null

        override fun fetch(place: Place?): WeatherSnapshot {
            requestedPlaces += place
            started.countDown()
            try {
                release.await()
                error?.let { throw it }
                return resultProvider?.invoke(place) ?: result
            } finally {
                finished.countDown()
            }
        }
    }

    @Test
    fun `leaving settings during refresh keeps result and updates widgets`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val providerInfo = AppWidgetProviderInfo().apply {
            provider = android.content.ComponentName(context, BitweatherWidgetProvider::class.java)
        }
        val shadowManager = Shadows.shadowOf(AppWidgetManager.getInstance(context))
            as ShadowAppWidgetManager
        shadowManager.addBoundWidget(43, providerInfo)
        FileWeatherCache.forContext(context).write(
            snapshot(WeatherSource.OPEN_METEO, Place("Berlin", 52.52, 13.41)),
        )
        BitweatherWidgetProvider.updateAllWidgets(context)
        val source = BlockingSource(WeatherSource.OPEN_METEO)
        source.result = snapshot(WeatherSource.OPEN_METEO, Place("München", 48.1372, 11.5756))
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.repository = WeatherRepository(
            source,
            source,
            FileWeatherCache.forContext(context),
            settings,
        )
        activity.findViewById<Button>(R.id.refresh_now_button).performClick()
        assertTrue("refresh did not start", source.started.await(5, TimeUnit.SECONDS))
        controller.pause().stop().destroy()
        source.release.countDown()
        assertTrue("refresh did not finish", source.finished.await(5, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            (FileWeatherCache.forContext(context).read()?.place?.name != "München" ||
                !shadowManager.getViewFor(43)?.findViewById<ImageView>(R.id.widget_bitmap)
                    ?.contentDescription?.toString().orEmpty().contains("München"))
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertNull("leaving the screen stored an error", settings.lastError)
        assertEquals(
            "München",
            FileWeatherCache.forContext(context).read()?.place?.name,
        )
        val description = shadowManager.getViewFor(43)
            ?.findViewById<ImageView>(R.id.widget_bitmap)?.contentDescription?.toString()
        assertTrue(description.orEmpty().contains("München"))
    }

    @Test
    fun `saving coordinates refreshes immediately in foreground and keeps periodic work`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val source = BlockingSource(WeatherSource.OPEN_METEO)
        source.result = snapshot(
            WeatherSource.OPEN_METEO,
            Place("München", 48.1372, 11.5756, null, "Germany"),
        )
        activity.repository = WeatherRepository(
            source,
            source,
            FileWeatherCache.forContext(context),
            settings,
        )
        WorkManager.getInstance(context).cancelAllWork().result.get()
        val previewBefore = activity.previewController.completedVersion
        activity.findViewById<EditText>(R.id.manual_name).setText("München")
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertEquals(
            "Refreshing…",
            activity.findViewById<TextView>(R.id.config_weather_status).text.toString(),
        )
        assertTrue("foreground refresh did not start", source.started.await(5, TimeUnit.SECONDS))
        assertTrue(
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(RefreshScheduler.PERIODIC_WORK_NAME).get().isNotEmpty(),
        )
        val immediate = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(placeWorkName).get()
            .filter {
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                    it.state == androidx.work.WorkInfo.State.RUNNING
            }
        assertEquals("one delayed place retry should wait: $immediate", 1, immediate.size)
        assertEquals(60_000L, immediate.single().initialDelayMillis)
        assertEquals(
            androidx.work.NetworkType.CONNECTED,
            immediate.single().constraints.requiredNetworkType,
        )
        source.release.countDown()
        assertTrue("refresh did not finish", source.finished.await(5, TimeUnit.SECONDS))
        awaitStatus(activity, "München, updated on Dec 21 at 21:02, from Open-Meteo")
        assertEquals(
            "München, updated on Dec 21 at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.config_weather_status).text.toString(),
        )
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity.previewController.completedVersion <= previewBefore
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(activity.previewController.completedVersion > previewBefore)
        assertNull(settings.lastError)
        controller.pause().stop().destroy()
    }

    @Test
    fun `weather notification updates visible settings only between onStart and onStop`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).create()
        val activity = controller.get()
        val status = activity.findViewById<TextView>(R.id.config_weather_status)
        FileWeatherCache.forContext(context).write(
            snapshot(WeatherSource.OPEN_METEO, Place("Berlin", 52.52, 13.41)),
        )
        org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(context)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("No weather yet", status.text.toString())
        controller.start().resume().visible()
        awaitStatus(activity, "Berlin, updated on Dec 21 at 21:02, from Open-Meteo")
        val previewBefore = activity.previewController.completedVersion
        FileWeatherCache.forContext(context).write(
            snapshot(WeatherSource.OPEN_METEO, Place("München", 48.1372, 11.5756)),
        )
        org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(context)
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            (status.text.toString() != "München, updated on Dec 21 at 21:02, from Open-Meteo" ||
                activity.previewController.completedVersion <= previewBefore)
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(
            "München, updated on Dec 21 at 21:02, from Open-Meteo",
            status.text.toString(),
        )
        assertTrue(activity.previewController.completedVersion > previewBefore)
        controller.pause().stop()
        val versionStopped = activity.previewController.completedVersion
        FileWeatherCache.forContext(context).write(
            snapshot(WeatherSource.OPEN_METEO, Place("Hamburg", 53.55, 9.99)),
        )
        org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(context)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            "München, updated on Dec 21 at 21:02, from Open-Meteo",
            status.text.toString(),
        )
        assertEquals(versionStopped, activity.previewController.completedVersion)
        controller.start().resume()
        assertEquals(
            "Hamburg, updated on Dec 21 at 21:02, from Open-Meteo",
            status.text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `offline foreground refresh keeps saved place and next refresh uses it`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val source = FakeSource(WeatherSource.OPEN_METEO)
        val picked = Place("München", 48.1372, 11.5756, null, "Germany")
        var offline = true
        source.result = {
            if (offline) {
                throw NetworkException("Open-Meteo network error: Unable to resolve host")
            }
            snapshot(WeatherSource.OPEN_METEO, picked)
        }
        activity.repository = WeatherRepository(
            source,
            source,
            FileWeatherCache.forContext(context),
            settings,
        )
        activity.findViewById<EditText>(R.id.manual_name).setText("München")
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity.findViewById<View>(R.id.config_weather_error).visibility != View.VISIBLE
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        val error = activity.findViewById<TextView>(R.id.config_weather_error)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals("No internet connection.", error.text.toString())
        assertTrue(settings.manualPlaceChosen)
        assertEquals("München", settings.manualName)
        assertEquals(48.1372, settings.manualLat, 0.0001)
        assertEquals(11.5756, settings.manualLon, 0.0001)

        offline = false
        activity.findViewById<Button>(R.id.refresh_now_button).performClick()
        awaitStatus(activity, "München, updated on Dec 21 at 21:02, from Open-Meteo")
        assertEquals(
            "München, updated on Dec 21 at 21:02, from Open-Meteo",
            activity.findViewById<TextView>(R.id.config_weather_status).text.toString(),
        )
        val requested = source.requestedPlaces.last()!!
        assertEquals("München", requested.name)
        assertEquals(48.1372, requested.lat, 0.0001)
        assertEquals(11.5756, requested.lon, 0.0001)
        controller.pause().stop().destroy()
    }

    private fun waitForText(
        activity: ConfigActivity,
        id: Int,
        expected: String,
    ): String {
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val shown = activity.findViewById<TextView>(id).text.toString()
            if (shown == expected) return shown
            Thread.sleep(10)
        }
        val shown = activity.findViewById<TextView>(id).text.toString()
        assertEquals(expected, shown)
        return shown
    }

    private fun textOf(view: View): String = buildString {
        fun visit(node: View) {
            if (node is TextView) append(node.text?.toString().orEmpty()).append('\n')
            if (node is android.view.ViewGroup) {
                for (index in 0 until node.childCount) visit(node.getChildAt(index))
            }
        }
        visit(view)
    }

    private fun searchFailureCases() = listOf(
        NetworkException("Open-Meteo geocoding network error: Unable to resolve host") to
            "No internet connection.",
        HttpException(503, "Open-Meteo geocoding returned HTTP 503") to
            "The weather service did not answer.",
        ParseException("Could not parse the Open-Meteo geocoding answer") to
            "The weather service sent invalid data.",
    )

    @Test
    fun `city search failures show plain sentences and keep technical text in diagnostics`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        val button = activity.findViewById<Button>(R.id.place_search_button)
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        for ((error, expected) in searchFailureCases()) {
            activity.placeSearch = { throw error }
            input.setText("Berlin")
            button.performClick()
            val shown = waitForText(activity, R.id.place_search_status, expected)
            assertFalse(
                "technical text in search status: $shown",
                shown.contains(error.message.orEmpty()),
            )
            val diagnostics = textOf(activity.findViewById(R.id.diagnostics_panel))
            assertTrue(
                "search error missing from diagnostics: $diagnostics",
                diagnostics.contains(error.message.orEmpty()),
            )
        }
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `German city search failures show German plain sentences and keep technical text in diagnostics`() {
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        val button = activity.findViewById<Button>(R.id.place_search_button)
        activity.findViewById<Button>(R.id.diagnostics_toggle).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val cases = listOf(
            NetworkException("Open-Meteo geocoding network error: Unable to resolve host") to
                "Keine Internetverbindung.",
            HttpException(503, "Open-Meteo geocoding returned HTTP 503") to
                "Der Wetterdienst hat nicht geantwortet.",
            ParseException("Could not parse the Open-Meteo geocoding answer") to
                "Der Wetterdienst hat ungültige Daten geliefert.",
        )
        for ((error, expected) in cases) {
            activity.placeSearch = { throw error }
            input.setText("Berlin")
            button.performClick()
            val shown = waitForText(activity, R.id.place_search_status, expected)
            assertFalse(
                "technical text in search status: $shown",
                shown.contains(error.message.orEmpty()),
            )
            val diagnostics = textOf(activity.findViewById(R.id.diagnostics_panel))
            assertTrue(
                "search error missing from diagnostics: $diagnostics",
                diagnostics.contains(error.message.orEmpty()),
            )
        }
        controller.pause().stop().destroy()
    }

    @Test
    fun `place change failure enqueues immediate work and success does not`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val failing = FakeSource(WeatherSource.OPEN_METEO)
        failing.result = {
            throw NetworkException("Open-Meteo network error: Unable to resolve host")
        }
        activity.repository = WeatherRepository(
            failing,
            failing,
            FileWeatherCache.forContext(context),
            settings,
        )
        WorkManager.getInstance(context).cancelAllWork().result.get()
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity.findViewById<View>(R.id.config_weather_error).visibility != View.VISIBLE
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(
            View.VISIBLE,
            activity.findViewById<View>(R.id.config_weather_error).visibility,
        )
        val failed = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(placeWorkName).get()
            .filter {
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                    it.state == androidx.work.WorkInfo.State.RUNNING
            }
        assertEquals("failure must leave one immediate work queued: $failed", 1, failed.size)
        assertEquals(0L, failed.single().initialDelayMillis)
        assertEquals(
            androidx.work.NetworkType.CONNECTED,
            failed.single().constraints.requiredNetworkType,
        )
        controller.pause().stop().destroy()

        // A successful place change must not queue background work.
        WorkManager.getInstance(context).cancelAllWork().result.get()
        val successSettings = SharedPrefsWeatherSettings(context)
        successSettings.mode = SourceMode.OPEN_METEO_ONLY
        val successController = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val successActivity = successController.get()
        val success = FakeSource(WeatherSource.OPEN_METEO)
        success.result = {
            snapshot(WeatherSource.OPEN_METEO, Place("München", 48.1372, 11.5756))
        }
        successActivity.repository = WeatherRepository(
            success,
            success,
            FileWeatherCache.forContext(context),
            successSettings,
        )
        successActivity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        successActivity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        successActivity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        awaitStatus(successActivity, "München, updated on Dec 21 at 21:02, from Open-Meteo")
        val deadlineSuccess = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadlineSuccess) {
            val active = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(placeWorkName).get()
                .filter {
                    it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                        it.state == androidx.work.WorkInfo.State.RUNNING
                }
            if (active.isEmpty()) break
            Thread.sleep(10)
        }
        val immediate = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(placeWorkName).get()
            .filter {
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                    it.state == androidx.work.WorkInfo.State.RUNNING
            }
        assertTrue("success must not leave immediate work: $immediate", immediate.isEmpty())
        successController.pause().stop().destroy()
    }

    @Test
    fun `editor search action starts one city search`() {
        var calls = 0
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.placeSearch = {
            calls++
            emptyList()
        }
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        input.setText("Berlin")
        assertEquals(EditorInfo.IME_ACTION_SEARCH, input.imeOptions and EditorInfo.IME_MASK_ACTION)
        input.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline && calls == 0) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(1, calls)
        controller.pause().stop().destroy()
    }

    @Test
    fun `hardware Enter down and up starts one city search`() {
        var calls = 0
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.placeSearch = {
            calls++
            emptyList()
        }
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        input.setText("Berlin")
        input.requestFocus()
        input.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        input.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline && calls == 0) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(1, calls)
        controller.pause().stop().destroy()
    }

    @Test
    fun `held hardware Enter repeats do not start more searches`() {
        var calls = 0
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.placeSearch = {
            calls++
            emptyList()
        }
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        input.setText("Berlin")
        input.requestFocus()
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
        input.dispatchKeyEvent(down)
        val button = activity.findViewById<Button>(R.id.place_search_button)
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline && (calls == 0 || !button.isEnabled)) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(1, calls)
        input.dispatchKeyEvent(
            KeyEvent(
                down.downTime,
                down.eventTime + 50,
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_ENTER,
                1,
            ),
        )
        input.dispatchKeyEvent(
            KeyEvent(
                down.downTime,
                down.eventTime + 100,
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_ENTER,
                2,
            ),
        )
        input.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        val settle = System.currentTimeMillis() + 500L
        while (System.currentTimeMillis() < settle) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(1, calls)
        controller.pause().stop().destroy()
    }

    @Test
    fun `running city search is not started again`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        var calls = 0
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.placeSearch = {
            calls++
            started.countDown()
            release.await()
            emptyList()
        }
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        input.setText("Berlin")
        input.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        assertTrue("search did not start", started.await(5, TimeUnit.SECONDS))
        input.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        input.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        input.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        assertEquals(1, calls)
        release.countDown()
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity.findViewById<Button>(R.id.place_search_button).isEnabled.not()
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(1, calls)
        controller.pause().stop().destroy()
    }

    @Test
    fun `empty city search from editor action shows the existing message`() {
        var calls = 0
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        activity.placeSearch = {
            calls++
            emptyList()
        }
        val input = activity.findViewById<EditText>(R.id.place_search_input)
        input.setText("")
        input.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, calls)
        assertEquals(
            "Enter a city name first.",
            activity.findViewById<TextView>(R.id.place_search_status).text.toString(),
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `place change retry work uses network constraint per mode`() {
        val cases = listOf(
            SourceMode.AUTO to androidx.work.NetworkType.CONNECTED,
            SourceMode.OPEN_METEO_ONLY to androidx.work.NetworkType.CONNECTED,
            SourceMode.BREEZY_ONLY to androidx.work.NetworkType.NOT_REQUIRED,
        )
        for ((mode, expectedNetwork) in cases) {
            val settings = SharedPrefsWeatherSettings(context)
            settings.mode = mode
            val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
            val activity = controller.get()
            val breezy = BlockingSource(WeatherSource.BREEZY)
            val openMeteo = BlockingSource(WeatherSource.OPEN_METEO)
            val place = Place("München", 48.1372, 11.5756)
            breezy.result = snapshot(WeatherSource.BREEZY, place)
            openMeteo.result = snapshot(WeatherSource.OPEN_METEO, place)
            activity.repository = WeatherRepository(
                breezy,
                openMeteo,
                FileWeatherCache.forContext(context),
                settings,
            )
            WorkManager.getInstance(context).cancelAllWork().result.get()
            activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
            activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
            activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
            val blockingSource = when (mode) {
                SourceMode.OPEN_METEO_ONLY -> openMeteo
                else -> breezy
            }
            assertTrue("$mode foreground refresh did not start", blockingSource.started.await(5, TimeUnit.SECONDS))
            val active = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(placeWorkName).get()
                .filter {
                    it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                        it.state == androidx.work.WorkInfo.State.RUNNING
                }
            assertEquals("$mode: exactly one retry expected: $active", 1, active.size)
            assertEquals("$mode delay", 60_000L, active.single().initialDelayMillis)
            assertEquals(
                "$mode network constraint",
                expectedNetwork,
                active.single().constraints.requiredNetworkType,
            )
            blockingSource.release.countDown()
            controller.pause().stop().destroy()
            WorkManager.getInstance(context).cancelAllWork().result.get()
        }
    }

    @Test
    fun `place change after screen destroy cancels retry on success and requeues on failure`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val success = BlockingSource(WeatherSource.OPEN_METEO)
        success.result = snapshot(WeatherSource.OPEN_METEO, Place("München", 48.1372, 11.5756))
        activity.repository = WeatherRepository(
            success,
            success,
            FileWeatherCache.forContext(context),
            settings,
        )
        WorkManager.getInstance(context).cancelAllWork().result.get()
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertTrue(success.started.await(5, TimeUnit.SECONDS))
        controller.pause().stop().destroy()
        success.release.countDown()
        assertTrue(success.finished.await(5, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val active = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(placeWorkName).get()
                .filter {
                    it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                        it.state == androidx.work.WorkInfo.State.RUNNING
                }
            if (active.isEmpty()) break
            Thread.sleep(10)
        }
        assertTrue(
            "success after destroy must cancel the delayed retry",
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(placeWorkName).get()
                .none {
                    it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                        it.state == androidx.work.WorkInfo.State.RUNNING
                },
        )

        WorkManager.getInstance(context).cancelAllWork().result.get()
        val failureSettings = SharedPrefsWeatherSettings(context)
        failureSettings.mode = SourceMode.OPEN_METEO_ONLY
        val failureController = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val failureActivity = failureController.get()
        val failure = BlockingSource(WeatherSource.OPEN_METEO)
        failure.error = NetworkException("Open-Meteo network error: offline")
        failureActivity.repository = WeatherRepository(
            failure,
            failure,
            FileWeatherCache.forContext(context),
            failureSettings,
        )
        failureActivity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        failureActivity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        failureActivity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertTrue(failure.started.await(5, TimeUnit.SECONDS))
        failureController.pause().stop().destroy()
        failure.release.countDown()
        assertTrue(failure.finished.await(5, TimeUnit.SECONDS))
        val failureDeadline = System.currentTimeMillis() + 5_000L
        var activeFailure = emptyList<androidx.work.WorkInfo>()
        while (System.currentTimeMillis() < failureDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            activeFailure = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(placeWorkName).get()
                .filter {
                    it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                        it.state == androidx.work.WorkInfo.State.RUNNING
                }
            if (activeFailure.isNotEmpty() && activeFailure.single().initialDelayMillis == 0L) break
            Thread.sleep(10)
        }
        assertEquals("failure after destroy must requeue once", 1, activeFailure.size)
        assertEquals(0L, activeFailure.single().initialDelayMillis)
        assertEquals(
            androidx.work.NetworkType.CONNECTED,
            activeFailure.single().constraints.requiredNetworkType,
        )
    }

    @Test
    fun `a source change after place change keeps place retry and adds normal refresh`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.AUTO
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        WorkManager.getInstance(context).cancelAllWork().result.get()
        RefreshScheduler.enqueueAfterPlaceChange(context, 60_000L)
        activity.findViewById<RadioButton>(R.id.mode_open_meteo).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val place = activeWork(placeWorkName)
        val normal = activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME)
        assertEquals("place retry must stay waiting: $place", 1, place.size)
        assertEquals(60_000L, place.single().initialDelayMillis)
        assertEquals(
            androidx.work.NetworkType.CONNECTED,
            place.single().constraints.requiredNetworkType,
        )
        assertEquals("source change must add normal refresh: $normal", 1, normal.size)
        assertTrue(
            normal.single().initialDelayMillis == 0L
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun `b place refresh success does not cancel waiting normal refresh`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val source = BlockingSource(WeatherSource.OPEN_METEO)
        source.result = snapshot(WeatherSource.OPEN_METEO, Place("München", 48.1372, 11.5756))
        activity.repository = WeatherRepository(
            source,
            source,
            FileWeatherCache.forContext(context),
            settings,
        )
        WorkManager.getInstance(context).cancelAllWork().result.get()
        activity.findViewById<EditText>(R.id.manual_name).setText("München")
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertTrue(source.started.await(5, TimeUnit.SECONDS))
        RefreshScheduler.enqueueImmediate(context, settings.mode)
        assertEquals(1, activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME).size)
        source.release.countDown()
        assertTrue(source.finished.await(5, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity.findViewById<Button>(R.id.refresh_now_button).isEnabled.not()
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        val cancelDeadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < cancelDeadline && activeWork(placeWorkName).isNotEmpty()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("place retry should be cancelled after success", activeWork(placeWorkName).isEmpty())
        assertEquals(
            "success must keep a waiting normal refresh",
            1,
            activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME).size,
        )
        source.release.countDown()
        controller.pause().stop().destroy()
        WorkManager.getInstance(context).cancelAllWork().result.get()
    }

    @Test
    fun `c place change still removes waiting normal refresh`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val controller = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity = controller.get()
        val source = BlockingSource(WeatherSource.OPEN_METEO)
        source.result = snapshot(WeatherSource.OPEN_METEO, Place("München", 48.1372, 11.5756))
        activity.repository = WeatherRepository(
            source,
            source,
            FileWeatherCache.forContext(context),
            settings,
        )
        WorkManager.getInstance(context).cancelAllWork().result.get()
        RefreshScheduler.enqueueImmediate(context, settings.mode)
        assertEquals(1, activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME).size)
        activity.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertTrue(source.started.await(5, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline && activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME).isNotEmpty()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("place change must cancel waiting normal refresh", activeWork(RefreshScheduler.IMMEDIATE_WORK_NAME).isEmpty())
        val place = activeWork(placeWorkName)
        assertEquals(1, place.size)
        assertEquals(60_000L, place.single().initialDelayMillis)
        source.release.countDown()
        controller.pause().stop().destroy()
        WorkManager.getInstance(context).cancelAllWork().result.get()
    }

    @Test
    fun `d older place refresh success keeps retry of newer place`() {
        val settings = SharedPrefsWeatherSettings(context)
        settings.mode = SourceMode.OPEN_METEO_ONLY
        val controller1 = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity1 = controller1.get()
        val source1 = BlockingSource(WeatherSource.OPEN_METEO)
        source1.resultProvider = { place ->
            snapshot(WeatherSource.OPEN_METEO, place ?: Place("Berlin", 52.52, 13.41))
        }
        activity1.repository = WeatherRepository(
            source1,
            source1,
            FileWeatherCache.forContext(context),
            settings,
        )
        WorkManager.getInstance(context).cancelAllWork().result.get()
        activity1.findViewById<EditText>(R.id.manual_name).setText("München")
        activity1.findViewById<EditText>(R.id.manual_lat).setText("48.1372")
        activity1.findViewById<EditText>(R.id.manual_lon).setText("11.5756")
        activity1.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertTrue(source1.started.await(5, TimeUnit.SECONDS))

        val controller2 = Robolectric.buildActivity(ConfigActivity::class.java).setup()
        val activity2 = controller2.get()
        val source2 = BlockingSource(WeatherSource.OPEN_METEO)
        source2.result = snapshot(WeatherSource.OPEN_METEO, Place("Hamburg", 53.55, 9.99))
        activity2.repository = WeatherRepository(
            source2,
            source2,
            FileWeatherCache.forContext(context),
            settings,
        )
        activity2.findViewById<EditText>(R.id.manual_name).setText("Hamburg")
        activity2.findViewById<EditText>(R.id.manual_lat).setText("53.55")
        activity2.findViewById<EditText>(R.id.manual_lon).setText("9.99")
        activity2.findViewById<Button>(R.id.save_coordinates_button).performClick()
        assertTrue(source2.started.await(5, TimeUnit.SECONDS))
        assertEquals(1, activeWork(placeWorkName).size)

        source1.release.countDown()
        assertTrue(source1.finished.await(5, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline &&
            activity1.findViewById<Button>(R.id.refresh_now_button).isEnabled.not()
        ) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        val cancelDeadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < cancelDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (activeWork(placeWorkName).isNotEmpty()) break
            Thread.sleep(10)
        }
        val waiting = activeWork(placeWorkName)
        assertEquals("older success must leave newer retry waiting: $waiting", 1, waiting.size)
        assertEquals(60_000L, waiting.single().initialDelayMillis)
        source2.release.countDown()
        controller1.pause().stop().destroy()
        controller2.pause().stop().destroy()
        WorkManager.getInstance(context).cancelAllWork().result.get()
    }

}
