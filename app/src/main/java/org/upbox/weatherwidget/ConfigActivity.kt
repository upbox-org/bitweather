// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.upbox.weatherwidget.data.BreezyAccess
import org.upbox.weatherwidget.data.RefreshResult
import org.upbox.weatherwidget.data.RefreshScheduler
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.Staleness
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherRepository
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Plain-Views configuration and debug screen for the weather data layer. */
class ConfigActivity : Activity() {

    private lateinit var repository: WeatherRepository
    private lateinit var settings: SharedPrefsWeatherSettings
    private val executor = Executors.newSingleThreadExecutor()
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private lateinit var modeGroup: RadioGroup
    private lateinit var unitGroup: RadioGroup
    private lateinit var opacitySeek: SeekBar
    private lateinit var opacityValue: TextView
    private lateinit var latInput: EditText
    private lateinit var lonInput: EditText
    private lateinit var accessStatus: TextView
    private lateinit var activeSource: TextView
    private lateinit var updatedAtView: TextView
    private lateinit var lastErrorView: TextView
    private lateinit var rawValuesView: TextView
    private lateinit var refreshButton: Button
    private lateinit var grantButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config)

        repository = WeatherRepository.create(this)
        settings = SharedPrefsWeatherSettings(this)

        modeGroup = findViewById(R.id.mode_group)
        unitGroup = findViewById(R.id.unit_group)
        opacitySeek = findViewById(R.id.opacity_seek)
        opacityValue = findViewById(R.id.opacity_value)
        latInput = findViewById(R.id.manual_lat)
        lonInput = findViewById(R.id.manual_lon)
        accessStatus = findViewById(R.id.breezy_access_status)
        activeSource = findViewById(R.id.active_source)
        updatedAtView = findViewById(R.id.updated_at)
        lastErrorView = findViewById(R.id.last_error)
        rawValuesView = findViewById(R.id.raw_values)
        refreshButton = findViewById(R.id.refresh_now_button)
        grantButton = findViewById(R.id.grant_breezy_button)

        when (settings.mode) {
            SourceMode.AUTO -> R.id.mode_auto
            SourceMode.BREEZY_ONLY -> R.id.mode_breezy
            SourceMode.OPEN_METEO_ONLY -> R.id.mode_open_meteo
        }.let { modeGroup.check(it) }

        unitGroup.check(
            when (settings.temperatureUnit) {
                TemperatureUnit.CELSIUS -> R.id.unit_celsius
                TemperatureUnit.FAHRENHEIT -> R.id.unit_fahrenheit
            },
        )
        opacitySeek.progress = settings.opacityPercent
        opacityValue.text = getString(R.string.config_opacity_value, settings.opacityPercent)

        latInput.setText(String.format(Locale.US, "%.4f", settings.manualLat))
        lonInput.setText(String.format(Locale.US, "%.4f", settings.manualLon))

        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.mode_breezy -> SourceMode.BREEZY_ONLY
                R.id.mode_open_meteo -> SourceMode.OPEN_METEO_ONLY
                else -> SourceMode.AUTO
            }
            settings.mode = mode
            RefreshScheduler.onSettingsChanged(this)
            WeatherWidgetProvider.updateAllWidgets(this)
        }

        unitGroup.setOnCheckedChangeListener { _, checkedId ->
            settings.temperatureUnit = if (checkedId == R.id.unit_fahrenheit) {
                TemperatureUnit.FAHRENHEIT
            } else {
                TemperatureUnit.CELSIUS
            }
            WeatherWidgetProvider.updateAllWidgets(this)
        }

        opacitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                settings.opacityPercent = progress
                opacityValue.text = getString(R.string.config_opacity_value, progress)
                WeatherWidgetProvider.updateAllWidgets(this@ConfigActivity)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        findViewById<Button>(R.id.save_coordinates_button).setOnClickListener {
            saveManualCoordinates()
        }

        refreshButton.setOnClickListener {
            refreshNow()
        }

        grantButton.setOnClickListener {
            requestBreezyAccess()
        }

        findViewById<Button>(R.id.open_app_settings_button).setOnClickListener {
            openAppSettings()
        }

        RefreshScheduler.schedulePeriodic(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun saveManualCoordinates() {
        val lat = latInput.text.toString().trim().toDoubleOrNull()
        val lon = lonInput.text.toString().trim().toDoubleOrNull()
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            Toast.makeText(this, R.string.config_coordinates_invalid, Toast.LENGTH_LONG).show()
            return
        }
        settings.manualLat = lat
        settings.manualLon = lon
        RefreshScheduler.onSettingsChanged(this)
        WeatherWidgetProvider.updateAllWidgets(this)
        render()
        Toast.makeText(this, R.string.config_coordinates_saved, Toast.LENGTH_SHORT).show()
    }

    private fun refreshNow() {
        refreshButton.isEnabled = false
        activeSource.text = getString(R.string.config_refreshing)
        executor.execute {
            val result = repository.refresh()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                refreshButton.isEnabled = true
                render()
                WeatherWidgetProvider.updateAllWidgets(this)
                org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(this)
                val message = when (result) {
                    is RefreshResult.Success -> getString(
                        R.string.config_refresh_success,
                        result.snapshot.source.name,
                        if (result.usedFallback) " (fallback)" else "",
                    )
                    is RefreshResult.Failure -> getString(
                        R.string.config_refresh_failed,
                        result.cached != null,
                    )
                }
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun requestBreezyAccess() {
        val statuses = BreezyAccess.status(this)
        val installed = statuses.filter { it.installed }
        if (installed.isEmpty()) {
            Toast.makeText(this, R.string.config_breezy_not_installed, Toast.LENGTH_LONG).show()
            return
        }
        val ungranted = installed.firstOrNull { !it.permissionGranted }
        if (ungranted == null) {
            Toast.makeText(this, R.string.config_breezy_already_granted, Toast.LENGTH_SHORT).show()
            return
        }
        requestPermissions(arrayOf(ungranted.variant.readPermission), REQUEST_BREEZY_PERMISSION)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BREEZY_PERMISSION) {
            render()
            if (grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, R.string.config_breezy_granted, Toast.LENGTH_SHORT).show()
                refreshNow()
            } else {
                Toast.makeText(this, R.string.config_breezy_denied, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName"),
        )
        startActivity(intent)
    }

    private fun render() {
        val snapshot = repository.cachedSnapshot()
        val now = System.currentTimeMillis()

        activeSource.text = getString(
            R.string.config_active_source_value,
            settings.mode.name,
            snapshot?.source?.name ?: getString(R.string.config_none),
        )

        updatedAtView.text = if (snapshot == null) {
            getString(R.string.config_updated_at_none)
        } else {
            val formatted = DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM,
                DateFormat.MEDIUM,
            ).format(Date(snapshot.updatedAt))
            val stale = Staleness.isStale(snapshot, now)
            getString(
                R.string.config_updated_at_value,
                formatted,
                snapshot.updatedAt,
                if (stale) "STALE (> 3 h)" else "fresh",
            )
        }

        lastErrorView.text = settings.lastError?.takeIf { it.isNotBlank() }
            ?: getString(R.string.config_none)

        rawValuesView.text = if (snapshot == null) {
            getString(R.string.config_no_cached_data)
        } else {
            prettyJson.encodeToString(snapshot)
        }

        val statuses = BreezyAccess.status(this)
        val statusText = statuses.joinToString("\n") { status ->
            val install = if (status.installed) "installed" else "not installed"
            val grant = if (status.permissionGranted) "granted" else "not granted"
            "${status.variant.packageName}: $install, ${status.variant.readPermission} $grant"
        }
        accessStatus.text = statusText

        val allInstalledGranted = statuses.any { it.installed && it.permissionGranted }
        grantButton.isEnabled = statuses.any { it.installed && !it.permissionGranted }
        grantButton.text = if (allInstalledGranted) {
            getString(R.string.config_breezy_granted_short)
        } else {
            getString(R.string.config_grant_breezy)
        }
    }

    companion object {
        private const val REQUEST_BREEZY_PERMISSION = 4201
    }
}
