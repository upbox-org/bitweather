// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.database.ContentObserver
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.upbox.weatherwidget.data.BreezyAccess
import org.upbox.weatherwidget.data.BuiltinIconPacks
import org.upbox.weatherwidget.data.ErrorPrivacy
import org.upbox.weatherwidget.data.Condition
import org.upbox.weatherwidget.data.DetailMetric
import org.upbox.weatherwidget.data.FontCatalog
import org.upbox.weatherwidget.data.GeocodingClient
import org.upbox.weatherwidget.data.GeocodingResult
import org.upbox.weatherwidget.data.IconColorMode
import org.upbox.weatherwidget.data.IconPackFormat
import org.upbox.weatherwidget.data.IconPackInstallResult
import org.upbox.weatherwidget.data.IconPackIssue
import org.upbox.weatherwidget.data.IconPackStore
import org.upbox.weatherwidget.data.OutlineMode
import org.upbox.weatherwidget.data.PlaceDisplay
import org.upbox.weatherwidget.data.manualPlace
import org.upbox.weatherwidget.data.placeForOpenMeteo
import org.upbox.weatherwidget.data.PressureUnit
import org.upbox.weatherwidget.data.RefreshResult
import org.upbox.weatherwidget.data.RefreshScheduler
import org.upbox.weatherwidget.data.SharedPrefsWeatherSettings
import org.upbox.weatherwidget.data.SourceMode
import org.upbox.weatherwidget.data.Staleness
import org.upbox.weatherwidget.data.TemperatureUnit
import org.upbox.weatherwidget.data.WeatherDataContract
import org.upbox.weatherwidget.data.WeatherDataProvider
import org.upbox.weatherwidget.data.WeatherRepository
import org.upbox.weatherwidget.data.WeatherSnapshot
import org.upbox.weatherwidget.data.WeatherSource
import org.upbox.weatherwidget.data.WidgetColor
import org.upbox.weatherwidget.data.WidgetDateFormat
import org.upbox.weatherwidget.data.WidgetDatePattern
import org.upbox.weatherwidget.data.WidgetDisplaySettings
import org.upbox.weatherwidget.data.WidgetForecastLength
import org.upbox.weatherwidget.data.WidgetTextColorPreset
import org.upbox.weatherwidget.data.WidgetTextSize
import org.upbox.weatherwidget.data.WidgetTimeFormat
import org.upbox.weatherwidget.data.WindUnit
import java.text.DateFormat
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Plain-Views settings screen with a live widget preview. */
class ConfigActivity : Activity() {

