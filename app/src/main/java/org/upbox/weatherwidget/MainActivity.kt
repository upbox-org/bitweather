// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.RefreshResult
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.WeatherDataProvider
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSource
import java.util.Locale
import java.util.concurrent.Executors

/** Main screen: name, real widget preview, actions and one plain status line. */
class MainActivity : Activity() {

    private lateinit var repository: WeatherRepository
    private lateinit var settings: SharedPrefsWeatherSettings
    internal lateinit var previewController: WidgetPreviewController
    private lateinit var weatherStatus: TextView
    private lateinit var weatherError: TextView
    private lateinit var refreshButton: Button
    private lateinit var placeHintContainer: View
    private lateinit var placeHint: TextView
    private val refreshExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repository = WeatherRepository.create(this)
        settings = SharedPrefsWeatherSettings(this)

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

        val pinButton = findViewById<Button>(R.id.pin_widget_button)
        val pinUnsupported = findViewById<TextView>(R.id.main_pin_unsupported)
        val appWidgetManager = AppWidgetManager.getInstance(this)
        if (appWidgetManager.isRequestPinAppWidgetSupported) {
            pinButton.visibility = View.VISIBLE
            pinUnsupported.visibility = View.GONE
            pinButton.setOnClickListener {
                if (appWidgetManager.isRequestPinAppWidgetSupported) {
                    appWidgetManager.requestPinAppWidget(
                        ComponentName(this, BitweatherWidgetProvider::class.java),
                        null,
                        null,
                    )
                }
            }
        } else {
            pinButton.visibility = View.GONE
            pinUnsupported.visibility = View.VISIBLE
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

    override fun onResume() {
        super.onResume()
        render()
        previewController.render()
    }

    override fun onDestroy() {
        previewController.shutdown()
        refreshExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun render() {
        val snapshot = repository.cachedSnapshot()
        weatherStatus.text = WeatherStatus.statusLine(this, snapshot)
        val failure = WeatherStatus.failureSentence(this, settings.lastError)
        if (failure == null) {
            weatherError.visibility = View.GONE
        } else {
            weatherError.text = failure
            weatherError.visibility = View.VISIBLE
        }
        val showRefresh = snapshot == null || failure != null
        refreshButton.visibility = if (showRefresh) View.VISIBLE else View.GONE
        val showPlaceHint = snapshot != null &&
            snapshot.source == WeatherSource.OPEN_METEO &&
            !settings.manualPlaceChosen
        if (showPlaceHint) {
            placeHint.text = getString(
                R.string.main_place_hint,
                PlaceDisplay.displayName(snapshot!!.place),
            )
            placeHintContainer.visibility = View.VISIBLE
        } else {
            placeHintContainer.visibility = View.GONE
        }
    }

    private fun refreshNow() {
        refreshButton.isEnabled = false
        refreshButton.text = getString(R.string.config_refreshing)
        refreshExecutor.execute {
            val result = repository.refresh()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                refreshButton.isEnabled = true
                refreshButton.text = getString(R.string.main_refresh_button)
                render()
                WeatherDataProvider.notifyChanged(this)
                BitweatherWidgetProvider.updateAllWidgets(this)
                previewController.render()
                val message = when (result) {
                    is RefreshResult.Success -> {
                        val source = WeatherStatus.sourceLabel(this, result.snapshot.source)
                        getString(R.string.config_refresh_success, source)
                    }
                    is RefreshResult.Failure -> WeatherStatus.failureSentence(
                        this,
                        settings.lastError,
                    ) ?: getString(R.string.config_refresh_failed)
                }
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openRepository() {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://github.com/upbox-org/bitweather"),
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
    }
}
