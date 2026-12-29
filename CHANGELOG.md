# Changelog

All notable changes to bitweather are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.9.0] - unreleased

bitweather is a free Android weather app with a pixel-art home-screen widget. It runs on Android 8.0 or newer, uses no Google services, needs no account and does not track you. Weather comes from Breezy Weather on the same phone or from Open-Meteo, and the app asks for no location permission.

- Clock, date, current weather, a detail row and a 3 to 5 day forecast in one home-screen widget.
- Three pixel fonts, any text colour, outline or shadow, and three built-in icon packs; custom icon packs install from a folder.
- Rows, detail values, units, text size, date and time format and tap targets can be changed.
- Tap the clock, date or a forecast day to open your alarm clock, calendar or Breezy Weather where available.
- English and German, screen-reader labels and an in-app licences screen.

### Changes since the last test version (0.8.2)

**Widget**

- The detail row now reads "until 22:00" or "60% from 23:00", keeps the percentage of that rain, drops "now" when the forecast is over, gives every value enough room and keeps the same height in every weather.
- The clock now updates on the full minute, also when the app is not open, and stays correct in battery saver on Android 12 and newer; on Android 8 to 11 see Known limits.
- The widget fills its whole space right after you add it, even when the launcher reports no size, and no longer shows the landscape drawing on an upright home screen (Android 12 and newer); it also stays whole in a smaller cell, an impossible size no longer crashes the app, and one widget that cannot be drawn no longer stops the others.
- After an app update, taps on the widget open the right day again and the picture no longer stands still until the launcher restarts.
- Tapping a forecast day opens that day in Breezy Weather even when Breezy has to start first; with weather from Open-Meteo it opens the nearest Breezy place within 30 km, otherwise Breezy's start page.
- Micro 5 and Jersey 15 now match the text height of Press Start 2P, with a clearer gap between date and place.

**Weather**

- Rain times are no longer one hour late with Open-Meteo or affected Breezy Weather sources, three-hour forecasts no longer end too early, and times follow the widget clock also for a place in another time zone.
- Forecast days keep their date across a time change and on phones with old time zone data.
- In automatic mode, a Breezy Weather location that has not been found yet no longer gives weather for a spot in the sea; if Breezy has too few forecast days or has never loaded weather for a place, Open-Meteo supplies that same place and the Breezy problem is named.

**App and settings**

- Main screen and settings use plain language, show a live widget preview with sample values, and include a licences screen; the app icon is a new pixel-art cloud and rain drawing with a matching single-colour version for themed icons, and the widget picker shows a real preview picture in English and German.
- On a fresh install the main screen offers "Choose place" at once; a chosen place is used right away for Open-Meteo also after Breezy Weather was used before, and people who do not use Breezy Weather no longer see "Breezy Weather is not installed".
- A refresh finishes even when you leave the app and no longer leaves a false error behind, open screens update themselves when new weather arrives, and other apps can no longer make bitweather reload the weather again and again.
- The city search says in plain words why it failed, old weather shows its date, and a full phone storage is named.
- A GitHub issue form asks for the details needed to reproduce a problem, and "Copy diagnostics" at the end of settings copies everything a bug report needs; error texts and the diagnostics no longer contain the coordinates of your place.

**Icon packs**

- A broken, oversized or wrongly picked icon pack folder is refused with one clear message instead of a long list and cannot slow down or crash the app; the widget keeps the previous or built-in icons.
- The wind arrow now points where the wind blows, like in Breezy Weather.

### Install

Download the APK attached to this release and open it, or add `https://github.com/upbox-org/bitweather` as an app source in Obtainium. Android asks once to allow installs from this source. If you have an older test version installed, uninstall it first; its settings and widget are lost.

### Known limits

- Tested on one phone and in the Android emulator; other phones, launchers and OEM builds are not verified.
- On Android 8 to 11 the widget clock stands still while battery saver is on; exempt bitweather from battery optimisation as described in the README.
- While battery saver is on, Android may delay weather updates. The widget shows "stale" when its data is older than 3 hours.
- In Breezy Weather, after opening a forecast day from the widget, Back has to be pressed twice; Breezy Weather itself opens the page twice.

