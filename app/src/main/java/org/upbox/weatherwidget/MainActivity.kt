// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.upbox.weatherwidget.data.BreezyAccess
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.RefreshResult
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.WeatherDataContract
import org.upbox.weatherwidget.data.WeatherDataProvider
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSource
import java.util.Locale

/** Main screen: name, real widget preview, actions and one plain status line. */
class MainActivity : Activity() {

    internal lateinit var repository: WeatherRepository
    private lateinit var settings: SharedPrefsWeatherSettings
    internal lateinit var previewController: WidgetPreviewController
    private lateinit var weatherStatus: TextView
    private lateinit var weatherError: TextView
    private lateinit var refreshButton: Button
    private lateinit var pinButton: Button
    private lateinit var pinMissing: TextView
    private lateinit var placeHintContainer: View
    private lateinit var placeHint: TextView
    private var pinWidgetBaseline: Int? = null
    private var pinWidgetArrived = false
    private lateinit var refresher: WeatherRefresher
    private val weatherObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            super.onChange(selfChange)
            if (isFinishing || isDestroyed) return
            render()
            previewController.render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repository = WeatherRepository.create(this)
        refresher = WeatherRefresher(applicationContext) { repository }
        settings = SharedPrefsWeatherSettings(this)
        pinWidgetBaseline = savedInstanceState?.takeIf {
            it.containsKey(KEY_PENDING_PIN_WIDGET_COUNT)
        }?.getInt(KEY_PENDING_PIN_WIDGET_COUNT)
        pinWidgetArrived = savedInstanceState?.getBoolean(
            KEY_PENDING_PIN_WIDGET_ARRIVED,
            false,
        ) == true

        findViewById<TextView>(R.id.main_status).text =
            getString(R.string.main_status, BuildConfig.VERSION_NAME)

        val previewView = findViewById<WidgetPreviewView>(R.id.main_preview_image)
        val previewCaption = findViewById<TextView>(R.id.main_preview_caption)
        val maxPreviewWidth = dp(360)
        val availableWidth = (resources.displayMetrics.widthPixels - dp(48)).coerceAtLeast(1)
        val previewWidth = minOf(maxPreviewWidth, availableWidth)
        previewView.layoutParams = (previewView.layoutParams as LinearLayout.LayoutParams).apply {
            width = previewWidth
            gravity = Gravity.CENTER_HORIZONTAL
        }
        previewController = WidgetPreviewController(
            context = this,
            view = previewView,
            caption = previewCaption,
            settingsProvider = {
                WidgetPreviewController.PreviewSettings(
                    display = settings.widgetDisplaySettings(),
                    font = FontCatalog.load(this).resolve(settings.fontId),
                    temperatureUnit = settings.temperatureUnit,
                    locale = resources.configuration.locales[0] ?: Locale.getDefault(),
                    is24Hour = DateFormat.is24HourFormat(this),
                )
            },
            snapshotProvider = { repository.cachedSnapshot() },
        )

        pinButton = findViewById(R.id.pin_widget_button)
        pinMissing = findViewById(R.id.main_pin_missing)
        val pinUnsupported = findViewById<TextView>(R.id.main_pin_unsupported)
        val appWidgetManager = AppWidgetManager.getInstance(this)
        if (appWidgetManager.isRequestPinAppWidgetSupported) {
            pinButton.visibility = View.VISIBLE
            pinUnsupported.visibility = View.GONE
            pinButton.setOnClickListener {
                pinWidgetBaseline = widgetCount()
                pinWidgetArrived = false
                pinMissing.visibility = View.GONE
                if (appWidgetManager.isRequestPinAppWidgetSupported) {
                    val callback = WidgetPinReceiver.successCallback(this, REQUEST_PIN_CALLBACK)
                    appWidgetManager.requestPinAppWidget(
                        ComponentName(this, BitweatherWidgetProvider::class.java),
                        null,
                        callback,
                    )
                } else {
                    pinMissing.visibility = View.VISIBLE
                }
            }
        } else {
            pinButton.visibility = View.GONE
            pinUnsupported.visibility = View.VISIBLE
            pinMissing.visibility = View.GONE
        }

        findViewById<Button>(R.id.open_config_button).setOnClickListener {
            startActivity(Intent(this, ConfigActivity::class.java))
        }
        findViewById<Button>(R.id.main_choose_place_button).setOnClickListener {
            startActivity(
                Intent(this, ConfigActivity::class.java).apply {
                    putExtra(ConfigActivity.EXTRA_FOCUS_PLACE_SEARCH, true)
                },
            )
        }
        findViewById<Button>(R.id.main_source_code_button).setOnClickListener {
            openRepository()
        }
        findViewById<Button>(R.id.main_licences_button).setOnClickListener {
            startActivity(Intent(this, LicencesActivity::class.java))
        }

