// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.graphics.Color
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import java.util.Locale

/** Pixel geometry and opacity handed to the clock/date binder. */
data class WidgetClockStyle(
    val scale: Int,
    val opacityPercent: Int,
)

/**
 * One small seam around the clock and date so the TextClock implementation
 * can be swapped later (e.g. for a bitmap-clock fallback if the device font
 * spike shows that launchers drop the bundled font). The layout keeps two
 * TextClock views on the same row grid as [WeatherBitmapRenderer].
 */
interface WidgetClockBinder {
    fun bind(views: RemoteViews, context: Context, style: WidgetClockStyle)
}

/** Legacy implementation: TextClock views using the bundled pixel font resource. */
object TextClockWidgetClock : WidgetClockBinder {

    const val CLOCK_PATTERN = "HH:mm"
    const val CLOCK_BASE_TEXT_PX = 20f
    const val DATE_BASE_TEXT_PX = 10f
    const val DATE_SKELETON = "EEE d MMM"

    override fun bind(views: RemoteViews, context: Context, style: WidgetClockStyle) {
        val alpha = style.opacityPercent.coerceIn(0, 100) * 255 / 100
        val textColor = Color.argb(alpha, 255, 255, 255)
        views.setTextColor(R.id.clock_time, textColor)
        views.setTextColor(R.id.clock_date, textColor)
        views.setTextViewTextSize(
            R.id.clock_time,
            TypedValue.COMPLEX_UNIT_PX,
            CLOCK_BASE_TEXT_PX * style.scale,
        )
        views.setTextViewTextSize(
            R.id.clock_date,
            TypedValue.COMPLEX_UNIT_PX,
            DATE_BASE_TEXT_PX * style.scale,
        )
        views.setCharSequence(R.id.clock_time, "setFormat12Hour", CLOCK_PATTERN)
        views.setCharSequence(R.id.clock_time, "setFormat24Hour", CLOCK_PATTERN)
        val datePattern = datePattern(Locale.getDefault())
        views.setCharSequence(R.id.clock_date, "setFormat12Hour", datePattern)
        views.setCharSequence(R.id.clock_date, "setFormat24Hour", datePattern)
    }

    /** Locale-aware date pattern, e.g. "EEE, d. MMM" (de) / "EEE, MMM d" (en). */
    fun datePattern(locale: Locale): CharSequence {
        return DateFormat.getBestDateTimePattern(locale, DATE_SKELETON)
    }
}
