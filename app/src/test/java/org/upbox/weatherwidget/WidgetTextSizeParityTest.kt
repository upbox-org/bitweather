// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.text.format.DateFormat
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
import org.upbox.weatherwidget.data.Place
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.WidgetTimeFormat
import org.upbox.weatherwidget.screenshot.ScreenshotSupport
import java.time.Instant
import java.time.ZoneId
import java.util.Random
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact and Large may never show less than Standard for the same input.
 * The rule is asserted for the reviewer's case, a parameter sweep and the
 * transitions between nearby states.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WidgetTextSizeParityTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val berlin = ZoneId.of("Europe/Berlin")
    private val noon = Instant.parse("2026-12-30T11:59:00Z").toEpochMilli()
    private val fonts = listOf(
        "press-start-2p", "micro5", "jersey15", "pixeloid-sans", "proggyclean",
        "monocraft", "scientifica", "tiny5", "ark-pixel-10",
    )
    private val capCells = mapOf(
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
    private val allSlots = listOf(
        DetailMetric.FEELS_LIKE,
        DetailMetric.HUMIDITY,
        DetailMetric.WIND,
        DetailMetric.PRECIPITATION,
        DetailMetric.PRESSURE,
    )

    private fun baseSnapshot(place: String = "Garmisch-Partenkirchen"): WeatherSnapshot {
        val english = ScreenshotSupport.localizedContext(app, "en")
        IconPackStore(english).selectBuiltin("default")
        val base = ScreenshotSupport.snapshot()
        return base.copy(
            place = Place(place, 47.49, 11.10),
            current = base.current.copy(
                tempC = -76.0,
                feelsLikeC = -80.0,
                pressureHpa = 1020.0,
            ),
        )
    }

    private fun plan(
        fontId: String,
        language: String,
        textSize: WidgetTextSize,
        display: WidgetDisplaySettings,
        snapshot: WeatherSnapshot,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        is24Hour: Boolean = false,
        stale: Boolean = false,
        temperatureUnit: TemperatureUnit = TemperatureUnit.FAHRENHEIT,
        nowMillis: Long = noon,
    ): WidgetLayoutPlan {
        val localized = ScreenshotSupport.localizedContext(app, language)
        IconPackStore(localized).selectBuiltin("default")
        return WidgetBitmapRenderer.plan(
            context = localized,
            state = WidgetRenderState(
                snapshot = snapshot,
                nowMillis = nowMillis,
                temperatureUnit = temperatureUnit,
                display = display,
                font = FontCatalog.load(localized).resolve(fontId),
                strings = WidgetStringsFactory.fromContext(localized),
                locale = ScreenshotSupport.localeFor(language),
                zoneId = berlin,
                is24Hour = is24Hour,
                stale = stale,
            ),
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
        )
    }

    private data class ExpectedTexts(
        val dateForms: List<String>,
        val placeTemp: String,
    )

    private fun expectedTexts(
        language: String,
        display: WidgetDisplaySettings,
        snapshot: WeatherSnapshot,
        nowMillis: Long,
        is24Hour: Boolean,
        temperatureUnit: TemperatureUnit,
    ): ExpectedTexts {
        val locale = ScreenshotSupport.localeFor(language)
        val dateText = WidgetLabels.formatWidgetDate(
            nowMillis = nowMillis,
            locale = locale,
            format = display.dateFormat,
            customPattern = display.dateCustomPattern,
            zoneId = berlin,
            bestPattern = DateFormat::getBestDateTimePattern,
        )
        val fallbacks = WidgetLabels.dateFallbackTexts(
            nowMillis = nowMillis,
            locale = locale,
            format = display.dateFormat,
            customPattern = display.dateCustomPattern,
            zoneId = berlin,
        )
        val placeName = PlaceDisplay.displayName(snapshot.place)
        val placeTemp = WidgetLabels.currentLine(
            placeName = placeName,
            tempC = snapshot.current.tempC,
            unit = temperatureUnit,
            locale = locale,
        )
        return ExpectedTexts((listOf(dateText) + fallbacks).distinct(), placeTemp)
    }

    private fun splitPlaceTemp(text: String): Pair<String, String?> {
        val split = text.lastIndexOf(' ')
        if (split > 0) {
            val tail = text.substring(split + 1)
            if (tail.isNotEmpty() && tail.endsWith("°")) {
                return text.substring(0, split) to tail
            }
        }
        return text to null
    }

    private fun shortenedLength(shown: String, full: String): Int = when {
        shown == full -> full.length
        shown.endsWith("..") -> (shown.length - 2).coerceAtLeast(0)
        else -> shown.length
    }

    private fun placeRetained(displayed: String, input: String): Int {
        val (place, temp) = splitPlaceTemp(input)
        if (temp != null) {
            if (!displayed.endsWith(temp)) return -1
            val body = displayed.removeSuffix(temp).trimEnd()
            return shortenedLength(body, place)
        }
        return shortenedLength(displayed, input)
    }

    private fun textCovers(candidate: WidgetTextPlacement, standard: WidgetTextPlacement): Boolean {
        if (standard.text.isEmpty()) return true
        if (candidate.text.isEmpty()) return false
        if (candidate.text == standard.text) return true
        val standardPrefix = standard.text.removeSuffix("..")
        val candidatePrefix = candidate.text.removeSuffix("..")
        return if (standard.truncated) {
            candidatePrefix.startsWith(standardPrefix) || candidatePrefix.length >= standardPrefix.length
        } else {
            false
        }
    }

    private fun dateAtLeast(
        candidate: WidgetTextPlacement,
        standard: WidgetTextPlacement,
        forms: List<String>,
    ): Boolean {
        if (standard.text.isEmpty()) return true
        if (candidate.text.isEmpty()) return false
        if (candidate.text == standard.text) return true
        val standardIndex = forms.indexOf(standard.text)
        val candidateIndex = forms.indexOf(candidate.text)
        if (standardIndex >= 0 && candidateIndex >= 0) return candidateIndex <= standardIndex
        if (standard.truncated) {
            if (!candidate.truncated) return true
            val standardPrefix = standard.text.removeSuffix("..").trimEnd()
            val candidatePrefix = candidate.text.removeSuffix("..").trimEnd()
            return candidatePrefix.startsWith(standardPrefix) ||
                candidatePrefix.length >= standardPrefix.length
        }
        return false
    }

    private fun ruleProblems(
        standard: WidgetLayoutPlan,
        candidate: WidgetLayoutPlan,
        expected: ExpectedTexts,
    ): List<String> {
        val problems = ArrayList<String>()
        fun add(row: String, message: String) {
            problems += "$row: $message"
        }
        val whole = RectI(0, 0, candidate.widthPx, candidate.heightPx)
        fun inside(row: String, label: String, rect: RectI) {
            if (!whole.contains(rect)) add(row, "$label $rect outside $whole")
        }
        inside("clock", "row1", candidate.row1)
        inside("date", "row2", candidate.row2)
        candidate.detailRow?.let { inside("detail", "detailRow", it) }
        inside("forecast", "forecastRow", candidate.forecastRow)
        candidate.forecastColumns.forEach { column ->
            inside("forecast", "column ${column.column}", column.bounds)
        }
        if (candidate.row1.overlaps(candidate.row2)) add("clock/date", "rows overlap")
        if (candidate.row2.overlaps(candidate.forecastRow)) add("date/forecast", "rows overlap")
        candidate.detailRow?.let { detail ->
            if (detail.overlaps(candidate.row2)) add("detail/date", "rows overlap")
            if (detail.overlaps(candidate.forecastRow)) add("detail/forecast", "rows overlap")
        }
        fun textInside(row: String, label: String, placement: WidgetTextPlacement?) {
            if (placement != null && placement.text.isNotEmpty()) inside(row, label, placement.bounds)
        }
        fun iconInside(row: String, label: String, icon: WidgetIconPlacement?) {
            if (icon != null) inside(row, label, icon.bounds)
        }
        textInside("clock", "clock", candidate.clock)
        textInside("clock", "stale", candidate.stale)
        iconInside("clock", "current icon", candidate.currentIcon)
        textInside("date", "date", candidate.date)
        textInside("date", "placeTemp", candidate.placeTemp)
        candidate.detailSlots.forEach { slot ->
            textInside("detail", "detail ${slot.index}", slot.text)
            iconInside("detail", "detail ${slot.index} icon", slot.icon)
        }
        candidate.forecastColumns.forEach { column ->
            textInside("forecast", "forecast ${column.column} label", column.label)
            textInside("forecast", "forecast ${column.column} temp", column.temperature)
            iconInside("forecast", "forecast ${column.column} icon", column.icon)
        }

        if (standard.clock.text.isNotEmpty()) {
            if (candidate.clock.text.isEmpty()) {
                add("clock", "clock text missing")
            } else if (!textCovers(candidate.clock, standard.clock)) {
                add("clock", "clock '${candidate.clock.text}' shorter than '${standard.clock.text}'")
            }
        }
        if (standard.currentIcon != null && candidate.currentIcon == null) {
            add("clock", "current icon missing")
        }
        if (standard.stale != null && (candidate.stale?.text.isNullOrEmpty())) {
            add("clock", "stale marker missing")
        }
        if (standard.date.text.isNotEmpty()) {
            if (candidate.date.text.isEmpty()) {
                add("date", "date missing")
            } else if (!dateAtLeast(candidate.date, standard.date, expected.dateForms)) {
                add("date", "date '${candidate.date.text}' shorter form than '${standard.date.text}'")
            }
        }
        if (standard.placeTemp.text.isNotEmpty()) {
            if (candidate.placeTemp.text.isEmpty()) {
                add("date", "place/temperature missing")
            } else {
                val standardPlace = placeRetained(standard.placeTemp.text, expected.placeTemp)
                val candidatePlace = placeRetained(candidate.placeTemp.text, expected.placeTemp)
                if (standardPlace >= 0 && candidatePlace < standardPlace) {
                    add(
                        "date",
                        "place shortened more: '${candidate.placeTemp.text}' than '${standard.placeTemp.text}'",
                    )
                }
            }
        }

        val standardDetailCount = standard.detailSlots.count { !it.text?.text.isNullOrEmpty() }
        val candidateDetailCount = candidate.detailSlots.count { !it.text?.text.isNullOrEmpty() }
        if (candidateDetailCount < standardDetailCount) {
            add("detail", "detail values $candidateDetailCount < $standardDetailCount")
        }
        val candidateDetail = candidate.detailSlots.associateBy { it.index }
        standard.detailSlots.forEach { standardSlot ->
            if (!standardSlot.text?.text.isNullOrEmpty()) {
                val candidateSlot = candidateDetail[standardSlot.index]
                if (candidateSlot?.text?.text.isNullOrEmpty()) {
                    add("detail", "detail value ${standardSlot.index} missing")
                }
            }
            if (standardSlot.icon != null && candidateDetail[standardSlot.index]?.icon == null) {
                add("detail", "detail icon ${standardSlot.index} missing")
            }
        }

        if (candidate.forecastColumns.size < standard.forecastColumns.size) {
            add(
                "forecast",
                "forecast days ${candidate.forecastColumns.size} < ${standard.forecastColumns.size}",
            )
        }
        standard.forecastColumns.forEach { standardColumn ->
            val candidateColumn = candidate.forecastColumns.getOrNull(standardColumn.column)
            if (standardColumn.label.text.isNotEmpty()) {
                if (candidateColumn?.label?.text.isNullOrEmpty()) {
                    add("forecast", "forecast ${standardColumn.column} label missing")
                } else if (!textCovers(candidateColumn.label, standardColumn.label)) {
                    add("forecast", "forecast ${standardColumn.column} label shortened")
                }
            }
            if (standardColumn.temperature.text.isNotEmpty()) {
                if (candidateColumn?.temperature?.text.isNullOrEmpty()) {
                    add("forecast", "forecast ${standardColumn.column} temperature missing")
                } else if (!textCovers(candidateColumn.temperature, standardColumn.temperature)) {
                    add("forecast", "forecast ${standardColumn.column} temperature shortened")
                }
            }
            if (standardColumn.icon != null && candidateColumn?.icon == null) {
                add("forecast", "forecast ${standardColumn.column} icon missing")
            }
        }
        return problems
    }

    private fun reviewerDisplay(textSize: WidgetTextSize): WidgetDisplaySettings =
        WidgetDisplaySettings(
            detailEnabled = true,
            slots = allSlots,
            textSize = textSize,
            outlineMode = OutlineMode.OUTLINE,
            clockRowEnabled = true,
            dateRowEnabled = true,
            forecastRowEnabled = true,
            forecastDays = 5,
            dateFormat = WidgetDateFormat.CUSTOM,
            dateCustomPattern = "dddd, dd. mmmm yyyy",
            timeFormat = WidgetTimeFormat.HOUR_12,
        )

    @Test
    fun `compact keeps all five detail values in the reviewer case`() {
        val display = reviewerDisplay(WidgetTextSize.STANDARD)
        val snapshot = baseSnapshot()
        val expected = expectedTexts(
            "en", display, snapshot, noon, false, TemperatureUnit.FAHRENHEIT,
        )
        val standard = plan(
            "jersey15", "en", WidgetTextSize.STANDARD, display, snapshot,
            570, 675, 3.0f,
        )
        val compact = plan(
            "jersey15", "en", WidgetTextSize.COMPACT,
            display.copy(textSize = WidgetTextSize.COMPACT), snapshot,
            570, 675, 3.0f,
        )
        assertEquals(5, standard.detailVisibleSlots)
        assertTrue(standard.detailSlots.any { it.text?.text == "1020" })
        val problems = ruleProblems(standard, compact, expected)
        assertEquals(
            "Compact detail values: ${compact.detailSlots.map { it.text?.text }}; $problems",
            5,
            compact.detailVisibleSlots,
        )
        assertTrue(
            "Compact lost pressure 1020: ${compact.detailSlots.map { it.text?.text }}",
            compact.detailSlots.any { it.text?.text == "1020" },
        )
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private data class SweepCase(
        val widthDp: Int,
        val heightDp: Int,
        val density: Float,
        val fontId: String,
        val language: String,
        val longPlace: Boolean,
        val longDate: Boolean,
        val fahrenheit: Boolean,
        val is24Hour: Boolean,
        val rowsOff: Int,
        val stale: Boolean,
    )

    private fun biasedWidth(random: Random): Int {
        val r = random.nextDouble()
        return when {
            r < 0.55 -> 180 + random.nextInt(145)
            r < 0.80 -> 325 + random.nextInt(176)
            else -> 501 + random.nextInt(200)
        }
    }

    private fun biasedHeight(random: Random): Int {
        val r = random.nextDouble()
        return when {
            r < 0.55 -> 90 + random.nextInt(96)
            r < 0.80 -> 186 + random.nextInt(135)
            else -> 321 + random.nextInt(180)
        }
    }

    private val densities = listOf(1.5f, 1.625f, 1.75f, 2.0f, 2.25f, 2.5f, 2.625f, 2.75f, 3.0f, 3.25f, 3.5f)

    private fun biasedDensity(random: Random): Float {
        val r = random.nextDouble()
        return when {
            r < 0.50 -> densities[random.nextInt(4)]
            r < 0.80 -> densities[4 + random.nextInt(4)]
            else -> densities[8 + random.nextInt(3)]
        }
    }

    private fun sweepCases(full: Boolean): List<SweepCase> {
        val baseCount = fonts.size * 2 * 2 * 2 * 2 * 2 * 2 * 5
        val all = ArrayList<SweepCase>(baseCount + 12)
        all += SweepCase(190, 225, 3.0f, "jersey15", "en", true, true, true, false, 0, false)
        for (w in listOf(180, 700)) for (h in listOf(90, 500)) for (d in listOf(1.5f, 3.5f)) {
            all += SweepCase(
                w, h, d, fonts[all.size % fonts.size],
                if (all.size % 3 == 0) "de" else "en",
                all.size % 2 == 0, all.size % 3 != 0, all.size % 4 == 0,
                all.size % 5 == 0, all.size % 4, all.size % 2 == 0,
            )
        }
        for (index in 0 until baseCount) {
            var remainder = index
            fun next(radix: Int): Int {
                val value = remainder % radix
                remainder /= radix
                return value
            }
            val font = fonts[next(fonts.size)]
            val rowsOff = next(5)
            val language = if (next(2) == 0) "en" else "de"
            val stale = next(2) == 1
            val longPlace = next(2) == 1
            val longDate = next(2) == 1
            val fahrenheit = next(2) == 1
            val is24Hour = next(2) == 1
            val random = Random(0x5EED1234L + index)
            all += SweepCase(
                widthDp = biasedWidth(random),
                heightDp = biasedHeight(random),
                density = biasedDensity(random),
                fontId = font,
                language = language,
                longPlace = longPlace,
                longDate = longDate,
                fahrenheit = fahrenheit,
                is24Hour = is24Hour,
                rowsOff = rowsOff,
                stale = stale,
            )
        }
        if (full) return all
        val picked = LinkedHashSet<SweepCase>()
        picked += all.take(12)
        for (i in 0 until 78) {
            picked += all[(i * 997) % all.size]
        }
        return picked.toList()
    }

    private fun sweepSnapshot(case: SweepCase): WeatherSnapshot {
        val snapshot = baseSnapshot(if (case.longPlace) "Garmisch-Partenkirchen" else "Berlin")
        val tempC = if (case.fahrenheit) -76.0 else -15.0
        return snapshot.copy(current = snapshot.current.copy(tempC = tempC))
    }

    private fun sweepPlan(
        case: SweepCase,
        display: WidgetDisplaySettings,
        snapshot: WeatherSnapshot,
        language: String = case.language,
    ): WidgetLayoutPlan {
        val widthPx = (case.widthDp * case.density).roundToInt()
        val heightPx = (case.heightDp * case.density).roundToInt()
        return plan(
            fontId = case.fontId,
            language = language,
            textSize = display.textSize,
            display = display,
            snapshot = snapshot,
            widthPx = widthPx,
            heightPx = heightPx,
            density = case.density,
            is24Hour = case.is24Hour,
            stale = case.stale,
            temperatureUnit = if (case.fahrenheit) TemperatureUnit.FAHRENHEIT else TemperatureUnit.CELSIUS,
        )
    }

    private fun compactRuleProblems(
        case: SweepCase,
        standard: WidgetLayoutPlan,
        compact: WidgetLayoutPlan,
    ): List<String> {
        val problems = ArrayList<String>()
        val cells = capCells.getValue(case.fontId)
        val compactSteps = stepsOf(compact)
        val standardSteps = stepsOf(standard)
        val compactDetailText = compact.detailSlots.firstNotNullOfOrNull { it.text?.multiple } ?: 0
        val standardDetailText = standard.detailSlots.firstNotNullOfOrNull { it.text?.multiple } ?: 0
        val rows = listOf(
            "clock" to (compactSteps.clock to standardSteps.clock),
            "date" to (compactSteps.date to standardSteps.date),
            "detail" to (compactDetailText to standardDetailText),
            "forecast" to (compactSteps.forecast to standardSteps.forecast),
        )
        for ((row, steps) in rows) {
            val (step, standardStep) = steps
            if (step > standardStep) {
                problems += "$row Compact $step above Standard $standardStep"
            } else if (step < standardStep && cells * step < 7f * case.density) {
                problems += "$row Compact $step cap ${cells * step} px below 7 dp (${7f * case.density} px)"
            }
        }
        if (standardSteps.forecast >= standardDetailText && compactSteps.forecast < compactDetailText) {
            problems += "forecast ${compactSteps.forecast} below detail $compactDetailText"
        }
        return problems
    }

    @Test
    fun `sweep never shows less than standard in compact or large`() {
        val full = System.getenv("BITWEATHER_FULL_SWEEP") == "1"
        val cases = sweepCases(full)
        val problems = ArrayList<String>()
        var checked = 0
        val started = System.nanoTime()
        for (case in cases) {
            val snapshot = sweepSnapshot(case)
            val display = WidgetDisplaySettings(
                detailEnabled = case.rowsOff != 3,
                slots = if (case.rowsOff == 3) emptyList() else allSlots,
                textSize = WidgetTextSize.STANDARD,
                outlineMode = OutlineMode.OUTLINE,
                clockRowEnabled = case.rowsOff != 1,
                dateRowEnabled = case.rowsOff != 2,
                forecastRowEnabled = case.rowsOff != 4,
                forecastDays = 5,
                dateFormat = if (case.longDate) WidgetDateFormat.CUSTOM else WidgetDateFormat.NUMERIC,
                dateCustomPattern = if (case.longDate) "dddd, dd. mmmm yyyy" else "",
                timeFormat = if (case.is24Hour) WidgetTimeFormat.HOUR_24 else WidgetTimeFormat.HOUR_12,
            )
            val expected = expectedTexts(
                case.language,
                display,
                snapshot,
                noon,
                case.is24Hour,
                if (case.fahrenheit) TemperatureUnit.FAHRENHEIT else TemperatureUnit.CELSIUS,
            )
            val standard = sweepPlan(case, display.copy(textSize = WidgetTextSize.STANDARD), snapshot)
            for (textSize in listOf(WidgetTextSize.COMPACT, WidgetTextSize.LARGE)) {
                val adjusted = sweepPlan(
                    case,
                    display.copy(textSize = textSize),
                    snapshot,
                )
                checked++
                val found = ruleProblems(standard, adjusted, expected)
                if (found.isNotEmpty()) {
                    problems += "${case} $textSize: ${found.joinToString("; ")}"
                    if (problems.size >= 30) break
                }
                if (textSize == WidgetTextSize.COMPACT) {
                    val rule = compactRuleProblems(case, standard, adjusted)
                    if (rule.isNotEmpty()) {
                        problems += "${case} COMPACT 7 dp rule: ${rule.joinToString("; ")}"
                        if (problems.size >= 30) break
                    }
                }
            }
            if (problems.size >= 30) break
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000L
        println("PARITY_SWEEP mode=${if (full) "full" else "representative"} checked=$checked ms=$elapsedMs")
        assertTrue(
            "${problems.size} sweep problems in $checked plans (${elapsedMs} ms):\n" +
                problems.take(20).joinToString("\n"),
            problems.isEmpty(),
        )
    }

    private data class TransitionState(
        val nowMillis: Long,
        val tempC: Double,
        val stale: Boolean,
        val is24Hour: Boolean,
    )

    private data class TransitionSetup(
        val fontId: String,
        val widthPx: Int,
        val heightPx: Int,
        val density: Float,
    )

    private data class StepValues(
        val clock: Int,
        val date: Int,
        val detail: Int,
        val forecast: Int,
    )

    private fun stepsOf(plan: WidgetLayoutPlan): StepValues = StepValues(
        clock = plan.clock.multiple,
        date = plan.date.multiple,
        detail = plan.detailGeometryMultiple.takeIf { it > 0 }
            ?: plan.detailSlots.firstNotNullOfOrNull { it.text?.multiple } ?: 0,
        forecast = plan.forecastColumns.firstOrNull()?.label?.multiple ?: 0,
    )

    private fun textFields(plan: WidgetLayoutPlan): Map<String, String> = buildMap {
        if (plan.clock.text.isNotEmpty()) put("clock", plan.clock.text)
        if (!plan.stale?.text.isNullOrEmpty()) put("stale", plan.stale!!.text)
        if (plan.date.text.isNotEmpty()) put("date", plan.date.text)
        if (plan.placeTemp.text.isNotEmpty()) put("placeTemp", plan.placeTemp.text)
        plan.detailSlots.forEach { slot ->
            val text = slot.text?.text
            if (!text.isNullOrEmpty()) put("detail${slot.index}", text)
        }
        plan.forecastColumns.forEach { column ->
            if (column.label.text.isNotEmpty()) put("forecast${column.column}.label", column.label.text)
            if (column.temperature.text.isNotEmpty()) {
                put("forecast${column.column}.temp", column.temperature.text)
            }
        }
    }

    @Test
    fun `nearby states do not make rows jump by two steps or drop standard texts`() {
        val transitions = listOf(
            "stale off/on" to (TransitionState(noon, -9.0, false, false) to
                TransitionState(noon, -9.0, true, false)),
            "9:59/10:00" to (TransitionState(Instant.parse("2026-12-30T08:59:00Z").toEpochMilli(), -9.0, false, true) to
                TransitionState(Instant.parse("2026-12-30T09:00:00Z").toEpochMilli(), -9.0, false, true)),
            "12:59/1:00" to (TransitionState(noon, -9.0, false, false) to
                TransitionState(Instant.parse("2026-12-30T12:00:00Z").toEpochMilli(), -9.0, false, false)),
            "-9/-10" to (TransitionState(noon, -9.0, false, false) to
                TransitionState(noon, -10.0, false, false)),
        )
        val setups = listOf(
            TransitionSetup("press-start-2p", 495, 248, 2.75f),
            TransitionSetup("micro5", 495, 248, 2.75f),
            TransitionSetup("jersey15", 570, 675, 3.0f),
            TransitionSetup("press-start-2p", 864, 420, 2.75f),
            TransitionSetup("micro5", 864, 420, 2.75f),
            TransitionSetup("jersey15", 864, 420, 2.75f),
            TransitionSetup("press-start-2p", 1029, 562, 3.0f),
            TransitionSetup("micro5", 1029, 562, 3.0f),
            TransitionSetup("jersey15", 1029, 562, 3.0f),
        ) + fonts.filter { it !in setOf("press-start-2p", "micro5", "jersey15") }.flatMap { font ->
            listOf(
                TransitionSetup(font, 864, 420, 2.75f),
                TransitionSetup(font, 1029, 562, 3.0f),
            )
        }
        val problems = ArrayList<String>()
        var checked = 0
        for ((name, pair) in transitions) {
            val (oldState, newState) = pair
            for (setup in setups) {
                for (textSize in listOf(WidgetTextSize.COMPACT, WidgetTextSize.LARGE)) {
                    fun planFor(state: TransitionState, size: WidgetTextSize): WidgetLayoutPlan {
                        val snapshot = baseSnapshot().let { base ->
                            base.copy(current = base.current.copy(tempC = state.tempC))
                        }
                        val display = reviewerDisplay(size).copy(
                            timeFormat = if (state.is24Hour) WidgetTimeFormat.HOUR_24 else WidgetTimeFormat.HOUR_12,
                        )
                        return plan(
                            fontId = setup.fontId,
                            language = "en",
                            textSize = size,
                            display = display,
                            snapshot = snapshot,
                            widthPx = setup.widthPx,
                            heightPx = setup.heightPx,
                            density = setup.density,
                            is24Hour = state.is24Hour,
                            stale = state.stale,
                            temperatureUnit = TemperatureUnit.CELSIUS,
                            nowMillis = state.nowMillis,
                        )
                    }
                    fun standardFor(state: TransitionState): WidgetLayoutPlan =
                        planFor(state, WidgetTextSize.STANDARD)

                    val oldTarget = planFor(oldState, textSize)
                    val newTarget = planFor(newState, textSize)
                    val oldStandard = standardFor(oldState)
                    val newStandard = standardFor(newState)
                    checked++
                    val label = "$name ${setup.fontId} ${setup.widthPx}x${setup.heightPx} $textSize"
                    val oldExpected = expectedTexts(
                        "en",
                        reviewerDisplay(WidgetTextSize.STANDARD).copy(
                            timeFormat = if (oldState.is24Hour) WidgetTimeFormat.HOUR_24 else WidgetTimeFormat.HOUR_12,
                        ),
                        baseSnapshot().let { it.copy(current = it.current.copy(tempC = oldState.tempC)) },
                        oldState.nowMillis,
                        oldState.is24Hour,
                        TemperatureUnit.CELSIUS,
                    )
                    val newExpected = expectedTexts(
                        "en",
                        reviewerDisplay(WidgetTextSize.STANDARD).copy(
                            timeFormat = if (newState.is24Hour) WidgetTimeFormat.HOUR_24 else WidgetTimeFormat.HOUR_12,
                        ),
                        baseSnapshot().let { it.copy(current = it.current.copy(tempC = newState.tempC)) },
                        newState.nowMillis,
                        newState.is24Hour,
                        TemperatureUnit.CELSIUS,
                    )
                    val oldRule = ruleProblems(oldStandard, oldTarget, oldExpected)
                    val newRule = ruleProblems(newStandard, newTarget, newExpected)
                    if (oldRule.isNotEmpty()) problems += "$label old rule: ${oldRule.joinToString("; ")}"
                    if (newRule.isNotEmpty()) problems += "$label new rule: ${newRule.joinToString("; ")}"
                    val oldSteps = stepsOf(oldTarget)
                    val newSteps = stepsOf(newTarget)
                    val stepProblems = listOf(
                        "clock" to (oldSteps.clock to newSteps.clock),
                        "date" to (oldSteps.date to newSteps.date),
                        "detail" to (oldSteps.detail to newSteps.detail),
                        "forecast" to (oldSteps.forecast to newSteps.forecast),
                    ).filter { (_, steps) -> abs(steps.first - steps.second) >= 2 }
                    if (stepProblems.isNotEmpty()) {
                        problems += "$label step jump: $stepProblems"
                    }
                    val oldTexts = textFields(oldTarget)
                    val newTexts = textFields(newTarget)
                    val standardTexts = textFields(newStandard)
                    for ((field, oldText) in oldTexts) {
                        if (oldText.isNotEmpty() && standardTexts[field].orEmpty().isNotEmpty() &&
                            newTexts[field].orEmpty().isEmpty()
                        ) {
                            problems += "$label text disappeared: $field '$oldText'"
                        }
                    }
                    if (problems.size >= 30) break
                }
                if (problems.size >= 30) break
            }
            if (problems.size >= 30) break
        }
        assertTrue(
            "${problems.size} transition problems in $checked cases:\n" +
                problems.take(20).joinToString("\n"),
            problems.isEmpty(),
        )
    }
}
