// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.PrecipWindow
import org.upbox.weatherwidget.data.PressureUnit
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Hard limits for the detail row, checked with the real fonts and texts:
 * minimum letter height, nothing cut off, precipitation visible while it is on
 * or expected, and the same geometry in every weather.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetDetailRowTest {
    /** Independent of the planner constant on purpose; see docs/DECISIONS.md. */
    private val requiredCapDp = 5.1f

    /** In whole pixels, for example 14 px at 440 dpi and 15 px at 480 dpi. */
    private fun requiredCap(dpi: Int): Int = (requiredCapDp * dpi / 160f).roundToInt()

    /** Height of digits and capitals per text multiple, counted in the font files. */
    private val capPerMultiple = mapOf(
        "press-start-2p" to 7,
        "micro5" to 5,
        "jersey15" to 15,
        "pixeloid-sans" to 7,
        "proggyclean" to 8,
        "monocraft" to 14,
        "scientifica" to 7,
        "tiny5" to 5,
        "ark-pixel-10" to 7,
    )

    private val day = "2026-12-20"
    private val next = "2026-12-21"
    private fun rain(chance: Int?, start: String?, end: String?, ongoing: Boolean) =
        PrecipWindow(
            chance,
            start,
            end,
            ongoing,
            runProbMax = chance,
            validUntil = "${next}T09:00:00+01:00",
            slotProbabilities = chance?.let { value -> List(12) { value } },
        )

    private val states = linkedMapOf(
        "none" to PrecipWindow(null),
        "chance" to PrecipWindow(40),
        "now" to rain(40, null, "${day}T22:00:00+01:00", true),
        "now, open end" to rain(40, null, null, true),
        "later" to rain(60, "${day}T23:00:00+01:00", "${next}T02:00:00+01:00", false),
        "later, same half day" to rain(60, "${next}T03:00:00+01:00", "${next}T05:00:00+01:00", false),
        "later, open end" to rain(60, "${day}T23:00:00+01:00", null, false),
        "now, no probability" to rain(null, null, "${day}T22:00:00+01:00", true),
        "later, no probability" to rain(null, "${next}T03:00:00+01:00", "${next}T05:00:00+01:00", false),
        "ended" to rain(60, "${day}T18:00:00+01:00", "${day}T20:00:00+01:00", false),
        "started, open end" to rain(60, "${day}T20:00:00+01:00", null, false),
        "longest" to rain(100, "${day}T22:00:00+01:00", "${next}T00:00:00+01:00", false),
    )
    private val timedStates = states.keys - setOf("none", "chance", "ended")

    private val sizesDp = linkedMapOf(
        "4x2 fallback" to (250f to 110f),
        "4x2 emulator" to (303.24f to 187.43f),
        "4x2 wide" to (314.18f to 152.73f),
        "4x2 narrow" to (276f to 152.73f),
        "5x2" to (392.73f to 152.73f),
        "5x3" to (392.73f to 229.09f),
    )

    private val reordered = WidgetDisplaySettings(
        slots = listOf(
            DetailMetric.PRECIPITATION, DetailMetric.WIND, DetailMetric.PRESSURE,
            DetailMetric.HUMIDITY, DetailMetric.FEELS_LIKE,
        ),
        pressureUnit = PressureUnit.INHG,
    )
    private val precipitationLast = WidgetDisplaySettings(
        slots = listOf(
            DetailMetric.FEELS_LIKE, DetailMetric.HUMIDITY, DetailMetric.WIND,
            DetailMetric.PRESSURE, DetailMetric.PRECIPITATION,
        ),
    )

    private data class Setup(
        val font: String,
        val size: String,
        val dpi: Int,
        val language: String,
        val is24Hour: Boolean,
        val display: WidgetDisplaySettings = WidgetDisplaySettings.defaults(),
        val sizeDp: Pair<Float, Float>,
    )

    private val contexts = HashMap<String, Context>()
    private val catalogs = HashMap<String, FontCatalog>()
    private val strings = HashMap<String, WidgetStrings>()

    private fun context(language: String): Context = contexts.getOrPut(language) {
        ScreenshotSupport.localizedContext(RuntimeEnvironment.getApplication(), language)
            .also { IconPackStore(it).selectBuiltin("default") }
    }

    private fun catalog(language: String): FontCatalog =
        catalogs.getOrPut(language) { FontCatalog.load(context(language)) }

    private fun strings(language: String): WidgetStrings =
        strings.getOrPut(language) { WidgetStringsFactory.fromContext(context(language)) }

    private fun snapshot(window: PrecipWindow, extreme: Boolean): WeatherSnapshot {
        val base = ScreenshotSupport.snapshot().copy(precip = window)
        if (!extreme) return base
        return base.copy(
            current = base.current.copy(
                feelsLikeC = -10.0,
                humidity = 100.0,
                windSpeedKmh = 120.0,
                windDirDeg = 315.0,
            ),
        )
    }

    private fun plan(setup: Setup, window: PrecipWindow, extreme: Boolean): WidgetLayoutPlan {
        val context = context(setup.language)
        val density = setup.dpi / 160f
        return WidgetBitmapRenderer.plan(
            context = context,
            state = WidgetRenderState(
                snapshot = snapshot(window, extreme),
                nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
                temperatureUnit = TemperatureUnit.CELSIUS,
                display = setup.display,
                font = catalog(setup.language).resolve(setup.font),
                strings = strings(setup.language),
                locale = ScreenshotSupport.localeFor(setup.language),
                zoneId = ScreenshotSupport.FIXED_ZONE,
                is24Hour = setup.is24Hour,
                stale = false,
            ),
            widthPx = (setup.sizeDp.first * density).roundToInt(),
            heightPx = (setup.sizeDp.second * density).roundToInt(),
            density = density,
        )
    }

    private fun setups(
        displays: List<WidgetDisplaySettings>,
        sizes: Map<String, Pair<Float, Float>> = sizesDp,
        densities: List<Int> = listOf(320, 420, 480, 560),
    ) =
        sequence {
            for (font in capPerMultiple.keys) for ((size, dp) in sizes) for (dpi in densities) {
                for (language in listOf("en", "de")) for (is24Hour in listOf(true, false)) {
                    for (display in displays) yield(Setup(font, size, dpi, language, is24Hour, display, dp))
                }
            }
        }

    /** Everything that is wrong with the detail row of one plan. */
    private fun problems(setup: Setup, state: String, plan: WidgetLayoutPlan): List<String> = buildList {
        val whole = RectI(0, 0, plan.widthPx, plan.heightPx)
        val row = plan.detailRow!!
        val slots = plan.detailSlots.filter { it.text != null }
        val boxes = slots.map { slot ->
            val text = slot.text!!
            val cap = capPerMultiple.getValue(setup.font) * text.multiple
            if (cap < requiredCap(setup.dpi)) {
                add("'${text.text}' is only $cap px high (${mm(cap, setup.dpi)} mm)")
            }
            if (text.truncated) add("'${text.text}' is shortened")
            val icon = slot.icon?.bounds ?: text.bounds
            RectI(
                minOf(icon.left, text.bounds.left), minOf(icon.top, text.bounds.top),
                maxOf(icon.right, text.bounds.right), maxOf(icon.bottom, text.bounds.bottom),
            )
        }
        if (boxes.any { !whole.contains(it) || !row.contains(it) }) add("a value is cut off")
        if (boxes.zipWithNext().any { (a, b) -> a.right >= b.left }) add("values touch")
        val rows = listOf(plan.row1, plan.row2, row, plan.forecastRow)
        if (rows.zipWithNext().any { (a, b) -> a.bottom > b.top }) add("rows overlap")
        if (state in timedStates && slots.none { it.metric == DetailMetric.PRECIPITATION }) {
            add("precipitation is missing")
        }
        if (slots.isEmpty()) add("row is empty")
    }

    private fun mm(px: Int, dpi: Int) = String.format(Locale.US, "%.2f", px * 25.4 / dpi)

    private fun assertNoProblems(checked: Int, problems: List<String>) {
        assertTrue("nothing was checked", checked > 0)
        assertTrue(
            "${problems.size} problems in $checked plans, first ones:\n" + problems.take(12).joinToString("\n"),
            problems.isEmpty(),
        )
    }

    @Test
    fun `every detail text is legible and complete in the full matrix`() {
        val found = ArrayList<String>()
        var checked = 0
        for (setup in setups(listOf(WidgetDisplaySettings.defaults(), reordered))) {
            for (extreme in if (setup.display === reordered) listOf(true) else listOf(false, true)) {
                for ((state, window) in states) {
                    checked++
                    problems(setup, state, plan(setup, window, extreme)).forEach {
                        found += "${setup.font} ${setup.size} ${setup.dpi} dpi ${setup.language} " +
                            "24h=${setup.is24Hour} extreme=$extreme '$state': $it"
                    }
                }
            }
        }
        assertEquals(31_104, checked)
        assertNoProblems(checked, found)
    }

    @Test
    fun `other text sizes outlines and the smallest widget are legible and complete`() {
        val displays = listOf(
            WidgetDisplaySettings.defaults(),
            WidgetDisplaySettings(textSize = WidgetTextSize.COMPACT),
            WidgetDisplaySettings(textSize = WidgetTextSize.LARGE),
            WidgetDisplaySettings(outlineMode = OutlineMode.OFF),
            WidgetDisplaySettings(outlineMode = OutlineMode.SHADOW),
            precipitationLast,
        )
        val otherDensities = listOf(240, 320, 420, 440, 480, 560, 640)
        val sizes = mapOf("smallest" to (180f to 90f), "4x2 fallback" to (250f to 110f), "5x3" to (392.73f to 229.09f))
        val found = ArrayList<String>()
        var checked = 0
        for (setup in setups(displays, sizes, otherDensities)) for (state in listOf("chance", "now", "longest")) {
            checked++
            problems(setup, state, plan(setup, states.getValue(state), extreme = true)).forEach {
                found += "${setup.font} ${setup.size} ${setup.dpi} dpi ${setup.language} 24h=${setup.is24Hour} " +
                    "${setup.display.textSize} ${setup.display.outlineMode} '$state': $it"
            }
        }
        assertNoProblems(checked, found)
    }

    @Test
    fun `clock date forecast and icon size do not change with the weather`() {
        val displays = listOf(
            WidgetDisplaySettings.defaults(),
            WidgetDisplaySettings(textSize = WidgetTextSize.LARGE),
            precipitationLast,
        )
        val found = ArrayList<String>()
        var checked = 0
        for (setup in setups(displays)) {
            val variants = states.flatMap { (state, window) ->
                listOf(false, true).map { "$state extreme=$it" to plan(setup, window, it) }
            }
            checked += variants.size
            val (_, first) = variants.first()
            val firstIcon = variants.firstNotNullOfOrNull { (_, plan) -> plan.detailSlots.firstNotNullOfOrNull { it.icon } }
            for ((name, plan) in variants) {
                val label = "${setup.font} ${setup.size} ${setup.dpi} dpi ${setup.language} 24h=${setup.is24Hour} $name"
                if (plan.clock != first.clock || plan.currentIcon != first.currentIcon) found += "$label: clock row moved"
                if (plan.date != first.date || plan.placeTemp != first.placeTemp) found += "$label: date row moved"
                if (plan.forecastColumns != first.forecastColumns) found += "$label: forecast moved"
                if (plan.detailRow != first.detailRow) found += "$label: detail row changed its height"
                plan.detailSlots.mapNotNull { it.icon }.forEach {
                    if (it.size != firstIcon!!.size || it.decoration != firstIcon.decoration || it.y != firstIcon.y) {
                        found += "$label: icon ${it.key} differs"
                    }
                }
            }
        }
        assertNoProblems(checked, found)
    }

    private fun shown(window: PrecipWindow, setup: Setup): List<String> =
        plan(setup, window, extreme = false).detailSlots.map { it.text!!.text }

    private val standard = Setup(
        "press-start-2p", "4x2 emulator", 420, "en", true, sizeDp = 303.24f to 187.43f,
    )

    @Test
    fun `pressure goes first then the percentage then the text size`() {
        // Same width, more and more to say.
        assertEquals(
            listOf("1°", "77%", "SW 19", "40%", "1013"),
            shown(states.getValue("chance"), standard),
        )
        assertEquals(
            listOf("1°", "77%", "SW 19", "until 22:00"),
            shown(states.getValue("now"), standard),
        )
        assertEquals(
            listOf("1°", "77%", "SW 19", "from 23:00"),
            shown(states.getValue("later"), standard),
        )
        val narrow = standard.copy(sizeDp = 250f to 110f)
        val large = plan(standard, states.getValue("later"), extreme = false)
        val small = plan(narrow, states.getValue("later"), extreme = false)
        assertEquals(3, large.detailSlots.first().text!!.multiple)
        assertEquals(2, small.detailSlots.first().text!!.multiple)
    }

    @Test
    fun `rain without an end shows chance and now when wide and only the chance when narrow`() {
        val window = rain(90, null, null, true)
        fun precipitation(setup: Setup): String =
            plan(setup, window, extreme = false).detailSlots
                .single { it.metric == DetailMetric.PRECIPITATION }.text!!.text
        for ((language, wideText) in listOf("en" to "90% now", "de" to "90% jetzt")) {
            val wide = standard.copy(language = language, sizeDp = 392.73f to 152.73f)
            val narrow = standard.copy(language = language, sizeDp = 250f to 110f)
            assertEquals("$language wide", wideText, precipitation(wide))
            assertEquals("$language narrow", "90%", precipitation(narrow))
        }
    }

    @Test
    fun `precipitation in the optional slot stays while it is expected`() {
        val setup = standard.copy(display = precipitationLast, sizeDp = 250f to 110f)
        assertEquals("until 22:00", shown(states.getValue("now"), setup).last())
        assertEquals(4, shown(states.getValue("now"), setup).size)
    }

    @Test
    fun `every icon keeps the same clear distance to its value`() {
        for (setup in setups(listOf(WidgetDisplaySettings.defaults()))) {
            val plan = plan(setup, states.getValue("now"), extreme = false)
            val gaps = plan.detailSlots.associate { slot ->
                val icon = slot.icon!!
                val blank = if (slot.metric in setOf(DetailMetric.WIND, DetailMetric.PRESSURE)) 0 else 1
                slot.metric to slot.text!!.x - (icon.x + (8 - blank) * icon.scale)
            }
            assertEquals("$setup $gaps", 1, gaps.values.toSet().size)
        }
    }

    @Test
    fun `screen reader says the shown precipitation in full words`() {
        fun spoken(language: String, is24Hour: Boolean, state: String, sizeDp: Pair<Float, Float>): String {
            val context = context(language)
            return WidgetBitmapRenderer.render(
                context = context,
                state = WidgetRenderState(
                    snapshot = snapshot(states.getValue(state), extreme = false),
                    nowMillis = ScreenshotSupport.FIXED_NOW_MILLIS,
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    display = WidgetDisplaySettings.defaults(),
                    font = FontCatalog.load(context).resolve("press-start-2p"),
                    strings = WidgetStringsFactory.fromContext(context),
                    locale = ScreenshotSupport.localeFor(language),
                    zoneId = ScreenshotSupport.FIXED_ZONE,
                    is24Hour = is24Hour,
                    stale = false,
                ),
                widthPx = (sizeDp.first * 2.625f).roundToInt(),
                heightPx = (sizeDp.second * 2.625f).roundToInt(),
                density = 2.625f,
            ).contentDescription
        }
        val wide = 392.73f to 152.73f
        val narrow = 250f to 110f
        for ((text, expected) in mapOf(
            spoken("en", false, "now", wide) to "Precipitation until 10 PM",
            spoken("de", true, "now", wide) to "Niederschlag bis 22 Uhr",
            spoken("en", true, "now, open end", wide) to "Precipitation now, probability 40 percent",
            spoken("de", true, "now, open end", wide) to "Niederschlag jetzt, zu 40 Prozent wahrscheinlich",
            spoken("en", true, "now, open end", narrow) to "Precipitation probability 40 percent",
            spoken("de", true, "now, open end", narrow) to "Niederschlag zu 40 Prozent wahrscheinlich",
            spoken("en", true, "chance", wide) to "Precipitation probability 40 percent",
            spoken("de", true, "chance", wide) to "Niederschlag zu 40 Prozent wahrscheinlich",
            spoken("en", true, "none", wide) to "Precipitation unknown",
        )) {
            assertTrue("'$expected' in '$text'", text.contains(expected))
        }
    }

    /** Information for docs and reviews, no limit: smallest digits of every row per font and size. */
    @Test
    fun `report smallest letter height of every row`() {
        val icons = sortedMapOf<String, Int>()
        val smallest = sortedMapOf<String, Triple<Int, Int, String>>()
        val densities = listOf(320, 420, 440, 480, 560)
        for (setup in setups(listOf(WidgetDisplaySettings.defaults()), densities = densities)) for (state in listOf("chance", "longest")) {
            val plan = plan(setup, states.getValue(state), extreme = true)
            val rows = mapOf(
                "clock" to listOf(plan.clock),
                "date" to listOf(plan.date, plan.placeTemp),
                "detail" to plan.detailSlots.mapNotNull { it.text },
                "forecast" to plan.forecastColumns.flatMap { listOf(it.label, it.temperature) },
            )
            icons["${setup.font}\t${setup.size}\t${setup.dpi}"] = plan.detailSlots.firstNotNullOf { it.icon }.size
            for ((row, texts) in rows) {
                val cap = capPerMultiple.getValue(setup.font) * texts.minOf { it.multiple }
                val key = "${setup.font}\t${setup.size}\t${setup.dpi}\t$row"
                val old = smallest[key]
                if (old == null || cap < old.first) smallest[key] = Triple(cap, setup.dpi, setup.language)
            }
        }
        val file = File("build/reports/widget-text-height.tsv").apply { parentFile!!.mkdirs() }
        file.writeText(
            "font\tsize\tdpi\trow\tcapPx\tcapMm\tbelowMinimum\n" + smallest.entries.joinToString("\n") { (key, value) ->
                val (cap, dpi, _) = value
                "$key\t$cap\t${mm(cap, dpi)}\t${cap < requiredCap(dpi)}"
            } + "\n",
        )
        file.resolveSibling("widget-detail-icons.tsv")
            .writeText(icons.entries.joinToString("\n", "font\tsize\tdpi\ticonPx\n") { "${it.key}\t${it.value}" })
        assertEquals(capPerMultiple.size * sizesDp.size * 5 * 4, smallest.size)
    }

    @Test
    fun `row shows the rain of a far place on the clock of the widget`() {
        // 07:00 in Tokyo is 23:00 of the day before on the widget's clock in Berlin.
        val tokyo = states.getValue("later").copy(
            startsAt = "${next}T07:00:00+09:00", endsAt = "${next}T10:00:00+09:00",
        )
        assertEquals(listOf("1°", "77%", "SW 19", "from 23:00"), shown(tokyo, standard))
    }
}