## [0.8.2] - 2026-12-22

### Added

- Tap-time Breezy forecast date resolution: a small non-exported, UI-less
  `BreezyForecastTapActivity` receives the forecast column's ISO date and reads
  the raw `daily[].date` values from Breezy's provider using the same primary
  location selection and weather query as `BreezySource`, in that location's
  timezone. Raw entries are never filtered (unlike `BreezyParser`), so entries
  without temperature keep their index. The resolved index is sent in
  `DAILY_INDEX`; an unreadable/incompatible/permission-denied provider, a query
  over 1 s, or a missing date sends `-1`, which Breezy Weather 6.2.3
  (`DetailsViewModel.kt` lines 96–102) maps to its today index. No guessed
  index is sent. Breezy-not-installed behaviour (fallback broadcast toast and
  settings) is unchanged.
- Unit tests (`BreezyForecastTapTest`) for raw daily lists starting yesterday,
  today and two days ago, an entry without temperature before the target, a
  missing date, permission denied, the 1 s timeout, unreadable provider,
  current-position location selection, timezone boundary and activity intent
  forwarding; each asserts the date behind the returned index.
- Edge-based readability gate in `scripts/readability_report.py`: for every
  text run and every icon separately (layout-plan bounds and foreground ink
  masks stored in `screenshots/roborazzi/readability_manifest.json`), every ink
  pixel side bordering non-ink in the final composed PNG must have WCAG
  contrast >= 3.0 on at least 95% of sides per element. Icons measure only
  their outer silhouette. The 18-image default matrix (Press Start 2P, Micro 5
  and Jersey 15 at 4x2/5x3 over black, white and `#808080`) passes with 100%
  text and 96.9–100% icon scores.
- Permanent negative readability tests in `scripts/check.sh` via
  `scripts/readability_negative_test.py`: the gate must fail for Shadow on
  white, for Outline with the main weather icon undecorated on white (only
  `currentIcon` fails), and for Outline with one single forecast icon
  undecorated on white (only `forecast[0].icon` fails).
- `MainActivityTest` verifies the main screen status is built from
  `BuildConfig.VERSION_NAME` (without the old feature list).
- Render-time precipitation text rules with fixed-clock unit tests: an end that
  has passed hides both times and keeps the probability; a start that has
  passed while the end is ahead is shown as ongoing; future ranges stay as
  ranges.

### Changed

- Default outline mode for users without a stored choice is now **Outline**
  (all eight neighbours, one font cell); stored Off/Shadow/Outline values are
  preserved and Shadow remains selectable (`SettingsMigrationTest` extended).
  Outline makes forecast text step down at Micro 5 Large 4x2/5x2 (4→3
  multiples) and Jersey 15 5x3 Standard/Large (3→2), and detail text step down
  at Jersey 15 4x2/5x2 (2→1); Outline hides no additional detail slot or
  forecast icon compared with Shadow at any tested size/font/text size.
- Main screen version text uses `BuildConfig.VERSION_NAME`; the feature list
  was removed.
- App version `0.8.2` (`versionCode = 11`).
- Re-recorded Roborazzi goldens only for the intended default-outline change
  (text and icons switch Shadow→Outline) and the new manifest:
  - all 18 `readability_*` matrix goldens;
  - all default-style widget goldens (`widget_press-start-2p_*_standard`,
    compact/large, stale, rows-* and `style-mono-pack-dark`;
    `widget_micro5_*_standard`; `widget_jersey15_*_standard`);
  - `settings_en.png`, `settings_de.png` (default outline radio now Outline);
  - new `readability_manifest.json` with element bounds/ink masks.
  Explicit-style outline/shadow goldens (`style-black-outline-light`,
  `style-outline-mid-grey`, `style-white-shadow-dark`,
  `style-dark-pack-light`) are unchanged.
