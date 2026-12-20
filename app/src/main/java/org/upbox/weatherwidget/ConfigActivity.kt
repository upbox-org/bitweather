// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.upbox.weatherwidget.data.BreezyAccess
import org.upbox.weatherwidget.data.BuiltinIconPacks
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.GeocodingClient
import org.upbox.weatherwidget.data.GeocodingResult
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.IconPackInstallResult
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.PressureUnit
import org.upbox.weatherwidget.data.RefreshResult
import org.upbox.weatherwidget.data.RefreshScheduler
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.Staleness
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetForecastLength
import org.upbox.weatherwidget.data.WidgetTextColorPreset
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.WidgetTimeFormat
import org.upbox.weatherwidget.data.WindUnit
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Plain-Views configuration and debug screen for the weather data layer. */
class ConfigActivity : Activity() {

    private lateinit var repository: WeatherRepository
    private lateinit var settings: SharedPrefsWeatherSettings
    private lateinit var iconPackStore: IconPackStore
    private val executor = Executors.newSingleThreadExecutor()
    private val geocoding = GeocodingClient()
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private lateinit var modeGroup: RadioGroup
    private lateinit var unitGroup: RadioGroup
    private lateinit var opacitySeek: SeekBar
    private lateinit var opacityValue: TextView
    private lateinit var currentPlaceView: TextView
    private lateinit var searchInput: EditText
    private lateinit var searchButton: Button
    private lateinit var searchStatus: TextView
    private lateinit var searchResults: LinearLayout
    private lateinit var nameInput: EditText
    private lateinit var latInput: EditText
    private lateinit var lonInput: EditText
    private lateinit var accessStatus: TextView
    private lateinit var activeSource: TextView
    private lateinit var updatedAtView: TextView
    private lateinit var currentDetailsView: TextView
    private lateinit var lastErrorView: TextView
    private lateinit var rawValuesView: TextView
    private lateinit var refreshButton: Button
    private lateinit var grantButton: Button
    private lateinit var fontGroup: RadioGroup
    private lateinit var widgetClockRowSwitch: Switch
    private lateinit var widgetDateRowSwitch: Switch
    private lateinit var widgetForecastRowSwitch: Switch
    private lateinit var widgetDetailSwitch: Switch
    private lateinit var widgetSlotSpinners: List<Spinner>
    private lateinit var widgetWindUnitGroup: RadioGroup
    private lateinit var widgetPressureUnitGroup: RadioGroup
    private lateinit var widgetTextSizeGroup: RadioGroup
    private lateinit var widgetForecastDaysSpinner: Spinner
    private lateinit var widgetDateFormatSpinner: Spinner
    private lateinit var widgetTimeFormatSpinner: Spinner
    private lateinit var widgetClockTapTargetSpinner: Spinner
    private lateinit var widgetDateTapTargetSpinner: Spinner
    private lateinit var widgetTextColorPreset: Spinner
    private lateinit var widgetTextColorHex: EditText
    private lateinit var widgetTextColorStatus: TextView
    private lateinit var widgetIconColorGroup: RadioGroup
    private lateinit var widgetOutlineGroup: RadioGroup
    private lateinit var iconPackGroup: RadioGroup
    private lateinit var iconPackStatus: TextView
    private lateinit var iconPackErrors: TextView
    private lateinit var chooseIconPackButton: Button
    private var updatingColorUi = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config)

        repository = WeatherRepository.create(this)
        settings = SharedPrefsWeatherSettings(this)
        iconPackStore = IconPackStore(this)

        modeGroup = findViewById(R.id.mode_group)
        unitGroup = findViewById(R.id.unit_group)
        opacitySeek = findViewById(R.id.opacity_seek)
        opacityValue = findViewById(R.id.opacity_value)
        currentPlaceView = findViewById(R.id.current_place)
        searchInput = findViewById(R.id.place_search_input)
        searchButton = findViewById(R.id.place_search_button)
        searchStatus = findViewById(R.id.place_search_status)
        searchResults = findViewById(R.id.place_search_results)
        nameInput = findViewById(R.id.manual_name)
        latInput = findViewById(R.id.manual_lat)
        lonInput = findViewById(R.id.manual_lon)
        accessStatus = findViewById(R.id.breezy_access_status)
        activeSource = findViewById(R.id.active_source)
        updatedAtView = findViewById(R.id.updated_at)
        currentDetailsView = findViewById(R.id.current_details)
        lastErrorView = findViewById(R.id.last_error)
        rawValuesView = findViewById(R.id.raw_values)
        refreshButton = findViewById(R.id.refresh_now_button)
        grantButton = findViewById(R.id.grant_breezy_button)
        fontGroup = findViewById(R.id.font_group)
        widgetClockRowSwitch = findViewById(R.id.widget_clock_row_switch)
        widgetDateRowSwitch = findViewById(R.id.widget_date_row_switch)
        widgetForecastRowSwitch = findViewById(R.id.widget_forecast_row_switch)
        widgetDetailSwitch = findViewById(R.id.widget_detail_switch)
        widgetWindUnitGroup = findViewById(R.id.widget_wind_unit_group)
        widgetPressureUnitGroup = findViewById(R.id.widget_pressure_unit_group)
        widgetTextSizeGroup = findViewById(R.id.widget_text_size_group)
        widgetForecastDaysSpinner = findViewById(R.id.widget_forecast_days_spinner)
        widgetDateFormatSpinner = findViewById(R.id.widget_date_format_spinner)
        widgetTimeFormatSpinner = findViewById(R.id.widget_time_format_spinner)
        widgetClockTapTargetSpinner = findViewById(R.id.widget_clock_tap_target_spinner)
        widgetDateTapTargetSpinner = findViewById(R.id.widget_date_tap_target_spinner)
        val slotIds = intArrayOf(
            R.id.widget_slot_1,
            R.id.widget_slot_2,
            R.id.widget_slot_3,
            R.id.widget_slot_4,
            R.id.widget_slot_5,
        )
        val slotLabelIds = intArrayOf(
            R.id.widget_slot_label_1,
            R.id.widget_slot_label_2,
            R.id.widget_slot_label_3,
            R.id.widget_slot_label_4,
            R.id.widget_slot_label_5,
        )
        widgetSlotSpinners = slotIds.map { findViewById(it) }
        slotLabelIds.forEachIndexed { index, id ->
            findViewById<TextView>(id).text =
                getString(R.string.config_widget_slot, index + 1)
        }
        renderWidgetSettings()
        widgetTextColorPreset = findViewById(R.id.widget_text_color_preset)
        widgetTextColorHex = findViewById(R.id.widget_text_color_hex)
        widgetTextColorStatus = findViewById(R.id.widget_text_color_status)
        widgetIconColorGroup = findViewById(R.id.widget_icon_color_group)
        widgetOutlineGroup = findViewById(R.id.widget_outline_group)
        iconPackGroup = findViewById(R.id.icon_pack_group)
        iconPackStatus = findViewById(R.id.icon_pack_status)
        iconPackErrors = findViewById(R.id.icon_pack_errors)
        chooseIconPackButton = findViewById(R.id.choose_icon_pack_button)
        setupWidgetStyleSettings()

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

        nameInput.setText(settings.manualName)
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
        }

        unitGroup.setOnCheckedChangeListener { _, checkedId ->
            settings.temperatureUnit = if (checkedId == R.id.unit_fahrenheit) {
                TemperatureUnit.FAHRENHEIT
            } else {
                TemperatureUnit.CELSIUS
            }
        }

        opacitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                settings.opacityPercent = progress
                opacityValue.text = getString(R.string.config_opacity_value, progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        searchButton.setOnClickListener {
            searchPlaces()
        }

        findViewById<Button>(R.id.save_coordinates_button).setOnClickListener {
            saveAdvancedPlace()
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

        chooseIconPackButton.setOnClickListener {
            chooseIconPackFolder()
        }

        widgetDetailSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetDetailEnabled != checked) {
                settings.widgetDetailEnabled = checked
            }
        }
        widgetClockRowSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetClockRowEnabled != checked) {
                settings.widgetClockRowEnabled = checked
            }
        }
        widgetDateRowSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetDateRowEnabled != checked) {
                settings.widgetDateRowEnabled = checked
            }
        }
        widgetForecastRowSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetForecastRowEnabled != checked) {
                settings.widgetForecastRowEnabled = checked
            }
        }
        widgetWindUnitGroup.setOnCheckedChangeListener { _, checkedId ->
            val unit = if (checkedId == R.id.widget_wind_beaufort) {
                WindUnit.BEAUFORT
            } else {
                WindUnit.KMH
            }
            if (settings.widgetWindUnit != unit) {
                settings.widgetWindUnit = unit
            }
        }
        widgetPressureUnitGroup.setOnCheckedChangeListener { _, checkedId ->
            val unit = when (checkedId) {
                R.id.widget_pressure_inhg -> PressureUnit.INHG
                R.id.widget_pressure_mmhg -> PressureUnit.MMHG
                else -> PressureUnit.HPA
            }
            if (settings.widgetPressureUnit != unit) {
                settings.widgetPressureUnit = unit
            }
        }
        widgetTextSizeGroup.setOnCheckedChangeListener { _, checkedId ->
            val size = when (checkedId) {
                R.id.widget_text_size_compact -> WidgetTextSize.COMPACT
                R.id.widget_text_size_large -> WidgetTextSize.LARGE
                else -> WidgetTextSize.STANDARD
            }
            if (settings.widgetTextSize != size) {
                settings.widgetTextSize = size
            }
        }
        findViewById<Button>(R.id.reset_widget_display_button).setOnClickListener {
            confirmResetWidgetDisplaySettings()
        }

        RefreshScheduler.schedulePeriodic(this)
        renderFonts()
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

    private fun colorPresetLabel(preset: WidgetTextColorPreset): String = getString(
        when (preset) {
            WidgetTextColorPreset.WHITE -> R.string.config_widget_text_color_white
            WidgetTextColorPreset.BLACK -> R.string.config_widget_text_color_black
            WidgetTextColorPreset.AMBER -> R.string.config_widget_text_color_amber
            WidgetTextColorPreset.GREEN -> R.string.config_widget_text_color_green
            WidgetTextColorPreset.CYAN -> R.string.config_widget_text_color_cyan
            WidgetTextColorPreset.PINK -> R.string.config_widget_text_color_pink
        },
    )

    private fun setupWidgetStyleSettings() {
        val presets = WidgetTextColorPreset.entries
        val labels = presets.map(::colorPresetLabel) +
            getString(R.string.config_widget_text_color_custom)
        widgetTextColorPreset.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labels,
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        widgetTextColorPreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                if (updatingColorUi) return
                val preset = presets.getOrNull(position) ?: return
                if (settings.widgetTextColor != preset.argb) {
                    settings.widgetTextColor = preset.argb
                }
                renderTextColorUi(updateHexField = true)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        findViewById<Button>(R.id.widget_text_color_apply).setOnClickListener {
            val parsed = WidgetColor.parseHex(widgetTextColorHex.text.toString())
            if (parsed == null) {
                widgetTextColorStatus.text = getString(R.string.config_widget_text_color_invalid)
                return@setOnClickListener
            }
            if (settings.widgetTextColor != parsed) {
                settings.widgetTextColor = parsed
            }
            renderTextColorUi(updateHexField = true)
        }
        renderTextColorUi(updateHexField = true)

        widgetIconColorGroup.check(
            when (settings.widgetIconColorMode) {
                IconColorMode.ORIGINAL -> R.id.widget_icon_color_original
                IconColorMode.TEXT -> R.id.widget_icon_color_text
            },
        )
        widgetIconColorGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == R.id.widget_icon_color_text) {
                IconColorMode.TEXT
            } else {
                IconColorMode.ORIGINAL
            }
            if (settings.widgetIconColorMode != mode) {
                settings.widgetIconColorMode = mode
            }
        }

        widgetOutlineGroup.check(
            when (settings.widgetOutlineMode) {
                OutlineMode.OFF -> R.id.widget_outline_off
                OutlineMode.SHADOW -> R.id.widget_outline_shadow
                OutlineMode.OUTLINE -> R.id.widget_outline_outline
            },
        )
        widgetOutlineGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.widget_outline_off -> OutlineMode.OFF
                R.id.widget_outline_outline -> OutlineMode.OUTLINE
                else -> OutlineMode.SHADOW
            }
            if (settings.widgetOutlineMode != mode) {
                settings.widgetOutlineMode = mode
            }
        }
    }

    private fun renderTextColorUi(updateHexField: Boolean) {
        val color = settings.widgetTextColor
        val presets = WidgetTextColorPreset.entries
        val presetIndex = presets.indexOfFirst { it.argb == color }
        updatingColorUi = true
        widgetTextColorPreset.setSelection(if (presetIndex >= 0) presetIndex else presets.size)
        if (updateHexField) {
            widgetTextColorHex.setText(WidgetColor.toHex(color))
        }
        widgetTextColorStatus.text = getString(
            R.string.config_widget_text_color_current,
            WidgetColor.toHex(color),
        )
        updatingColorUi = false
    }

    private fun onIconPackSelected(tag: String) {
        if (tag == "custom") {
            iconPackStore.selectInstalled()
        } else {
            iconPackStore.selectBuiltin(tag)
        }
        renderIconPackStatus()
    }

    private fun renderIconPackStatus() {
        val metadata = iconPackStore.activeMetadata()
        val custom = iconPackStore.isCustomActive()
        iconPackStatus.text = when {
            metadata == null -> getString(R.string.config_icon_pack_unknown)
            custom -> getString(
                R.string.config_icon_pack_active_custom,
                metadata.name,
                metadata.author,
                metadata.license,
            )
            else -> getString(
                R.string.config_icon_pack_active_default,
                metadata.name,
                metadata.author,
                metadata.license,
            )
        }
    }

    private fun renderIconPack() {
        val selection = iconPackStore.activeSelection()
        iconPackGroup.removeAllViews()
        fun addOption(tag: String, label: String, checked: Boolean, enabled: Boolean = true) {
            val radio = RadioButton(this).apply {
                id = View.generateViewId()
                this.tag = tag
                text = label
                setTextColor(getColor(R.color.app_text))
                isChecked = checked
                isEnabled = enabled
            }
            if (enabled) {
                radio.setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) onIconPackSelected(tag)
                }
            }
            iconPackGroup.addView(radio)
        }
        BuiltinIconPacks.ALL.forEach { builtin ->
            val name = iconPackStore.builtinMetadata(builtin.id)?.name ?: builtin.id
            addOption(
                builtin.id,
                getString(R.string.config_icon_pack_builtin_entry, name),
                selection == builtin.id,
            )
        }
        if (iconPackStore.hasInstalledPack()) {
            val name = iconPackStore.installedMetadata()?.name ?: "Installed"
            addOption(
                "custom",
                getString(R.string.config_icon_pack_installed_entry, name),
                selection == "custom",
            )
        } else {
            addOption(
                "none",
                getString(R.string.config_icon_pack_none_installed),
                checked = false,
                enabled = false,
            )
        }
        renderIconPackStatus()
        chooseIconPackButton.isEnabled = true
    }

    private fun searchPlaces() {
        val query = searchInput.text.toString().trim()
        if (query.isEmpty()) {
            searchStatus.text = getString(R.string.config_place_search_empty)
            return
        }
        searchButton.isEnabled = false
        searchStatus.text = getString(R.string.config_place_searching)
        searchResults.removeAllViews()
        executor.execute {
            val outcome = runCatching { geocoding.search(query) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                searchButton.isEnabled = true
                outcome.onSuccess { results ->
                    if (results.isEmpty()) {
                        searchStatus.text = getString(R.string.config_place_search_no_results)
                    } else {
                        searchStatus.text = getString(R.string.config_place_search_results, results.size)
                        renderSearchResults(results)
                    }
                }.onFailure { error ->
                    searchStatus.text = getString(
                        R.string.config_place_search_failed,
                        error.message ?: error.javaClass.simpleName,
                    )
                }
            }
        }
    }

    private fun renderSearchResults(results: List<GeocodingResult>) {
        searchResults.removeAllViews()
        results.forEach { result ->
            val button = Button(this).apply {
                text = result.label()
                isAllCaps = false
                setTextColor(getColor(R.color.app_background))
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    getColor(R.color.app_accent),
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setOnClickListener {
                    selectGeocodingResult(result)
                }
            }
            searchResults.addView(button)
        }
    }

    private fun selectGeocodingResult(result: GeocodingResult) {
        settings.manualName = result.name
        settings.manualAdminArea = result.adminArea
        settings.manualCountry = result.country
        settings.manualLat = result.lat
        settings.manualLon = result.lon
        nameInput.setText(result.name)
        latInput.setText(String.format(Locale.US, "%.4f", result.lat))
        lonInput.setText(String.format(Locale.US, "%.4f", result.lon))
        searchResults.removeAllViews()
        searchStatus.text = getString(R.string.config_place_selected, result.label())
        RefreshScheduler.onSettingsChanged(this)
        render()
        Toast.makeText(this, R.string.config_place_saved, Toast.LENGTH_SHORT).show()
    }

    private fun saveAdvancedPlace() {
        val lat = latInput.text.toString().trim().toDoubleOrNull()
        val lon = lonInput.text.toString().trim().toDoubleOrNull()
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            Toast.makeText(this, R.string.config_coordinates_invalid, Toast.LENGTH_LONG).show()
            return
        }
        val name = nameInput.text.toString().trim()
        settings.manualName = name
        settings.manualAdminArea = null
        settings.manualCountry = null
        settings.manualLat = lat
        settings.manualLon = lon
        RefreshScheduler.onSettingsChanged(this)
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
                org.upbox.weatherwidget.data.WeatherDataProvider.notifyChanged(this)
                BitweatherWidgetProvider.updateAllWidgets(this)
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

    private fun chooseIconPackFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
        }
        startActivityForResult(intent, REQUEST_ICON_PACK_TREE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_ICON_PACK_TREE) return
        if (resultCode != RESULT_OK) return
        val treeUri = data?.data ?: return
        setIconPackBusy(true)
        iconPackErrors.text = ""
        iconPackStatus.text = getString(R.string.config_icon_pack_checking)
        executor.execute {
            val result = iconPackStore.installFromTree(treeUri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setIconPackBusy(false)
                when (result) {
                    is IconPackInstallResult.Success -> {
                        iconPackErrors.text = ""
                        render()
                        Toast.makeText(
                            this,
                            getString(R.string.config_icon_pack_installed, result.metadata.name),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    is IconPackInstallResult.Failure -> {
                        render()
                        iconPackErrors.text = buildString {
                            appendLine(getString(R.string.config_icon_pack_failed))
                            result.issues.forEach { issue ->
                                append("• ")
                                append(issue.path)
                                append(": ")
                                append(issue.message)
                                append(" Fix: ")
                                append(issue.fix)
                                append('\n')
                            }
                        }.trimEnd()
                        Toast.makeText(
                            this,
                            R.string.config_icon_pack_failed,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
        }
    }

    private fun setIconPackBusy(busy: Boolean) {
        chooseIconPackButton.isEnabled = !busy
        for (index in 0 until iconPackGroup.childCount) {
            val radio = iconPackGroup.getChildAt(index) as? RadioButton ?: continue
            if (radio.tag != "none") radio.isEnabled = !busy
        }
    }

    private fun renderWidgetSettings() {
        val metricEntries = DetailMetric.entries
        val metricLabels = metricEntries.map { metricLabel(it) }
        widgetClockRowSwitch.isChecked = settings.widgetClockRowEnabled
        widgetDateRowSwitch.isChecked = settings.widgetDateRowEnabled
        widgetDetailSwitch.isChecked = settings.widgetDetailEnabled
        widgetForecastRowSwitch.isChecked = settings.widgetForecastRowEnabled
        widgetSlotSpinners.forEachIndexed { index, spinner ->
            spinner.onItemSelectedListener = null
            val adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_item,
                metricLabels,
            ).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            spinner.adapter = adapter
            spinner.setSelection(metricEntries.indexOf(settings.widgetSlot(index)).coerceAtLeast(0))
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    val metric = metricEntries.getOrNull(position) ?: return
                    if (settings.widgetSlot(index) != metric) {
                        settings.setWidgetSlot(index, metric)
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }

        val daysOptions = listOf(
            WidgetForecastLength.MIN,
            WidgetForecastLength.MIN + 1,
            WidgetForecastLength.MAX,
        )
        widgetForecastDaysSpinner.onItemSelectedListener = null
        widgetForecastDaysSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            daysOptions.map(::forecastDaysLabel),
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        widgetForecastDaysSpinner.setSelection(
            daysOptions.indexOf(settings.widgetForecastDays).coerceAtLeast(0),
        )
        widgetForecastDaysSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                val days = daysOptions.getOrNull(position) ?: return
                if (settings.widgetForecastDays != days) {
                    settings.widgetForecastDays = days
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val dateFormats = WidgetDateFormat.entries
        widgetDateFormatSpinner.onItemSelectedListener = null
        widgetDateFormatSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            dateFormats.map(::dateFormatLabel),
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        widgetDateFormatSpinner.setSelection(dateFormats.indexOf(settings.widgetDateFormat))
        widgetDateFormatSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                val format = dateFormats.getOrNull(position) ?: return
                if (settings.widgetDateFormat != format) {
                    settings.widgetDateFormat = format
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val timeFormats = WidgetTimeFormat.entries
        widgetTimeFormatSpinner.onItemSelectedListener = null
        widgetTimeFormatSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            timeFormats.map(::timeFormatLabel),
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        widgetTimeFormatSpinner.setSelection(timeFormats.indexOf(settings.widgetTimeFormat))
        widgetTimeFormatSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                val format = timeFormats.getOrNull(position) ?: return
                if (settings.widgetTimeFormat != format) {
                    settings.widgetTimeFormat = format
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        widgetWindUnitGroup.check(
            when (settings.widgetWindUnit) {
                WindUnit.KMH -> R.id.widget_wind_kmh
                WindUnit.BEAUFORT -> R.id.widget_wind_beaufort
            },
        )
        widgetPressureUnitGroup.check(
            when (settings.widgetPressureUnit) {
                PressureUnit.HPA -> R.id.widget_pressure_hpa
                PressureUnit.INHG -> R.id.widget_pressure_inhg
                PressureUnit.MMHG -> R.id.widget_pressure_mmhg
            },
        )
        widgetTextSizeGroup.check(
            when (settings.widgetTextSize) {
                WidgetTextSize.COMPACT -> R.id.widget_text_size_compact
                WidgetTextSize.STANDARD -> R.id.widget_text_size_standard
                WidgetTextSize.LARGE -> R.id.widget_text_size_large
            },
        )
        renderTapTargetSpinners()
    }

    private fun forecastDaysLabel(days: Int): String = getString(
        when (days) {
            WidgetForecastLength.MIN -> R.string.config_widget_forecast_days_3
            WidgetForecastLength.MIN + 1 -> R.string.config_widget_forecast_days_4
            else -> R.string.config_widget_forecast_days_5
        },
    )

    private fun dateFormatLabel(format: WidgetDateFormat): String = getString(
        when (format) {
            WidgetDateFormat.WEEKDAY_DAY_MONTH -> R.string.config_widget_date_format_weekday
            WidgetDateFormat.DAY_MONTH -> R.string.config_widget_date_format_day_month
            WidgetDateFormat.NUMERIC -> R.string.config_widget_date_format_numeric
        },
    )

    private fun timeFormatLabel(format: WidgetTimeFormat): String = getString(
        when (format) {
            WidgetTimeFormat.SYSTEM -> R.string.config_widget_time_format_system
            WidgetTimeFormat.HOUR_12 -> R.string.config_widget_time_format_12h
            WidgetTimeFormat.HOUR_24 -> R.string.config_widget_time_format_24h
        },
    )

    private fun renderTapTargetSpinners() {
        val apps = TapTargetApps.launchableApps(this)
        setupTapTargetSpinner(
            spinner = widgetClockTapTargetSpinner,
            apps = apps,
            selectedComponent = settings.widgetClockTapTarget,
        ) { component ->
            if (settings.widgetClockTapTarget != component) {
                settings.widgetClockTapTarget = component
            }
        }
        setupTapTargetSpinner(
            spinner = widgetDateTapTargetSpinner,
            apps = apps,
            selectedComponent = settings.widgetDateTapTarget,
        ) { component ->
            if (settings.widgetDateTapTarget != component) {
                settings.widgetDateTapTarget = component
            }
        }
    }

    private fun setupTapTargetSpinner(
        spinner: Spinner,
        apps: List<LaunchableApp>,
        selectedComponent: String?,
        onSelected: (String?) -> Unit,
    ) {
        val labels = listOf(getString(R.string.config_widget_tap_target_system)) +
            apps.map { it.label }
        val found = apps.indexOfFirst { it.flattened == selectedComponent }
        val selectedIndex = if (found >= 0) found + 1 else 0
        spinner.onItemSelectedListener = null
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labels,
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.setSelection(selectedIndex)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                onSelected(apps.getOrNull(position - 1)?.flattened)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun confirmResetWidgetDisplaySettings() {
        AlertDialog.Builder(this)
            .setTitle(R.string.config_widget_reset_title)
            .setMessage(R.string.config_widget_reset_message)
            .setPositiveButton(R.string.config_widget_reset_confirm) { _, _ ->
                resetWidgetDisplaySettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun resetWidgetDisplaySettings() {
        settings.resetWidgetDisplaySettings()
        renderWidgetSettings()
        widgetIconColorGroup.check(
            when (settings.widgetIconColorMode) {
                IconColorMode.ORIGINAL -> R.id.widget_icon_color_original
                IconColorMode.TEXT -> R.id.widget_icon_color_text
            },
        )
        widgetOutlineGroup.check(
            when (settings.widgetOutlineMode) {
                OutlineMode.OFF -> R.id.widget_outline_off
                OutlineMode.SHADOW -> R.id.widget_outline_shadow
                OutlineMode.OUTLINE -> R.id.widget_outline_outline
            },
        )
        renderTextColorUi(updateHexField = true)
        Toast.makeText(this, R.string.config_widget_reset_done, Toast.LENGTH_SHORT).show()
    }

    private fun metricLabel(metric: DetailMetric): String = getString(
        when (metric) {
            DetailMetric.FEELS_LIKE -> R.string.config_widget_metric_feels
            DetailMetric.HUMIDITY -> R.string.config_widget_metric_humidity
            DetailMetric.WIND -> R.string.config_widget_metric_wind
            DetailMetric.PRECIPITATION -> R.string.config_widget_metric_precip
            DetailMetric.PRESSURE -> R.string.config_widget_metric_pressure
            DetailMetric.UV -> R.string.config_widget_metric_uv
            DetailMetric.NONE -> R.string.config_widget_metric_none
        },
    )

    private fun renderFonts() {
        val catalog = FontCatalog.load(this)
        val active = catalog.resolve(settings.fontId)
        fontGroup.removeAllViews()
        catalog.fonts.forEach { font ->
            val radio = RadioButton(this).apply {
                id = View.generateViewId()
                tag = font.id
                text = font.name
                setTextColor(getColor(R.color.app_text))
                isChecked = font.id == active.id
            }
            radio.setOnCheckedChangeListener { _, checked ->
                if (checked && settings.fontId != font.id) {
                    settings.fontId = font.id
                }
            }
            fontGroup.addView(radio)
        }
    }

    private fun render() {
        val snapshot = repository.cachedSnapshot()
        val now = System.currentTimeMillis()

        currentPlaceView.text = currentPlaceText()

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

        currentDetailsView.text = if (snapshot == null) {
            getString(R.string.config_no_cached_data)
        } else {
            formatCurrentDetails(snapshot)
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

        renderIconPack()

        val allInstalledGranted = statuses.any { it.installed && it.permissionGranted }
        grantButton.isEnabled = statuses.any { it.installed && !it.permissionGranted }
        grantButton.text = if (allInstalledGranted) {
            getString(R.string.config_breezy_granted_short)
        } else {
            getString(R.string.config_grant_breezy)
        }
    }

    private fun formatCurrentDetails(snapshot: org.upbox.weatherwidget.data.WeatherSnapshot): String {
        val current = snapshot.current
        val precip = snapshot.precip
        val precipText = if (precip == null) {
            "omitted"
        } else {
            "probMax=${precip.probMax ?: "omitted"} " +
                "startsAt=${precip.startsAt ?: "null"} " +
                "endsAt=${precip.endsAt ?: "null"} " +
                "ongoing=${precip.ongoing}"
        }
        return "feelsLike=${current.feelsLikeC ?: "omitted"} " +
            "humidity=${current.humidity ?: "omitted"} " +
            "windSpeed=${current.windSpeedKmh ?: "omitted"} " +
            "windDir=${current.windDirDeg ?: "omitted"} " +
            "pressure=${current.pressureHpa ?: "omitted"} " +
            "uv=${current.uv ?: "omitted"}\n" +
            "precip: $precipText"
    }

    private fun currentPlaceText(): String {
        val displayName = PlaceDisplay.displayName(
            settings.manualName,
            settings.manualLat,
            settings.manualLon,
        )
        val details = listOfNotNull(
            settings.manualAdminArea?.takeIf { it.isNotBlank() },
            settings.manualCountry?.takeIf { it.isNotBlank() },
        ).joinToString(", ")
        return if (details.isEmpty()) {
            displayName
        } else {
            "$displayName — $details"
        }
    }

    companion object {
        private const val REQUEST_BREEZY_PERMISSION = 4201
        private const val REQUEST_ICON_PACK_TREE = 4202
    }
}
