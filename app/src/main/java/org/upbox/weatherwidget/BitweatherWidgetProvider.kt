// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.text.format.DateFormat
import android.util.Log
import android.util.SizeF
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
            WidgetConfigState(context).markSeenIfAbsent(id)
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
        WidgetConfigState(context).markSeenIfAbsent(appWidgetId)
        updateWidget(context, appWidgetManager, appWidgetId, newOptions)
        WidgetClockTicker.scheduleNextTick(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetConfigState(context).remove(appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        WidgetConfigState(context).restore(oldWidgetIds, newWidgetIds)
        super.onRestored(context, oldWidgetIds, newWidgetIds)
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
            WidgetClockTicker.ACTION_MINUTE_TICK -> WidgetClockTicker.onTick(context) { goAsync() }
            WidgetClockTicker.ACTION_FULL_MINUTE,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            -> WidgetClockTicker.onTick(context, exactAlarmGone = true) { goAsync() }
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

    /**
     * Draws one widget. If that is impossible it keeps its old picture: an
     * exception here would end the process, at every start again, and leave the
     * other widgets without an update.
     */
    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        optionsOverride: Bundle? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        runCatching { drawWidget(context, manager, appWidgetId, optionsOverride, now) }
            // Only the type: a message could contain a place or a file name.
            .onFailure { Log.w(TAG, "Widget $appWidgetId not drawn: ${it.javaClass.name}") }
    }

    private fun drawWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        optionsOverride: Bundle?,
        now: Long,
    ) {
        val app = context.applicationContext
        WidgetConfigState(app).markSeenIfAbsent(appWidgetId)
        val options = optionsOverride ?: manager.getAppWidgetOptions(appWidgetId)
        val sizeOptions = WidgetOptions(
            minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
            maxWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
            minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
            maxHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
        )
        val density = app.resources.displayMetrics.density
        val settings = SharedPrefsWeatherSettings(app)
        val snapshot = FileWeatherCache.forContext(app).read()
        val font = FontCatalog.load(app).resolve(settings.fontId)
        val displaySettings = settings.widgetDisplaySettings()
        val locale = app.resources.configuration.locales[0] ?: Locale.getDefault()
        val zoneId = ZoneId.systemDefault()
        val state = WidgetRenderState(
            snapshot = snapshot,
            nowMillis = now,
            temperatureUnit = settings.temperatureUnit,
            display = displaySettings,
            font = font,
            strings = WidgetStringsFactory.fromContext(app),
            locale = locale,
            zoneId = zoneId,
            is24Hour = DateFormat.is24HourFormat(app),
            stale = snapshot != null && Staleness.isStale(snapshot, now),
            tapTarget = WeatherTapPolicy.target(app, snapshot),
        )
        val display = WidgetUnknownSize.displaySize(app)
        val displayWidthDp = display.widthPx / density
        val displayHeightDp = display.heightPx / density
        val reported = WidgetVariants.reported(sizeOptions, listedSizes(options))
        val variants = when {
            reported.isNotEmpty() -> WidgetVariants.fit(reported, displayWidthDp, displayHeightDp)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                WidgetUnknownSize.candidates(displayWidthDp, displayHeightDp).map { WidgetVariant(it) }
            else -> WidgetVariants.fit(listOf(WidgetSizing.default(sizeOptions)), displayWidthDp, displayHeightDp)
        }
        WidgetVariants.send(
            variants = variants,
            exact = reported.isNotEmpty(),
            render = {
                val size = WidgetSizing.pixelSize(it, density)
                WidgetBitmapRenderer.render(
                    context = app,
                    state = state,
                    widthPx = size.widthPx,
                    heightPx = size.heightPx,
                    density = density,
                )
            },
            build = { buildRemoteViews(app, state, it, now) },
            update = { manager.updateAppWidget(appWidgetId, it) },
        )
    }

    /** Every size the launcher uses for this widget, from Android 12 on. */
    @Suppress("DEPRECATION") // The replacement needs Android 13.
    private fun listedSizes(options: Bundle): List<WidgetSizeDp> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
        return options.getParcelableArrayList<Parcelable>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            .orEmpty()
            .filterIsInstance<SizeF>()
            .map { WidgetSizeDp(it.width, it.height) }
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

        val rowVisibility = if (detailEnabled) {
            listOf(
                R.id.tap_row_clock_d to state.display.clockRowEnabled,
                R.id.tap_row_date_d to state.display.dateRowEnabled,
                R.id.tap_forecast_row_d to state.display.forecastRowEnabled,
            )
        } else {
            listOf(
                R.id.tap_row_clock_n to state.display.clockRowEnabled,
                R.id.tap_row_date_n to state.display.dateRowEnabled,
                R.id.tap_forecast_row_n to state.display.forecastRowEnabled,
            )
        }
        rowVisibility.forEach { (id, visible) ->
            views.setViewVisibility(
                id,
                if (visible) android.view.View.VISIBLE else android.view.View.GONE,
            )
        }
        // The disabled layer is hidden as a whole, but keep its row visibility
        // consistent too so the inactive variant never contains stale tap areas.
        val inactiveRowVisibility = if (detailEnabled) {
            listOf(
                R.id.tap_row_clock_n to state.display.clockRowEnabled,
                R.id.tap_row_date_n to state.display.dateRowEnabled,
                R.id.tap_forecast_row_n to state.display.forecastRowEnabled,
            )
        } else {
            listOf(
                R.id.tap_row_clock_d to state.display.clockRowEnabled,
                R.id.tap_row_date_d to state.display.dateRowEnabled,
                R.id.tap_forecast_row_d to state.display.forecastRowEnabled,
            )
        }
        inactiveRowVisibility.forEach { (id, visible) ->
            views.setViewVisibility(
                id,
                if (visible) android.view.View.VISIBLE else android.view.View.GONE,
            )
        }

        val clockTap = WidgetTapIntents.clockPendingIntent(context, state.display.clockTapTarget)
        val dateTap = WidgetTapIntents.datePendingIntent(
            context,
            nowMillis,
            state.display.dateTapTarget,
        )
        val weatherTopTap = WidgetTapIntents.weatherPendingIntent(
            context,
            WidgetTapAction.WEATHER_TOP,
        )
        val weatherPlaceTap = WidgetTapIntents.weatherPendingIntent(
            context,
            WidgetTapAction.WEATHER_PLACE,
        )
        val detailTap = WidgetTapIntents.weatherPendingIntent(context, WidgetTapAction.DETAIL)
        val descriptions = render.tapDescriptions

        views.setOnClickPendingIntent(R.id.tap_clock_d, clockTap)
        views.setOnClickPendingIntent(R.id.tap_weather_top_d, weatherTopTap)
        views.setOnClickPendingIntent(R.id.tap_date_d, dateTap)
        views.setOnClickPendingIntent(R.id.tap_weather_place_d, weatherPlaceTap)
        views.setOnClickPendingIntent(R.id.tap_detail_d, detailTap)
        views.setContentDescription(R.id.tap_clock_d, descriptions.clock)
        views.setContentDescription(R.id.tap_weather_top_d, descriptions.weather)
        views.setContentDescription(R.id.tap_date_d, descriptions.date)
        views.setContentDescription(R.id.tap_weather_place_d, descriptions.weather)
        views.setContentDescription(R.id.tap_detail_d, descriptions.detail)

        views.setOnClickPendingIntent(R.id.tap_clock_n, clockTap)
        views.setOnClickPendingIntent(R.id.tap_weather_top_n, weatherTopTap)
        views.setOnClickPendingIntent(R.id.tap_date_n, dateTap)
        views.setOnClickPendingIntent(R.id.tap_weather_place_n, weatherPlaceTap)
        views.setContentDescription(R.id.tap_clock_n, descriptions.clock)
        views.setContentDescription(R.id.tap_weather_top_n, descriptions.weather)
        views.setContentDescription(R.id.tap_date_n, descriptions.date)
        views.setContentDescription(R.id.tap_weather_place_n, descriptions.weather)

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
            val pending = WidgetTapIntents.weatherPendingIntent(
                context,
                WidgetTapAction.FORECAST,
                column = column,
                date = target?.date,
            )
            val description = descriptions.forecast.getOrElse(column) { descriptions.weather }
            // Set the same description and target on both layers so the
            // inactive variant is never an unlabeled tap zone.
            views.setOnClickPendingIntent(detailIds[column], pending)
            views.setOnClickPendingIntent(noDetailIds[column], pending)
            views.setContentDescription(detailIds[column], description)
            views.setContentDescription(noDetailIds[column], description)
        }
        val forecastDays = state.display.normalizedForecastDays
        for (column in 0 until WidgetForecast.COLUMNS) {
            val visibility = if (column < forecastDays) {
                android.view.View.VISIBLE
            } else {
                android.view.View.GONE
            }
            views.setViewVisibility(detailIds[column], visibility)
            views.setViewVisibility(noDetailIds[column], visibility)
        }
        return views
    }

    companion object {
        private const val TAG = "bitweather"
        private val drawLock = Any()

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
            // The refresh worker draws on its own thread. Without the lock it could
            // put an old minute over the one the clock has just drawn.
            synchronized(drawLock) {
                val now = WidgetClockTicker.wallClock()
                ids.forEach { id ->
                    provider.updateWidget(app, manager, id, now = now)
                }
                WidgetClockTicker.onDrawn(Math.floorDiv(now, WidgetClockTicker.MINUTE_MILLIS))
            }
            if (scheduleTick) WidgetClockTicker.scheduleNextTick(app)
        }
    }
}