- Corrected `docs/TESTING.md` and added correction notes to
  `docs/REPORT-0.8.1.md` keeping its historical contrast table; new
  `docs/REPORT-0.8.2.md` documents the edge metric, matrix scores, white
  before/after images, layout impact, negative tests and golden changes.
- Refreshed affected emulator screenshot images in `docs/screenshots/` and
  their statements (covering both text and icons) in
  `docs/screenshots/README.md`.

## [0.8.1] - 2026-12-21

### Added

- Hard readability gate: `scripts/readability_report.py` now exits non-zero if
  any golden's text or icon element is below WCAG contrast 3.0, and
  `scripts/check.sh` runs it. The contrast of an element is the better of its
  contrast against the background and against its own outline or shadow
  (defined in `docs/TESTING.md`). Eighteen new default-settings goldens cover
  black, white and mid-grey (`#808080`) backgrounds for Press Start 2P,
  Micro 5 and Jersey 15 at 4x2 and 5x3.
- Widget icons now receive the same one-font-cell hard-edged shadow or outline
  as text, with an automatically chosen black/white contrast colour based on
  the icon's own colours; `icon colour = same as text` keeps working and uses
  the tinted icon's contrast colour. Icon decoration reserves layout space and
  is covered by pixel-exact geometry tests for default, dark and tinted packs.
- Planner tests for every row combination at 4x2, 5x2 and 5x3 across all three
  fonts, asserting equal gaps between visible rows and that rows do not touch
  the bitmap edge unless the layout is full.
- Micro 5 line-pitch test: stacked forecast label/temperature lines keep at
  least the measured ink height plus one font cell at 4x2, 5x2 and 5x3.

### Changed

- Planner vertical layout: visible row blocks are tightened to their rendered
  content and all free height is distributed as equal gaps above, between and
  below the rows (with any integer remainder split between the outer margins).
  Hidden rows no longer stretch proportional row boxes into uneven visual gaps;
  when no free height remains the layout is full and rows may touch the edge.
- Default outline mode for new installs is Shadow; users who already stored an
  outline choice (Off, Shadow or Outline) keep it, covered by a migration test.
- Re-recorded affected widget goldens for the new equal-gap layout and icon
  decorations; updated `docs/screenshots/widget-black-outline-light.png`,
  `widget-4x2-de.png`, `widget-080-forecast-row-off.png` and
  `widget-micro5-4x2-en.png` with per-image statements that include icons.
- App version `0.8.1` (`versionCode = 10`).

## [0.8.0] - 2026-12-20

### Added

- More widget display settings in `ConfigActivity` (English and German),
  stored in `SharedPrefsWeatherSettings` with defaults equal to the 0.7.0 look:
  - **Rows:** switches for the clock row, date/place row, detail row and
    forecast row. When one or more rows are hidden, `WidgetLayoutPlanner`
    shares the freed height between the remaining rows in whole `nativePx`
    font-cell steps; text never stretches or clips. With all rows off the
    widget shows one line with `bitweather`, keeping the stale marker logic.
  - **Forecast days:** 3, 4 or 5 columns (default 5); past days are still
    skipped and each column keeps its original index for Breezy Weather taps.
  - **Date format:** weekday and day-month (default), day-month only or
    numeric, each built with `DateFormat.getBestDateTimePattern` for the
    widget locale.
  - **Time format:** system default, 12-hour or 24-hour; the detail row's
    precipitation times follow the selected clock format too.
  - **Pressure unit:** hPa (default), inHg or mmHg, converted from the cached
    hPa value by one pure `PressureUnit.convertFromHpa` function; temperature
    and wind units keep working.
  - **Tap targets:** clock and date can use the system default or any
    installed launchable app discovered through a manifest `<queries>` entry
    for `MAIN`/`LAUNCHER` (no `QUERY_ALL_PACKAGES`). The chosen component name
    is stored; if the app is uninstalled the tap falls back to the system
    default. Place and forecast taps are unchanged.
  - **Reset display settings** button with a confirmation dialog restoring all
    widget display defaults (rows, forecast days, formats, units, colours,
    outline, detail slots, text size and tap targets) without touching data,
    font or icon-pack settings.
