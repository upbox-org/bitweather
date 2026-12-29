// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Keeps the last update and rejects it like the system service: above the
 * bitmap limit the widget loses its content and the caller gets an exception.
 */
@Implements(AppWidgetManager::class)
class LimitedAppWidgetManager : ShadowAppWidgetManager() {
    @Implementation
    override fun updateAppWidget(appWidgetId: Int, views: RemoteViews) {
        // Int up to Android 15, Long since Android 16.
        val bytes = ReflectionHelpers.callInstanceMethod<Number>(views, "estimateMemoryUsage").toInt()
        attempts += bytes
        if (appWidgetId in failing) throw IllegalStateException("private: Berlin")
        if (bytes > limitBytes) {
            shown = null
            shownById.remove(appWidgetId)
            throw IllegalArgumentException("RemoteViews for widget update exceeds maximum bitmap memory usage")
        }
        shown = views
        shownById[appWidgetId] = views
    }

    companion object {
        var limitBytes = Int.MAX_VALUE
        var shown: RemoteViews? = null
        val attempts = ArrayList<Int>()

        /** Pictures the system still has, and widgets whose every update fails. */
        val shownById = HashMap<Int, RemoteViews>()
        val failing = HashSet<Int>()

        fun reset() {
            limitBytes = Int.MAX_VALUE
            shown = null
            attempts.clear()
            shownById.clear()
            failing.clear()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], shadows = [LimitedAppWidgetManager::class], qualifiers = "en-rUS-w411dp-h914dp-port-420dpi")
class WidgetUnknownSizeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val density get() = context.resources.displayMetrics.density
    private val widgetId = 41

    /** Real display sizes in dp and their density. */
    private val displays = listOf(
        Triple(360f, 640f, 2f), Triple(360f, 800f, 3f), Triple(393f, 852f, 2.75f),
        Triple(411.4f, 914.3f, 2.625f), Triple(448f, 997f, 3f), Triple(480f, 1040f, 3f),
        Triple(914.3f, 411.4f, 2.625f),
        Triple(673f, 841f, 2.625f), Triple(841f, 701f, 2.5f),
        Triple(800f, 1280f, 2f), Triple(1280f, 800f, 2f), Triple(600f, 960f, 1.33f),
    )

