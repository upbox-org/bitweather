// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.upbox.weatherwidget.PixelScaling
import org.upbox.weatherwidget.WidgetBitmapRenderer
import org.upbox.weatherwidget.WidgetRenderState
import org.upbox.weatherwidget.WidgetStringsFactory
import org.upbox.weatherwidget.data.Daily
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.WidgetRenderResult
import org.upbox.weatherwidget.data.Place

/**
 * Opt-in review pictures for the six fonts added in 0.10.0, rendered through
 * the real WidgetBitmapRenderer under Robolectric Native Graphics. Set
 * BITWEATHER_FONT_PROOF_DIR to write them; the normal gate writes nothing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class FontProofScreenshotTest {
    private val newFonts = listOf(
        "pixeloid-sans" to "Pixeloid Sans",
        "proggyclean" to "ProggyClean",
        "monocraft" to "Monocraft",
        "scientifica" to "Scientifica",
        "tiny5" to "Tiny5",
        "ark-pixel-10" to "Ark Pixel 10",
    )
    private val allFonts = listOf(
        "press-start-2p" to "Press Start 2P",
        "micro5" to "Micro 5",
        "jersey15" to "Jersey 15",
    ) + newFonts

    private data class ProofSize(val name: String, val width: Int, val height: Int, val density: Float)

    private val sizes = listOf(
        ProofSize("4x2", 864, 420, 2.75f),
        ProofSize("5x3", 1080, 630, 2.75f),
        ProofSize("phone", 1029, 562, 2.8125f),
    )
    private val textSizes = listOf(
        WidgetTextSize.COMPACT to "Compact",
        WidgetTextSize.STANDARD to "Standard",
        WidgetTextSize.LARGE to "Large",
    )

    private val zone = ZoneId.of("Europe/Berlin")
    private val weekdayNow = OffsetDateTime.parse("2026-12-30T21:02:00+01:00").toInstant().toEpochMilli()
    private val tinyNow = OffsetDateTime.parse("2026-12-30T18:38:00+01:00").toInstant().toEpochMilli()

    private fun snapshot() = ScreenshotSupport.snapshot().let { base ->
        val dates = listOf(
            "2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02",
            "2027-01-03", "2027-01-04", "2027-01-05",
        )
        base.copy(
            daily = base.daily.mapIndexed { index, day ->
                Daily(dates[index], day.maxC, day.minC, day.condition)
            },
        )
    }

    private fun renderDetailed(
        fontId: String,
        size: ProofSize,
        textSize: WidgetTextSize,
        nowMillis: Long,
        placeName: String? = null,
    ): Pair<Bitmap, WidgetRenderResult> {
        val base = RuntimeEnvironment.getApplication()
        val context = ScreenshotSupport.localizedContext(base, "de")
        IconPackStore(context).selectBuiltin("default")
        val snapshot = snapshot().let { current ->
            if (placeName == null) current
            else current.copy(place = Place(placeName, 52.52, 13.41))
        }
        val state = WidgetRenderState(
            snapshot = snapshot,
            nowMillis = nowMillis,
            temperatureUnit = TemperatureUnit.CELSIUS,
            display = WidgetDisplaySettings(
                textSize = textSize,
                dateFormat = WidgetDateFormat.FULL_WEEKDAY_NUMERIC,
                textColor = WidgetColor.opaque(WidgetColor.WHITE),
                outlineMode = OutlineMode.OUTLINE,
            ),
            font = FontCatalog.load(context).resolve(fontId),
            strings = WidgetStringsFactory.fromContext(context),
            locale = ScreenshotSupport.localeFor("de"),
            zoneId = zone,
            is24Hour = true,
            stale = false,
        )
        val result = WidgetBitmapRenderer.render(
            context = context,
            state = state,
            widthPx = size.width,
            heightPx = size.height,
            density = size.density,
        )
        val composed = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        Canvas(composed).apply {
            drawColor(ScreenshotSupport.DARK_BACKGROUND)
            drawBitmap(result.bitmap, 0f, 0f, null)
        }
        return composed to result
    }

    private fun render(
        fontId: String,
        size: ProofSize,
        textSize: WidgetTextSize,
        nowMillis: Long,
    ): Bitmap = renderDetailed(fontId, size, textSize, nowMillis).first

    private fun proofLabelPaint(context: android.content.Context, sizePx: Int): Paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isSubpixelText = false
        isLinearText = false
        typeface = Typeface.createFromAsset(context.assets, "fonts/press_start_2p.ttf")
        textSize = sizePx.toFloat()
        color = Color.WHITE
        textAlign = Paint.Align.LEFT
    }

    @Test
    fun fontProofSheets() {
        val outputPath = System.getenv("BITWEATHER_FONT_PROOF_DIR")?.takeIf { it.isNotBlank() } ?: return
        val output = File(outputPath).apply { mkdirs() }
        val app = RuntimeEnvironment.getApplication()
        val labelPaint = proofLabelPaint(app, 16)
        val margin = 24
        val gap = 24
        val labelHeight = 28

        // One sheet per new font: rows are 4x2, 5x3 and the tall phone
        // widget, columns are Compact, Standard and Large, all German with
        // the long weekday date.
        for ((fontId, fontName) in newFonts) {
            val colWidth = sizes.maxOf { it.width }
            val width = margin * 2 + colWidth * 3 + gap * 2
            val height = margin * 2 + sizes.sumOf { it.height + labelHeight } +
                gap * (sizes.size - 1)
            val sheet = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(ScreenshotSupport.DARK_BACKGROUND)
            var y = margin
            for (size in sizes) {
                for ((column, entry) in textSizes.withIndex()) {
                    val (textSize, textName) = entry
                    val x = margin + column * (colWidth + gap)
                    val label = "$fontName ${size.name} $textName"
                    canvas.drawText(label, x.toFloat(), (y + 16).toFloat(), labelPaint)
                    val bitmap = render(fontId, size, textSize, weekdayNow)
                    canvas.drawBitmap(bitmap, x.toFloat(), (y + labelHeight).toFloat(), null)
                }
                y += labelHeight + size.height + gap
            }
            ScreenshotSupport.writePng(File(output, "font_${fontId}.png"), sheet)
        }

        // Overview: all nine fonts in the same 4x2 Standard widget, same
        // place, time and long German date, three columns by three rows.
        run {
            val size = sizes.first { it.name == "4x2" }
            val cols = 3
            val rows = 3
            val width = margin * 2 + size.width * cols + gap * (cols - 1)
            val height = margin * 2 + (labelHeight + size.height) * rows + gap * (rows - 1)
            val overview = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(overview)
            canvas.drawColor(ScreenshotSupport.DARK_BACKGROUND)
            allFonts.forEachIndexed { index, (fontId, fontName) ->
                val col = index % cols
                val row = index / cols
                val x = margin + col * (size.width + gap)
                val y = margin + row * (labelHeight + size.height + gap)
                canvas.drawText(fontName, x.toFloat(), (y + 16).toFloat(), labelPaint)
                val bitmap = render(fontId, size, WidgetTextSize.STANDARD, weekdayNow)
                canvas.drawBitmap(bitmap, x.toFloat(), (y + labelHeight).toFloat(), null)
            }
            ScreenshotSupport.writePng(File(output, "fonts_overview.png"), overview)
        }

        // Tiny5 with 18:38, enlarged 3x with nearest-neighbour pixels.
        run {
            val size = sizes.first { it.name == "4x2" }
            val bitmap = render("tiny5", size, WidgetTextSize.STANDARD, tinyNow)
            val large = PixelScaling.upscaleNearest(bitmap, 3)
            ScreenshotSupport.writePng(File(output, "tiny5_1838_large.png"), large)
        }
    }

    @Test
    fun letterFallbackPictures() {
        val outputPath = System.getenv("BITWEATHER_FONT_PROOF_DIR")?.takeIf { it.isNotBlank() } ?: return
        val output = File(outputPath).apply { mkdirs() }
        val app = RuntimeEnvironment.getApplication()
        val labelPaint = proofLabelPaint(app, 16)
        val size = sizes.first { it.name == "5x3" }
        val words = listOf("Łódź", "Kraków", "Plzeň", "Říčany", "Şanlıurfa", "Ñuñoa", "Straße")
        val margin = 20
        val labelHeight = 22
        val gap = 12
        val labelWidth = 220
        val rowHeights = newFonts.associate { (fontId, _) ->
            fontId to renderDetailed(
                fontId, size, WidgetTextSize.STANDARD, weekdayNow, "Berlin",
            ).second.plan.row2.height
        }
        val rowHeight = rowHeights.values.max()
        val sheetHeight = margin * 2 + labelHeight + words.size * (rowHeight + gap)
        val sheetWidth = margin * 2 + labelWidth + size.width
        for ((fontId, fontName) in newFonts) {
            val sheet = Bitmap.createBitmap(sheetWidth, sheetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(ScreenshotSupport.DARK_BACKGROUND)
            canvas.drawText(fontName, margin.toFloat(), (margin + 16).toFloat(), labelPaint)
            var y = margin + labelHeight
            for (word in words) {
                val (bitmap, result) = renderDetailed(
                    fontId, size, WidgetTextSize.STANDARD, weekdayNow, word,
                )
                val row = result.plan.row2
                val cropped = Bitmap.createBitmap(bitmap, 0, row.top, size.width, row.height)
                canvas.drawText(word, margin.toFloat(), (y + 16).toFloat(), labelPaint)
                canvas.drawBitmap(cropped, (margin + labelWidth).toFloat(), y.toFloat(), null)
                y += rowHeight + gap
            }
            ScreenshotSupport.writePng(File(output, "places_${fontId}.png"), sheet)
        }
    }
}