- Tests for every row combination at 4x2, 5x2 and 5x3 with Press Start 2P and
  Micro 5 (zero clipping and zero antialiasing), all-rows-off brand and stale
  text in English and German, 3/4/5 forecast days with past days skipped,
  date/time formats in English and German (including 12 h and 24 h), pressure
  conversion and detail formatting, tap-target selection and uninstall
  fallback, reset restoring defaults, and migration from 0.7.0 preferences
  keeping stored choices while new settings use defaults.
- Emulator screenshots for the forecast row off, 3 forecast days, 12 h clock,
  mmHg in the detail row and a chosen app as clock tap target (with
  `adb shell dumpsys activity` evidence), each documented with visible texts
  and clipping status in `docs/screenshots/README.md`.

### Changed

- App version `0.8.0` (`versionCode = 9`).
- The standalone widget's hidden-row tap overlays follow the enabled rows and
  forecast column count; the contract v1 ContentProvider is untouched.

## [0.7.0] - 2026-12-20

### Added

- Checked pixel fonts Micro 5 (`micro5`, grid unit 150, upm 1650,
  `nativePx = 11`, proportional) and Jersey 15 (`jersey15`, grid unit 50, upm
  1350, `nativePx = 27`, proportional) in `app/src/main/assets/fonts.json`,
  bundled with their OFL 1.1 texts next to the TTFs. Both passed
  `scripts/check_font_grid.py` (954/954 and 2032/2032 points on grid) and
  `scripts/check_font_render.py` (0 mismatched pixels at native and 4x).
  Press Start 2P stays the default.
- Font-independent widget layout: the planner measures real glyph advances and
  vertical ink metrics for any integer `nativePx` (including 11 and 27) and
  proportional fonts, handles descenders and negative left bearings, steps text
  down by whole `nativePx` multiples and hides the optional fifth detail slot
  when needed without clipping.
- Built-in icon pack variants generated from the same shapes and passing
  `scripts/validate_iconpack.py`: colour default (`iconpack`), white one-colour
  mono (`iconpack-mono`) and outline-free dark one-colour mono
  (`iconpack-dark`). Settings → Icon pack lists all built-in packs, the
  installed user pack and Choose folder; existing selections keep working.
- Widget text colour presets (white, black, amber, green, cyan, pink) plus a
  validated `#RRGGBB` hex field, icon colour (original or same as text,
  recolouring opaque pixels while preserving alpha), and text outline mode
  (off, shadow, outline). Shadow and outline are exactly one scaled font cell
  wide, hard-edged with alpha 0 or 255, choose black/white contrast
  automatically and reserve their width in the layout.
- Unit/Robolectric tests for colour parsing/validation, contrast choice,
  alpha-preserving recolouring, one-cell outline/shadow geometry at every
  scale, zero anti-aliasing with outline on, every font × text size × widget
  size × English/German sizing, built-in icon pack validation/selection and
  provider font switching. Emulator screenshots for each font at 4x2 and 5x2
  and for black text with outline on a light wallpaper and white text with
  shadow on a dark wallpaper.

### Changed

- App version `0.7.0` (`versionCode = 8`).
- Widget text sizes use the active font's `nativePx` multiples (no longer
  assuming 8); `docs/FONT.md` records the new fonts, validation results and
  step-down report.
- Contract v1 provider is unchanged except `snapshot.font.id`,
  `snapshot.font.nativePx` and `snapshot.font.monospace` (and the TTF served at
  `/v1/font`) reflect the active checked font.

## [0.6.1] - 2026-12-20

### Added

- Localized English and German plain-text accessibility descriptions for the
  standalone widget root and every tap zone: clock, date, place/temperature,
  detail row and each forecast day (for example
  `Forecast Friday: high 5 degrees, low -1 degrees, cloudy`). The widget is a
  bitmap, so every zone exposes spoken text with an action hint.