    @Before
    fun setUp() {
        LimitedAppWidgetManager.reset()
        context.getSharedPreferences(SharedPrefsWeatherSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        FileWeatherCache.forContext(context).write(ScreenshotSupport.snapshot())
        (Shadows.shadowOf(AppWidgetManager.getInstance(context)) as ShadowAppWidgetManager).addBoundWidget(
            widgetId,
            AppWidgetProviderInfo().apply {
                provider = ComponentName(context, BitweatherWidgetProvider::class.java)
            },
        )
    }

    @After
    fun restoreSdk() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 36)
    }

    private fun draw(options: Bundle = Bundle()): RemoteViews {
        BitweatherWidgetProvider().onAppWidgetOptionsChanged(
            context, AppWidgetManager.getInstance(context), widgetId, options,
        )
        return LimitedAppWidgetManager.shown!!
    }

    private fun sizeOptions(width: Int, height: Int) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
    }

    /** What a launcher shows in a widget of this size; Android itself picks the variant. */
    private fun shownAt(views: RemoteViews, widthDp: Float, heightDp: Float): View {
        val variant = ReflectionHelpers.callInstanceMethod<RemoteViews>(
            views,
            "getRemoteViewsToApply",
            ClassParameter.from(Context::class.java, context),
            ClassParameter.from(SizeF::class.java, SizeF(widthDp, heightDp)),
        )
        return variant.apply(context, FrameLayout(context))
    }

    private fun bitmapDp(view: View): WidgetSizeDp {
        val bitmap = (view.findViewById<ImageView>(R.id.widget_bitmap).drawable as BitmapDrawable).bitmap
        return WidgetSizeDp(bitmap.width / density, bitmap.height / density)
    }

    @Test
    fun `widget without a reported size fills common launcher cells`() {
        val views = draw()
        // 4x2 widget in the 5x5 and 4x4 grid of the same phone, measured on an emulator.
        for ((width, height) in listOf(303.24f to 187.43f, 382.1f to 187f)) {
            val bitmap = bitmapDp(shownAt(views, width, height))
            assertTrue("$bitmap in ${width}x$height", bitmap.width in width - 8f..width + 1f)
            assertTrue("$bitmap in ${width}x$height", bitmap.height in height - 8f..height + 1f)
        }
    }

    @Test
    fun `reported size replaces the variants with one exact bitmap`() {
        draw()
        val several = LimitedAppWidgetManager.attempts.last()
        val views = draw(sizeOptions(303, 187))
        val expected = (303 * density).roundToInt() * (187 * density).roundToInt() * 4
        assertEquals(expected, LimitedAppWidgetManager.attempts.last())
        assertTrue(several > expected)
        val bitmap = bitmapDp(shownAt(views, 303f, 187f))
        assertEquals(303f, bitmap.width, 1f)
        assertEquals(187f, bitmap.height, 1f)
    }

    @Test
    fun `older Android versions keep the default size`() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 30)
        val bitmap = bitmapDp(shownAt(draw(), 303.24f, 187.43f))
        assertEquals(250f, bitmap.width, 1f)
        assertEquals(110f, bitmap.height, 1f)
    }

    @Test
    fun `rejected update falls back to fewer sizes and never leaves the widget empty`() {
        val display = context.resources.displayMetrics
        draw()
        val all = LimitedAppWidgetManager.attempts.single()
        assertTrue("$all bytes", all <= 6L * display.widthPixels * display.heightPixels / 2 + 100_000)

        LimitedAppWidgetManager.attempts.clear()
        LimitedAppWidgetManager.limitBytes = all - 1
        assertTrue(bitmapDp(shownAt(draw(), 303.24f, 187.43f)).width > 290f)
        assertEquals(2, LimitedAppWidgetManager.attempts.size)

        LimitedAppWidgetManager.attempts.clear()
        LimitedAppWidgetManager.limitBytes = 1_000_000
        assertEquals(250f, bitmapDp(shownAt(draw(), 303.24f, 187.43f)).width, 1f)
        assertEquals(3, LimitedAppWidgetManager.attempts.size)
    }

    private fun describe(view: View, path: String = "0"): List<String> = buildList {
        val id = if (view.id == View.NO_ID) "" else context.resources.getResourceEntryName(view.id)
        add("$path $id ${view.visibility} ${view.hasOnClickListeners()} ${view.contentDescription}")
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) addAll(describe(view.getChildAt(i), "$path.$i"))
        }
    }

    @Test
    fun `tap areas and descriptions are the same in every variant`() {
        val views = draw()
        val sizes = WidgetUnknownSize.candidates(411.4f, 914.3f)
        assertEquals(4, sizes.size)
        val shown = sizes.map { shownAt(views, it.width, it.height) }
        assertEquals(sizes.size, shown.map { bitmapDp(it) }.toSet().size)
        val first = describe(shown.first())
        assertTrue(first.count { " true " in it } >= 9)
        for (view in shown) assertEquals(first, describe(view))
    }

    @Test
    fun `variants stay below half of the system limit on every display`() {
        for ((width, height, density) in displays) {
            val sizes = WidgetUnknownSize.candidates(width, height)
            val bytes = sizes.sumOf {
                4L * ceil(it.width * density).toLong() * ceil(it.height * density).toLong()
            }
            val limit = 6.0 * (width * density) * (height * density)
            assertTrue("$width x $height: $bytes of $limit", bytes < limit * 0.51)
            assertTrue(sizes.size in 3..16)
            assertEquals(sizes.size, sizes.toSet().size)
            assertEquals(WidgetSizeDp(250f, 110f), sizes.first())
            assertTrue(sizes.all { it.width >= 250f && it.height >= 110f })
        }
    }

    @Test
    fun `phone in landscape still prepares the upright home screen`() {
        assertEquals(WidgetUnknownSize.candidates(411f, 914f), WidgetUnknownSize.candidates(914f, 411f))
    }

    @Test
    fun `only a missing width or height counts as unknown`() {
        assertTrue(WidgetSizing.isUnknown(WidgetOptions(0, 0, 0, 0)))
        assertTrue(WidgetSizing.isUnknown(WidgetOptions(300, 300, 0, 0)))
        assertFalse(WidgetSizing.isUnknown(WidgetOptions(0, 300, 110, 0)))
    }
}