    internal lateinit var repository: WeatherRepository
    private lateinit var settings: SharedPrefsWeatherSettings
    private lateinit var iconPackStore: IconPackStore
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var refresher: WeatherRefresher
    private val weatherObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            super.onChange(selfChange)
            if (isFinishing || isDestroyed) return
            render()
            previewController.render()
        }
    }
    private val geocoding = GeocodingClient()
    internal var placeSearch: (String) -> List<GeocodingResult> = { geocoding.search(it) }
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }
    internal lateinit var previewController: WidgetPreviewController

    private lateinit var configScroll: ScrollView
    private lateinit var configContent: LinearLayout
    private lateinit var modeGroup: RadioGroup
    private lateinit var unitGroup: RadioGroup
    private lateinit var currentPlaceView: TextView
    private lateinit var placeBreezyNote: TextView
    private lateinit var searchInput: EditText
    private lateinit var searchButton: Button
    private lateinit var searchStatus: TextView
    private lateinit var searchResults: LinearLayout
    private lateinit var nameInput: EditText
    private lateinit var latInput: EditText
    private lateinit var lonInput: EditText
    private lateinit var coordinatesToggle: Button
    private lateinit var coordinatesPanel: LinearLayout
    private lateinit var breezyStateView: TextView
    private lateinit var accessStatus: TextView
    private lateinit var activeSource: TextView
    private lateinit var updatedAtView: TextView
    private lateinit var currentDetailsView: TextView
    private lateinit var lastErrorView: TextView
    private lateinit var searchErrorView: TextView
    private lateinit var rawValuesView: TextView
    private lateinit var weatherStatusView: TextView
    private lateinit var weatherErrorView: TextView
    private lateinit var refreshButton: Button
    private lateinit var grantButton: Button
    private lateinit var diagnosticsHeading: TextView
    private lateinit var diagnosticsToggle: Button
    private lateinit var diagnosticsPrivacyNote: TextView
    private lateinit var diagnosticsCopyButton: Button
    private lateinit var diagnosticsPanel: LinearLayout
    private lateinit var fontGroup: RadioGroup
    private lateinit var widgetClockRowSwitch: Switch
    private lateinit var widgetDateRowSwitch: Switch
    private lateinit var widgetForecastRowSwitch: Switch
    private lateinit var widgetDetailSwitch: Switch
    private lateinit var widgetSlotSpinners: List<Spinner>
    private lateinit var widgetSlotLabels: List<TextView>
    private lateinit var widgetForecastDaysLabel: TextView
    private lateinit var widgetDateFormatLabel: TextView
    private lateinit var widgetTimeFormatLabel: TextView
    private lateinit var widgetWindUnitGroup: RadioGroup
    private lateinit var widgetPressureUnitGroup: RadioGroup
    private lateinit var widgetTextSizeGroup: RadioGroup
    private lateinit var widgetTextSizeNote: TextView
    private lateinit var widgetForecastDaysSpinner: Spinner
    private lateinit var widgetDateFormatSpinner: Spinner
    private lateinit var widgetDateFormatCustomPanel: LinearLayout
    private lateinit var widgetDateFormatCustomInput: EditText
    private lateinit var widgetDateFormatCustomExample: TextView
    private lateinit var widgetDateFormatCustomError: TextView
    private lateinit var widgetTimeFormatSpinner: Spinner
    private lateinit var widgetClockTapTargetSpinner: Spinner
    private lateinit var widgetDateTapTargetSpinner: Spinner
    private lateinit var widgetTextColorPreset: Spinner
    private lateinit var widgetTextColorAdapter: ColorPresetAdapter
    private lateinit var widgetTextColorHex: EditText
    private lateinit var widgetTextColorCustomPanel: LinearLayout
    private lateinit var widgetTextColorStatus: TextView
    private lateinit var widgetIconColorGroup: RadioGroup
    private lateinit var widgetOutlineGroup: RadioGroup
    private lateinit var iconPackGroup: RadioGroup
    private lateinit var iconPackStatus: TextView
    private lateinit var iconPackErrors: TextView
    private lateinit var chooseIconPackButton: Button
    private var updatingColorUi = false
    private var updatingDateFormatUi = false
    private var lastSearchError: String? = null
    private var searchRunning = false
    private var pendingPlaceSearchFocus = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config)

        repository = WeatherRepository.create(this)
        refresher = WeatherRefresher(applicationContext) { repository }
        settings = SharedPrefsWeatherSettings(this)
        iconPackStore = IconPackStore(this)

        configScroll = findViewById(R.id.config_scroll)
        configContent = findViewById(R.id.config_content)
        modeGroup = findViewById(R.id.mode_group)
        unitGroup = findViewById(R.id.unit_group)
        currentPlaceView = findViewById(R.id.current_place)
        placeBreezyNote = findViewById(R.id.config_place_breezy_note)
        searchInput = findViewById(R.id.place_search_input)
        searchButton = findViewById(R.id.place_search_button)
        searchStatus = findViewById(R.id.place_search_status)
        searchResults = findViewById(R.id.place_search_results)
        nameInput = findViewById(R.id.manual_name)
        latInput = findViewById(R.id.manual_lat)
        lonInput = findViewById(R.id.manual_lon)
        coordinatesToggle = findViewById(R.id.place_coordinates_toggle)
        coordinatesPanel = findViewById(R.id.place_coordinates_panel)
        breezyStateView = findViewById(R.id.breezy_weather_state)
        accessStatus = findViewById(R.id.breezy_access_status)
        activeSource = findViewById(R.id.active_source)
        updatedAtView = findViewById(R.id.updated_at)
        currentDetailsView = findViewById(R.id.current_details)
        lastErrorView = findViewById(R.id.last_error)
        searchErrorView = findViewById(R.id.last_search_error)
        rawValuesView = findViewById(R.id.raw_values)
        weatherStatusView = findViewById(R.id.config_weather_status)
        weatherErrorView = findViewById(R.id.config_weather_error)
        refreshButton = findViewById(R.id.refresh_now_button)
        grantButton = findViewById(R.id.grant_breezy_button)
        diagnosticsHeading = findViewById(R.id.config_diagnostics_heading)
        diagnosticsToggle = findViewById(R.id.diagnostics_toggle)
        diagnosticsPrivacyNote = findViewById(R.id.diagnostics_privacy_note)
        diagnosticsCopyButton = findViewById(R.id.diagnostics_copy_button)
        diagnosticsPanel = findViewById(R.id.diagnostics_panel)
        fontGroup = findViewById(R.id.font_group)
        widgetClockRowSwitch = findViewById(R.id.widget_clock_row_switch)
        widgetDateRowSwitch = findViewById(R.id.widget_date_row_switch)
        widgetForecastRowSwitch = findViewById(R.id.widget_forecast_row_switch)
        widgetDetailSwitch = findViewById(R.id.widget_detail_switch)
        widgetWindUnitGroup = findViewById(R.id.widget_wind_unit_group)
        widgetPressureUnitGroup = findViewById(R.id.widget_pressure_unit_group)
        widgetTextSizeGroup = findViewById(R.id.widget_text_size_group)
        widgetTextSizeNote = findViewById(R.id.widget_text_size_note)
        widgetForecastDaysSpinner = findViewById(R.id.widget_forecast_days_spinner)
        widgetDateFormatSpinner = findViewById(R.id.widget_date_format_spinner)
        widgetDateFormatCustomPanel = findViewById(R.id.widget_date_format_custom_panel)
        widgetDateFormatCustomInput = findViewById(R.id.widget_date_format_custom_input)
        widgetDateFormatCustomExample = findViewById(R.id.widget_date_format_custom_example)
        widgetDateFormatCustomError = findViewById(R.id.widget_date_format_custom_error)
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
        widgetSlotLabels = slotLabelIds.map { findViewById(it) }
        widgetSlotLabels.forEachIndexed { index, label ->
            label.text = if (index == 4) {
                getString(R.string.config_widget_slot_fifth)
            } else {
                getString(R.string.config_widget_slot, index + 1)
            }
        }
        widgetForecastDaysLabel = findViewById(R.id.widget_forecast_days_label)
        widgetDateFormatLabel = findViewById(R.id.widget_date_format_label)
        widgetTimeFormatLabel = findViewById(R.id.widget_time_format_label)
        widgetTextColorPreset = findViewById(R.id.widget_text_color_preset)
        widgetTextColorHex = findViewById(R.id.widget_text_color_hex)
        widgetTextColorCustomPanel = findViewById(R.id.widget_text_color_custom_panel)
        widgetTextColorStatus = findViewById(R.id.widget_text_color_status)
        widgetIconColorGroup = findViewById(R.id.widget_icon_color_group)
        widgetOutlineGroup = findViewById(R.id.widget_outline_group)
        iconPackGroup = findViewById(R.id.icon_pack_group)
        iconPackStatus = findViewById(R.id.icon_pack_status)
        iconPackErrors = findViewById(R.id.icon_pack_errors)
        chooseIconPackButton = findViewById(R.id.choose_icon_pack_button)
        setupPreview()
        setupDateFormatCustomInput()
        renderWidgetSettings()
        setupWidgetStyleSettings()
        markHeadings()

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
            renderWeatherSection()
            renderDiagnostics()
        }

        unitGroup.setOnCheckedChangeListener { _, checkedId ->
            settings.temperatureUnit = if (checkedId == R.id.unit_fahrenheit) {
                TemperatureUnit.FAHRENHEIT
            } else {
                TemperatureUnit.CELSIUS
            }
            onSettingChanged()
        }

        searchButton.setOnClickListener {
            searchPlaces()
        }
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                searchPlaces()
                true
            } else {
                false
            }
        }
        searchInput.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_ENTER) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    searchPlaces()
                }
                true
            } else {
                false
            }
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

        coordinatesToggle.setOnClickListener {
            toggleCoordinates()
        }
        diagnosticsToggle.setOnClickListener {
            toggleDiagnostics()
        }
        diagnosticsCopyButton.setOnClickListener {
            copyDiagnostics()
        }

        widgetDetailSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetDetailEnabled != checked) {
                settings.widgetDetailEnabled = checked
                updateControlAvailability()
                onSettingChanged()
            }
        }
        widgetClockRowSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetClockRowEnabled != checked) {
                settings.widgetClockRowEnabled = checked
                updateControlAvailability()
                onSettingChanged()
            }
        }
        widgetDateRowSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetDateRowEnabled != checked) {
                settings.widgetDateRowEnabled = checked
                updateControlAvailability()
                onSettingChanged()
            }
        }
        widgetForecastRowSwitch.setOnCheckedChangeListener { _, checked ->
            if (settings.widgetForecastRowEnabled != checked) {
                settings.widgetForecastRowEnabled = checked
                updateControlAvailability()
                onSettingChanged()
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
                onSettingChanged()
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
                onSettingChanged()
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
                if (size != WidgetTextSize.LARGE) widgetTextSizeNote.visibility = View.GONE
                onSettingChanged()
            }
        }
        findViewById<Button>(R.id.reset_widget_display_button).setOnClickListener {
            confirmResetWidgetDisplaySettings()
        }

        RefreshScheduler.schedulePeriodic(this)
        renderFonts()
        render()
        if (savedInstanceState == null &&
            intent.getBooleanExtra(EXTRA_FOCUS_PLACE_SEARCH, false)
        ) {
            focusPlaceSearch()
        }
        if (savedInstanceState != null) {
            restoreCustomDateFieldState(savedInstanceState)
        }
    }

    private fun setupPreview() {
        val previewView = findViewById<WidgetPreviewView>(R.id.config_preview_image)
        val previewCaption = findViewById<TextView>(R.id.config_preview_caption)
        val previewPanel = findViewById<LinearLayout>(R.id.config_preview_panel)
        val stickyHost = findViewById<FrameLayout>(R.id.config_sticky_preview_host)
        val inlineHost = findViewById<LinearLayout>(R.id.config_inline_preview_host)
        val config = resources.configuration
        val compact = config.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            config.screenHeightDp < 480
        val maxPreviewWidth = dp(360)
        val availableWidth = (resources.displayMetrics.widthPixels - dp(48)).coerceAtLeast(1)
        val panelWidth = minOf(maxPreviewWidth, availableWidth)
        if (compact) {
            (previewPanel.parent as? ViewGroup)?.removeView(previewPanel)
            stickyHost.visibility = View.GONE
            inlineHost.addView(
                previewPanel,
                LinearLayout.LayoutParams(panelWidth, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                },
            )
            inlineHost.visibility = View.VISIBLE
        } else {
            inlineHost.visibility = View.GONE
            previewPanel.layoutParams =
                FrameLayout.LayoutParams(panelWidth, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                }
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
                    is24Hour = android.text.format.DateFormat.is24HourFormat(this),
                )
            },
            snapshotProvider = { repository.cachedSnapshot() },
        )
        previewController.onRendered = { result ->
            val placedAllMatch = placedWidgetsAllMatchStandard()
            val showNote = settings.widgetTextSize == WidgetTextSize.LARGE && when (placedAllMatch) {
                null -> result.largeMatchesStandard
                else -> placedAllMatch
            }
            widgetTextSizeNote.visibility = if (showNote) View.VISIBLE else View.GONE
        }
    }

    /**
     * Null when no widget is placed. Otherwise true only when every placed
     * widget, in all its reported sizes, draws the same steps in Large as in
     * Standard. Any widget that can grow hides the note.
     */
    private fun placedWidgetsAllMatchStandard(): Boolean? {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, BitweatherWidgetProvider::class.java))
        if (ids.isEmpty()) return null
        val display = settings.widgetDisplaySettings()
        if (display.textSize != WidgetTextSize.LARGE) return false
        val density = resources.displayMetrics.density
        val font = FontCatalog.load(this).resolve(settings.fontId)
        val snapshot = repository.cachedSnapshot()
        val locale = resources.configuration.locales[0] ?: Locale.getDefault()
        val is24Hour = android.text.format.DateFormat.is24HourFormat(this)
        val nowMillis = previewController.nowMillisProvider()
        val displaySize = WidgetUnknownSize.displaySize(this)
        val displayWidthDp = displaySize.widthPx / density
        val displayHeightDp = displaySize.heightPx / density
        var sawSize = false
        for (id in ids) {
            val options = manager.getAppWidgetOptions(id)
            val widgetOptions = WidgetOptions(
                minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
                maxWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
                minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
                maxHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
            )
            val listed = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                options.getParcelableArrayList<android.os.Parcelable>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    .orEmpty()
                    .filterIsInstance<android.util.SizeF>()
                    .map { WidgetSizeDp(it.width, it.height) }
            } else {
                emptyList()
            }
            val sizes = WidgetVariants.reported(widgetOptions, listed).ifEmpty {
                if (WidgetSizing.isUnknown(widgetOptions)) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        WidgetUnknownSize.candidates(displayWidthDp, displayHeightDp)
                    } else {
                        listOf(WidgetSizing.default(widgetOptions))
                    }
                } else {
                    listOf(
                        WidgetSizeDp(
                            WidgetSizing.widthDp(widgetOptions, landscape = false).toFloat(),
                            WidgetSizing.heightDp(widgetOptions, landscape = false).toFloat(),
                        ),
                    )
                }
            }
            for (size in sizes) {
                sawSize = true
                val pixels = WidgetSizing.pixelSize(size, density)
                if (!WidgetPreviewRenderer.largeMatchesStandard(
                        context = this,
                        snapshot = snapshot,
                        display = display,
                        font = font,
                        temperatureUnit = settings.temperatureUnit,
                        widthPx = pixels.widthPx,
                        heightPx = pixels.heightPx,
                        density = density,
                        locale = locale,
                        is24Hour = is24Hour,
                        nowMillis = nowMillis,
                    )
                ) {
                    return false
                }
            }
        }
        return sawSize
    }

    private fun markHeadings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val headingIds = intArrayOf(
            R.id.config_section_weather_heading,
            R.id.widget_settings_section_label,
            R.id.config_section_content_heading,
            R.id.config_section_units_heading,
            R.id.widget_tap_targets_label,
            R.id.config_diagnostics_heading,
        )
        headingIds.forEach { id ->
            findViewById<View>(id)?.let { view ->
                (view as? TextView)?.isAccessibilityHeading = true
            }
        }
    }

    private fun onSettingChanged() {
        previewController.render()
    }

    private fun toggleCoordinates() {
        val expanded = coordinatesPanel.visibility == View.VISIBLE
        coordinatesPanel.visibility = if (expanded) View.GONE else View.VISIBLE
        coordinatesToggle.text = getString(
            if (expanded) R.string.config_place_advanced_label
            else R.string.config_place_advanced_hide,
        )
        coordinatesToggle.contentDescription = coordinatesToggle.text
    }

    private fun toggleDiagnostics() {
        val expanded = diagnosticsPanel.visibility == View.VISIBLE
        val newVisibility = if (expanded) View.GONE else View.VISIBLE
        diagnosticsPanel.visibility = newVisibility
        diagnosticsPrivacyNote.visibility = newVisibility
        diagnosticsCopyButton.visibility = newVisibility
        diagnosticsToggle.text = getString(
            if (expanded) R.string.config_diagnostics_show
            else R.string.config_diagnostics_hide,
        )
        diagnosticsToggle.contentDescription = diagnosticsToggle.text
        if (!expanded) scrollToDiagnosticsHeading()
    }

    private fun scrollToDiagnosticsHeading() {
        configScroll.viewTreeObserver.addOnGlobalLayoutListener(
            object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    configScroll.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    val target = diagnosticsHeading.top
                    val animationsEnabled = Settings.Global.getFloat(
                        contentResolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    ) > 0f
                    if (animationsEnabled) configScroll.smoothScrollTo(0, target)
                    else configScroll.scrollTo(0, target)
                }
            },
        )
    }

    private fun copyDiagnostics() {
        renderDiagnostics()
        val previewTime = previewController.lastDurationMs?.let {
            getString(R.string.config_diagnostics_preview_time, it)
        }
        val text = DiagnosticsText.build(
            appName = getString(R.string.app_name),
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            androidVersion = Build.VERSION.RELEASE,
            previewTime = previewTime,
            entries = listOf(
                DiagnosticsText.Entry(
                    getString(R.string.config_breezy_access_label),
                    accessStatus.text.toString(),
                ),
                DiagnosticsText.Entry(
                    getString(R.string.config_active_source_label),
                    activeSource.text.toString(),
                ),
                DiagnosticsText.Entry(
                    getString(R.string.config_updated_at_label),
                    updatedAtView.text.toString(),
                ),
                DiagnosticsText.Entry(
                    getString(R.string.config_current_details_label),
                    currentDetailsView.text.toString(),
                ),
                DiagnosticsText.Entry(
                    getString(R.string.config_last_error_label),
                    lastErrorView.text.toString(),
                ),
                DiagnosticsText.Entry(
                    getString(R.string.config_last_search_error_label),
                    searchErrorView.text.toString(),
                ),
                DiagnosticsText.Entry(
                    getString(R.string.config_raw_values_label),
                    rawValuesView.text.toString(),
                ),
            ),
        )
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.config_diagnostics_copy), text),
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.config_diagnostics_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun focusPlaceSearch() {
        if (hasWindowFocus()) {
            performPlaceSearchFocus()
        } else {
            pendingPlaceSearchFocus = true
        }
    }

    private fun performPlaceSearchFocus() {
        searchInput.requestFocus()
        configScroll.scrollTo(0, searchInput.top)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && pendingPlaceSearchFocus) {
            pendingPlaceSearchFocus = false
            configScroll.post {
                if (!isFinishing && !isDestroyed) performPlaceSearchFocus()
            }
        }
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
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::widgetDateFormatCustomInput.isInitialized &&
            settings.widgetDateFormat == WidgetDateFormat.CUSTOM
        ) {
            outState.putString(STATE_DATE_TEXT, widgetDateFormatCustomInput.text?.toString())
            outState.putInt(STATE_DATE_SELECTION_START, widgetDateFormatCustomInput.selectionStart)
            outState.putInt(STATE_DATE_SELECTION_END, widgetDateFormatCustomInput.selectionEnd)
            outState.putBoolean(
                STATE_DATE_ERROR_VISIBLE,
                widgetDateFormatCustomError.visibility == View.VISIBLE,
            )
            outState.putString(STATE_DATE_ERROR_TEXT, widgetDateFormatCustomError.text?.toString())
        }
    }

    private fun restoreCustomDateFieldState(savedInstanceState: Bundle) {
        if (settings.widgetDateFormat != WidgetDateFormat.CUSTOM) return
        val savedText = savedInstanceState.getString(STATE_DATE_TEXT) ?: return
        updatingDateFormatUi = true
        widgetDateFormatCustomInput.setText(savedText)
        updatingDateFormatUi = false
        onCustomDatePatternChanged(savedText)
        if (savedInstanceState.getBoolean(STATE_DATE_ERROR_VISIBLE, false)) {
            widgetDateFormatCustomError.text =
                savedInstanceState.getString(STATE_DATE_ERROR_TEXT).orEmpty()
            widgetDateFormatCustomError.visibility = View.VISIBLE
        } else {
            widgetDateFormatCustomError.visibility = View.GONE
        }
        val length = widgetDateFormatCustomInput.text?.length ?: 0
        val start = savedInstanceState.getInt(STATE_DATE_SELECTION_START, length)
            .coerceIn(0, length)
        val end = savedInstanceState.getInt(STATE_DATE_SELECTION_END, length)
            .coerceIn(0, length)
        widgetDateFormatCustomInput.setSelection(minOf(start, end), maxOf(start, end))
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        restoreCustomDateFieldState(savedInstanceState)
    }

    override fun onDestroy() {
        previewController.shutdown()
        refresher.shutdown()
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
        widgetTextColorAdapter = ColorPresetAdapter()
        widgetTextColorPreset.adapter = widgetTextColorAdapter
        widgetTextColorPreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                if (updatingColorUi) return
                val preset = presets.getOrNull(position)
                if (preset != null) {
                    if (settings.widgetTextColor != preset.argb) {
                        settings.widgetTextColor = preset.argb
                        onSettingChanged()
                    }
                    renderTextColorUi(updateHexField = true)
                } else {
                    widgetTextColorCustomPanel.visibility = View.VISIBLE
                    widgetTextColorHex.setText(WidgetColor.toHex(settings.widgetTextColor))
                    widgetTextColorStatus.visibility = View.GONE
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        findViewById<Button>(R.id.widget_text_color_apply).setOnClickListener {
            val parsed = WidgetColor.parseHex(widgetTextColorHex.text.toString())
            if (parsed == null) {
                widgetTextColorStatus.text = getString(R.string.config_widget_text_color_invalid)
                widgetTextColorStatus.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (settings.widgetTextColor != parsed) {
                settings.widgetTextColor = parsed
                onSettingChanged()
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
                onSettingChanged()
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
                onSettingChanged()
            }
        }
    }

    private fun renderTextColorUi(updateHexField: Boolean) {
        val color = settings.widgetTextColor
        val presets = WidgetTextColorPreset.entries
        val presetIndex = presets.indexOfFirst { it.argb == color }
        val customStored = presetIndex < 0
        val selection = if (customStored) presets.size else presetIndex
        val ownLabel = if (customStored) {
            getString(R.string.config_widget_text_color_custom_value, WidgetColor.toHex(color))
        } else {
            getString(R.string.config_widget_text_color_custom)
        }
        val labels = presets.map(::colorPresetLabel) + ownLabel
        val colors = presets.map { it.argb } + color
        updatingColorUi = true
        widgetTextColorAdapter.update(labels, colors)
        widgetTextColorPreset.setSelection(selection)
        if (updateHexField) {
            widgetTextColorHex.setText(WidgetColor.toHex(color))
        }
        widgetTextColorCustomPanel.visibility =
            if (selection == presets.size) View.VISIBLE else View.GONE
        widgetTextColorStatus.visibility = View.GONE
        updatingColorUi = false
    }

    private fun onIconPackSelected(tag: String) {
        if (tag == "custom") {
            iconPackStore.selectInstalled()
        } else {
            iconPackStore.selectBuiltin(tag)
        }
        renderIconPackStatus()
        onSettingChanged()
    }

    private fun renderIconPackStatus() {
        if (!iconPackStore.hasInstalledPack()) {
            iconPackStatus.text = ""
            iconPackStatus.visibility = View.GONE
            return
        }
        val metadata = iconPackStore.installedMetadata()
        iconPackStatus.text = if (metadata == null) {
            val issues = iconPackStore.installedPackJsonIssues()
            if (issues.isEmpty()) {
                getString(R.string.config_icon_pack_unknown)
            } else {
                val heading = if (iconPackStore.isCustomActive()) {
                    R.string.config_icon_pack_installed_broken
                } else {
                    R.string.config_icon_pack_installed_broken_no_widget
                }
                formatIconPackFailure(issues, getString(heading))
            }
        } else {
            getString(
                R.string.config_icon_pack_installed_details,
                metadata.name,
                metadata.author,
                metadata.license,
            )
        }
        iconPackStatus.visibility = View.VISIBLE
    }

    private fun renderIconPack() {
        val selection = iconPackStore.activeSelection()
        iconPackGroup.removeAllViews()
        fun addOption(tag: String, label: String, checked: Boolean) {
            val radio = RadioButton(this).apply {
                id = when (tag) {
                    "default" -> R.id.icon_pack_default
                    "mono" -> R.id.icon_pack_mono
                    "dark" -> R.id.icon_pack_dark
                    "syed" -> R.id.icon_pack_syed
                    "custom" -> R.id.icon_pack_custom
                    else -> View.generateViewId()
                }
                this.tag = tag
                text = label
                setTextColor(getColor(R.color.app_text))
                isChecked = checked
                minimumHeight = dp(48)
                compoundDrawablePadding = dp(8)
                layoutParams = RadioGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            val samples = loadIconPackSamples(tag)
            if (samples.isNotEmpty()) {
                radio.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    IconPackSampleDrawable(this, samples, lightPlate = tag == "dark"),
                    null,
                )
            }
            radio.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) onIconPackSelected(tag)
            }
            iconPackGroup.addView(radio)
        }
        BuiltinIconPacks.ALL.forEach { builtin ->
            val label = when (builtin.id) {
                "default" -> getString(R.string.config_icon_pack_builtin_default)
                "mono" -> getString(R.string.config_icon_pack_builtin_mono)
                "dark" -> getString(R.string.config_icon_pack_builtin_dark)
                "syed" -> getString(R.string.config_icon_pack_builtin_syed)
                else -> builtin.id
            }
            addOption(builtin.id, label, selection == builtin.id)
        }
        if (iconPackStore.hasInstalledPack()) {
            val name = iconPackStore.installedMetadata()?.name
                ?: getString(R.string.config_icon_pack_installed_fallback)
            addOption("custom", name, selection == "custom")
        }
        renderIconPackStatus()
        chooseIconPackButton.isEnabled = true
    }

    private fun decodePackSample(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }.getOrNull()
    }

    internal fun loadIconPackSamples(selection: String): List<Bitmap> {
        val conditions = listOf(Condition.CLEAR, Condition.CLOUDY, Condition.RAIN, Condition.SNOW)
        val largeSize = iconPackStore.largeWeatherSize(selection)
        if (largeSize > 0) {
            val large = conditions.map { condition ->
                val bytes = iconPackStore.readLargeWeatherForSelection(
                    selection,
                    WeatherIcons.dailyFile(condition),
                ) ?: return@map null
                decodePackSample(bytes)?.takeIf {
                    it.width == largeSize && it.height == largeSize
                }
            }
            if (large.all { it != null }) return large.filterNotNull()
        }
        return conditions.mapNotNull { condition ->
            val bytes = iconPackStore.readFileForSelection(
                selection,
                WeatherIcons.dailyFile(condition),
            ) ?: return@mapNotNull null
            decodePackSample(bytes)
        }
    }

    private fun searchPlaces() {
        if (searchRunning) return
        val query = searchInput.text.toString().trim()
        if (query.isEmpty()) {
            showSearchStatus(getString(R.string.config_place_search_empty))
            return
        }
        searchRunning = true
        hideSearchKeyboard()
        searchButton.isEnabled = false
        showSearchStatus(getString(R.string.config_place_searching))
        searchResults.removeAllViews()
        searchResults.visibility = View.GONE
        executor.execute {
            val outcome = runCatching { placeSearch(query) }
            runOnUiThread {
                searchRunning = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                searchButton.isEnabled = true
                outcome.onSuccess { results ->
                    lastSearchError = null
                    searchErrorView.text = getString(R.string.config_none)
                    if (results.isEmpty()) {
                        searchResults.visibility = View.GONE
                        showSearchStatus(getString(R.string.config_place_search_no_results))
                    } else {
                        showSearchStatus(
                            getString(R.string.config_place_search_results, results.size),
                        )
                        renderSearchResults(results)
                    }
                }.onFailure { error ->
                    searchResults.visibility = View.GONE
                    val technical = error.message?.takeIf { it.isNotBlank() }
                        ?: error.javaClass.simpleName
                    lastSearchError = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress("OPEN_METEO: $technical")
                    searchErrorView.text = lastSearchError ?: getString(R.string.config_none)
                    showSearchStatus(WeatherStatus.searchFailureSentence(this, error))
                }
            }
        }
    }

    private fun hideSearchKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
    }

    private fun showSearchStatus(text: String) {
        searchStatus.text = text
        searchStatus.visibility = View.VISIBLE
    }

    private fun renderSearchResults(results: List<GeocodingResult>) {
        searchResults.removeAllViews()
        results.forEach { result ->
            val button = Button(this).apply {
                text = result.label()
                isAllCaps = false
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(getColor(R.color.app_accent))
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    getColor(R.color.app_surface),
                )
                minimumHeight = dp(48)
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
        searchResults.visibility = if (searchResults.childCount > 0) View.VISIBLE else View.GONE
    }

    internal fun selectGeocodingResult(result: GeocodingResult) {
        settings.manualName = result.name
        settings.manualAdminArea = result.adminArea
        settings.manualCountry = result.country
        settings.manualLat = result.lat
        settings.manualLon = result.lon
        settings.manualPlaceChosen = true
        settings.lastBreezyPlace = null
        nameInput.setText(result.name)
        latInput.setText(String.format(Locale.US, "%.4f", result.lat))
        lonInput.setText(String.format(Locale.US, "%.4f", result.lon))
        searchResults.removeAllViews()
        searchResults.visibility = View.GONE
        showSearchStatus(getString(R.string.config_place_selected, result.label()))
        onPlaceChanged()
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
        settings.manualPlaceChosen = true
        settings.lastBreezyPlace = null
        onPlaceChanged()
        Toast.makeText(this, R.string.config_coordinates_saved, Toast.LENGTH_SHORT).show()
    }

    private fun onPlaceChanged() {
        RefreshScheduler.schedulePeriodic(this)
        RefreshScheduler.cancelImmediate(this)
        val retryId = RefreshScheduler.enqueueAfterPlaceChange(this, PLACE_RETRY_DELAY_MILLIS)
        render()
        refreshNow(requeueOnFailure = true, placeRetryId = retryId)
    }

    private fun refreshNow(
        requeueOnFailure: Boolean = false,
        placeRetryId: UUID? = null,
    ) {
        refreshButton.isEnabled = false
        weatherStatusView.text = getString(R.string.config_refreshing)
        refresher.refresh { result ->
            if (requeueOnFailure) {
                when (result) {
                    is RefreshResult.Success -> placeRetryId?.let {
                        RefreshScheduler.cancelPlaceRetry(applicationContext, it)
                    }
                    is RefreshResult.Failure ->
                        RefreshScheduler.enqueueAfterPlaceChange(applicationContext, 0L)
                }
            }
            if (isFinishing || isDestroyed) return@refresh
            refreshButton.isEnabled = true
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
                        BreezyAccess.status(this).any { it.installed && it.permissionGranted },
                    ),
                ) ?: getString(R.string.config_refresh_failed)
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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
            if (grantResults.isNotEmpty() &&
                grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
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
        iconPackErrors.visibility = View.GONE
        iconPackStatus.visibility = View.VISIBLE
        iconPackStatus.text = getString(R.string.config_icon_pack_checking)
        executor.execute {
            val result = iconPackStore.installFromTree(treeUri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setIconPackBusy(false)
                when (result) {
                    is IconPackInstallResult.Success -> {
                        iconPackErrors.text = ""
                        iconPackErrors.visibility = View.GONE
                        render()
                        previewController.render()
                        Toast.makeText(
                            this,
                            getString(R.string.config_icon_pack_installed, result.metadata.name),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    is IconPackInstallResult.Failure -> {
                        render()
                        iconPackErrors.text = formatIconPackFailure(result.issues)
                        iconPackErrors.visibility = View.VISIBLE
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

    private fun formatIconPackFailure(
        issues: List<IconPackIssue>,
        firstLine: String = getString(R.string.config_icon_pack_failed),
    ): String = buildString {
        appendLine(firstLine)
        if (issues.size == 1 && issues.single().rule == "wrong-folder") {
            append(getString(R.string.config_icon_pack_wrong_folder))
            return@buildString
        }
        appendLine(getString(R.string.config_icon_pack_details_english))
        issues.take(MAX_ICON_PACK_PROBLEMS).forEach { issue ->
            append("• ")
            append(IconPackFormat.shortenForMessage(issue.path))
            append(": ")
            append(issue.message)
            if (issue.fix.isNotBlank()) {
                append(" Fix: ")
                append(issue.fix)
            }
            append('\n')
        }
        if (issues.size > MAX_ICON_PACK_PROBLEMS) {
            appendLine(
                getString(
                    R.string.config_icon_pack_more,
                    issues.size - MAX_ICON_PACK_PROBLEMS,
                ),
            )
        }
    }.trimEnd()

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
            val adapter = wrappingSpinnerAdapter(metricLabels)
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
                        onSettingChanged()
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
        widgetForecastDaysSpinner.adapter = wrappingSpinnerAdapter(
            daysOptions.map(::forecastDaysLabel),
        )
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
                    onSettingChanged()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val dateFormats = WidgetDateFormat.entries
        widgetDateFormatSpinner.onItemSelectedListener = null
        widgetDateFormatSpinner.adapter = wrappingSpinnerAdapter(
            dateFormats.map(::dateFormatLabel),
        )
        widgetDateFormatSpinner.setSelection(
            dateFormats.indexOf(settings.widgetDateFormat).coerceAtLeast(0),
        )
        widgetDateFormatSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                val format = dateFormats.getOrNull(position) ?: return
                if (settings.widgetDateFormat == format) return
                settings.widgetDateFormat = format
                onSettingChanged()
                renderDateCustomUi(updateInput = format == WidgetDateFormat.CUSTOM)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        renderDateCustomUi(updateInput = true)

        val timeFormats = WidgetTimeFormat.entries
        widgetTimeFormatSpinner.onItemSelectedListener = null
        widgetTimeFormatSpinner.adapter = wrappingSpinnerAdapter(
            timeFormats.map(::timeFormatLabel),
        )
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
                    onSettingChanged()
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
        updateControlAvailability()
    }

    private fun wrappingSpinnerAdapter(labels: List<String>): ArrayAdapter<String> =
        ArrayAdapter(this, R.layout.spinner_item, labels).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }

    private fun updateControlAvailability() {
        val detailOn = settings.widgetDetailEnabled
        widgetSlotSpinners.forEachIndexed { index, spinner ->
            setControlEnabled(detailOn, spinner, widgetSlotLabels[index])
        }
        setControlEnabled(
            settings.widgetForecastRowEnabled,
            widgetForecastDaysSpinner,
            widgetForecastDaysLabel,
        )
        val dateOn = settings.widgetDateRowEnabled
        setControlEnabled(
            dateOn,
            widgetDateFormatSpinner,
            widgetDateFormatLabel,
        )
        setControlEnabled(
            dateOn,
            widgetDateFormatCustomInput,
        )
        widgetDateFormatCustomPanel.alpha = if (dateOn) 1f else 0.45f
        widgetDateFormatCustomPanel.isEnabled = dateOn
        setControlEnabled(
            settings.widgetClockRowEnabled,
            widgetTimeFormatSpinner,
            widgetTimeFormatLabel,
        )
    }

    private fun uiLocale(): Locale =
        resources.configuration.locales[0] ?: Locale.getDefault()

    private fun dateSampleMillis(): Long = ZonedDateTime.of(
        2026,
        12,
        21,
        12,
        0,
        0,
        0,
        ZoneId.systemDefault(),
    ).toInstant().toEpochMilli()

    private fun normalizeDateFieldInput(text: String): String {
        if (text.none { it == '\r' || it == '\n' || it == '\t' }) return text
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when (char) {
                '\r' -> {
                    out.append(' ')
                    if (index + 1 < text.length && text[index + 1] == '\n') index++
                }
                '\n', '\t' -> out.append(' ')
                else -> out.append(char)
            }
            index++
        }
        return out.toString()
    }

    private fun setupDateFormatCustomInput() {
        widgetDateFormatCustomInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) = Unit

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int,
                ) = Unit

                override fun afterTextChanged(s: Editable?) {
                    if (updatingDateFormatUi || s == null) return
                    val raw = s.toString()
                    val normalized = normalizeDateFieldInput(raw)
                    if (normalized != raw) {
                        val rawLength = raw.length
                        val start = widgetDateFormatCustomInput.selectionStart
                            .coerceIn(0, rawLength)
                        val end = widgetDateFormatCustomInput.selectionEnd
                            .coerceIn(0, rawLength)
                        val newStart = normalizeDateFieldInput(raw.substring(0, start)).length
                            .coerceAtMost(normalized.length)
                        val newEnd = normalizeDateFieldInput(raw.substring(0, end)).length
                            .coerceAtMost(normalized.length)
                        updatingDateFormatUi = true
                        s.replace(0, s.length, normalized)
                        widgetDateFormatCustomInput.setSelection(
                            minOf(newStart, newEnd),
                            maxOf(newStart, newEnd),
                        )
                        updatingDateFormatUi = false
                        onCustomDatePatternChanged(normalized)
                    } else {
                        onCustomDatePatternChanged(raw)
                    }
                }
            },
        )
    }

    private fun renderDateCustomUi(updateInput: Boolean) {
        val custom = settings.widgetDateFormat == WidgetDateFormat.CUSTOM
        widgetDateFormatCustomPanel.visibility = if (custom) View.VISIBLE else View.GONE
        if (!custom) {
            widgetDateFormatCustomError.visibility = View.GONE
            return
        }
        val locale = uiLocale()
        val pattern = settings.widgetDateCustomPattern
        if (updateInput) {
            updatingDateFormatUi = true
            widgetDateFormatCustomInput.setText(pattern)
            updatingDateFormatUi = false
        }
        widgetDateFormatCustomExample.text = getString(
            R.string.config_widget_date_format_custom_example,
            WidgetLabels.formatCustomDate(
                nowMillis = dateSampleMillis(),
                locale = locale,
                pattern = pattern,
                zoneId = ZoneId.systemDefault(),
            ),
        )
        widgetDateFormatCustomError.visibility = View.GONE
        updateControlAvailability()
    }

    private fun onCustomDatePatternChanged(text: String) {
        if (settings.widgetDateFormat != WidgetDateFormat.CUSTOM) return
        val locale = uiLocale()
        when (val result = WidgetDatePattern.parse(text, locale)) {
            is WidgetDatePattern.ParseResult.Valid -> {
                widgetDateFormatCustomError.visibility = View.GONE
                widgetDateFormatCustomExample.text = getString(
                    R.string.config_widget_date_format_custom_example,
                    WidgetLabels.formatCustomDate(
                        nowMillis = dateSampleMillis(),
                        locale = locale,
                        pattern = text,
                        zoneId = ZoneId.systemDefault(),
                    ),
                )
                if (settings.widgetDateCustomPattern != text) {
                    settings.widgetDateCustomPattern = text
                    onSettingChanged()
                }
            }
            is WidgetDatePattern.ParseResult.Invalid -> {
                widgetDateFormatCustomError.text = customDateFormatError(result)
                widgetDateFormatCustomError.visibility = View.VISIBLE
            }
        }
    }

    private fun customDateFormatError(result: WidgetDatePattern.ParseResult.Invalid): String =
        when (result.error) {
            WidgetDatePattern.Error.EMPTY ->
                getString(R.string.config_widget_date_format_error_empty)
            WidgetDatePattern.Error.NO_TOKENS ->
                getString(R.string.config_widget_date_format_error_no_token)
            WidgetDatePattern.Error.TOO_LONG ->
                getString(R.string.config_widget_date_format_error_too_long)
            WidgetDatePattern.Error.UNKNOWN_TOKEN -> getString(
                R.string.config_widget_date_format_error_unknown_token,
                result.detail.orEmpty(),
            )
            WidgetDatePattern.Error.UNSUPPORTED_CHARACTER -> getString(
                R.string.config_widget_date_format_error_unsupported_character,
                result.detail.orEmpty(),
            )
            WidgetDatePattern.Error.UNCLOSED_QUOTE ->
                getString(R.string.config_widget_date_format_error_unclosed_quote)
        }

    private fun setControlEnabled(enabled: Boolean, vararg views: View) {
        views.forEach { view ->
            view.isEnabled = enabled
            view.alpha = if (enabled) 1f else 0.45f
        }
    }

    private fun forecastDaysLabel(days: Int): String = getString(
        when (days) {
            WidgetForecastLength.MIN -> R.string.config_widget_forecast_days_3
            WidgetForecastLength.MIN + 1 -> R.string.config_widget_forecast_days_4
            else -> R.string.config_widget_forecast_days_5
        },
    )

    private fun dateFormatLabel(format: WidgetDateFormat): String {
        if (format == WidgetDateFormat.CUSTOM) {
            return getString(R.string.config_widget_date_format_custom)
        }
        val locale = uiLocale()
        return WidgetLabels.formatWidgetDate(
            nowMillis = dateSampleMillis(),
            locale = locale,
            format = format,
            customPattern = settings.widgetDateCustomPattern,
            zoneId = ZoneId.systemDefault(),
            bestPattern = android.text.format.DateFormat::getBestDateTimePattern,
        )
    }

    private fun timeFormatLabel(format: WidgetTimeFormat): String {
        val locale = resources.configuration.locales[0] ?: Locale.getDefault()
        val system24 = android.text.format.DateFormat.is24HourFormat(this)
        return when (format) {
            WidgetTimeFormat.SYSTEM -> getString(
                R.string.config_widget_time_format_system,
                WidgetLabels.formatClock(21, 2, locale, system24),
            )
            WidgetTimeFormat.HOUR_12 -> getString(
                R.string.config_widget_time_format_12h,
                WidgetLabels.formatClock(21, 2, locale, false),
            )
            WidgetTimeFormat.HOUR_24 -> getString(
                R.string.config_widget_time_format_24h,
                WidgetLabels.formatClock(21, 2, locale, true),
            )
        }
    }

    private fun renderTapTargetSpinners() {
        val apps = TapTargetApps.launchableApps(this)
        setupTapTargetSpinner(
            spinner = widgetClockTapTargetSpinner,
            apps = apps,
            selectedComponent = settings.widgetClockTapTarget,
            systemLabel = getString(R.string.config_widget_clock_tap_target_system),
        ) { component ->
            if (settings.widgetClockTapTarget != component) {
                settings.widgetClockTapTarget = component
            }
        }
        setupTapTargetSpinner(
            spinner = widgetDateTapTargetSpinner,
            apps = apps,
            selectedComponent = settings.widgetDateTapTarget,
            systemLabel = getString(R.string.config_widget_date_tap_target_system),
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
        systemLabel: String,
        onSelected: (String?) -> Unit,
    ) {
        val labels = listOf(systemLabel) + apps.map { it.label }
        val found = apps.indexOfFirst { it.flattened == selectedComponent }
        val selectedIndex = if (found >= 0) found + 1 else 0
        spinner.onItemSelectedListener = null
        spinner.adapter = wrappingSpinnerAdapter(labels)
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
        updateControlAvailability()
        onSettingChanged()
        renderDiagnostics()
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
                id = when (font.id) {
                    "press-start-2p" -> R.id.font_press_start_2p
                    "micro5" -> R.id.font_micro5
                    "jersey15" -> R.id.font_jersey15
                    "pixeloid-sans" -> R.id.font_pixeloid_sans
                    "proggyclean" -> R.id.font_proggyclean
                    "monocraft" -> R.id.font_monocraft
                    "scientifica" -> R.id.font_scientifica
                    "tiny5" -> R.id.font_tiny5
                    "ark-pixel-10" -> R.id.font_ark_pixel_10
                    else -> View.generateViewId()
                }
                tag = font.id
                text = font.name
                setTextColor(getColor(R.color.app_text))
                isChecked = font.id == active.id
                minimumHeight = dp(48)
                compoundDrawablePadding = dp(8)
                layoutParams = RadioGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    PixelFontSampleDrawable(this@ConfigActivity, font),
                    null,
                )
            }
            radio.setOnCheckedChangeListener { _, checked ->
                if (checked && settings.fontId != font.id) {
                    settings.fontId = font.id
                    onSettingChanged()
                }
            }
            fontGroup.addView(radio)
        }
    }

    private fun render() {
        renderWeatherSection()
        renderDiagnostics()
        renderIconPack()
    }

    private fun renderWeatherSection() {
        val snapshot = repository.cachedSnapshot()
        currentPlaceView.text = currentPlaceText()
        weatherStatusView.text = WeatherStatus.statusLine(
            this,
            snapshot,
            previewController.nowMillisProvider(),
        )
        val statuses = BreezyAccess.status(this)
        val installed = statuses.filter { it.installed }
        val connected = installed.any { it.permissionGranted }
        val failure = WeatherStatus.failureSentence(
            this,
            WeatherStatus.effectiveError(settings.mode, settings.lastError, connected),
        )
        if (failure == null) {
            weatherErrorView.visibility = View.GONE
        } else {
            weatherErrorView.text = failure
            weatherErrorView.visibility = View.VISIBLE
        }
        val breezyPlaceKnown = settings.lastBreezyPlace != null ||
            snapshot?.source == WeatherSource.BREEZY
        val placeFromBreezy = settings.mode == SourceMode.BREEZY_ONLY ||
            (settings.mode == SourceMode.AUTO && connected && breezyPlaceKnown)
        if (placeFromBreezy) {
            placeBreezyNote.text = getString(
                R.string.config_place_breezy_note,
                getString(R.string.config_mode_open_meteo),
            )
            placeBreezyNote.visibility = View.VISIBLE
        } else {
            placeBreezyNote.visibility = View.GONE
        }
        val breezyMatters = settings.mode != SourceMode.OPEN_METEO_ONLY
        breezyStateView.visibility = if (breezyMatters) View.VISIBLE else View.GONE
        grantButton.visibility = if (breezyMatters && installed.isNotEmpty() && !connected) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (breezyMatters) {
            breezyStateView.text = getString(
                when {
                    connected -> R.string.config_breezy_state_connected
                    installed.isNotEmpty() -> R.string.config_breezy_state_access_missing
                    else -> R.string.config_breezy_state_not_installed
                },
            )
        }
        grantButton.text = getString(R.string.config_grant_breezy)
    }

    private fun renderDiagnostics() {
        val snapshot = repository.cachedSnapshot()
        val displaySnapshot = snapshot?.let(::diagnosticsSnapshot)
        val now = previewController.nowMillisProvider()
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
        currentDetailsView.text = if (displaySnapshot == null) {
            getString(R.string.config_no_cached_data)
        } else {
            formatCurrentDetails(displaySnapshot)
        }
        val error = ErrorPrivacy.removeUrlQueriesJsonAndOwnAddress(settings.lastError)
        lastErrorView.text = error?.takeIf { it.isNotBlank() }
            ?: getString(R.string.config_none)
        searchErrorView.text = lastSearchError?.takeIf { it.isNotBlank() }
            ?: getString(R.string.config_none)
        rawValuesView.text = if (displaySnapshot == null) {
            getString(R.string.config_no_cached_data)
        } else {
            prettyJson.encodeToString(displaySnapshot)
        }
        val statuses = BreezyAccess.status(this)
        accessStatus.text = statuses.joinToString("\n") { status ->
            val install = if (status.installed) "installed" else "not installed"
            val grant = if (status.permissionGranted) "granted" else "not granted"
            "${status.variant.packageName}: $install, ${status.variant.readPermission} $grant"
        }
    }

    private fun diagnosticsSnapshot(snapshot: WeatherSnapshot): WeatherSnapshot {
        val lat = roundOneDecimal(snapshot.place.lat)
        val lon = roundOneDecimal(snapshot.place.lon)
        val name = if (PlaceDisplay.isValidName(snapshot.place.name)) {
            snapshot.place.name
        } else {
            String.format(Locale.US, "%.1f, %.1f", lat, lon)
        }
        return snapshot.copy(
            place = snapshot.place.copy(
                name = name,
                lat = lat,
                lon = lon,
            ),
        )
    }

    private fun roundOneDecimal(value: Double): Double {
        val rounded = kotlin.math.round(value * 10.0) / 10.0
        return if (rounded == 0.0) 0.0 else rounded
    }

    private fun formatCurrentDetails(snapshot: WeatherSnapshot): String {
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
        val place = settings.placeForOpenMeteo()
        val displayName = PlaceDisplay.displayName(place)
        if (!settings.manualPlaceChosen && place == settings.manualPlace()) return displayName
        val details = listOfNotNull(
            place.adminArea?.takeIf { it.isNotBlank() },
            place.country?.takeIf { it.isNotBlank() },
        ).joinToString(", ")
        return if (details.isEmpty()) {
            displayName
        } else {
            "$displayName, $details"
        }
    }

    private data class ColorOption(val label: String, val color: Int)

    private inner class ColorPresetAdapter : BaseAdapter() {
        private var options: List<ColorOption> = emptyList()

        fun update(labels: List<String>, colors: List<Int>) {
            options = labels.indices.map { index ->
                ColorOption(labels[index], colors[index])
            }
            notifyDataSetChanged()
        }

        override fun getCount(): Int = options.size

        override fun getItem(position: Int): Any = options[position].label

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View =
            optionView(position, dropdown = false)

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup?): View =
            optionView(position, dropdown = true)

        private fun optionView(position: Int, dropdown: Boolean): View {
            val option = options[position]
            val row = LinearLayout(this@ConfigActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                setPadding(
                    if (dropdown) dp(12) else dp(8),
                    0,
                    if (dropdown) dp(12) else dp(8),
                    0,
                )
            }
            val square = View(this@ConfigActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(option.color)
                    setStroke(dp(1), getColor(R.color.app_muted))
                    cornerRadius = dp(2).toFloat()
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val text = TextView(this@ConfigActivity).apply {
                this.text = option.label
                setTextColor(getColor(R.color.app_text))
                textSize = 15f
                setPadding(dp(10), 0, 0, 0)
                setSingleLine(false)
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                )
            }
            row.addView(square)
            row.addView(text)
            return row
        }
    }

    private fun dp(value: Int): Int =
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    companion object {
        const val EXTRA_FOCUS_PLACE_SEARCH = "focus_place_search"
        private const val REQUEST_BREEZY_PERMISSION = 4201
        private const val PLACE_RETRY_DELAY_MILLIS = 60_000L
        private const val REQUEST_ICON_PACK_TREE = 4202
        private const val MAX_ICON_PACK_PROBLEMS = 10
        private const val STATE_DATE_TEXT = "config_date_custom_text"
        private const val STATE_DATE_SELECTION_START = "config_date_custom_selection_start"
        private const val STATE_DATE_SELECTION_END = "config_date_custom_selection_end"
        private const val STATE_DATE_ERROR_VISIBLE = "config_date_custom_error_visible"
        private const val STATE_DATE_ERROR_TEXT = "config_date_custom_error_text"
    }
}
