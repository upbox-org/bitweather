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
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.RefreshScheduler
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.Staleness

/**
 * The real bitweather clock + weather widget.
 *
 * Clock and date are TextClock views configured through [clockBinder]; the
 * weather part is one low-resolution bitmap upscaled by an integer factor.
 * Taps go through transparent overlay views with immutable PendingIntents.
 */
class WeatherWidgetProvider : AppWidgetProvider() {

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
        when (intent.action) {
            ACTION_TICK -> {
                if (widgetIds(context).isEmpty()) {
                    cancelTick(context)
                } else {
                    updateAllWidgets(context)
                    scheduleTick(context)
                }
            }
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            -> updateAllWidgets(context)
        }
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
    ) {
        val options = manager.getAppWidgetOptions(appWidgetId)
        val sizeOptions = WidgetOptions(
            minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
            maxWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
            minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
            maxHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
        )
        val density = context.resources.displayMetrics.density
        val metrics = WidgetSizing.metrics(sizeOptions, density)

        val now = System.currentTimeMillis()
        val snapshot = FileWeatherCache.forContext(context).read()
        val settings = SharedPrefsWeatherSettings(context)
        val stale = snapshot != null && Staleness.isStale(snapshot, now)
        val state = WeatherRenderState(
            snapshot = snapshot,
            stale = stale,
            temperatureUnit = settings.temperatureUnit,
            opacityPercent = settings.opacityPercent,
            nowMillis = now,
        )
        val bitmap = WeatherBitmapRenderer.render(context, state, metrics.scale)
        val description = WeatherWidgetText.contentDescription(
            context = context,
            snapshot = snapshot,
            stale = stale,
            unit = settings.temperatureUnit,
            nowMillis = now,
        )

        val views = RemoteViews(context.packageName, R.layout.widget_weather)
        views.setViewPadding(
            R.id.widget_root,
            metrics.padLeft,
            metrics.padTop,
            metrics.padRight,
            metrics.padBottom,
        )
        views.setImageViewBitmap(R.id.weather_bitmap, bitmap)
        views.setContentDescription(R.id.widget_root, description)
        views.setContentDescription(R.id.weather_bitmap, description)
        clockBinder.bind(
            views,
            context,
            WidgetClockStyle(metrics.scale, settings.opacityPercent),
        )

        views.setOnClickPendingIntent(R.id.tap_clock, WidgetTapIntents.clockPendingIntent(context))
        views.setOnClickPendingIntent(R.id.tap_date, WidgetTapIntents.datePendingIntent(context, now))
        val weatherTap = WidgetTapIntents.weatherPendingIntent(context)
        views.setOnClickPendingIntent(R.id.tap_weather_top, weatherTap)
        views.setOnClickPendingIntent(R.id.tap_weather_place, weatherTap)
        views.setOnClickPendingIntent(R.id.tap_weather_forecast, weatherTap)
        views.setContentDescription(R.id.tap_clock, context.getString(R.string.tap_clock_description))
        views.setContentDescription(R.id.tap_date, context.getString(R.string.tap_date_description))
        views.setContentDescription(R.id.tap_weather_top, context.getString(R.string.tap_weather_description))
        views.setContentDescription(R.id.tap_weather_place, context.getString(R.string.tap_weather_description))
        views.setContentDescription(R.id.tap_weather_forecast, context.getString(R.string.tap_weather_description))

        manager.updateAppWidget(appWidgetId, views)
    }

    private fun scheduleTick(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val triggerAt = System.currentTimeMillis() + TICK_INTERVAL_MILLIS
        alarmManager.setInexactRepeating(
            AlarmManager.RTC,
            triggerAt,
            TICK_INTERVAL_MILLIS,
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
        val intent = Intent(context, WeatherWidgetProvider::class.java)
            .setAction(ACTION_TICK)
        return PendingIntent.getBroadcast(
            context,
            TICK_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun widgetIds(context: Context): IntArray {
        val manager = AppWidgetManager.getInstance(context)
        return manager.getAppWidgetIds(
            ComponentName(context, WeatherWidgetProvider::class.java),
        )
    }

    companion object {
        const val ACTION_TICK = "org.upbox.weatherwidget.action.WEATHER_TICK"

        private const val TICK_REQUEST_CODE = 2100
        private const val TICK_INTERVAL_MILLIS = 15L * 60L * 1000L

        /** Swap point for the clock/date implementation (see docs/SPIKE.md). */
        @Volatile
        var clockBinder: WidgetClockBinder = TextClockWidgetClock

        /** Redraws every placed weather widget from the cached snapshot. */
        fun updateAllWidgets(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(
                ComponentName(app, WeatherWidgetProvider::class.java),
            )
            if (ids.isEmpty()) return
            val provider = WeatherWidgetProvider()
            ids.forEach { id -> provider.updateWidget(app, manager, id) }
        }
    }
}
