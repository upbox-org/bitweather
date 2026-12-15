// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import org.upbox.weatherwidget.data.RefreshScheduler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The "Font test" spike widget.
 *
 * Left: a platform [android.widget.TextClock] whose fontFamily points at the
 * bundled pixel font. Right: the same time drawn into a bitmap with that font,
 * used as the known-good control.
 *
 * The provider schedules a one-shot alarm at the next minute boundary so the
 * bitmap stays in sync with the TextClock. Widget updatePeriodMillis cannot go
 * below 30 minutes, hence AlarmManager. This is deliberately a spike, not the
 * final update strategy.
 */
class FontTestWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateWidget(context, appWidgetManager, appWidgetId)
        }
        scheduleTick(context)
        RefreshScheduler.onWidgetAdded(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateWidget(context, appWidgetManager, appWidgetId)
        scheduleTick(context)
    }

    override fun onEnabled(context: Context) {
        scheduleTick(context)
        RefreshScheduler.onWidgetAdded(context)
    }

    override fun onDisabled(context: Context) {
        cancelTick(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_TICK) return

        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(
            ComponentName(context, FontTestWidgetProvider::class.java),
        )
        ids.forEach { id -> updateWidget(context, manager, id) }

        if (ids.isEmpty()) cancelTick(context) else scheduleTick(context)
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
    ) {
        val options = manager.getAppWidgetOptions(appWidgetId)
        val minWidthDp = options.getInt(
            AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
            DEFAULT_MIN_WIDTH_DP,
        )
        val minHeightDp = options.getInt(
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
            DEFAULT_MIN_HEIGHT_DP,
        )

        val density = context.resources.displayMetrics.density
        val halfWidthDp = ((minWidthDp - CONTENT_HORIZONTAL_PADDING_DP) / 2f)
            .coerceAtLeast(MIN_TIME_AREA_WIDTH_DP)
        val timeHeightDp = (minHeightDp - CONTENT_VERTICAL_PADDING_DP - LABEL_HEIGHT_DP)
            .coerceAtLeast(MIN_TIME_AREA_HEIGHT_DP)
        val widthPx = (halfWidthDp * density).roundToInt().coerceAtLeast(1)
        val heightPx = (timeHeightDp * density).roundToInt().coerceAtLeast(1)

        val now = Date()
        val time = SimpleDateFormat(TIME_PATTERN, Locale.getDefault()).format(now)
        val bitmap = PixelClockRenderer.render(context, time, widthPx, heightPx)

        val views = RemoteViews(context.packageName, R.layout.widget_font_test)
        views.setImageViewBitmap(R.id.bitmap_time, bitmap)
        views.setContentDescription(
            R.id.bitmap_time,
            context.getString(R.string.widget_bitmap_content_description_value, time),
        )
        manager.updateAppWidget(appWidgetId, views)
    }

    private fun scheduleTick(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val triggerAt = WidgetSchedule.nextMinuteTrigger(System.currentTimeMillis())
        alarmManager.setWindow(
            AlarmManager.RTC,
            triggerAt,
            TICK_WINDOW_MILLIS,
            tickIntent(context),
        )
    }

    private fun cancelTick(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pendingIntent = tickIntent(context)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun tickIntent(context: Context): PendingIntent {
        val intent = Intent(context, FontTestWidgetProvider::class.java)
            .setAction(ACTION_TICK)
        return PendingIntent.getBroadcast(
            context,
            TICK_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_TICK = "org.upbox.weatherwidget.action.TICK"

        private const val TICK_REQUEST_CODE = 1001
        private const val TICK_WINDOW_MILLIS = 15_000L
        private const val TIME_PATTERN = "HH:mm"

        private const val DEFAULT_MIN_WIDTH_DP = 250
        private const val DEFAULT_MIN_HEIGHT_DP = 50
        private const val CONTENT_HORIZONTAL_PADDING_DP = 12f
        private const val CONTENT_VERTICAL_PADDING_DP = 12f
        private const val LABEL_HEIGHT_DP = 14f
        private const val MIN_TIME_AREA_WIDTH_DP = 60f
        private const val MIN_TIME_AREA_HEIGHT_DP = 20f
    }
}
