// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.RemoteViews
import org.upbox.weatherwidget.data.FileWeatherCache
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.RefreshScheduler
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.Staleness
import java.time.ZoneId
import java.util.Locale

/**
 * Standalone bitweather home-screen widget.
 *
 * Every update renders the complete widget into one exact-size ARGB bitmap
 * (pixel font at whole nativePx multiples, nearest-neighbour icons) and places
 * it in a RemoteViews layout with transparent tap zones. The contract v1
 * ContentProvider is completely separate and untouched.
 */
class BitweatherWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id ->
            updateWidget(context, appWidgetManager, id)
        }
        if (appWidgetIds.isNotEmpty()) {
            WidgetClockTicker.scheduleNextTick(context)
            RefreshScheduler.schedulePeriodic(context)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateWidget(context, appWidgetManager, appWidgetId, newOptions)
        WidgetClockTicker.scheduleNextTick(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetClockTicker.scheduleNextTick(context)
        RefreshScheduler.schedulePeriodic(context)
        RefreshScheduler.enqueueImmediate(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetClockTicker.cancel(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WidgetClockTicker.ACTION_MINUTE_TICK -> {
                if (widgetIds(context).isEmpty()) {
                    WidgetClockTicker.cancel(context)
                } else if (WidgetClockTicker.isInteractive(context)) {
                    updateAllWidgets(context, scheduleTick = false)
                    WidgetClockTicker.scheduleNextTick(context)
                } else {
                    // Screen off: do not redraw; keep the non-wakeup check for
                    // screen-on catch-up.
                    WidgetClockTicker.scheduleNextTick(context)
                }
            }
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            -> {
                updateAllWidgets(context)
                WidgetClockTicker.scheduleNextTick(context)
            }
            Intent.ACTION_SCREEN_ON -> {
                if (widgetIds(context).isNotEmpty()) {
                    updateAllWidgets(context)
                    WidgetClockTicker.scheduleNextTick(context)
                }
            }
            Intent.ACTION_SCREEN_OFF -> {
                // No redraw while screen is off; the minute check only redraws
                // when isInteractive() is true.
            }
            else -> super.onReceive(context, intent)
        }
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        optionsOverride: Bundle? = null,
    ) {
        val app = context.applicationContext
        val options = optionsOverride ?: manager.getAppWidgetOptions(appWidgetId)
        val sizeOptions = WidgetOptions(
            minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
            maxWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
            minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
            maxHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
        )
        val landscape = app.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val density = app.resources.displayMetrics.density
        val pixelSize = WidgetSizing.pixelSize(sizeOptions, density, landscape)
        val now = System.currentTimeMillis()
        val settings = SharedPrefsWeatherSettings(app)
        val snapshot = FileWeatherCache.forContext(app).read()
        val font = FontCatalog.load(app).resolve(settings.fontId)
        val display = settings.widgetDisplaySettings()
        val locale = app.resources.configuration.locales[0] ?: Locale.getDefault()
        val zoneId = ZoneId.systemDefault()
        val state = WidgetRenderState(
            snapshot = snapshot,
            nowMillis = now,
            temperatureUnit = settings.temperatureUnit,
            display = display,
            font = font,
            strings = WidgetStringsFactory.fromContext(app),
            locale = locale,
            zoneId = zoneId,
            is24Hour = DateFormat.is24HourFormat(app),
            stale = snapshot != null && Staleness.isStale(snapshot, now),
        )
        val render = WidgetBitmapRenderer.render(
            context = app,
            state = state,
            widthPx = pixelSize.widthPx,
            heightPx = pixelSize.heightPx,
            density = density,
        )
        val views = buildRemoteViews(app, state, render, now)
        manager.updateAppWidget(appWidgetId, views)
    }

    internal fun buildRemoteViews(
        context: Context,
        state: WidgetRenderState,
        render: WidgetRenderResult,
        nowMillis: Long,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_bitweather)
        views.setImageViewBitmap(R.id.widget_bitmap, render.bitmap)
        views.setContentDescription(R.id.widget_bitmap, render.contentDescription)
        views.setContentDescription(R.id.widget_root, render.contentDescription)

        val detailEnabled = state.display.detailEnabled
        views.setViewVisibility(
            R.id.tap_layer_detail,
            if (detailEnabled) android.view.View.VISIBLE else android.view.View.GONE,
        )
        views.setViewVisibility(
            R.id.tap_layer_nodetail,
            if (detailEnabled) android.view.View.GONE else android.view.View.VISIBLE,
        )

        val clockTap = WidgetTapIntents.clockPendingIntent(context)
        val dateTap = WidgetTapIntents.datePendingIntent(context, nowMillis)
        val configTap = WidgetTapIntents.configPendingIntent(context)
        val clockDesc = context.getString(R.string.tap_clock_description)
        val dateDesc = context.getString(R.string.tap_date_description)
        val weatherDesc = context.getString(R.string.tap_weather_description)
        val forecastDesc = context.getString(R.string.tap_forecast_description)

        if (detailEnabled) {
            views.setOnClickPendingIntent(R.id.tap_clock_d, clockTap)
            views.setOnClickPendingIntent(R.id.tap_weather_top_d, configTap)
            views.setOnClickPendingIntent(R.id.tap_date_d, dateTap)
            views.setOnClickPendingIntent(R.id.tap_weather_place_d, configTap)
            views.setOnClickPendingIntent(R.id.tap_detail_d, configTap)
            views.setContentDescription(R.id.tap_clock_d, clockDesc)
            views.setContentDescription(R.id.tap_weather_top_d, weatherDesc)
            views.setContentDescription(R.id.tap_date_d, dateDesc)
            views.setContentDescription(R.id.tap_weather_place_d, weatherDesc)
            views.setContentDescription(R.id.tap_detail_d, weatherDesc)
        } else {
            views.setOnClickPendingIntent(R.id.tap_clock_n, clockTap)
            views.setOnClickPendingIntent(R.id.tap_weather_top_n, configTap)
            views.setOnClickPendingIntent(R.id.tap_date_n, dateTap)
            views.setOnClickPendingIntent(R.id.tap_weather_place_n, configTap)
            views.setContentDescription(R.id.tap_clock_n, clockDesc)
            views.setContentDescription(R.id.tap_weather_top_n, weatherDesc)
            views.setContentDescription(R.id.tap_date_n, dateDesc)
            views.setContentDescription(R.id.tap_weather_place_n, weatherDesc)
        }

        val today = WidgetForecast.localDate(nowMillis, state.zoneId)
        val targets = BreezyForecastIntents.targets(state.snapshot?.daily.orEmpty(), today)
        val detailIds = intArrayOf(
            R.id.tap_forecast_d0,
            R.id.tap_forecast_d1,
            R.id.tap_forecast_d2,
            R.id.tap_forecast_d3,
            R.id.tap_forecast_d4,
        )
        val noDetailIds = intArrayOf(
            R.id.tap_forecast_n0,
            R.id.tap_forecast_n1,
            R.id.tap_forecast_n2,
            R.id.tap_forecast_n3,
            R.id.tap_forecast_n4,
        )
        targets.forEachIndexed { column, target ->
            val pending = WidgetTapIntents.forecastPendingIntent(context, target)
            if (detailEnabled) {
                views.setOnClickPendingIntent(detailIds[column], pending)
                views.setContentDescription(detailIds[column], forecastDesc)
            } else {
                views.setOnClickPendingIntent(noDetailIds[column], pending)
                views.setContentDescription(noDetailIds[column], forecastDesc)
            }
            // Keep the inactive variant's tap target harmless too.
            val inactiveId = if (detailEnabled) noDetailIds[column] else detailIds[column]
            views.setOnClickPendingIntent(inactiveId, pending)
            views.setContentDescription(inactiveId, forecastDesc)
        }
        return views
    }

    companion object {
        fun widgetIds(context: Context): IntArray {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return IntArray(0)
            return manager.getAppWidgetIds(
                ComponentName(app, BitweatherWidgetProvider::class.java),
            )
        }

        /** Redraws every placed widget from the cached snapshot and current settings. */
        fun updateAllWidgets(context: Context, scheduleTick: Boolean = true) {
            val app = context.applicationContext
            val ids = widgetIds(app)
            if (ids.isEmpty()) return
            val manager = AppWidgetManager.getInstance(app) ?: return
            val provider = BitweatherWidgetProvider()
            ids.forEach { id ->
                provider.updateWidget(app, manager, id)
            }
            if (scheduleTick) WidgetClockTicker.scheduleNextTick(app)
        }
    }
}