- Six committed emulator home-screen screenshots in `docs/screenshots/` covering
  4x2, 5x2 and 5x3 widgets in English and German system language with Standard
  text size, detail row on and real weather data; `docs/screenshots/README.md`
  records size, language, every visible text and clipping/mixed-language status
  for each image.
- Unit/Robolectric tests checking that the widget root and every tap zone have
  a non-empty localized description in both English and German.

### Changed

- App version `0.6.1` (`versionCode = 7`).
- README, `docs/PROVIDER.md`, `docs/DECISIONS.md`, `docs/ICONPACK_HOWTO.md` and
  app strings now describe bitweather as a standalone app with a home-screen
  widget; the contract v1 ContentProvider is documented as an optional
  interface for third-party apps. The launcher Wobblechair no longer embeds
  bitweather; that integration was removed. Provider names, URIs, permission
  and JSON keys are unchanged.

## [0.6.0] - 2026-12-17

### Added

- Standalone resizable pixel-art AppWidget (`BitweatherWidgetProvider`)
  with `res/xml/bitweather_widget_info.xml` (default 4x2, resizable to 5x2 and
  5x3) that renders one exact-size ARGB bitmap into `RemoteViews` and works in
  Wobblechair and any other launcher. The contract v1 ContentProvider is
  untouched.
- Widget rows: locale/12-24h clock with current 16x16 weather icon and
  `stale`/`veraltet` marker; localized date with place and current temperature;
  optional configurable detail row; five forecast columns (Today/Heute plus
  localized weekdays, 16x16 icons, high/low, skipping past dates).
- Strict pixel grid: text uses whole multiples of `font.nativePx`
  (`Press Start 2P`, native 8 px) with zero antialiasing; 16x16 weather icons
  and 8x8 metric icons use nearest-neighbour integer scaling.
- Larger readable text scales, especially the detail row at 3x nativePx
  (24 px) with 16 or 24 px metric icons when width allows, stepping down to 2x
  only on very narrow widgets.
- Widget display settings in `ConfigActivity` (English and German): Detail row
  switch, Slots 1 to 5 pickers (Feels like, Humidity, Wind, Precipitation,
  Pressure, UV index, None), Wind unit (km/h or Beaufort) and Text size
  (Compact, Standard, Large). Defaults are Feels like, Humidity, Wind,
  Precipitation and optional Pressure.
- Transparent tap zones over the widget bitmap: clock opens the alarm clock,
  date opens the calendar, place/temperature opens bitweather settings and each
  forecast column opens Breezy Weather `ACTION_SHOW_DAILY_FORECAST` with the
  date-mapped `DAILY_INDEX` (preferring `org.breezyweather`, falling back to
  `org.breezyweather.debug`; without Breezy a toast opens bitweather settings).
- Clock freshness updates on time/date/timezone/locale changes, screen on,
  widget resize and every settings, icon pack, font or refresh change; minute
  redraws while the screen is interactive use ACTION_TIME_TICK and a one-shot
  non-wakeup RTC fallback alarm that never redraws or wakes the device with the
  screen off. A configuration-change hook also redraws widgets on app-specific
  locale changes.
- Invisible `WidgetConfigActivity` trampoline so Launcher3 reports real widget
  size options on the first placement, including the Android 12 widget-bind
  permission flow.
- Tests for integer nearest-neighbour scaling, exact-size bitmap rendering with
  zero antialiasing, zero clipping at 4x2/5x2/5x3 in Compact/Standard/Large and
  English/German, widget display settings, Breezy `DAILY_INDEX` mapping and tap
  intents, clock ticking and the unchanged v1 provider contract.

### Changed

- App version `0.6.0` (`versionCode = 6`).
- Settings screen and main screen texts mention the standalone widget and its
  display options.
- README and `docs/DECISIONS.md` document the widget architecture, scales, tap
  intents and clock battery behaviour.

## [0.5.0] - 2026-12-17

### Added

- Additive contract v1 snapshot keys in `snapshot.current`: `feelsLike`
  (converted to the selected temperature unit), `humidity` (percent),
  `windSpeed` (always km/h), `windDir` (degrees the wind comes FROM),
  `pressure` (hPa at sea level) and `uv` (index). Values missing from the
  source are omitted, never `0`.