        weatherStatus = findViewById(R.id.main_weather_status)
        weatherError = findViewById(R.id.main_weather_error)
        refreshButton = findViewById(R.id.main_refresh_button)
        placeHintContainer = findViewById(R.id.main_place_hint_container)
        placeHint = findViewById(R.id.main_place_hint)
        refreshButton.setOnClickListener { refreshNow() }

        render()
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(
            WeatherDataContract.BASE_URI,
            true,
            weatherObserver,
        )
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(weatherObserver)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        render()
        previewController.render()
        checkPendingPin()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pinWidgetBaseline?.let {
            outState.putInt(KEY_PENDING_PIN_WIDGET_COUNT, it)
            outState.putBoolean(KEY_PENDING_PIN_WIDGET_ARRIVED, pinWidgetArrived)
        }
    }

    private fun checkPendingPin() {
        val baseline = pinWidgetBaseline ?: run {
            pinMissing.visibility = View.GONE
            return
        }
        val count = widgetCount()
        if (!pinWidgetArrived && count > baseline) {
            pinWidgetArrived = true
        }
        val missing = if (pinWidgetArrived) count == 0 else count <= baseline
        pinMissing.visibility = if (missing) View.VISIBLE else View.GONE
    }

    private fun widgetCount(): Int =
        AppWidgetManager.getInstance(this).getAppWidgetIds(
            ComponentName(this, BitweatherWidgetProvider::class.java),
        ).size

    override fun onDestroy() {
        previewController.shutdown()
        refresher.shutdown()
        super.onDestroy()
    }

    private fun render() {
        val snapshot = repository.cachedSnapshot()
        weatherStatus.text = WeatherStatus.statusLine(
            this,
            snapshot,
            previewController.nowMillisProvider(),
        )
        val failure = WeatherStatus.failureSentence(
            this,
            WeatherStatus.effectiveError(
                settings.mode,
                settings.lastError,
                breezyConnected(),
            ),
        )
        if (failure == null) {
            weatherError.visibility = View.GONE
        } else {
            weatherError.text = failure
            weatherError.visibility = View.VISIBLE
        }
        val showRefresh = snapshot == null || failure != null
        refreshButton.visibility = if (showRefresh) View.VISIBLE else View.GONE
        val defaultPlace = !settings.manualPlaceChosen && settings.lastBreezyPlace == null
        val placeHintAllowed = settings.mode != SourceMode.BREEZY_ONLY
        val showSnapshotHint = placeHintAllowed &&
            snapshot != null &&
            snapshot.source == WeatherSource.OPEN_METEO &&
            defaultPlace
        val showFreshHint = placeHintAllowed &&
            snapshot == null &&
            defaultPlace &&
            !breezyWillSupplyPlace()
        if (showSnapshotHint) {
            placeHint.text = getString(
                R.string.main_place_hint,
                PlaceDisplay.displayName(snapshot!!.place),
            )
            placeHintContainer.visibility = View.VISIBLE
        } else if (showFreshHint) {
            placeHint.text = getString(R.string.main_place_hint_fresh)
            placeHintContainer.visibility = View.VISIBLE
        } else {
            placeHintContainer.visibility = View.GONE
        }
    }

    private fun refreshNow() {
        refreshButton.isEnabled = false
        refreshButton.text = getString(R.string.config_refreshing)
        refresher.refresh { result ->
            if (isFinishing || isDestroyed) return@refresh
            refreshButton.isEnabled = true
            refreshButton.text = getString(R.string.main_refresh_button)
            render()
            previewController.render()
            val message = when (result) {
                is RefreshResult.Success -> {
                    val source = WeatherStatus.sourceLabel(this, result.snapshot.source)
                    getString(R.string.config_refresh_success, source)
                }
                is RefreshResult.Failure -> WeatherStatus.failureSentence(
                    this,
                    WeatherStatus.effectiveError(
                        settings.mode,
                        settings.lastError,
                        breezyConnected(),
                    ),
                ) ?: getString(R.string.config_refresh_failed)
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun breezyConnected(): Boolean =
        BreezyAccess.status(this).any { it.installed && it.permissionGranted }

    private fun breezyWillSupplyPlace(): Boolean =
        settings.mode != SourceMode.OPEN_METEO_ONLY &&
            breezyConnected()

    private fun openRepository() {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(getString(R.string.project_url)),
        )
        runCatching { startActivity(intent) }
    }

    private fun dp(value: Int): Int =
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    companion object {
        const val EXTRA_FOCUS_PLACE_SEARCH = "focus_place_search"
        private const val REQUEST_PIN_CALLBACK = 0x4253
        private const val KEY_PENDING_PIN_WIDGET_COUNT = "pending_pin_widget_count"
        private const val KEY_PENDING_PIN_WIDGET_ARRIVED = "pending_pin_widget_arrived"
    }
}
