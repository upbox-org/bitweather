// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.work.WorkManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The widget has to show the drawing for its real cell, whatever the display
 * does while it is drawn. Android's own host view lays out the cell and picks the
 * drawing, as it does in a launcher.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], shadows = [LimitedAppWidgetManager::class], qualifiers = "en-rUS-w411dp-h914dp-port-420dpi")
class WidgetHomeSizeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val density get() = context.resources.displayMetrics.density
    private val manager get() = AppWidgetManager.getInstance(context)
    private val id = 41

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, androidx.work.Configuration.Builder().build())
        }
        LimitedAppWidgetManager.reset()
        LimitedAppWidgetManager.limitBytes = systemLimit()
        // Spoken texts contain the time, so it must not move during a comparison.
        val now = System.currentTimeMillis()
        WidgetClockTicker.wallClock = { now }
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        FileWeatherCache.forContext(context).write(ScreenshotSupport.snapshot())
        bind(id)
    }

    @After
    fun tearDown() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 36)
        WidgetClockTicker.wallClock = System::currentTimeMillis
        LimitedAppWidgetManager.reset()
    }

    /** AppWidgetServiceImpl: 1.5 times the display at 4 bytes per pixel. */
    private fun systemLimit() = context.resources.displayMetrics.let { 6 * it.widthPixels * it.heightPixels }

    private fun bind(widget: Int) =
        (Shadows.shadowOf(manager) as ShadowAppWidgetManager).addBoundWidget(
            widget,
            providerInfo(),
        )

    private fun providerInfo() = AppWidgetProviderInfo().apply {
        provider = ComponentName(context, BitweatherWidgetProvider::class.java)
        ReflectionHelpers.setField(
            this, "providerInfo", ActivityInfo().apply { applicationInfo = context.applicationInfo },
        )
    }

    private fun options(minW: Int, maxW: Int, minH: Int, maxH: Int, vararg sizes: SizeF) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minW)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxW)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minH)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxH)
        if (sizes.isNotEmpty()) {
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(*sizes))
        }
    }

    /** Launcher3 on a phone without a list of sizes: 4x2 upright and in landscape. */
    private val withoutList = options(382, 640, 110, 187)

    /** Reported by the launcher in the emulator after a resize to 4x3. Its home screen never turns. */
    private val fourSizes = options(
        303, 512, 171, 287,
        SizeF(303.2381f, 287.2381f), SizeF(303.2381f, 287.2381f),
        SizeF(512f, 171.80952f), SizeF(512f, 171.80952f),
    )

    /** The minute tick while the app in front holds the display in [orientation]. */
    private fun tick(orientation: String): RemoteViews {
        RuntimeEnvironment.setQualifiers("+$orientation")
        BitweatherWidgetProvider.updateAllWidgets(context)
        RuntimeEnvironment.setQualifiers("+port")
        return LimitedAppWidgetManager.shownById.getValue(id)
    }

    /** The launcher shows [views] in a cell; [launcherOrientation] is the one of its own activity. */
    private fun show(
        views: RemoteViews,
        width: Float,
        height: Float,
        launcherOrientation: Int = Configuration.ORIENTATION_PORTRAIT,
    ): View {
        val launcher = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { orientation = launcherOrientation },
        )
        val host = AppWidgetHostView(launcher)
        fun layout() {
            val w = (width * density).roundToInt()
            val h = (height * density).roundToInt()
            host.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, w, h)
        }
        layout()
        apply(views, host)
        layout()
        return host
    }

    /**
     * Robolectric replaces updateAppWidget() with a version that ignores all
     * sizes. This is the method of Android behind it.
     */
    private fun apply(views: RemoteViews, host: AppWidgetHostView) {
        ReflectionHelpers.setField(AppWidgetHostView::class.java, host, "mInfo", providerInfo())
        ReflectionHelpers.callInstanceMethod<Unit>(
            AppWidgetHostView::class.java, host, "applyRemoteViews",
            ReflectionHelpers.ClassParameter.from(RemoteViews::class.java, views),
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType!!, false),
        )
    }

    private fun assertFills(host: View, text: String) {
        val image = host.findViewById<ImageView>(R.id.widget_bitmap)
        val bitmap = (image.drawable as BitmapDrawable).bitmap
        val message = "$text: drawing ${bitmap.width}x${bitmap.height} px " +
            "in a cell of ${host.width}x${host.height} px"
        assertTrue(message, abs(bitmap.width - host.width) <= density)
        assertTrue(message, abs(bitmap.height - host.height) <= density)
    }

    private fun describe(view: View): List<String> = buildList {
        val name = if (view.id == View.NO_ID) "" else context.resources.getResourceEntryName(view.id)
        val area = "${view.left},${view.top},${view.right},${view.bottom}"
        add("$name $area ${view.visibility} ${view.hasOnClickListeners()} ${view.contentDescription}")
        if (view is ViewGroup) for (i in 0 until view.childCount) addAll(describe(view.getChildAt(i)))
    }

    @Test
    fun `cell is filled after a tick behind a landscape app without a list of sizes`() {
        manager.updateAppWidgetOptions(id, withoutList)
        val ticks = listOf("port", "land").associateWith { tick(it) }
        for ((orientation, views) in ticks) assertFills(show(views, 382f, 187f), "upright home, tick in $orientation")
        for ((orientation, views) in ticks) assertFills(show(views, 640f, 110f), "landscape home, tick in $orientation")
    }

    @Test
    fun `cell is filled after a tick behind a landscape app with four listed sizes`() {
        manager.updateAppWidgetOptions(id, fourSizes)
        val ticks = listOf("port", "land").associateWith { tick(it) }
        for ((orientation, views) in ticks) {
            assertFills(show(views, 303.2381f, 287.2381f), "upright home, tick in $orientation")
        }
        for ((orientation, views) in ticks) {
            assertFills(show(views, 512f, 171.80952f), "landscape home, tick in $orientation")
        }
    }

    @Test
    fun `cell smaller than reported still gets the drawing of its orientation`() {
        manager.updateAppWidgetOptions(id, withoutList)
        val views = tick("land")
        for (part in listOf(0.98f, 0.95f, 0.9f, 0.87f)) {
            val upright = show(views, 382f * part, 187f * part)
            val wide = show(views, 640f * part, 110f * part)
            assertEquals("upright at $part", 382f, drawingWidthDp(upright), 1f)
            assertEquals("landscape at $part", 640f, drawingWidthDp(wide), 1f)
        }
    }

    /**
     * After an app update some launchers keep the views of the old version and
     * only get the new commands. 0.8.2 had no margins and `center`; a missing
     * view stands for one that a later version adds.
     */
    @Test
    fun `new commands work on the views of an old version and do not scale the drawing`() {
        manager.updateAppWidgetOptions(id, fourSizes)
        val before = tick("port")
        // One pixel less in the second case: the drawing is then too large through rounding.
        for ((width, height) in listOf(303.2381f to 287.2381f, 302.9f to 286.9f)) {
            val host = show(before, width, height) as AppWidgetHostView
            val image = host.findViewById<ImageView>(R.id.widget_bitmap)
            image.layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            image.scaleType = ImageView.ScaleType.CENTER
            val missing = host.findViewById<View>(R.id.tap_forecast_d4)
            (missing.parent as ViewGroup).removeView(missing)
            image.setImageDrawable(null)
            host.findViewById<View>(R.id.tap_forecast_d2).contentDescription = null

            val views = tick("port")
            apply(views, host)
            host.measure(
                View.MeasureSpec.makeMeasureSpec(host.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(host.height, View.MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, host.width, host.height)

            val fresh = show(views, width, height)
            assertSame("the old views were kept", image, host.findViewById(R.id.widget_bitmap))
            assertEquals(
                fresh.findViewById<View>(R.id.tap_forecast_d2).contentDescription,
                host.findViewById<View>(R.id.tap_forecast_d2).contentDescription,
            )
            assertTrue("$width x $height dp: every pixel as in new views", paint(fresh).sameAs(paint(host)))
        }
    }

    private fun drawingWidthDp(host: View) =
        (host.findViewById<ImageView>(R.id.widget_bitmap).drawable as BitmapDrawable).bitmap.width / density

    @Test
    fun `third listed size of a foldable gets its own drawing`() {
        val sizes = arrayOf(SizeF(303f, 287f), SizeF(512f, 171f), SizeF(420f, 230f))
        manager.updateAppWidgetOptions(id, options(303, 512, 171, 287, *sizes))
        val views = tick("land")
        for (size in sizes) assertFills(show(views, size.width, size.height), "$size")
    }

    private fun paint(view: View): Bitmap =
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    private fun pixels(bitmap: Bitmap, left: Int, top: Int, width: Int, height: Int) =
        IntArray(width * height).also { bitmap.getPixels(it, 0, width, left, top, width, height) }

    /** The part of the drawing that is not transparent, in pixels of the cell. */
    private fun inkInCell(host: View): RectF {
        val image = host.findViewById<ImageView>(R.id.widget_bitmap)
        val bitmap = (image.drawable as BitmapDrawable).bitmap
        val all = pixels(bitmap, 0, 0, bitmap.width, bitmap.height)
        val ink = all.indices.filter { Color.alpha(all[it]) != 0 }
        val rect = RectF(
            ink.minOf { it % bitmap.width }.toFloat(),
            ink.minOf { it / bitmap.width }.toFloat(),
            ink.maxOf { it % bitmap.width } + 1f,
            ink.maxOf { it / bitmap.width } + 1f,
        )
        image.imageMatrix.mapRect(rect)
        rect.offset(image.left.toFloat(), image.top.toFloat())
        return rect
    }

    private val fonts = listOf(
        "press-start-2p", "micro5", "jersey15", "pixeloid-sans", "proggyclean",
        "monocraft", "scientifica", "tiny5", "ark-pixel-10",
    )

    /** Each font on Android 11 and 16, upright and in landscape: views, size and launcher orientation. */
    private fun forEveryDrawing(check: (String, RemoteViews, SizeF, Int) -> Unit) {
        manager.updateAppWidgetOptions(id, withoutList)
        for (sdk in listOf(30, 36)) for (font in fonts) {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
            SharedPrefsWeatherSettings(context).fontId = font
            assertEquals(font, FontCatalog.load(context).resolve(font).id)
            val views = tick("land")
            check("$sdk $font", views, SizeF(382f, 187f), Configuration.ORIENTATION_PORTRAIT)
            check("$sdk $font", views, SizeF(640f, 110f), Configuration.ORIENTATION_LANDSCAPE)
        }
    }

    @Test
    fun `cell clearly smaller than reported shows the whole drawing`() {
        forEveryDrawing { name, views, size, orientation ->
            for ((x, y) in listOf(0.95f to 0.95f, 0.9f to 0.9f, 0.86f to 0.86f, 0.9f to 1f, 1f to 0.9f)) {
                val host = show(views, size.width * x, size.height * y, orientation)
                val ink = inkInCell(host)
                val text = "$name $size at $x, $y: ink $ink in ${host.width}x${host.height}"
                assertTrue(text, ink.left >= 0 && ink.top >= 0 && ink.right <= host.width && ink.bottom <= host.height)
            }
        }
    }

    @Test
    fun `cell that differs only by rounding shows every pixel unscaled`() {
        forEveryDrawing { name, views, size, orientation ->
            for (less in 0..2) {
                val host = show(views, size.width - less / density, size.height - less / density, orientation)
                val bitmap = (host.findViewById<ImageView>(R.id.widget_bitmap).drawable as BitmapDrawable).bitmap
                val text = "$name, $less px less: ${bitmap.width}x${bitmap.height} in ${host.width}x${host.height}"
                assertEquals(text, less, bitmap.width - host.width)
                assertEquals(text, less, bitmap.height - host.height)
                val shown = pixels(paint(host), 0, 0, host.width, host.height)
                assertTrue(text, shown.any { it != 0 })
                val same = (0..less).any { x ->
                    (0..less).any { y -> shown.contentEquals(pixels(bitmap, x, y, host.width, host.height)) }
                }
                assertTrue(text, same)
            }
        }
    }

    @Test
    fun `tap areas fit the drawing in a smaller cell`() {
        manager.updateAppWidgetOptions(id, withoutList)
        val views = tick("port")
        val now = WidgetClockTicker.wallClock()
        val settings = SharedPrefsWeatherSettings(context)
        val state = WidgetRenderState(
            snapshot = FileWeatherCache.forContext(context).read(),
            nowMillis = now,
            temperatureUnit = settings.temperatureUnit,
            display = settings.widgetDisplaySettings(),
            font = FontCatalog.load(context).resolve(settings.fontId),
            strings = WidgetStringsFactory.fromContext(context),
            locale = Locale.US,
            zoneId = ZoneId.systemDefault(),
            is24Hour = false,
        )
        val days = listOf(
            R.id.tap_forecast_d0, R.id.tap_forecast_d1, R.id.tap_forecast_d2,
            R.id.tap_forecast_d3, R.id.tap_forecast_d4,
        )
        for (size in listOf(SizeF(382f, 187f), SizeF(640f, 110f))) {
            val pixel = WidgetSizing.pixelSize(WidgetSizeDp(size.width, size.height), density)
            val plan = WidgetBitmapRenderer.plan(context, state, pixel.widthPx, pixel.heightPx, density)
            val texts = buildList {
                add(R.id.tap_clock_d to plan.clock)
                add(R.id.tap_date_d to plan.date)
                add(R.id.tap_weather_place_d to plan.placeTemp)
                plan.detailSlots.mapNotNull { it.text }.forEach { add(R.id.tap_detail_d to it) }
                plan.forecastColumns.forEachIndexed { i, day ->
                    add(days[i] to day.label)
                    add(days[i] to day.temperature)
                }
            }
            assertTrue("${texts.size}", texts.size > 12)
            for ((x, y) in listOf(1f to 1f, 0.95f to 0.95f, 0.9f to 0.9f, 0.9f to 1f, 1f to 0.9f)) {
                val host = show(views, size.width * x, size.height * y)
                val image = host.findViewById<ImageView>(R.id.widget_bitmap)
                for ((tapId, text) in texts) {
                    val b = text.bounds
                    val centre = floatArrayOf((b.left + b.right) / 2f, (b.top + b.bottom) / 2f)
                    image.imageMatrix.mapPoints(centre)
                    val area = Rect()
                    val tap = host.findViewById<View>(tapId)
                    tap.getDrawingRect(area)
                    (host as ViewGroup).offsetDescendantRectToMyCoords(tap, area)
                    assertTrue(
                        "$size at $x, $y: ${text.text} at ${centre.toList()} outside $area",
                        area.contains((centre[0] + image.left).roundToInt(), (centre[1] + image.top).roundToInt()),
                    )
                }
            }
        }
    }

    @Test
    fun `Android 11 shows the drawing for the orientation of the launcher`() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 30)
        manager.updateAppWidgetOptions(id, withoutList)
        for (orientation in listOf("port", "land")) {
            val views = tick(orientation)
            assertFills(
                show(views, 382f, 187f, Configuration.ORIENTATION_PORTRAIT),
                "upright home, tick in $orientation",
            )
            assertFills(
                show(views, 640f, 110f, Configuration.ORIENTATION_LANDSCAPE),
                "landscape home, tick in $orientation",
            )
        }
    }

    @Test
    fun `equal sizes need one drawing only`() {
        val size = SizeF(303.2381f, 187.42857f)
        fun bytes(size: SizeF) = (size.width * density).roundToInt() * (size.height * density).roundToInt() * 4
        val plain = options(303, 303, 187, 187)
        val cases = listOf(
            Triple(30, plain, bytes(SizeF(303f, 187f))),
            Triple(36, plain, bytes(SizeF(303f, 187f))),
            Triple(36, options(303, 303, 187, 187, size, size, size, size), bytes(size)),
        )
        for ((sdk, reported, expected) in cases) {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
            manager.updateAppWidgetOptions(id, reported)
            for (orientation in listOf("port", "land")) {
                LimitedAppWidgetManager.attempts.clear()
                assertFills(show(tick(orientation), 303.2381f, 187.42857f), "tick in $orientation")
                // Turning the display in a test also redraws; every update has the same size.
                assertEquals(setOf(expected), LimitedAppWidgetManager.attempts.toSet())
            }
        }
    }

    @Test
    fun `two orientations cost two bitmaps although each is offered twice`() {
        manager.updateAppWidgetOptions(id, withoutList)
        tick("port")
        val bytes = ((382 * density).roundToInt() * (187 * density).roundToInt() +
            (640 * density).roundToInt() * (110 * density).roundToInt()) * 4
        assertEquals(bytes, LimitedAppWidgetManager.attempts.last())
    }

    @Test
    fun `tap areas and spoken texts of every variant are those of a single drawing`() {
        manager.updateAppWidgetOptions(id, options(250, 640, 110, 187))
        val both = tick("land")
        val texts = listOf(250 to 187, 640 to 110).map { (width, height) ->
            manager.updateAppWidgetOptions(id, options(width, width, height, height))
            val single = describe(show(tick("port"), width.toFloat(), height.toFloat()))
            assertTrue(single.count { " true " in it } >= 9)
            assertEquals(single, describe(show(both, width.toFloat(), height.toFloat())))
            single.map { it.substringAfter(" true ") }
        }
        // The narrow drawing leaves values out, so equal texts would prove nothing.
        assertNotEquals(texts[0], texts[1])
    }

    @Test
    fun `impossible sizes are drawn no larger than the display and never rejected`() {
        val display = context.resources.displayMetrics
        val full = options(382, 860, 330, 780)
        for (reported in listOf(1000, 3000, 100_000).map { options(it, it, it, it) } + full) {
            LimitedAppWidgetManager.attempts.clear()
            manager.updateAppWidgetOptions(id, reported)
            BitweatherWidgetProvider.updateAllWidgets(context)
            assertTrue(
                "${LimitedAppWidgetManager.attempts} of ${LimitedAppWidgetManager.limitBytes}",
                LimitedAppWidgetManager.attempts.all { it <= LimitedAppWidgetManager.limitBytes },
            )
            val image = show(LimitedAppWidgetManager.shownById.getValue(id), 382f, 780f)
                .findViewById<ImageView>(R.id.widget_bitmap)
            val bitmap = (image.drawable as BitmapDrawable).bitmap
            assertTrue(bitmap.width <= display.widthPixels && bitmap.height <= display.heightPixels)
        }
    }

    @Test
    fun `Android 11 limits a size that is only half reported`() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 30)
        manager.updateAppWidgetOptions(id, options(100_000, 0, 0, 0))
        val image = show(tick("port"), 382f, 187f).findViewById<ImageView>(R.id.widget_bitmap)
        // Wide, so it may be as wide as the display is in landscape.
        assertEquals(914f, (image.drawable as BitmapDrawable).bitmap.width / density, 1f)
    }

    private fun startProcess() {
        val app = BitweatherApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(
            android.content.ContextWrapper::class.java, app, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context::class.java, context),
        )
        app.onCreate()
    }

    @Test
    fun `process starts with a widget of impossible size`() {
        manager.updateAppWidgetOptions(id, options(1000, 1000, 1000, 1000))
        LimitedAppWidgetManager.shownById.clear()
        LimitedAppWidgetManager.attempts.clear()
        startProcess()
        assertNotNull(LimitedAppWidgetManager.shownById[id])
        // Not only rescued by a second, smaller attempt.
        assertTrue(LimitedAppWidgetManager.attempts.all { it <= LimitedAppWidgetManager.limitBytes })
    }

    @Test
    fun `widget that cannot be drawn does not stop the others`() {
        val before = tick("port")
        val others = listOf(40, 42).onEach { bind(it) }
        LimitedAppWidgetManager.shownById.keys.removeAll(others.toSet())
        LimitedAppWidgetManager.failing += id
        ShadowLog.clear()

        startProcess()
        BitweatherWidgetProvider().onUpdate(context, manager, intArrayOf(id, 40, 42))
        BitweatherWidgetProvider().onAppWidgetOptionsChanged(context, manager, id, withoutList)

        for (other in others) assertNotNull("widget $other", LimitedAppWidgetManager.shownById[other])
        assertEquals("old picture", before, LimitedAppWidgetManager.shownById[id])
        val lines = ShadowLog.getLogsForTag("bitweather").map { it.msg }
        assertEquals("one line per failed drawing: $lines", 3, lines.size)
        assertTrue(lines.all { "$id" in it && "IllegalStateException" in it })
        assertFalse(lines.any { "private" in it || "Berlin" in it })
        assertTrue(ShadowLog.getLogsForTag("bitweather").all { it.throwable == null })
    }
}