- Additive `snapshot.precip` object with `probMax` (omitted if unknown),
  `startsAt`, `endsAt` and `ongoing` for the next 12 hours in the place's time
  zone; an hour is wet at `>= 0.1 mm` precipitation. Implemented as one pure
  function (`PrecipitationWindow.kt`) with table tests including hour
  boundaries, missing probability, ongoing runs and the 2026-03-29
  `Europe/Berlin` DST transition.
- Open-Meteo now requests `apparent_temperature`, `relative_humidity_2m`,
  `wind_speed_10m`, `wind_direction_10m`, `pressure_msl`, `uv_index`
  (`wind_speed_unit=kmh`), hourly `precipitation` and
  `precipitation_probability`; Breezy maps the fields its provider exposes
  (`sourceFeelsLike`/`computedApparent`, humidity, wind, pressure, UV and
  hourly precipitation/probability) and omits the rest.
- Settings/debug screen shows the new current values and precipitation window.
- `docs/PROVIDER.md` section "Additive changes" with every new key, unit,
  meaning and omission rule.
- User-installable icon packs as pure data (format v1: `pack.json`, 16x16
  `weather/<CONDITION>_day.png` and `_night.png`, 8x8 `metric/*.png`; RGBA,
  hard 0/255 alpha, at most 32 colours, under 4 KB, no extra files). The
  settings screen adds **Icon pack** with the system folder picker
  (`ACTION_OPEN_DOCUMENT_TREE`, no storage permission), in-app validation with
  plain error messages, atomic copy to app storage (previous pack kept on any
  error) and **Use default pack**.
- `scripts/validate_iconpack.py <folder>` validates a pack and prints PASS/FAIL
  per rule and file; `scripts/check.sh` validates the built-in default pack in
  `app/src/main/assets/iconpack/` and `docs/examples/iconpack-example/`.
- The previous 16x16 placeholder weather icons moved into the default pack as
  pure data; new 8x8 placeholder metric icons were drawn for `feels`,
  `humidity`, `precip`, `pressure`, `uv` and the eight wind directions.
- Additive provider URI
  `content://org.upbox.weatherwidget.data/v1/icon/metric/<name>`; existing
  weather/font URIs are unchanged and now serve the active icon pack.
  `notifyChange` fires after a pack change.
- Fixed, checked pixel-font list in `app/src/main/assets/fonts.json` with
  Press Start 2P as default. Silkscreen and VT323 were evaluated and failed
  the pixel-grid check (grid unit 1), so only Press Start 2P is bundled, with
  its OFL text next to the TTF under `app/src/main/assets/fonts/`. The settings
  screen has a **Font** entry listing only the checked fonts. The provider
  serves the active font at `.../v1/font`, adds optional `font.id` and
  `font.monospace` to the snapshot and keeps `font.nativePx` correct for the
  active font; changing the font calls `notifyChange`.
- `scripts/check_fonts.py` checks `fonts.json` against the bundled TTFs and
  `scripts/check_font_grid.py` output; `scripts/check.sh` runs it.
- Pack documentation: `docs/PACKS.md` (overview), `docs/ICONPACK_FORMAT.md`
  (exact AI-facing spec and validator loop), `docs/ICONPACK_HOWTO.md`
  (plain-language guide with copy-and-paste prompt), linked from `README.md`.
  `scripts/check_iconpack_docs.py` proves every file named in the format spec
  exists in the example pack.

### Changed

- App version `0.5.0` (`versionCode = 5`).

### Fixed

- Breezy Weather place names no longer fall back to the literal string
  `"Breezy Weather"`. The Breezy client reads all location name columns from
  the `locations` cursor (`custom_name`, `city`, `district`, `admin4`,
  `admin3`, `admin2`, `admin1`, `country`) and resolves `place.name`
  deterministically: custom name, city, district/admin levels/country, a
  previous cached valid name within 10 km (Haversine), a configured app place
  within 10 km, then coordinates formatted with two decimals. `place.adminArea`
  and `place.country` are populated from the cursor. Cache loading, settings
  and the snapshot provider sanitize legacy cached `"Breezy Weather"` and
  `"Manual"` names without waiting for the next refresh. The Breezy weather
  JSON payload carries no location fields.

## [0.4.0] - 2026-12-17

### Added

- City place search in the settings screen using the Open-Meteo Geocoding API
  (`geocoding-api.open-meteo.com/v1/search`, device locale as `language`, no API
  key). Picking a result stores its name, admin area, country, latitude and
  longitude.
- Advanced place fallback for raw coordinates with a user-editable display
  name.
- `docs/RELEASE.md` and `.github/workflows/release.yml`: a pushed `v*` tag
  builds a signed release APK from the four `BITWEATHER_*` secrets and attaches
  `bitweather-<version>.apk` to a draft GitHub release using the matching
  CHANGELOG section as release notes.
- `CHANGELOG.md` covering 0.1.0 through 0.4.0.
- Tests for geocoding response parsing (recorded Berlin fixture), settings
  migration, human-readable snapshot place names and forecast length.

### Changed

- Snapshot `place` is always a human-readable name and never `"Manual"`; if a
  manual place has no name, coordinates are formatted with two decimals. Existing
  settings are migrated automatically on first start.
- Open-Meteo now requests `forecast_days=8`; the provider passes all cached daily
  entries through, so at least 5 forecast days remain even with stale data
  (Open-Meteo caches 8 entries, leaving 7 after a full day).
- Gradle release signing reads the four `BITWEATHER_*` environment variables and
  fails with a clear message when they are missing instead of falling back to the
  debug key.
- App version `0.4.0` (`versionCode = 4`).

### Removed

- The legacy RemoteViews 4x2 clock/weather widget and 4x1 Font test spike widget,
  including their providers, receivers, layouts, appwidget provider XML,
  supporter classes, tests, snapshots, screenshots and legacy-only docs.
  **Placed widgets of older versions disappear after the update** because the
  launcher removes widgets whose provider no longer exists.

## [0.3.0] - 2026-12-15

### Added

- Read-only launcher weather provider contract v1 (`org.upbox.weatherwidget.data`
  with `READ_WEATHER` permission): snapshot JSON, pixel font and 16x16 weather
  icon URIs, plus change notifications on refresh and settings changes.
- Pixel-grid placeholder font choice: Press Start 2P Regular replaces Pixelify
  Sans after outline-grid and FreeType crispness checks.
- Provider, permission, font, icon and notification tests; contract and client
  grant documentation in `docs/PROVIDER.md`.

### Changed

- Legacy RemoteViews widgets marked as frozen because `TextClock` lost the
  bundled font on the test launcher; widget layouts switched from `fitXY` to
  `fitCenter`.
- App version `0.3.0` (`versionCode = 3`).

## [0.2.0] - 2026-12-15

### Added

- Weather data layer with Breezy Weather ContentProvider client (primary) and
  Open-Meteo fallback, typed errors, cache retention and staleness detection.
- Pixel-art 4x2 clock and weather RemoteViews widget with 16x16 placeholder
  icons, forecast columns, stale marker, TalkBack description and tap targets.
- Settings/debug screen with source mode, temperature unit, opacity, Breezy
  permission grant and refresh-now controls.
- WorkManager periodic refresh, boot/update receivers and Breezy notifier
  integration.
- Robolectric snapshot and full-widget preview tests plus manual testing docs.

### Changed

- App version `0.2.0` (`versionCode = 2`).

## [0.1.0] - 2026-12-15

### Added

- Initial bitweather bootstrap: Android application module, pinned SDK/build
  tools and Gradle wrapper, user-local toolchain discovery script
  (`scripts/env.sh`) and quality gate (`scripts/check.sh`).
- 4x1 Font test spike widget comparing a pixel-font bitmap clock with a
  `TextClock`, plus initial documentation and decision log.
