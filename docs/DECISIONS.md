# Decisions

Decision log for the bitweather bootstrap. Dates are UTC.

## 2026-12-15 - Toolchain and build

**Environment.** The shared build host already had a user-local JDK and Android
SDK, so nothing needed `sudo` and no duplicate SDK was installed:

- JDK: Temurin 21.0.12.1+1 LTS (installed user-locally; `scripts/env.sh` finds it)
- Android SDK: user-local SDK (location resolved by `scripts/env.sh`)
  - cmdline-tools 12.0 (`cmdline-tools/latest`)
  - platform-tools 37.0.3
  - platforms: API 35, API 36, API 37.0 (`platforms;android-37.0`, Android 17)
    and API 37.2; API 37.0 is the platform used for `compileSdk = 37`
  - build-tools: 35.0.0, 36.0.0, 37.0.0
  - SDK licences already accepted under `licenses/`
- Gradle 9.9.4 distribution downloaded to `~/tools/gradle-9.9.4` to generate
  the wrapper; the wrapper is committed (`gradle/wrapper/`) and pins 9.9.4.
- fontTools 4.69.1 installed in `~/tools/fonttools-venv` (build-time glyph
  coverage check only; not a project dependency).

`scripts/env.sh` resolves JDK 17/21 and a usable SDK (checking `ANDROID_HOME`,
`ANDROID_SDK_ROOT`, `~/tools/android-sdk`, `~/opt/android-sdk`, `~/Android/Sdk`)
and prepends `JAVA_HOME/bin`, `cmdline-tools/latest/bin`, `platform-tools` and
`~/tools/gradle-9.9.4/bin` to `PATH`.

**Gradle / AGP / Kotlin.**

- Gradle wrapper **9.9.4** (latest stable at bootstrap; distribution SHA-256
  verified when downloaded).
- Android Gradle plugin **9.5.3** (latest stable on Google Maven; supports up
  to API 37, requires Gradle >= 9.6.0).
- Built-in Kotlin from AGP 9 (`android.builtInKotlin` default), so no separate
  `org.jetbrains.kotlin.android` plugin is declared; AGP 9.5 pins KGP 2.2.10.
- `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26`, and
  `buildToolsVersion = "37.0.0"` (pinned; AGP 9.5's default is 36.0.0). API 37
  (Android 17) is the latest stable platform supported by AGP 9.5. The installed
  API 37.2 platform is not targeted because AGP 9.5's maximum supported API
  level is 37.
- Java/Kotlin target bytecode **17** (JDK 21 runs the build).
- `namespace` and `applicationId` are both fixed at
  `org.upbox.weatherwidget`. App label: `bitweather`.
- Version `0.1.0` (`versionCode = 1`).

**Dependencies.** Runtime dependencies are limited to the Android platform and
Kotlin stdlib supplied by AGP's built-in Kotlin. The only declared dependency is
`junit:junit:4.13.2` (Eclipse Public License 1.0, OSI-approved) for JVM unit
tests. No AndroidX, Glance, Compose, Google Play Services, Firebase, analytics
or proprietary SDKs. No analytics or proprietary services are planned.

**Widget rendering.** The widget uses `RemoteViews` only. `MainActivity` is a
plain platform `Activity` (no AppCompat/Compose) that explains the spike and
offers `AppWidgetManager.requestPinAppWidget` where the launcher supports it.

**Refresh strategy for the spike.** `updatePeriodMillis` cannot be less than
30 minutes, so `FontTestWidgetProvider` schedules a one-shot
`AlarmManager.setWindow` at the next minute boundary plus 500 ms (15 s window)
and reschedules from the alarm broadcast. This is inexact (no exact-alarm
permission) and is adequate for a demo; if Doze delays it, the bitmap half can
lag the live `TextClock` until the next update. The final widget will need a
proper update strategy.

**Refresh rate in the spike.** Both the `TextClock` and the bitmap use the
fixed 24-hour pattern `HH:mm` (`format12Hour` and `format24Hour` are both set to
`HH:mm`) so the two halves are directly comparable.

## 2026-12-15 - Pixel font choice

> **Superseded in 0.3.0.** Pixelify Sans failed the pixel-grid check and was
> replaced by Press Start 2P; see "Placeholder pixel font replacement" below.

**Requirement.** An OFL pixel font with good legibility covering ASCII digits
and letters, `äöüÄÖÜß`, and the degree sign (`°`). Candidates checked:
Pixelify Sans and Silkscreen, downloaded from
`github.com/google/fonts` (`ofl/pixelifysans`, `ofl/silkscreen`).

**Coverage check.** Run with fontTools 4.69.1 against the downloaded TTFs.
Required set = 10 digits + 26 uppercase + 26 lowercase + 7 umlauts/ß + `°` =
70 code points.

| Font | Version / style | Glyphs | cmap entries | Required (70) | Printable ASCII | Latin-1 (A0–FF) | Latin Ext-A (100–17F) |
|---|---|---:|---:|---|---|---|---|
| **Pixelify Sans** | 1.000, variable `wght` 400–700 | 576 | 574 | **70/70, none missing** | 95/95 | 94/96 | 126/128 |
| Silkscreen Regular | 1.001, static Regular/Bold | 228 | 226 | 70/70, none missing | 95/95 | 96/96 | 7/128 |

All required characters - `0-9 A-Z a-z ä ö ü Ä Ö Ü ß °` - are present in both
fonts (including `°` U+00B0). The two Latin-1 gaps in Pixelify Sans are
non-required symbols; Silkscreen covers all of Latin-1 but only 7 Latin
Extended-A code points.

**Decision: Pixelify Sans.**

- Both candidates pass the hard coverage requirement.
- Pixelify Sans is proportional and distinctly more legible in a rendered
  side-by-side sample, especially for umlauts, `ß` and the degree sign.
- Silkscreen is a very blocky, uppercase-leaning display face; its umlauts/ß
  are cramped and harder to read at widget sizes.
- Pixelify Sans has much broader Latin Extended-A coverage and a variable
  weight axis (400–700) that leaves room to tune weight later without adding
  another font file.
- Licence: SIL Open Font License 1.1 (`Copyright 2021 The Pixelify Sans
  Project Authors`), OFL text stored unchanged as
  `licenses/PixelifySans-OFL.txt`.

**Source of truth.**

- Upstream: <https://github.com/google/fonts/tree/main/ofl/pixelifysans>
- Downloaded file: `PixelifySans[wght].ttf`
  (`https://raw.githubusercontent.com/google/fonts/main/ofl/pixelifysans/PixelifySans%5Bwght%5D.ttf`)
- SHA-256: `9ba86cd010a4de309d263ceff8e8044092c9db7efda869620cb9ff1c4389e8a5`
- Project path: `app/src/main/res/font/pixelify_sans.ttf` (same bytes, renamed
  for Android resource naming). The default weight instance (400) is used.

**Open question for the device spike.** Whether `TextClock` in `RemoteViews`
keeps `android:fontFamily="@font/pixelify_sans"` through the launcher/RemoteViews
inflation path. The bitmap control proves the font resource and renderer work;
the left half answers the question.

## 2026-12-15 - Font spike observation on the bootstrap emulator

Before the maintainer's phone test, the debug APK was installed on a local
headless emulator (AOSP Android 16 / API 36 default x86_64 image, AOSP
Launcher3, 420 dpi) and the widget was pinned via the app's
`requestPinAppWidget` button.

- Launcher3 accepted the widget as `4 × 1` and rendered both halves.
- **A TextClock rendered in the system default font**, not Pixelify Sans.
- **B Bitmap rendered in Pixelify Sans** (pixelated, antialias off, integer
  upscaled) and showed the same time after the minute alarm fired.
- `aapt2 dump xmltree` confirms `android:fontFamily=@0x7f030000` is on the
  `TextClock`, and `aapt2 dump resources` confirms `0x7f030000` is
  `font/pixelify_sans` -> `res/font/pixelify_sans.ttf`. The fallback is
  therefore in the RemoteViews/TextClock path on this launcher, not caused by a
  missing layout attribute or packaged font.

Screenshot: `docs/emulator-font-test.png` (2x nearest-neighbour crop, showing A
in the default font and B in the pixel font, both `02:54`).

This is an emulator/Launcher3 result, not a real-device result. It is evidence
for the expected likely outcome but does not replace the maintainer's phone
test, since OEM launchers may behave differently. If
confirmed on a real phone, the final widget must draw the clock with the pixel
font via bitmap (or another mechanism that does not rely on `TextClock`'s
`fontFamily`).

## 2026-12-15 - Weather data layer

**Breezy contract.** Read-only clones outside the project:
`breezy-weather@cf26da4c6b396a6afda796552e999686a59d99cd` and its pinned
`breezy-weather-data-sharing-lib@628de1cfd5395e4501da3470e95b1d3fe59ee907`.
Contract details, file paths/lines, package names, authority, permission,
URIs, GZIP JSON payload and grant steps are in `docs/BREEZY_PROVIDER.md`.
Standard and freenet share package `org.breezyweather`; debug is
`org.breezyweather.debug`. The read permissions are
`org.breezyweather.READ_PROVIDER` and
`org.breezyweather.debug.READ_PROVIDER`. No Breezy code was copied; the
client is our own implementation with contract constants.

**Domain model.** `Condition` has the required 13 values. `Place(name, lat,
lon)`, `Current(tempC, condition, isDay)`, `Daily(date, maxC, minC,
condition)`, `WeatherSnapshot` adds `updatedAt` (epoch ms) and `source`
(`BREEZY` / `OPEN_METEO`). Parsers require at least 5 daily entries; Open-Meteo
requests 7 days.

**Mapping.** Breezy `thunder`/`thunderstorm` -> `THUNDER`, `haze` -> `FOG`;
unknown Breezy ids -> `UNKNOWN`. Open-Meteo WMO: 0/1 clear, 2 partly cloudy,
3 cloudy, 45/48 fog, 51-55 drizzle, 56/57 and 66/67 freezing precip -> sleet,
61/63 and 80/81 rain, 65/82 heavy rain, 71-77/85/86 snow, 95/96/99 thunder,
undocumented codes -> unknown. Every documented code and all codes 0–99 are
covered by unit tests.

**Breezy client.** Queries `version` (requires major 0), `locations?limit=5`
(prefers current position, else first) and `weather` with selection `id=<id>`,
`withDaily=true&withHourly=true&withMinutely=false&withAlerts=false&withNormals=false&temperatureUnit=c`.
`isDay` comes from the nearest hourly `isDaylight`; daily max/min combine
day/night temperatures; `updatedAt` uses Breezy `refreshTime` when present.
Typed errors: provider absent, permission missing, data sharing disabled
(null cursor / rejected caller), incompatible version, empty data, parse and
network errors.

**Open-Meteo.** OkHttp 4.12.0 + kotlinx.serialization 1.8.1; endpoint
`api.open-meteo.com/v1/forecast` with current
`temperature_2m,weather_code,is_day`, daily
`temperature_2m_max,temperature_2m_min,weather_code`, `timezone=auto`,
`forecast_days=7`. Coordinates: last successful Breezy place if known, else
manual lat/lon from settings. No location permission is requested. Default
manual coordinates are Berlin 52.52, 13.41 until changed on the config screen.
Recorded Berlin fixture: `app/src/test/resources/open_meteo_berlin.json`
(fetched 2026-12-15).

**Cache and repository.** Snapshot JSON persisted to
`files/weather_cache.json` with atomic temp-file rename. Stale after strictly
more than 3 hours (`10,800,000 ms`). Modes AUTO / BREEZY_ONLY /
OPEN_METEO_ONLY; AUTO tries Breezy then Open-Meteo. On success the cache is
overwritten; on failure the previous cache is left untouched and returned.
Last error text is stored in SharedPreferences for the debug screen. Only
Open-Meteo-only mode sets WorkManager's `NetworkType.CONNECTED` constraint;
Auto and Breezy-only can refresh locally without network. Periodic work is
30 minutes, flexible, unique work updated in place. Refresh also triggers on
boot, on an app update, when a widget is added/updated, when settings change,
and on Breezy's `ACTION_UPDATE_NOTIFIER` broadcast (optional data-sharing
integration).

**Debug screen.** `ConfigActivity` (plain platform Views) is opened from the
launcher activity button. It shows source mode, Breezy package/permission
status, active source, `updatedAt` with fresh/STALE marker, last error, raw
snapshot JSON, manual coordinates (editable), **Grant Breezy access**,
**App settings** and **Refresh now**.

**Testing.** Unit tests cover every documented WMO code and all codes 0–99,
every Breezy code, fixture parsing (recorded Berlin Open-Meteo response),
Breezy JSON/GZIP parsing, fallback order/modes/cache retention/staleness and
JSON cache round-trip. Not verified on a real device or against a real
installed Breezy Weather provider in this run; the Breezy path is verified by
source contract and parser tests only.

## 2026-12-15 - Real clock + weather widget (0.2.0)

**Version.** App version `0.2.0` (`versionCode = 2`); no tag/release.

**Widget layout and rendering grid.** The widget is a 4x2 (resizable)
`RemoteViews` layout (`widget_weather.xml`, `weather_widget_info.xml`). The
logical low-resolution design grid is **144 x 72** native pixels with row
heights 26 / 15 / 31 (`WeatherBitmapRenderer` constants):
row 1 = large clock left (TextClock) + current condition icon right (bitmap);
row 2 = locale date left (TextClock) + `<place> <temp>°` right (bitmap);
row 3 = 5 equal forecast columns in the bitmap (day label, day icon,
`max°/min°`). Forecast icons are always the day variant; only the current icon
may use a night variant, and only for `CLEAR` and `PARTLY_CLOUDY`.

**Clock/date seam.** Clock and date are `TextClock` views in the layout with
`android:fontFamily="@font/pixelify_sans"`, bound through the small
`WidgetClockBinder` interface (`WidgetClock.kt`) implemented by
`TextClockWidgetClock`. The provider has one swappable `clockBinder`
reference. Clock uses fixed `HH:mm`; date uses
`android.text.format.DateFormat.getBestDateTimePattern(locale, "EEE d MMM")`
via `setFormat12Hour`/`setFormat24Hour` (German formats as `Di., 15. Dez.`).
This keeps the spike's open question isolated: if a real launcher drops the
font, swap the binder/layout for a bitmap clock without touching the weather
bitmap or tap logic.

**Weather bitmap, scaling and memory cap.** The weather part is one ARGB
bitmap drawn at 144×72 with Pixelify Sans, 16×16 icons decoded unscaled from
`drawable-nodpi`, antialiasing/filtering/dither/subpixel/linear text all off,
white text with a 1 native-pixel dark shadow (`#CC000000` offset +1,+1), and
transparent background. It is upscaled by an integer factor computed from all
four AppWidget options (`OPTION_APPWIDGET_MIN/MAX_WIDTH/HEIGHT`); the widget
implementation takes the smaller positive bound of min/max for each axis as
the guaranteed fit, defaults to 250×110 dp if absent. The bitmap is capped at
700 KiB (`WidgetSizing.MAX_BITMAP_BYTES`) to stay below the ~1 MB Binder
transaction budget (`144×72` at scale 4 = 663,552 bytes; scale 5 would be
1,036,800 bytes and is refused). Scale 4 is centered inside the launcher box
via `RemoteViews.setViewPadding`; the drag/clock layers use the same padded
box and row weights 26/15/31 so they align with the bitmap grid. At 250×110 dp
on 420 dpi (656×289 px) this renders a 576×288 px bitmap with 40 px side
padding and 1 px bottom padding.

**RemoteViews view restriction.** RemoteViews only inflates classes annotated
`@RemoteView`; plain `<View>` (and `Space`) is rejected at inflation
(`Class not allowed to be inflated android.view.View`). Transparent spacers
and tap overlays therefore use empty `<TextView>` elements with transparent
backgrounds. A Robolectric provider test inflates the real layout through
`RemoteViews.apply` to catch this class of launcher-only failure.

**Content description and accessibility.** `WeatherWidgetText.contentDescription`
builds the full weather text (place, current condition/temperature, all five
forecast days with max/min, stale status) and is set on the weather bitmap and
root view; tap overlays carry short descriptions (`Open alarm clock`,
`Open calendar`, `Open weather`). Weather text/row labels in the bitmap
localize today (`Heute` via `values-de`, `Today` default) and weekdays; the
content description uses localized current-day/weekday labels with English
condition words.

**Icons.** 15 placeholder 16×16 RGBA PNGs in `res/drawable-nodpi/`
(`ic_weather_<condition>_day.png` for all 13 conditions plus
`ic_weather_clear_night.png` and `ic_weather_partly_cloudy_night.png`) are
generated deterministically by `scripts/gen_placeholder_icons.py` (Pillow in
a user-local venv `~/tools/bitweather-icons-venv`). Each PNG carries a PNG
`Comment` chunk marking it as a placeholder; docs/ICONS.md documents the
palette, transparency, file names and Aseprite replacement workflow. The
Kotlin map in `WeatherIcons.kt` references the compiled drawable IDs, so
replacing files with the same names requires no code changes.

**Tap targets.** Transparent overlay `TextView`s on top of content use
`PendingIntent.getActivity(..., FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE)`:
clock → `AlarmClock.ACTION_SHOW_ALARMS`; date → `ACTION_VIEW` on
`content://com.android.calendar/time/<now ms>`; weather area → Breezy launch
intent if `org.breezyweather` or `org.breezyweather.debug` is installed and
enabled, otherwise `ConfigActivity`. Clock/calendar/weather launch intents are
resolved via `resolveActivity`; unresolved targets fall back to explicit
`ConfigActivity`. Manifest `<queries>` adds the clock intent action and the
calendar content URI authority alongside the existing Breezy package queries.

**Stale data and refresh.** The provider reads the data layer's existing
`weather_cache.json` and uses `Staleness.isStale` (> 3 h). Stale cached data
stays fully rendered and gets a small amber `STALE` marker in row 1 (between
clock and icon) plus a stale sentence in the content description; null cache
renders a `No data` / `No weather data` placeholder with the unknown icon
rather than an empty widget. `RefreshWorker` calls
`WeatherWidgetProvider.updateAllWidgets` after every refresh attempt, settings
changes redraw widgets immediately (`ConfigActivity`), and an inexact
15-minute `AlarmManager` tick redraws widgets so the stale marker updates even
in airplane mode/Doze; the receiver also listens for `TIME_SET`,
`TIMEZONE_CHANGED`, `DATE_CHANGED` and `LOCALE_CHANGED`.

**Config activity.** `ConfigActivity` keeps the previous debug screen (source
mode, Breezy access/grant/app settings, manual coordinates, refresh now,
active source, updatedAt, last error, raw snapshot JSON) and adds temperature
unit (`°C`/`°F`, stored in `SharedPrefsWeatherSettings`) and widget content
opacity (0–100 %, default 100 %). Because the widget background is required
to stay transparent, opacity applies to content (weather bitmap alpha and
TextClock text-color alpha) rather than drawing a background panel; the UI
hint says so. Changing unit/opacity/mode/coordinates updates the widget.

**Testing and snapshots.** Added Robolectric 4.16 as a test-only dependency
(MIT/Apache-2.0, OSI-approved; no runtime dependency added) plus
`testOptions.unitTests.isIncludeAndroidResources = true`. Robolectric uses
the cached API 35 android-all jar and native graphics on this Linux x86_64
host; native graphics works. `WeatherWidgetSnapshotTest` writes the four
required weather-bitmap fixtures plus a stale marker fixture to
`docs/screenshots/`; `FullWidgetPreviewTest` renders the whole inflated
RemoteViews layout for review. Both composite on dark `#0B1520` for
readability while the actual weather bitmap remains transparent. Provider,
tap-intent, sizing, unit conversion, icon mapping, content-description and
config-activity tests cover the logic. `docs/TESTING.md` is the manual
real-device checklist.

**Not verified on a real device.** All device/launcher claims above are
unverified: real RemoteViews inflation/sizing/option bounds, TextClock pixel
font in a real launcher (pending phone result), live clock/date
ticking, real clock/calendar/Breezy tap resolution and package visibility
queries, Binder bitmap memory safety on OEM launchers, real Breezy provider
and Open-Meteo network refresh, TalkBack output, opacity/shadow on real
wallpapers, and inexact alarm/Doze timing for the stale marker.

## 2026-12-15 - Launcher weather provider, placeholder font and legacy widget freeze (0.3.0)

**Version.** App version `0.3.0` (`versionCode = 3`); no tag/release.

**Launcher-facing provider (contract v1).** `WeatherDataProvider`
(`org.upbox.weatherwidget.data`, exported, read-only) implements the fixed v1
contract documented in [`PROVIDER.md`](PROVIDER.md):
`content://org.upbox.weatherwidget.data/v1/snapshot` returns 1 row with
column `"json"` (UTF-8) from the existing repository cache
(`files/weather_cache.json`), with `version: 1`, place name, ISO-8601
`updatedAt`, `stale` via the existing >3 h staleness rule, source
`"breezy"`/`"open-meteo"`, unit `"C"`/`"F"`, current/daily temperatures
rounded and converted with `TemperatureUnit.fromCelsius` (cache stays in
Celsius), existing `Condition` enum names and `font.nativePx = 8`; daily
keeps all cached entries (parsers require at least 5) and daily icons are day
variants. No cache yields an empty cursor with column `"json"`.
`.../v1/font` returns the placeholder TTF and
`.../v1/icon/<CONDITION>/<day|night>` returns the matching 16x16 PNG
(`night` returns the night PNG only for `CLEAR` and `PARTLY_CLOUDY` and
falls back to day for the other conditions, matching `WeatherIcons.current`).
Resources are served from app-private materialized files through
`openFile("r")`; other modes and unknown URIs/conditions/variants fail.
`insert`/`update`/`delete` throw. Missing permission throws
`SecurityException` both from the platform `readPermission` and an explicit
`checkCallingOrSelfPermission` check.

**Permission.** Manifest declares
`org.upbox.weatherwidget.permission.READ_WEATHER` with
`protectionLevel="dangerous"`, and English/German label and description
strings. `docs/PROVIDER.md` documents the client manifest
`<uses-permission>`, runtime request flow and the development command
`adb shell pm grant <CLIENT_PACKAGE> org.upbox.weatherwidget.permission.READ_WEATHER`
(client package, not bitweather), with explanation and revoke command.

**Change notifications.** `WeatherDataProvider.notifyChanged` calls
`notifyChange(content://org.upbox.weatherwidget.data/v1, null, false)`
(descendants enabled by default). It is called after every `RefreshWorker` attempt, after
manual **Refresh now** in `ConfigActivity`, and from every
`SharedPrefsWeatherSettings` setter (source mode, manual coordinates, last
Breezy place, last error, temperature unit, opacity).

**Placeholder font replacement.** `scripts/check_font_grid.py` (fontTools
4.69.1) checks all required glyphs (`0-9`, `A-Z`, `a-z`, `äöüÄÖÜß`, `°`,
`: . / -`), decomposes composites, instances variable fonts first
(`wght=400`) and computes the GCD grid of all outline points. Candidates
evaluated: Pixelify Sans (instanced, grid 1, nativePx 1000 - FAIL),
Silkscreen (grid 1 - FAIL), VT323 (grid 1 - FAIL), Press Start 2P (grid 125,
unitsPerEm 1000, nativePx 8, 1388/1388 points and 74/74 advances on grid -
PASS). Decision: replace Pixelify Sans with **Press Start 2P Regular**
(`app/src/main/res/font/press_start_2p.ttf`, OFL 1.1,
`licenses/PressStart2P-OFL.txt`), and set
`WeatherDataContract.FONT_NATIVE_PX = 8`. `scripts/check_font_render.py`
renders the test string with FreeType 2.13.2 (freetype-py 2.5.1), hinting off
and monochrome antialias off, at 8 px and 32 px; nearest 4x downsample equals
the 8 px render pixel for pixel (0 mismatches), and saves
`docs/font-preview.png`. Font resource references in the two widget layouts
and bitmap renderers were updated to `press_start_2p` as part of the font
replacement; replacement instructions for the maintainer's own grid font are in
[`FONT.md`](FONT.md).

**Legacy RemoteViews widget freeze.** The 4x2 clock + weather widget and the
4x1 Font test spike remain working and are marked **legacy/frozen** in README
and here. Reason: `RemoteViews` cannot use custom fonts reliably - the
bootstrap emulator (AOSP Launcher3, Android 16) showed the `TextClock` falling
back to the system default font while the bitmap half rendered the bundled
font (screenshot `docs/emulator-font-test.png`). The only
freeze layout change is `android:scaleType` from `fitXY` to `fitCenter` in
both `widget_weather.xml` and `widget_font_test.xml`. No new legacy widget
features were planned at that time; the provider was also consumed by
Wobblechair's native view, an integration that was later removed (see the
0.6.1 decision). Other required edits outside the layouts are the
provider/notify hooks and the font resource replacement above.

**Tests.** `WeatherDataProviderTest` (Robolectric) checks permission denial
(`SecurityException`) and grant, snapshot JSON contract keys/types/units/
sources and empty cursor, every condition day+night icon URI and the font URI
opening with valid PNG/TTF bytes and types, invalid icon paths, and
`notifyChange` on `content://org.upbox.weatherwidget.data/v1` after a
`RefreshWorker` run and after a settings change. Existing widget, data-layer,
config and snapshot tests remain.

**Not verified on a real device.** Real cross-package `ContentProvider`
permission enforcement and `adb shell pm grant`, real third-party client
`ContentResolver`/`openFile` access, provider-returned font rendering on a
real device, and the provider's appearance in a client app are unverified;
Robolectric tests and the APK manifest are the evidence in this run.

## 2026-12-17 - Extra weather values and precipitation window (0.5.0)

**Version.** App version `0.5.0` (`versionCode = 5`); additive to provider
contract v1. Names, URIs, permission and existing JSON keys are unchanged; all
new keys are optional and missing source values are omitted.

**New provider keys.** `snapshot.current` may carry `feelsLike` (converted to
the selected temperature unit), `humidity` (percent), `windSpeed` (always
km/h), `windDir` (degrees the wind comes FROM, variable wind omitted),
`pressure` (hPa at sea level) and `uv` (index). `snapshot.precip` carries
`probMax` (omitted if the source has no probability), `startsAt`, `endsAt` and
`ongoing` for the 12 hourly buckets starting with the current hour in the
place's time zone.

**Precipitation rule.** One pure function (`PrecipitationWindow.kt`, no
Android types): an hour is wet at `>= 0.1 mm`; `ongoing` is true when the
current hour is wet. If ongoing, `startsAt` is null and `endsAt` is the end of
the current wet run or null when it reaches beyond the window. If not ongoing,
`startsAt`/`endsAt` bound the first wet run or both are null when dry; a run
still wet at the window edge has an unknown (`null`) end. `probMax` is the
maximum hourly probability over the window. Table tests cover dry, first run
15:00–17:00, ongoing ending 14:00, ongoing beyond the window, missing
probability, hour boundaries/threshold and the 2026-03-29 `Europe/Berlin` DST
day.

**Sources.** Open-Meteo requests `apparent_temperature`,
`relative_humidity_2m`, `wind_speed_10m`, `wind_direction_10m`, `pressure_msl`,
`uv_index` with `wind_speed_unit=kmh`, and hourly
`precipitation,precipitation_probability` with `timeformat=unixtime` and
`timezone=auto` so hourly matching is unambiguous across DST. Breezy maps the
fields its data-sharing provider exposes (`sourceFeelsLike` /
`computedApparent`, `relativeHumidity`, `wind`, `pressure`, `uV`, hourly
`precipitation`/`precipitationProbability`) with unit checks and omits what is
missing. Provider serialization stays backward compatible; `docs/PROVIDER.md`
has an "Additive changes" section, and tests cover the old v1 parser without
the new keys plus legacy cache loading.

No new dependencies or assets. Real-device verification and release tagging
remain manual (debug emulator query evidence is recorded in the final report).

## 2026-12-17 - User-installable icon packs (0.5.0, part 2)

**Format v1.** An icon pack is pure data (PNG and JSON only, never code):
`pack.json` (`format: "bitweather-iconpack"`, integer `version: 1`, non-empty
`name`/`author`, required single SPDX `license` id), `weather/<CONDITION>_day.png`
and `_night.png` for all 13 `Condition` names at exactly 16×16, and 13 metric
icons `feels`, `humidity`, `precip`, `pressure`, `uv`, `wind_n`, `wind_ne`,
`wind_e`, `wind_se`, `wind_s`, `wind_sw`, `wind_w`, `wind_nw` at exactly 8×8.
Every PNG must be 8-bit RGBA non-interlaced, alpha only 0 or 255, at most 32
distinct opaque colours, strictly under 4096 bytes. Only optional root
README/LICENSE files are allowed beyond required files.

**Validation in two places.** `scripts/validate_iconpack.py` (Python 3 +
Pillow) prints PASS/FAIL per rule and file with plain-language fixes and exits
0 only if all pass. `IconPackValidator.kt` implements the same checks as pure
Kotlin (including a small PNG decoder) so the app can validate a folder picked
with `ACTION_OPEN_DOCUMENT_TREE` without storage permission and without adding
a dependency. `scripts/check.sh` validates both the built-in default pack and
the example pack. Unit tests cover a valid pack, missing file, wrong size,
anti-aliased alpha and more than 32 colours.

**Default pack and placeholders.** The old `drawable-nodpi/ic_weather_*` PNGs
were moved into `app/src/main/assets/iconpack/weather/` as
`<CONDITION>_day.png` / `_night.png`; night files for conditions other than
CLEAR/PARTLY_CLOUDY are placeholder copies of the day maps because contract v1
keeps the day fallback rule. New 8×8 hard-edged placeholder metric icons were
drawn and documented as placeholders in `docs/ICONS.md`.
`scripts/gen_placeholder_icons.py` generates both the default pack and
`docs/examples/iconpack-example/` (distinct mint/pink palette so the provider
can be proven to serve the installed pack).

**App, storage and provider.** Settings has an **Icon pack** entry with
Choose folder… (system folder picker) and Use default pack. A valid pack is
copied atomically to `files/iconpacks/custom/`; validation or storage errors
leave the previous active pack in place and are listed plainly in the screen.
The provider serves weather URIs unchanged and adds
`.../v1/icon/metric/<name>` (`openFile("r")`, MIME `image/png`), all from the
active pack; `notifyChange` fires on pack change. The example pack was installed
through the picker on the emulator, one icon queried through the provider, and
the settings screen screenshotted (`docs/screenshots/iconpack-settings.png`);
real-device verification remains manual.

## 2026-12-17 - Fixed checked font list and pack documentation (0.5.0, part 3)

**Fonts stay a fixed checked list.** `app/src/main/assets/fonts.json` lists
only fonts that passed both `scripts/check_font_grid.py` and
`scripts/check_font_render.py`. Entries carry `id`, `name`, `license`,
`gridUnit`, `upm`, `nativePx`, `monospace` and the asset paths of the TTF and
its OFL text in the same folder. Press Start 2P remains the default
(`press-start-2p`, OFL-1.1, gridUnit 125, upm 1000, nativePx 8, monospace
true). Silkscreen and VT323 were re-downloaded and re-checked on 2026-12-17:
both have grid unit 1 (trivial integer lattice), so both fail the grid check
and the render script stops at the grid check; neither is bundled. Their
reasons are recorded in `docs/FONT.md`. No non-OFL/OSI font is included and
users cannot add fonts yet.

**Bundling and licences.** The Press Start 2P TTF moved from
`app/src/main/res/font/` to `app/src/main/assets/fonts/press_start_2p.ttf` so
its OFL text can sit next to it (`PressStart2P-OFL.txt`); an identical copy
remains in `licenses/`. `scripts/check_fonts.py` verifies the JSON against the
TTF files, licence texts, monospace advances and the `analyze_font` output of
the grid checker; `scripts/check.sh` runs it.

**Settings and provider.** The settings screen has a **Font** entry populated
from `fonts.json` only. The selected id is stored in
`SharedPrefsWeatherSettings.fontId`, with resolution falling back to the
default. `.../v1/font` serves the active TTF from assets; `snapshot.font`
keeps `nativePx` for the active font and adds optional `id` and `monospace`;
a font change calls `notifyChange`.

**Pack documentation.** Added `docs/PACKS.md` (data-only overview: icon packs
supported, fonts fixed), `docs/ICONPACK_FORMAT.md` (exact format v1 spec for AI
agents with the mandatory `python3 scripts/validate_iconpack.py <folder>` loop
and feedback rule, not lowering rules), and `docs/ICONPACK_HOWTO.md` (plain
guide with copy-and-paste prompt, transfer path, install steps, error meanings
and licence note), all linked from `README.md`. The example pack gained a
`LICENSE` file; `scripts/check_iconpack_docs.py` and `PackDocsTest` prove every
file named in `ICONPACK_FORMAT.md` exists in the example pack.

**Verification.** `scripts/check_font_grid.py` and `check_font_render.py` PASS
on Press Start 2P (0 mismatched pixels) and FAIL on Silkscreen and VT323.
Unit tests cover the font catalog consistency (including match with
`scripts/check_fonts.py` output), active font snapshot/URI and notifications,
settings font list, and doc/example pack file consistency. Emulator font-list
screenshot is `docs/screenshots/font-list.png`; real-device rendering with the
selected font remains unverified.

## 2026-12-17 - Place search, forecast length, legacy widget removal and first release prep (0.4.0)

**Version.** App version `0.4.0` (`versionCode = 4`); no tag/release yet.

**Place search and settings migration.** The manual latitude/longitude inputs
in the settings screen are replaced by a city search backed by the Open-Meteo
Geocoding API (`https://geocoding-api.open-meteo.com/v1/search`, `language` from
`Locale.getDefault().language`, no API key). Picking a result stores its name,
admin area, country, latitude and longitude. An **Advanced** section remains
for raw coordinates plus a user-editable display name. Existing settings are
migrated once on first start of `SharedPrefsWeatherSettings`: legacy manual
coordinates are preserved, custom coordinates get a `"lat, lon"` display name
formatted with 2 decimals, and missing/default coordinates become Berlin
(`State of Berlin`, `Germany`). Snapshot `place` is always human-readable and
never the legacy literal `"Manual"`: both the repository and the provider
encoder normalize blank/`"Manual"` names to coordinates with 2 decimals. This
does not change any provider contract names or URIs.

**Forecast length.** Open-Meteo now requests `forecast_days=8` instead of 7 and
the provider continues to pass every cached daily entry through unchanged. The
contract minimum stays `daily has >= 5 entries`; Open-Meteo snapshots carry 8
entries, leaving at least 7 after a full day of stale data. Documented in
`docs/PROVIDER.md` without changing names or URIs.

**Legacy RemoteViews widget removed (2026-12-17).** The 4x2 clock/weather
widget, the 4x1 Font test spike widget, their providers/receivers, layouts,
appwidget-provider XML, supporter classes, tests, snapshots, legacy screenshots
and legacy-only docs (`SPIKE.md`, `TESTING.md`) were removed completely. Reason:
the RemoteViews widgets could not render the bundled pixel font reliably in
`TextClock` (the 0.3.0 freeze evidence); the contract v1 provider was then
consumed by Wobblechair's native view, an integration that was later removed
(see the 0.6.1 decision). Placed widgets of older versions
disappear after the update because the launcher drops widgets whose provider
no longer exists; this is noted in `CHANGELOG.md`. The provider still serves
the same placeholder icons and Press Start 2P font, so `WeatherIcons.kt` and
the font/icon docs remain.

**Release preparation (nothing published).** `CHANGELOG.md` covers 0.1.0 to
0.4.0 in Keep a Changelog format. `.github/workflows/release.yml` triggers only
on pushed `v*` tags, runs lint/tests and `assembleRelease` with the four
`BITWEATHER_*` GitHub secrets as environment variables, renames the APK to
`bitweather-<version>.apk` for Obtainium and creates a **draft** GitHub release
with the matching CHANGELOG section as notes. `app/build.gradle.kts` reads the
same four environment variables for release signing; a release build without
them fails with a clear Gradle error and never falls back to the debug key.
`docs/RELEASE.md` documents keytool keystore creation (every option explained),
KeePassXC storage, `gh secret set` for the four secrets, tagging and Obtainium.
No keystore, secrets, tags or releases were created and the workflow was not
run; it was checked locally with `actionlint`.

## 2026-12-17 - Standalone pixel-art widget (0.6.0)

**Version.** App version `0.6.0` (`versionCode = 6`); no tag or release. The
contract v1 ContentProvider (authority, permission, snapshot JSON, font/icon
URIs, notifications) is unchanged; its source file is untouched and the
existing compatibility tests still pass.

**Why a standalone widget.** bitweather must work on its own in any launcher;
the optional contract v1 provider is not needed by the widget. The widget
therefore renders its own complete scene in one `RemoteViews` bitmap instead
of relying on `TextClock` (whose bundled font was lost on the legacy test
launcher) or standard `TextView`s.

**Rendering architecture.** `BitweatherWidgetProvider` renders one exact-size
ARGB_8888 bitmap with `WidgetBitmapRenderer` and sets it on the single
`ImageView` in `res/layout/widget_bitweather.xml`; transparent overlay views
provide tap zones. Text uses the active checked font asset (`Press Start 2P`,
`nativePx = 8`) at integer multiples of `nativePx`, with `isAntiAlias = false`,
filter/subpixel/linear/dither flags off and a fixed 1 px shadow drawn as a
second pass with the same non-antialiased paint. Weather icons (16x16) and
metric icons (8x8) are upscaled by an explicit nearest-neighbour pixel loop
(`PixelScaling.scaleNearestPixels`) using whole factors only. The layout
planner assumes the verified monospace 1em advance of Press Start 2P and
reserves the shadow pixel in every fit check, so tests can prove zero clipping.

**Exact widget size.** `WidgetSizing` converts launcher options to pixels with
the device density. Launcher3 unions portrait and landscape profile sizes into
min/max bounds, so portrait uses (minWidth, maxHeight) and landscape uses
(maxWidth, minHeight). For zero options see "Unknown widget size" (2026-12-29);
before Android 12 they fall back to 250x110 dp. Because Launcher3's
first-add permission flow otherwise drops the bind size options, an invisible,
immediately finishing `WidgetConfigActivity` trampoline is declared as the
widget configure activity; after its result Launcher3 calls
`updateWidgetSizeRanges`, so a widget added from the widget list also receives
its real cell size at once. (Pinning from the app does not, see "Unknown widget
size".) On the API 36 `upbox-nogms` emulator a 4x2 widget reported
382x187 dp at 420 dpi (1003x491 px, about 1.97 MB ARGB); the RemoteViews update
succeeded and the bitmap is crisp at 1:1 without IPC errors. The emulator
also confirmed a fresh add through the permission dialog immediately produced
the full 1003x491 bitmap.

**Layout and text scales.** Rows are fractions of the content height with outer
padding 4 dp, row gap 2 dp and inner gaps 1-2 dp: with detail row 31/21/15/33
percent (row 1, row 2, detail, forecast), without detail 34/24/42 percent.
Preferred text multiples of `nativePx` (8 px) are:

| Text size | Clock | Row 2 (date/place) | Detail | Forecast | Stale |
|---|---:|---:|---:|---:|---:|
| Compact | 5x (40 px) | 3x (24 px) | 2x (16 px) | 2x (16 px) | 2x (16 px) |
| Standard (default) | 6x (48 px) | 4x (32 px) | 3x (24 px) | 3x (24 px) | 3x (24 px) |
| Large | 8x (64 px) | 5x (40 px) | 4x (32 px) | 4x (32 px) | 3x (24 px) |

Every role steps down by whole `nativePx` multiples until it fits the
available width and height; ellipsis is only a last-resort fallback. These
preferred values remain the Press Start 2P reference and the upper limits for
Large; since 2026-12-30 Compact, Standard and Large choose their effective
steps as described in "Text size changes the text" below (Compact since
2026-12-31 keeps at least 7 dp cap height). Standard
bumps the detail row from the old 2x (16 px) launcher value to 3x (24 px) with
24 px metric icons (scale 3 of 8x8); Compact icons follow their effective text
steps and keep the Standard icon when the text step equals Standard. How the
detail row gives way in narrow widgets, its minimum text size and the wording
of the precipitation value are described in "Readable detail row" (2026-12-29).
Current weather icon scale is at most 6 (96 px) and forecast icon scale at most
4 (64 px), always bound by row height/width. The first four detail slots are
fixed, the fifth is optional. Defaults are Feels like, Humidity, Wind,
Precipitation and Pressure. Feels-like includes the degree sign; wind shows
localized compass labels plus km/h or Beaufort; UV/pressure are rounded
integers.

**Settings.** `SharedPrefsWeatherSettings` stores the detail switch, five slot
keys, wind unit and text size, falling back per slot to defaults. The
`ConfigActivity` has a localized **Widget display** section (Detail row,
Slot 1-5 Spinners, Wind unit, Text size). Every setting setter still notifies
the v1 provider and now also calls `BitweatherWidgetProvider.updateAllWidgets`
immediately; icon pack install/reset, font changes, refreshes and settings
changes all redraw placed widgets. German and English resources are tested.

**Tap zones.** Transparent views over the bitmap map to immutable
PendingIntents: clock -> `AlarmClock.ACTION_SHOW_ALARMS` (requires
`com.android.alarm.permission.SET_ALARM`), date -> calendar time URI (tries
the AOSP `time/epoch` MIME type first, then plain URI), place/temperature ->
bitweather `ConfigActivity`, forecast columns -> explicit Breezy package
`<package>.ACTION_SHOW_DAILY_FORECAST` with `DAILY_INDEX` mapped from the
column's date to its original index in the full daily list (past days still
occupy indexes). Package resolution prefers `org.breezyweather`, then
`org.breezyweather.debug`; when neither is installed a broadcast fallback
shows a toast and opens bitweather settings. On the emulator with Breezy
Weather installed, tapping the Thursday column opened Breezy on 17 Dec and
tapping Friday opened it on 18 Dec, confirming date-mapped indexes end to end.

**Clock freshness and battery.** (Replaced on 2026-12-29, see the last
section.) The manifest provider handles `TIME_SET`,
`TIMEZONE_CHANGED`, `DATE_CHANGED`, `LOCALE_CHANGED`, `SCREEN_ON`, resize and
a custom minute tick. Because `ACTION_SCREEN_ON`/`ACTION_TIME_TICK` are not
delivered to manifest receivers, `WidgetClockTicker` also registers a dynamic
receiver while the app process is alive for exact `ACTION_TIME_TICK` updates
only when `PowerManager.isInteractive()` is true, plus screen on/off. A single
one-shot, non-wakeup `AlarmManager.RTC` alarm at the next minute boundary is
kept as a fallback if the process was killed: it never wakes a sleeping device
and fires on the next wake (for example screen on). A minute tick while the
screen is off performs no widget redraw or I/O and only reschedules the next
non-wakeup check. Battery impact is therefore zero minute wakeups and no work
while the screen is off; with the screen on, the widget renders one local
cached-snapshot bitmap per minute and no network requests.
`BitweatherApplication` also redraws widgets when the app process starts or
its configuration changes (for example an app-specific locale), closing the
gap for configuration-only changes.

**Verification.** Unit and Robolectric tests cover nearest-neighbour scaling,
exact-size bitmap pixels with no antialiasing and exact icon block copying,
zero clipping and no overlaps at 4x2/5x2/5x3 across all text sizes and both
locales, Compact/Standard/Large scales, German/English strings and labels,
Breezy index mapping and intents, clock ticker scheduling, widget settings UI
and the unchanged provider contract. Emulator verification used the
`upbox-nogms` AVD (Android 16 / API 36, 1080x2400, 420 dpi, Wobblechair debug
launcher as test host—not an embedded bitweather integration—and installed
Breezy Weather) with screenshots and rendered bitmap crops
saved only under the ignored `out/` directory: full-size placement, crisp
textures, 24 px Standard detail row, Large scaling, detail row off, stale
`veraltet` marker, German and English UI/widget, clock/date/place/forecast
taps, Breezy date-mapped forecast opening, minute updates, time/timezone
broadcasts, screen-off catch-up and live resizing (4x2 1003x491 and 4x3
1003x753, about 3.0 MB ARGB, both updating without RemoteViews IPC errors)
were checked. Real-device verification on a real phone remains manual.

## 2026-12-20 - Standalone docs alignment, widget accessibility and 0.6.1

**Standalone app and provider kept on purpose.** bitweather is documented as a
standalone app with a home-screen widget; the launcher Wobblechair no longer
embeds bitweather and that integration was removed. The contract v1
`ContentProvider` (`org.upbox.weatherwidget.data`,
`org.upbox.weatherwidget.permission.READ_WEATHER`, snapshot/font/icon URIs and
JSON keys) is kept on purpose and unchanged: it is an optional, stable
interface other apps can use to read bitweather's cached weather snapshot, font
and icons without depending on bitweather's widget or UI. The standalone widget
renders directly from the cache and needs no provider permission. No provider
name, URI, permission or JSON key was changed.

**Widget accessibility.** Because the complete widget scene is one bitmap,
TalkBack cannot read text nodes. `WidgetBitmapRenderer` now resolves localized
plain-text descriptions for the widget root/bitmap and every tap zone: clock,
date, place/temperature, detail row and each forecast day (for example
"Forecast Friday: high 5 degrees, low -1 degrees, cloudy"; German "Vorhersage
Freitag: Höchstwert 5 Grad, Tiefstwert -1 Grad, bewölkt"). English and German
resources cover the action hints, weather conditions, spoken degrees and
forecast wording; `BitweatherWidgetProvider` sets the same descriptions on both
detail/no-detail tap layers so no zone is unlabeled. Robolectric tests render
the real resources in English and German and check the root and every tap zone
has a non-empty localized description.

**Version and screenshots.** App version `0.6.1` (`versionCode = 7`). Six
emulator home-screen screenshots with real weather data at 4x2, 5x2 and 5x3 in
English and German system language (Standard text size, detail row on) are
committed under `docs/screenshots/`, with per-screenshot size, language,
visible text and clipping/mixed-language statements in
`docs/screenshots/README.md`. Real-device verification remains manual.

## 2026-12-20 - More checked fonts, built-in icon packs, widget colour/outline (0.7.0)

**Checked fonts.** Micro 5 (`Micro5-Regular.ttf`, OFL 1.1, `unitsPerEm 1650`,
grid 150, `nativePx 11`, proportional) and Jersey 15 (`Jersey15-Regular.ttf`,
OFL 1.1, `unitsPerEm 1350`, grid 50, `nativePx 27`, proportional) from
`github.com/google/fonts` (`ofl/micro5`, `ofl/jersey15`) were re-checked with
the unchanged `scripts/check_font_grid.py` and `scripts/check_font_render.py`
on 2026-12-20. Both passed grid (954/954 and 2032/2032 points) and render
(native vs 4x nearest downsample: 0 mismatched pixels). Their OFL texts sit
next to the TTFs and in `licenses/`; `snapshot.font.id`, `font.nativePx`,
`font.monospace` and `/v1/font` follow the selected checked font. Press Start
2P stays the default; no check was loosened and no new candidate failed.

**Font-independent layout.** `WidgetLayoutPlanner` now takes a
`WidgetTextMetrics` provider; the renderer supplies `AndroidTextMetrics` built
from the same non-antialiased Paint/typeface used for drawing, so proportional
advances, ascenders, descenders and negative left bearings (Micro 5 reaches
-1 px left/below at nativePx 11; Jersey 15 descends 4 px at nativePx 27) are
measured instead of assuming `length * px`. Text remains at whole multiples of
`nativePx` and icons at integer nearest-neighbour scales. Candidate multiples
step down (and the optional fifth detail slot hides) before anything clips.
The sizing test covers every checked font × Compact/Standard/Large ×
4x2/5x2/5x3 × English/German at canonical test sizes and actual launcher cell
sizes (108 renders) with pixel scans proving alpha only 0/255 and no ink
outside widget rows; step-down combinations are recorded in `docs/FONT.md`. Micro 5 never steps down on the canonical sizes; Jersey 15
steps down on 4x2/5x2 and on 5x3 Large as tabulated; Press Start 2P only steps
down on Large 4x2 (forecast 4→3 and the fifth detail slot hides).

**Icon pack variants.** `scripts/gen_placeholder_icons.py` now writes three
built-in packs from the exact same 39 shapes: colour `bitweather default`
(`assets/iconpack`), white one-colour `bitweather mono` (`assets/iconpack-mono`)
and outline-free dark `#0B1520` one-colour `bitweather dark mono`
(`assets/iconpack-dark`). All pass `scripts/validate_iconpack.py` and the
Kotlin validator; `scripts/check.sh` validates all three plus the example.
`IconPackStore` selects built-in ids `default`/`mono`/`dark` or installed
`custom` while keeping the installed folder on disk; legacy `default`/`custom`
stored selections keep working and unknown ids fall back to default. Settings →
Icon pack lists all built-in packs, the installed pack (or disabled "none") and
Choose folder.

**Widget colour and outline.** Settings persist text colour (presets white,
black, amber, green, cyan, pink plus validated `#RRGGBB`; alpha forced 0xFF),
icon colour (`original` or `text`, recolouring non-transparent icon pixels
while preserving alpha), and outline (`off`, `shadow`, `outline`). Shadow and
outline use exactly one scaled font cell (`textPx / nativePx` bitmap pixels)
wide, hard-edged at alpha 0/255, with contrast colour chosen by relative
luminance between black and white. Layout reserves one cell at right/bottom
for shadow and one cell on all sides for outline, so decorations never clip.
Default appearance remains white text, original icon colours and shadow.

**Verification and screenshots.** Unit/Robolectric tests cover hex parsing and
validation, presets, contrast choice for black/white text, alpha-preserving
recolouring, exact one-cell outline/shadow geometry and pixels at every scale,
zero anti-aliasing with outline on, UI persistence, built-in pack
validation/selection and provider font switching. Eight emulator screenshots
(three fonts × 4x2/5x2 English plus black text with outline on a light
`#EEF2F6` wallpaper and white text with shadow on a dark `#0B1520` wallpaper)
are committed with per-image visible texts and clipping/readability statements
in `docs/screenshots/README.md`; all are legible and unclipped. Real-device
verification remains manual. App version `0.7.0` (`versionCode = 8`), contract
v1 unchanged otherwise.

## 2026-12-20 - More widget settings: rows, forecast days, formats, pressure, tap targets (0.8.0)

**Version.** App version `0.8.0` (`versionCode = 9`); no tag or release. The
contract v1 ContentProvider (authority, permission, URIs, snapshot JSON,
notifications) is untouched.

**Settings model and migration.** `WidgetDisplaySettings` gains
`clockRowEnabled`, `dateRowEnabled`, `forecastRowEnabled`, `forecastDays`,
`dateFormat`, `timeFormat`, `pressureUnit`, `clockTapTarget` and
`dateTapTarget`; all default to the 0.7.0 look. `SharedPrefsWeatherSettings`
stores them under additive `widget_*` keys and `fromStored` falls back per
field. Existing 0.7.0 preferences are read unchanged, so a migration test
seeds 0.7.0 keys and proves detail slots, wind unit, text size, colours,
outline, font, unit, opacity, mode and place survive while the new settings
take their defaults. `resetWidgetDisplaySettings()` removes only widget
display keys (rows, forecast days, formats, units, tap targets, detail slots,
wind unit, text size, colours, outline) and calls `notifyChanged` once; data,
font and icon-pack settings stay.

**Rows and layout planner.** The planner accepts clock/date/detail/forecast row
switches. With all four rows on it keeps the established 31/21/15/33 percent
heights so the default screenshots are unchanged. Whenever rows are hidden it
allocates the usable height in whole `nativePx` font cells from the role
weights (31/21/15/33 with the detail row, 34/24/42 without), with the freed
height redistributed proportionally in integer cell steps. Deterministic layout
tests iterate every one of the 16 row combinations at 4x2 (864×420), 5x2
(1080×420) and 5x3 (1080×630) for Press Start 2P and Micro 5, checking zero
clipping, whole-cell row heights, integer text multiples, no overlaps and
pixel alpha only 0 or 255 with ink only inside visible rows. With all rows off
the planner returns one centered content row containing `bitweather` plus the
normal `stale`/`veraltet` marker when stale (and no marker when fresh).
Hidden rows contribute empty placements and no bitmap ink; tap-overlay row
containers are also hidden in both detail/no-detail layers.

**Forecast days.** `WidgetForecast.slots(daily, today, count)` and
`BreezyForecastIntents.targets(..., count)` support 3, 4 or 5 columns (default
5), still skipping dates before today while retaining each entry's original
daily index for Breezy `DAILY_INDEX` taps. The planner lays the selected count
out as equal columns filling the content width; the provider hides trailing
tap columns so 3 columns get three full-width tap zones. A test renders 3, 4
and 5 columns without clipping.

**Date and time formats.** `WidgetDateFormat` holds skeletons:
`EEE d MMM` (weekday and day-month, default), `d MMM` (day-month only) and
`Md` (numeric). The renderer calls `DateFormat.getBestDateTimePattern(locale,
skeleton)` with the widget locale. Robolectric tests assert English outputs
(`Thu, Dec 17`, `Dec 17`, `12/17`) and German outputs (`Do., 17. Dez.`,
`17. Dez.`, `17.12.`). `WidgetTimeFormat` is `SYSTEM` (uses the device
24-hour setting), `HOUR_12` or `HOUR_24`, resolved in the renderer and used
for both the clock and detail-row precipitation times; tests cover 12 h/24 h
in English and German and the system override.

**Pressure unit.** `PressureUnit.convertFromHpa` is the single pure conversion
(HPA identity, INHG × 0.029529983071445, MMHG × 0.750061683). Formatting is
whole hPa/mmHg and two-decimal inHg localized (for example `760` and `29,92`).
The detail row pressure slot uses the selected unit; tests cover known
conversions, both decimal separators, detail formatting with MMHG/INHG, and
that Fahrenheit and Beaufort still work.

**Tap targets.** Clock and date taps default to the existing system intents
(`AlarmClock.ACTION_SHOW_ALARMS` / calendar time URI with ConfigActivity
fallback). Settings offer "System default" plus installed launchable apps from
`PackageManager.queryIntentActivities` for `ACTION_MAIN`/`CATEGORY_LAUNCHER`,
backed by a manifest `<queries>` intent entry; `QUERY_ALL_PACKAGES` is neither
declared nor used. The flattened `ComponentName` is stored in preferences. On
each widget build the stored component is resolved through
`getActivityInfo`/`resolveActivity`; if the app was uninstalled (or the stored
value is malformed) the tap falls back to the system default. Tests list a
fake launchable activity, launch it explicitly from clock/date pending intents,
show RemoteViews clicks start the chosen components, then remove the package
and prove fallback to system alarm/calendar and finally ConfigActivity. Place
and forecast taps stay unchanged.

**Reset UI.** The settings screen adds a **Reset display settings** button in
the widget display section that opens a confirmation dialog; negative keeps
changes, positive resets and re-syncs every control. German and English strings
are present for all new labels, options and dialogs.

**Verification and limits.** `scripts/check.sh` passes (lint, all unit tests,
debug APK). Emulator screenshots cover forecast row off, 3 forecast days,
12 h clock, mmHg detail and a chosen installed app as clock tap target with
`adb shell dumpsys activity` evidence; per-image visible text and clipping
statements are in `docs/screenshots/README.md`. Real-device launcher/package
visibility behavior for the `<queries>` app list and OEM system-default intents
remain manual verification.

## 2026-12-21 - Readability and layout fixes from screenshot review (0.8.1)

**Version.** App version `0.8.1` (`versionCode = 10`); no tag or release. The
contract v1 ContentProvider is untouched.

**Icon decoration.** `WidgetBitmapRenderer` gives every widget icon the same
hard-edged one-font-cell decoration as text: a drop shadow at +cell/+cell for
Shadow or a one-cell eight-neighbour ring for Outline, using a contrast colour
chosen automatically from the icon's own opaque colours (black for pale default
packs, white for the dark mono pack; tinted "same as text" icons use their
tinted colour). `WidgetIconPlacement` carries the decoration cell/mode and its
bounds include the decoration; the planner reserves that footprint in row 1,
detail slots and forecast columns. Pixel-exact tests cover default, dark and
tinted packs and verify the asymmetric case where black text Outline uses a
white text outline but default icons still use a black icon outline so pale
clouds stay visible on `#EEF2F6`.

**Layout planner.** Visible row blocks are tightened to their rendered content
bounds and all free height is distributed as equal vertical gaps above, between
and below them (integer remainder split between top/bottom margins). This
replaces the 0.8.0 behaviour that stretched remaining row heights by role
weights, which produced uneven visual gaps when rows were hidden; rows never
touch the bitmap edge while free height exists. Tests iterate all 16 row
combinations at 4x2, 5x2 and 5x3 across all three fonts and check equal gaps,
non-overlap and edge clearance.

**Micro 5 line pitch.** Forecast text lines use a pitch of at least measured
ink height plus one font cell, including the no-icon case; tests cover 4x2,
5x2 and 5x3. Micro 5 remains bundled and visible; at 4x2 it stays a small,
dense pixel font by design, which is reported plainly with before/after images.

**Default outline and migration.** New installs default to Shadow; Off, Shadow
and Outline stored by existing users are preserved, verified by
`SettingsMigrationTest`.

**Readability gate.** `scripts/readability_report.py` now exits non-zero below
WCAG contrast 3.0 and is invoked by `scripts/check.sh`. Element contrast is the
better of contrast against the background and against the element's own
outline or shadow (multi-colour icons take the minimum across icon colours);
the definition is in `docs/TESTING.md`. Eighteen new default-settings goldens
cover black, white and mid-grey (`#808080`) backgrounds for all three fonts at
4x2 (864×420) and 5x3 (1080×630). All existing goldens pass; no image or
threshold was excluded. Affected widget goldens were re-recorded for the new
layout and icon decorations (settings screen goldens unchanged).

**Screenshots and evidence.** Emulator captures on the `upbox-nogms` AVD
(0.8.1 debug APK, real cached Breezy snapshot for Berlin, English/German
widget locales) refreshed `widget-black-outline-light.png` (light `#EEF2F6`
wallpaper), `widget-4x2-de.png` (German 4x2 on a bright/dark wallpaper),
`widget-080-forecast-row-off.png` (5x3 dark wallpaper) and
`widget-micro5-4x2-en.png`; before/after images and the minimum-contrast
before/after table are committed in `docs/REPORT-0.8.1.md`, with per-image
visible-text and icon statements in `docs/screenshots/README.md`. Real-device
rendering remains manual.

## 2026-12-22 - Tap-time Breezy date, Outline default and edge gate (0.8.2)

**Version.** App version `0.8.2` (`versionCode = 11`); no tag or release.
Contract v1, `READ_WEATHER` and provider URIs/JSON are unchanged.

**Breezy forecast tap date.** The widget stores only the column's ISO snapshot
date. A new non-exported translucent `BreezyForecastTapActivity` receives
`EXTRA_COLUMN`/`EXTRA_DATE`; at tap time it reads Breezy's provider with the
same variant/location/weather selection as `BreezySource` (shared
`BreezyProviderAccess`), decompresses the raw JSON and maps each raw
`daily[].date` into the location's timezone without filtering entries (unlike
`BreezyParser`, which drops entries without temperatures). It sends the first
matching raw index, or `-1` for missing dates, provider/permission errors or a
query exceeding 1000 ms (limit replaced on 2026-12-29, see the last section). The installed Breezy Weather 6.2.3 source
(`cf26da4c6b396a6afda796552e999686a59d99cd`) maps `-1` to `todayIndex ?: 0`
in `DetailsViewModel.kt` lines 96–102 (`Weather.kt` lines 56–59 define
`todayIndex`). Tests assert the local date behind each returned index for raw
lists starting yesterday/today/two days ago, an entry without temperature,
missing date, permission denial, timezone boundary, timeout, unreadable
provider, current-position location selection and activity forwarding. If
Breezy is not installed the existing broadcast fallback/toast/settings
behaviour is unchanged.

**Outline default and layout impact.** Users without a stored outline choice
default to `OutlineMode.OUTLINE` (eight-neighbour one-font-cell ring); stored
Off/Shadow/Outline values are preserved and Shadow remains selectable. Layout
impact compared with Shadow: Micro 5 Large 4x2/5x2 forecast text steps 4→3
multiples; Jersey 15 4x2/5x2 detail texts step 2→1; Jersey 15 5x3
Standard/Large forecast text steps 3→2. Outline hides no additional detail
slot or forecast icon compared with Shadow anywhere tested.

**Edge readability gate.** `WidgetBitmapRenderer.render(..., collectInkMasks =
true)` records foreground-only ink masks for every text run and icon from the
layout plan; screenshot tests write per-golden metadata, assembled by
`scripts/assemble_readability_manifest.py` into
`screenshots/roborazzi/readability_manifest.json`. `scripts/readability_report.py`
measures, per element, every ink-pixel side bordering non-ink against its
neighbour in the final composed PNG; score is the share of sides with WCAG
contrast >= 3.0 and every element needs >= 95%. Icons use the union of opaque
icon pixels so only the outer silhouette counts. The 18 default-settings matrix
goldens (3 fonts × 4x2/5x3 × black/white/#808080) all pass (text 100%, icons
96.9–100%). `scripts/readability_negative_test.py`, run by `scripts/check.sh`,
generates and checks three failing fixtures with the real renderer: Shadow on
white; Outline with the main icon undecorated on white (fails only
`currentIcon`); Outline with one forecast icon undecorated on white (fails only
`forecast[0].icon`). The old colour-only calculation is removed and the
historical 0.8.1 contrast table is marked misleading/superseded in
`docs/REPORT-0.8.1.md`.

**Small fixes.** Main screen version line uses `BuildConfig.VERSION_NAME`
(`Version 0.8.2`, no feature list), tested by `MainActivityTest`. Precipitation
text is computed with `WidgetRenderState.nowMillis`: passed end hides times but
keeps the probability; passed start with future end shows ongoing; fixed-clock
tests cover the boundaries. (The wording changed on 2026-12-29, see "Readable
detail row".)

**Goldens and docs.** Roborazzi goldens re-recorded only for the intended
default Outline change (all default-style widget goldens, the 18 readability
matrix goldens and settings screens) plus the new manifest; explicit
outline/shadow style goldens remain unchanged. `docs/REPORT-0.8.2.md` contains
the matrix score table, white before/after images for all three fonts, layout
impact and golden list; `docs/TESTING.md` is corrected; affected emulator
screenshots in `docs/screenshots/` are refreshed with text-and-icon statements.
Real-device rendering and Breezy provider interaction remain unverified on a
physical device.

## 2026-12-29 - Readable detail row

**Problem.** The precipitation value took the width it needed (`40% -22:00`)
and every other value paid for it: the whole row shrank to one text size that
fitted five equal slots. In a matrix of 10,368 combinations (3 fonts, 6 widget
sizes, 4 densities, English/German, 12/24 h, 3 sets of values, 12 precipitation
states) 3,630 rows had digits below 0.81 mm, 222 lost the precipitation value
while rain was on or expected, and 144 were empty. `-22:00` could also be read
as a negative number.

**Wording.** `PrecipitationText.kt` is the only place that decides how the value
reads; the layout only sees a long and a short form. Texts are in
`widget_precip_*` in `values/` and `values-de/`:

| State | 12 h | 24 h | German, 24 h |
|---|---|---|---|
| Nothing known | `--` | `--` | `--` |
| No precipitation expected, or already over | `40%` | `40%` | `40%` |
| Now, end known | `until 10 PM` | `until 22:00` | `bis 22 Uhr` |
| Now, end unknown, probability known | `90% now` | `90% now` | `90% jetzt` |
| Now, end unknown, probability unknown | `now` | `now` | `jetzt` |
| Later | `60% from 11 PM` | `60% from 23:00` | `60% ab 23 Uhr` |
| Later, short form or probability unknown | `from 11 PM` | `from 23:00` | `ab 23 Uhr` |

A window whose start has passed since the last update counts as "now", one
whose end has passed only keeps its probability, and if that is missing too,
`--` remains. The end of precipitation that has not begun is not shown. A clock
time stays true when a redraw comes late, unlike a countdown. The screen reader
says the same in full words ("Precipitation until 10 PM", "Niederschlag ab 23
Uhr, zu 60 Prozent wahrscheinlich"). Provider contract v1 is unchanged: the
wording only exists in the widget.

**Minimum text size.** `WidgetDetailRowPlanner.MIN_CAP_HEIGHT_DP` = 5.1 dp
(0.81 mm) for digits and capitals, without the outline:

- 5 arc minutes is the letter height that 20/20 vision just resolves; 20/25
  vision needs 6.25 arc minutes.
- Times 1.3 for reading at a glance instead of deciphering gives 8.1 arc
  minutes. **The factor 1.3 is an assumption**, not a measured value.
- At 34.2 cm, the mean of the two phone viewing distances measured by Bababekova
  et al. 2011 (36.2 cm for text messages, 32.2 cm for web pages), this is
  0.81 mm or 5.1 dp.

The planner rounds it to the nearest whole pixel (14 px at 440 dpi, 15 px at
480 dpi). dp follow the density a device reports, so the size in mm is only as
exact as that value. The minimum applies to the detail row. The forecast row can
still be smaller with Micro 5 and Jersey 15.

**Stable rows and icons.** The height of the detail row, its icon size and icon
outline are planned with all texts the configured values can show in any weather
(`WidgetDetail.referenceTexts`), not with the current ones. For the same widget
size, font and settings the clock, date and forecast stay where they are and the
icons keep their size when the weather changes. The price is that some
combinations use 16 px icons all the time, because 24 px would not leave enough
room for the longest values. The text size itself may change with its length.

**Giving way.** Every value gets the width it needs; equal slots are kept when
all values fit them. When the row is too narrow, in this order: the optional
fifth value goes, then the short form of the precipitation text is used (the
percentage in front of a time goes for a later time; for rain now without a
known end the word `now` goes and the percentage stays), the text shrinks to
the minimum, and then whole values go from the last slot forward. Precipitation
stays while it is on or expected; if it is in the fifth slot, another value is
the optional one. Values stand further apart than words inside a value, and
every icon has the same clear distance to its value, whatever transparent
columns the 8x8 icon has.

**Checks.** `WidgetDetailRowTest` runs the 10,368 combinations with the real
fonts and resources and fails on text below the minimum, cut off or touching
values, overlapping rows, a missing precipitation value or an empty row. It has
its own copy of the minimum and of the digit heights, so changing the planner
constant alone cannot make it pass. Further tests cover the other text sizes,
outlines, more densities, the smallest widget and the fixed positions.

## 2026-12-29 - Unknown widget size

**Problem.** When the widget is pinned from the app and the system asks for
permission to create widgets, Launcher3 (and launchers based on it) binds the
widget without passing its size. All size options stay 0 until the launcher
restarts or the widget is resized. Measured on the API 36 emulator with a
Launcher3-based launcher: 0x0 after pinning and still 0x0 a minute later, also
with "always allow" ticked; 303x187 dp after a launcher restart. A second pin
without the dialog has its size at once. bitweather drew 250x110 dp in the
meantime, a small widget in the middle of a large cell.

**Several sizes.** On Android 12 and later, and only while width or height is
0, `WidgetUnknownSize` renders several sizes and sends them in one
`RemoteViews(Map<SizeF, RemoteViews>)`. The launcher shows the closest one that
fits its real cell. As soon as sizes are reported, exact bitmaps take over, see
"Home screen size and the app in front". Older versions keep 250x110 dp.

**Which sizes.** 250x110 dp comes first, so the worst case is the old behaviour.
Phones add two rows of four cells in a 5x5 and a 4x4 Launcher3 grid, and the
4x4 width with the lower 5x5 height. The height a launcher keeps for its bars,
search and dock comes from cells measured on one 411x914 dp emulator. Large
screens (shortest side 600 dp or more) use 450x290 dp for the six-column tablet
grid of Launcher3 and the widths of four cells in six, five and four columns.
Phones always use the upright display, because their home screen is upright even
when a landscape app is open. The sizes were chosen with the grid definitions of
Launcher3, Lawnchair and Fossify Home on displays from 360x640 to 1280x800 dp.
In the 5x5 grid of a 411x914 dp phone the bitmap is about 5 dp narrower and
lower than the cell. Cells whose height lies between two variants leave more
room; the background is transparent, so this shows as a larger margin.

**Memory.** The system rejects an update with more than 6 bytes of bitmaps per
display pixel, and it clears the widget when it does. All variants together use
at most half of that. If an update fails anyway, `WidgetVariants.send` retries
with half as many sizes, down to 250x110 dp alone and then half of that size.

**Same behaviour in every variant.** Tap areas are the same layout, and all
variants carry the screen reader texts of the largest one.
`WidgetUnknownSizeTest` lets Android itself pick the variant and uses a fake
widget service with the real memory rule. It does not replace a check with a
real launcher.

## 2026-12-29 - Clock at the full minute and day tap with Breezy stopped

**What was wrong with the clock.** Measured on the Android 16 emulator with the
running clock and another app in front, 0.8.2 redrew 0.98, 45.6, 0.94, 45.9 and
0.66 s after five full minutes. After four minutes with the screen off it still
showed the old time 20 s after switching on. Reasons, from the measurement and
the AOSP sources of Android 8, 11 and 12 to 16:

- The app has no visible component, so its process is cached and frozen. Since
  Android 14 `TIME_TICK` and `SCREEN_ON` wait until something else unfreezes it.
- The fallback alarm was due 500 ms after the minute. An app alarm without the
  exact-alarm permission may be delivered up to 75 percent of its remaining
  time late (`window=+45s301ms` in `dumpsys alarm`), and the exact minute alarm
  of the system does not take others along.
- An alarm delivered while the screen was still off only set the next one.

**Clock without a permission.** This way is used on Android 8 to 11 and when
the permission below was taken away. `WidgetClockTicker` aims a plain non-wakeup
`AlarmManager.set` so early that even its latest delivery is 3 s before the minute. Alarms less
than 10 s away have no window, so an early delivery is followed by a second,
exact one. The receiver keeps its broadcast open (`goAsync`) for the last
seconds, at most 8, and redraws at the minute. While the screen is off nothing
is drawn; the alarm stays due, and Android delivers it when the screen comes
on. The same measurement then gave 0.48, 0.36, 0.41, 0.16 and 0.40 s, and
0.65 s after switching the screen on.

**Battery saver, and why the app has an alarm permission after all.** The first
decision was against `USE_EXACT_ALARM` and `SCHEDULE_EXACT_ALARM`: they are
visible in the permission list, and with battery saver off the way above is just
as exact. Then three versions were measured side by side on Android 16 with
battery saver on and no exemption: 0.8.2, the way above, and one exact alarm per
minute (`setExactAndAllowWhileIdle`). Seconds after each full minute until the
redraw:

| Situation | 0.8.2 | Without permission | Exact alarm |
|---|---|---|---|
| Battery saver, home screen, 4 min | never | never | 0.27, 0.23, 0.85, 0.67 |
| Battery saver, other app, 3 min | never | never | 0.74, 0.46, 0.41 |
| Battery saver, app exempt, 5 min | 5.75 to 6.06 | 0.21 to 1.26 | 0.21 to 1.26 |
| App frozen, 5 min | 14.63 to 42.34 | 0.29 to 0.71 | 0.29 to 0.71 |
| Process killed, 2 min | 21.67, 30.21 | 0.17, 0.30 | 2.19, 0.63 |

Without the permission the clock is not late in battery saver, it stands still.
Many phones switch battery saver on by themselves every evening, and then a
clock that stands still looks like a broken app. An exemption would need a
question to the user. So the permission is the smaller price:

- Android 13 and later: `USE_EXACT_ALARM`, granted at installation, cannot be
  taken away. Google Play allows it only for alarm clocks and calendars; the app
  is not offered there, so lint's `ExactAlarm` is ignored at that one line.
- Android 12 and 12L: `SCHEDULE_EXACT_ALARM` (`maxSdkVersion` 32), granted at
  installation. The user can take it away under "Alarms & reminders", therefore
  `canScheduleExactAlarms()` is asked before every alarm. Android then deletes
  the exact alarm and ends the process; an inexact alarm 90 s ahead, moved on
  every minute, brings the clock back without the permission.
- Android 8 to 11 need no permission, but allow only one such alarm in about
  nine minutes in battery saver. Nothing is gained there, so they stay with the
  way above, and the README tells users about the exemption.

**Limit of 72 per hour.** In battery saver Android 12 to 16 delivers at most 72
exact alarms per hour. The clock needs 60: there is one alarm per full minute,
and settings, time zone, refresh or screen changes do not set another one for the
same minute. If the limit were reached, Android keeps the waiting alarm and
delivers it later, and that delivery sets the next one. While the screen is off a
second, inexact alarm (`setAndAllowWhileIdle`) stays due, so that switching on
shows the right time at once. Android counts those separately from the 72.

**Final version, measured.** Android 16 emulator without Google services, battery
saver on, no exemption, 0.8.2 and the new version side by side, clock running,
one run:

| Situation | 0.8.2 | New version |
|---|---|---|
| Home screen after a reboot, 4 min | never | 0.49, 0.46, 0.45, 0.31 s |
| Other app in front, app frozen, 5 min | never | 0.47, 0.35, 0.36, 0.58, 0.65 s |
| Process killed, 2 min | never | 2.05, 0.61 s |
| Screen on again after 10 min | not within 12 s | 1.1 s |

After the kill the first alarm has to start the process, which costs the 2 s
once. While the screen was off Android delivered three of the app's alarms, with
no redraw and no wakeup. Android counted 11 exact alarms in 10 minutes, never
less than 59.98 s apart.

**Rejected.** A foreground service would show a notification. `TextClock` cannot
use the bundled pixel font. A hint in the app that asks for an exemption is not
needed any more.

**Cost.** Measured for five minutes with the screen on and the app frozen between
the minutes; the hourly values are calculated from it. CPU time is that of the
app process.

| | 0.8.2 | Without permission | Exact alarm |
|---|---|---|---|
| Alarms, measured and per hour | 5, about 60 | 8, about 95 | 5, about 60 |
| CPU time, measured and per hour | 503 ms, about 6 s | 221 ms, about 3 s | 289 ms, about 3 s |
| Wakeups | 0 | 0 | 0 |

The way without the permission also keeps the process running, idle, for up to
8 s per minute. With the screen off there is no redraw and no wakeup.

**Day tap.** `BreezyForecastTapActivity` waited up to 1000 ms on the main thread
and then opened today. On the emulator under load, starting Breezy took 2.3 to
8.5 s, so the first tap landed on the wrong day. The lookup now runs on its own
thread, for at most 10 s, the time after which Android itself gives up on a
provider that does not start. Then, without permission or without a matching
date, Breezy opens on today; an index is never guessed. Breezy opens only while
the invisible activity is in front: Back, Home or another tap drop the lookup.
The home screen stays visible while waiting. After 800 ms without an answer a
short toast says that Breezy Weather is being opened; it disappears with the
answer or when the user leaves.
The intent also names the place whose list was used
(`MAIN_ACTIVITY_LOCATION_FORMATTED_ID`). The widget prefers the current position,
but Breezy opens its first place when none is named, so with several places the
tap could show another place and, with a list starting on another day, another day.
When the widget's weather came from Open-Meteo, the day opens in Breezy's nearest
place within 30 km of the widget's place. If no such place is known, also without
the read permission, Breezy's start page opens, because the page of a day does not
say which place it shows.
`maestro/widget_tap_cold.yaml` holds Breezy's start for 3 s; 0.8.2 selects
21 December there, the new code the tapped 23 December.
Without that artificial delay, with battery saver on and a busy computer, the
right day was in front 9.9 s after the tap and drawn after about 13 s. Breezy's
list was there after 5.8 s of the 10 s limit; the rest is Breezy's own start. If
the list takes longer than the limit, Breezy opens on today (on its start page
when the weather came from Open-Meteo).

## 2026-12-29 - Release rehearsal and APK hardening

**Signing rehearsal and guide (0.8.2).** A throwaway PKCS12 keystore was
created outside the repository and the release workflow command was run
locally with the four `BITWEATHER_*` environment variables. PKCS12 has a single
password: `keytool` prompts only for the keystore password and ignores a
different `-keypass` value with a warning, so `docs/RELEASE.md` now requires
`BITWEATHER_KEY_PASSWORD` to equal `BITWEATHER_KEYSTORE_PASSWORD` instead of
claiming separate passwords. `app/build.gradle.kts` validates the decoded
PKCS12 keystore, store password, key alias and key password at configuration
time and fails with an error naming the offending variable; missing variables,
a wrong store password and a wrong key password all exit non-zero and produce
no APK, and release signing never falls back to the debug key. `docs/RELEASE.md`
was rewritten in owner-step order (create key, store it, set secrets, change
version/changelog, tag, check draft, publish, Obtainium) and warns that an
installed debug build must be uninstalled first, losing its settings and
placed widget.

**Release APK hardening.** `dependenciesInfo` is disabled so the APK contains
no Google Play dependency metadata block; `android:usesCleartextTraffic="false"`
is explicit; the unused `FOREGROUND_SERVICE` permission merged from
WorkManager is removed with `tools:node="remove"`. WorkManager 2.11.2 only
enters `WorkForegroundKt.workForeground` (the API 26-30 foreground-service
path) when `WorkSpec.expedited` is true, and `RefreshWorker`/`RefreshScheduler`
use plain `Worker`/periodic/one-time builders without `setExpedited`,
`setForeground` or `getForegroundInfo`. Verified on the signed release APK:
APK Signature Scheme v2 with the throwaway certificate, versionName `0.8.2` /
versionCode `11`, not debuggable, no fixture receiver/classes, `zipalign -c -P 16`
successful, no build paths or user names in entries, and no debug markers.
Remaining permissions and reasons: INTERNET (HTTPS Open-Meteo weather and
geocoding), RECEIVE_BOOT_COMPLETED (BootReceiver refresh after boot),
SET_ALARM (clock tap `ACTION_SHOW_ALARMS`, protected by DeskClock with this
permission), Breezy standard/debug `READ_PROVIDER` (optional read-only Breezy
integration), WAKE_LOCK and ACCESS_NETWORK_STATE (merged by WorkManager for
worker execution and the Open-Meteo-only network constraint), AndroidX Core
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (signature-protected dynamic
receivers), and the exported provider's `READ_WEATHER` permission. Added after
the rehearsal: `USE_EXACT_ALARM` (Android 13 and later) and
`SCHEDULE_EXACT_ALARM` (Android 12 and 12L only), so that the widget clock
changes at every full minute, also in battery saver; the app sets no alarm that
rings or wakes the phone.

**Workflow.** `release.yml` and `build.yml` pin actions to commit SHAs with
version comments (checkout v7.0.1, setup-java v6.3.0, setup-android v4.0.4,
upload-artifact v7.0.2), checkout fetches all tags without persisting
credentials, and a new `scripts/check_release_tag.py` step rejects a tag that
does not match `versionName` or whose `versionCode` is not higher than the
previous `v*` release tag. The changelog script extracts the 0.8.2 section and
fails for an unknown version.

**Licences.** `licenses/README.md` now lists all resolved runtime Apache-2.0
libraries (and OkHttp's MPL-2.0 Public Suffix notice), and the APK ships
`assets/licenses/Apache-2.0.txt`, `GPL-3.0-or-later.txt` and
`THIRD-PARTY-NOTICES.txt` alongside the three OFL font texts and the existing
OkHttp notice; built-in icon packs and docs images are GPL-3.0-or-later.

## 2026-12-29 - Widget-list preview and shared example weather

Android 12 to 14 prefer a scalable `previewLayout` (it takes precedence over
`previewImage`), Android 15 and later can receive a generated preview through
`AppWidgetManager.setWidgetPreview`, and both fall back to `previewImage`; we
keep `android:previewImage` alone because the widget is one bitmap without
theme-dependent views and a layout would not show the real picture. Launchers
size widget previews to the widget's default size (`targetCellWidth` and
`targetCellHeight`, or `minWidth` and `minHeight` on older versions), so the
static preview is 960x450 px in `drawable-xxhdpi` (320x150 dp), close to a real
4x2 widget (the test reference is 864x420 px at density 2.75, 314x153 dp). The
English default and German `drawable-de-xxhdpi` picture are drawn by the real
renderer from the shared example weather (Mon 2026-12-21 21:02 in Berlin,
cloudy, 60% rain from 23:00), which also drives the regenerated README
pictures.

## 2026-12-29 - Letter height instead of equal steps

**Problem.** All fonts used the same text steps (whole multiples of their
`nativePx`), for example 6/4/3/3 for clock, date, details and forecast at text
size Standard. But digits are 7 font cells high in Press Start 2P, 5 in Micro 5
and 15 in Jersey 15, so Micro 5 looked small and tight. In addition the planner
counted the line height from the font file. Micro 5 reserves 11 cells there for
letters that need 7 to 8, and stepped down although there was room. Its forecast
digits fell to 0.40 mm at 250x110 dp.

**Letter height.** Press Start 2P is the reference. `WidgetTextSteps` takes the
height its digits have in a row, limited by the row height but not by the length
of the texts, and gives every other font the nearest whole step, never below
`MIN_CAP_HEIGHT_DP`. A long place name can therefore still make one font step
down without the others following.

**Line height.** Rows are measured by drawn letters
(`WidgetTextMetrics.letters`): from the degree sign or the accents of the text
down to the descenders. For Press Start 2P that is exactly the line height of the
font file, so its steps and positions stay the same.

**Jersey 15.** Its steps are coarse (15 px of digit height each). The nearest
step would shrink its clock and date on most launcher sizes, so a font may also
keep a larger step, up to the old preferred one, if its full line height fits.

**Icons.** Outlines around icons are never wider than with Press Start 2P. The
forecast text of a matched font gives up at most a third of its height, not below
the minimum, before the forecast icon falls to its smallest size (16 px). Jersey
15 has no step in between and may go down to the minimum for that. At 320 dpi one
step of Micro 5 is too coarse for both on low widgets. There the text wins.

**Date and place.** They need a visible gap of at least two digits, otherwise the
row steps down, by at most a third and not below the minimum. With one space
between them, "Dec 20 Berlin 4°" read like one sentence. This is the only change
for Press Start 2P.

`WidgetLetterHeightTest` checks all of this for three fonts, six widget sizes,
five densities, two languages and three text sizes.

## 2026-12-29 - App icon drawn as text

The placeholder icon mixed three block sizes, crossed the area that every
launcher shape shows, and used the same drawing for themed icons, where sun and
cloud became one blob. The new icon is a text drawing in
`scripts/gen_app_icon.py`, which writes foreground, background and monochrome
as vector drawables.

**Grid.** One art pixel is 3 dp. The visible 72 dp are 24 art pixels and start
exactly on a grid line; with 4 dp they would start in the middle of a pixel.
Everything stays inside the 66 dp circle.

**No seams.** Launchers scale the icon to uneven sizes. Two shapes that only
meet at an edge are both half transparent there, and the background shines
through as a hairline. Each colour therefore also lies under the colours painted
over it. Chromium, which draws with Skia like Android, showed no such pixel in
158 renderings per icon at even and uneven sizes, among them the usual ones at
420 and 480 dpi; separate shapes per colour showed them in 150 of 158.

**Launch screen.** `windowSplashScreenBackground` stays unset. From Android 12
the system draws only the foreground, without a circle, when the contrast
between icon background and window background is below 2
(`SplashscreenContentDrawer`, read in the sources of Android 12 and 16). The
launch screen then has the colour of the app that follows it; a colour of its
own would flash up blue before the dark app.

**Check.** `scripts/check_app_icon.py` runs in `scripts/check.sh`. It fails on
the old icon, on a drawable changed by hand and on a monochrome that equals the
foreground. Not verified on a real phone or launcher.

## 2026-12-29 - Home screen size and the app in front

**Problem.** The widget chose its size by the orientation of the display at the
moment of drawing. The clock also draws while another app is in front. With a
video in landscape, the upright home screen got the landscape drawing: clock,
date and place were cut off until the next full minute. Home screens that never
turn are affected too, because Launcher3 always reports both sizes. On the API 36
emulator such a launcher lists 303x287, 303x287, 512x172 and 512x172 dp for a 4x3
widget.

**Android 12 and later.** bitweather draws one bitmap per distinct size of
`OPTION_APPWIDGET_SIZES` and sends them as `RemoteViews(Map<SizeF, RemoteViews>)`.
`AppWidgetHostView` picks by the size of its laid out view (`findBestFitLayout`),
never by an orientation. Launchers that report only minimum and maximum get the
same map with their upright and landscape size. Two equal sizes stay one bitmap.

**Loose fit.** If no size fits, Android takes the one with the smallest area. For
382x187 and 640x110 dp that is the landscape one, so a launcher that reports only
2 dp more than its real cell would always show the wrong drawing. Each drawing is
therefore offered a second time for cells up to 15 percent smaller. Android
counts a shared bitmap once, so this costs no bitmap memory.

**Cell smaller than the drawing.** The image is `centerInside`, so a cell clearly
smaller than reported shows the whole drawing, scaled down and slightly soft. With
`center` a cell 5 percent smaller cut clock, date and place. `centerInside` alone
would also resample a drawing that is one pixel too large through rounding, and
blur the pixel art in a cell that really fits. The image view is therefore 1 dp
larger than the cell on every side: up to 2 dp too much stay unscaled and only
lose pixels that are empty in every drawing. One layout does this on all Android
versions. An own drawing for smaller cells would be sharper, but nobody knows the
real cell, and it would cost a third bitmap every minute.

**Android 8 to 11.** There is no map, only `RemoteViews(landscape, portrait)`.
The configuration of the context that the launcher gave its host view decides,
normally its activity (`RemoteViews.getRemoteViewsToApply` in Android 11).
In the background it can carry the orientation of the app in front. Launcher3
knows this ("framework issue" in `LauncherAppWidgetHostView`) and inflates the
widget again when its own orientation is back. A launcher that does not do this
can still show the wrong drawing until the next minute. The widget cannot detect
that.

**Impossible sizes.** A launcher that reports 1000x1000 dp on a phone made the
bitmap larger than the system allows. The exception ended the process, at every
start again. No drawing is larger than the display now, and all drawings together
use at most 1.4 of the allowed 1.5 display areas; if they need more, all shrink by
the same factor. Only widgets that fill a whole page in both orientations come near
that.
Sending first and reacting to the rejection is not enough, because the system
forgets the picture of a rejected widget.

**A widget that cannot be drawn** keeps its old picture and writes one log line
with its number and the type of the exception, without the message. The other
widgets and the process go on.

**Tests.** `WidgetHomeSizeTest` uses the selection code of the real
`AppWidgetHostView` and a fake widget service with the real memory rule. Android
11 is tested with its branch in bitweather and the orientation rule of the
Android 16 framework, which is the same code, not with an Android 11 system.

## 2026-12-29 - One place rule for Open-Meteo

`placeForOpenMeteo()` in `WeatherSettings.kt` chooses the place for Open-Meteo
for the repository and both screens: a chosen manual place wins in
Open-Meteo-only mode or when Breezy has never named a place; otherwise the
last Breezy place keeps automatic fallback in the same town; with neither, the
manual place (default Berlin) is used. Picking a search result or saving
coordinates clears `lastBreezyPlace`, so the latest act counts. When a failing
Breezy source names its place, that place is stored and Open-Meteo is asked for
it. The settings place line shows the resulting place, and a sentence explains
that the place comes from Breezy when that source is Breezy-only or automatic
with connected access. The main-screen default-place hint only appears when
neither a manual choice nor a Breezy place is remembered.

A Breezy place at exactly 0/0 is not a place: Breezy lists its current position like
that until it has found the phone. It is never stored, a stored one reads as none, and
the last good place stays. A manual 0/0 is allowed.

## 2026-12-29 - Wind arrow points where the wind blows

Breezy Weather draws the wind arrow pointing to where the wind blows, and many
people see both apps side by side. Our placeholder arrows pointed to where the
wind comes from, so the same wind showed two opposite arrows. The file names
still mean where the wind comes from (`metric/wind_n.png` is wind from north
and `windDir` keeps its meteorological FROM value); only the drawing turns 180
degrees: N points down, NE down left, E left, SE up left, S up, SW up right, W
right and NW down right. An older generator comment describing the base arrows
as pointing north and north-east described the old drawing and is corrected.

All 32 wind PNGs in the three built-in packs and the example pack were
regenerated from the corrected pixel maps; no Kotlin code changes the icon
choice and the format version stays 1. `scripts/check_wind_arrows.py` runs in
`scripts/check_static.sh` without Pillow and checks all four packs from the
pixels themselves (the ink centroid lies toward the arrow head), so swapped
files fail even when their names match the table. Only references that show
the arrow were re-recorded. The settings status line now uses the preview
clock provider so the settings references stay deterministic and change only
in the preview widget.

## 2026-12-29 - Fixed resource numbers for the widget

**Cause.** After an update without a restart of the launcher, a tap on the third
forecast day opened today. Two new ids in the settings screen had moved all
following resource numbers by two. The launcher had kept its views of the old
version and applied the new `RemoteViews` to them, so every command hit the view
two places further.

**Why the launcher keeps them.** Android tells it that the provider changed, and
`AppWidgetHostView` then resets the widget. While another app is in front, that
message waits until the launcher starts listening again. The Launcher3 16 base
class does this on a background thread (`LauncherWidgetHolder.startListening`).
Android refuses to change the layout there and throws an exception, and Lawnchair
only logs it. The reset is lost, and every view above the widget now believes that
a layout is already on its way:

- Same layout number: the old views get the new commands and stay visible.
- New layout number: the new views are added but never get a size. The widget is
  invisible, and later updates do not help. It came back after the app drawer or
  another app had been open, or not for minutes.

A second way to lose the reset is in Launcher3 since Android 12: it holds updates
back during its animations and remembers only the last one.

**Which launchers.** Seen in the emulator (Android 16) with a launcher based on
Lawnchair 16: old views with wrong taps, and an empty widget after an update with
a new layout number. In the last series the launcher logged the exception after
all four updates made while another app was in front: the two with a new layout
number left the widget empty, the two with the numbers of 0.8.2 kept it visible.
It depends on timing; some earlier updates rebuilt the widget.
From the sources only: Lawnchair 15 and Launcher3 14 and 15 do this on the main
thread. Launcher3 16 does not catch the exception, so it would restart. The
Quickstep variant of Launcher3 16 moves the work to the main thread.

**Solution.** The widget has one layout for good, `R.layout.widget_bitweather`,
with its number in `stable-ids.txt` for ever, fixed with aapt2 `--stable-ids`.
New views go into this layout with new numbers; a view is never removed, only
hidden. A second layout is never added: a launcher that keeps old views can
leave the widget invisible after a layout switch. The layout and its views keep
the numbers of 0.8.2, and a launcher that handles the message builds the widget
anew by itself, whatever the number is. One that loses it keeps the old views,
and all commands still hit the right ones. Commands for a missing view do nothing
(`RemoteViews`, read in Android 8, 12, 14 and 16; the reset path in Android 16).
Rules and checks are in [DEVELOPMENT.md](DEVELOPMENT.md#widget-resource-numbers).

**The picture in old views.** The views of 0.8.2 use `center` without margins. That
never scales, so a drawing that fits looks the same to the pixel
(`WidgetHomeSizeTest`; in the emulator the same but for rounding of at most 6 of
255 per channel). Only in a cell clearly smaller than reported is it cut
instead of made smaller, as it was in 0.8.2.

**Not chosen.** A new layout number for every changed layout was the first plan,
until it made the widget invisible. A second update a little later does not
reach a widget that never gets a size.

**Open.** An app cannot ask a launcher for a reset, so new views of a later
version appear in such a launcher only when it builds the widget again, for
example after its restart. No real phone was tested.

## 2026-12-29 - Unit tests need only the JDK and Android SDK

`FontCatalogTest` no longer starts `scripts/check_fonts.py`: fontTools is not
installed on a GitHub runner, and the release job holds the signing key, so the
workflow installs neither fontTools nor Pillow. Unit tests need only the JDK and
the Android SDK; checks that need Pillow or fontTools belong in
`scripts/check.sh` on the maintainer's machine. `scripts/test_check_sh.py`
guards both sides: no Kotlin test starts an external program, and `check.sh`
still runs every tool check and fails without a stamp when one fails.

## 2026-12-30 - Final name

bitweather stays as the name, and the app icon, Micro 5 and the wind arrow stay as they are. The application ID, provider names, URIs and the icon pack format do not change.

## 2026-12-30 - Unit tests download nothing

Robolectric's Android SDK jars for APIs 32, 33, 35 and 36 are test-only dependencies in `gradle/libs.versions.toml`, resolved by one non-transitive configuration per version; `:app:writeRobolectricDeps` writes their resolved paths to `app/build/robolectric-deps.properties` and every unit test task gets that file as the `robolectric-deps.properties` system property, so tests use no network at all. `NoInternetProxySelector` allows only localhost again and `NoInternetTest` refuses `repo1.maven.org` too. Maven Central limits downloads of these large jars per address (HTTP 429 for 24 hours); GitHub runners share addresses, so CI asks Google's Maven Central mirror first and falls back to Maven Central for missing files. `scripts/ci_maven_mirror.sh` writes the init script to `${GRADLE_USER_HOME:-$HOME/.gradle}/init.d/`, both workflows call it in a step of their own before the first `./gradlew`, and the mirror address stays out of repository `*.gradle`/`*.gradle.kts` files because F-Droid's scanner rejects unknown Maven hosts there. Local builds resolve exactly `org.robolectric:android-all-instrumented` from `~/.m2` first through a content-filtered `mavenLocal()`; a first-time local build downloads about 700 MB once and Gradle keeps them. The wrapper has `retries=3`; both workflows keep a "Download dependencies" step (`:app:writeRobolectricDeps :app:compileDebugUnitTestKotlin`, at most three attempts with 60 s and 120 s pauses) while the test steps stay single-run. A red release run from a network failure gets "Re-run failed jobs" on the same tag; a real defect gets a new version and tag, never a moved tag. `releaseRuntimeClasspath` is unchanged.

## 2026-12-30 - Readable rain now and thermometer icon

Tested on a phone: `now` alone gave no value, and the detail-row feels-like
icon was not recognised as a temperature.

**Rain without a known end.** `PrecipitationText.kt` now shows the probability
with `now` / `jetzt` when the end of the current rain is unknown:
`90% now` / `90% jetzt`, short form `90%` (the percentage alone), screen reader
`now, probability 90 percent` / `jetzt, zu 90 Prozent wahrscheinlich`, and with
the short form shown the spoken chance only. The chance while raining now is
the rounded value of the cached hourly slot containing the moment of drawing
(`PrecipWindow.slotProbabilities`, first slot 12 hours before `validUntil`), not
the highest chance of the whole wet run. Missing or zero slot chances and old
caches without the field show just `now` / `jetzt`; `Later` keeps `runProbMax`
and `Dry` keeps `probMax`. `Now` with a known end (`until 22:00`), `Later`,
`Dry`, `Unknown` and provider contract v1 do not change, and the widget-only
slot field is not exposed by the provider. The planner already
handles the long and short form like `Later`: the long form when the row has
room, otherwise the short form; `PrecipitationWording.shortForms()` and
`WidgetDetail.referenceTexts` keep the percentage and `now` in the reference
forms, and the stable-position and cut-off checks cover the new long form.
`PrecipitationTextTest` and `WidgetDetailRowTest` cover known and unknown
probability, English and German, 12 h and 24 h, wide and narrow rows, and the
spoken long and short forms.

**Feels-like icon.** The white mono, dark mono and example packs get the new
8x8 thermometer pixel map (white stem and highlight, orange outline/bulb) in
`metric/feels.png`; the colour pack's thermometer comes from the approved
colour art below (red, not orange). `scripts/test_icon_packs.py` runs in
`scripts/check.sh` and compares every file of all four packs byte for byte
with the generator output. No Kotlin icon code and no icon-pack format version
changed. Roborazzi references that show the detail row, the widget previews,
example references and README pictures were re-recorded once together with the
colour art change; only icon and detail-row pixels changed. Maestro
screenshots were recaptured for 0.9.0.

## 2026-12-30 - New colour icon pack art

The built-in colour pack (`app/src/main/assets/iconpack`) in 0.9.0 uses new
approved weather and metric art. The 26 weather icons are based on "Pixel
Weather, Particles & Overlays" by Riclmbr (itch.io), released under CC0 1.0;
the drizzle, unknown, moon, rain, hail and lightning icons and all 13 metric
icons were drawn for bitweather. The original archive and its files are not in
the repository. `pack.json` keeps the name `bitweather default` and license
`GPL-3.0-or-later` and now names the author `upbox-org, based on art by
Riclmbr`.

The approved PNGs were converted by script (not typed) into pixel maps with
their own `ART_PALETTE` in `scripts/gen_placeholder_icons.py`, used only for
the colour pack. The generator output is byte-identical and pixel-identical to
the approved folder. The original built-in dark outline was removed because
the widget draws its own outline or shadow in the selected style; a second
outline would thicken icons or fight the Off/Shadow/Outline setting. The white
mono, dark mono and example packs keep their old placeholder shapes (only their
`metric/feels.png` gets the thermometer from the first task) because they are
simple one-colour placeholder packs and the approved multi-colour art was not
redrawn for them. The colour pack's thermometer is the approved red art.
The pack id, asset folder, settings order and strings do not change; no fourth
pack or setting was added. The app icon and `scripts/gen_app_icon.py` do not
read the icon maps and did not change by one pixel.

`scripts/test_icon_packs.py` compares all four committed packs byte for byte
with the generator output and runs in `scripts/check.sh`. The palette checks
(`scripts/widget_palette.py`, `scripts/check_widget_colors.py`) read the
opaque colours of the active pack PNGs, so the new 22-colour palette works
without lower limits; the readability gate keeps its limits and passes. The
in-app licence list adds the English entry `Weather icons based on art by
Riclmbr (CC0 1.0)` and the German `Wettersymbole nach Grafiken von
Riclmbr (CC0 1.0)`; `licenses/README.md` and `THIRD-PARTY-NOTICES.txt` name the
origin and licence, and `scripts/check_licence_copies.py` stays green.
`docs/ICONS.md`, `docs/PACKS.md`, `docs/DEVELOPMENT.md`, `docs/screenshots`
and the colour contact sheet now distinguish the final colour art from the
placeholder packs. All Roborazzi references showing the colour pack, the
README pictures and the widget previews were rebuilt once after every change;
outside icons and the detail row nothing differs; Maestro screenshots were
recaptured for 0.9.0.

## 2026-12-30 - No gap in small icon outlines

The approved colour art exposed gaps in `OutlineMode.OUTLINE`: the icon outline
was stamped only at offsets `-cell`, `0` and `+cell`, so when an icon pixel
(`scale`) was smaller than `cell`, thin parts such as rain drops got a
background-coloured gap. The readability gate failed on Micro 5 4x2 white and
mid-grey forecast icons (75.5% and 80.3%, worst contrast 1.46 to 2.71) while
the limit stayed 95%.

`WidgetBitmapRenderer.drawIcon` now stamps Outline as a filled square ring from
`-cell` to `+cell` in steps of `min(scale, cell)`, always including `-cell`,
`0` and `+cell`. The outer size stays the same, layout, bounds and tap areas do
not change, and for `scale >= cell` the pixels are identical to before. Shadow,
Off and the text outline are unchanged. The readability limit was not lowered;
`WidgetIconOutlineTest` covers the one-pixel line at scale 2 with decoration 4
and the unchanged `scale >= cell` case. Only pictures with changed thin icon
outlines were re-recorded; all changed pixels lie inside the new ring.

## 2026-12-30 - Emulator references for the new art

The 38 emulator references in `screenshots/maestro/` were recaptured with the
APK of cd80e32: 37 pictures changed (new colour art, thermometer, rain text
and at most 6 of 255 GPU rounding on text) and were replaced; the unchanged
`rows_and_formats_rows_all_off.png` was kept. `regions.json` and the file list
are unchanged, and `docs/images/settings.png` was rebuilt from the new settings
reference. `scripts/test_visual_checks.py` lists the two now-identical state
pairs as allowed equal groups: Jersey 15 remains selected on the default-pack
picture, and Outline is already active on the custom #123ABC picture.
`scripts/widget_palette.py` no longer carries the 16 old default colours now
that no committed reference needs them.

## 2026-12-30 - Refresh once after an app update

After installing a new version over an old one, the cache written by the old
version could stay on the widget for up to 30 minutes because the periodic
work keeps its existing update rhythm and the widget provider does not start
a refresh on update. `BootReceiver` now also handles
`android.intent.action.MY_PACKAGE_REPLACED` in its own intent filter and runs
the same `schedulePeriodic` and `enqueueImmediate` calls as after a reboot. It
does not need a bitweather widget to be placed; a phone without a widget gets
the same work as after boot. `MY_PACKAGE_REPLACED` is a protected broadcast
sent by the system only, so other apps cannot send it to trigger refreshes;
no new permission is needed. The widget provider's `onUpdate` stays unchanged.
If the refresh fails, the previous cache is kept and the widget keeps showing
its old value (for example `now` without a percentage) until a later attempt
succeeds. `BootReceiverTest` covers the immediate and periodic work, the
manifest registration, the boot path and an unknown action.

## 2026-12-30 - Text size changes the text

**Problem.** The Text size setting (Compact, Standard, Large) only supplied
preferred multiples (`WidgetLayoutPlanner.preferences`, lines 292-296).
`steps` and `WidgetTextSteps.height` then stepped every row down by whole
`nativePx` multiples through `fitText` until it fitted the provisional row;
for a coarse font such as Jersey 15 the full font line height capped several
settings at the same maximum. On Jersey 15 at 4x2 (864x420) Compact and
Standard both drew clock 4x, date 2x, detail 1x, forecast 1x (the taller
launcher 5x2 also drew the same for all three settings). Only the detail
icons changed: `preferredIconScale` at line 908 switched from 2 (Compact) to 3
(Standard and Large) independently of the text. The same collision left
Large equal to Standard on 5x3 Jersey 15 and on the smallest widgets, while
Press Start 2P Large 4x2 dropped its fifth detail value to make room.

**Rules.** Standard keeps the old code path unchanged, so every Standard
reference picture stays identical. Compact is anchored on the Standard plan:
clock, date row and forecast start from the old Compact whole steps and are
raised to at least 7 dp cap height, never above Standard (and the detail row
keeps the 5.1 dp minimum in general; see "Compact minimum" below). Large starts at Standard and searches whole steps up to the
old Large letter-height upper, row by row, using the widget's free height;
it may grow the detail row only when all its reference texts fit at that step,
and never drops or truncates a value to gain room. Candidate checks use the
same geometry with Outline, so Off, Shadow and Outline pick the same steps.
When no row can grow, Large stays at Standard and the settings page shows one
short line under Text size (English and German). When widgets are placed, only
their reported sizes count and the line appears only when none of them can
grow; without placed widgets the preview size decides. Both Compact and Large derive icon scales
from the text step relative to Standard (smaller with Compact, larger with
Large, unchanged when the text step is unchanged); the detail icon outline
keeps the Standard reference cell so a wider outline cannot shrink text on
narrow widgets. `WidgetLayoutPlanner` and `WidgetDetailRowPlanner` carry the
fixed targets; `WidgetLayoutPlan.detailGeometryMultiple` records the stable
detail geometry for the anchor and weather stability.

**Actual whole multiples (clock/date/detail/forecast), before -> after on
4x2 (864x420) and 5x3 (1080x630), density 2.75 (Compact after values include
the 2026-12-31 7 dp floor):**

| Font | Setting | 4x2 before | 4x2 after | 5x3 before | 5x3 after |
|---|---|---|---|---|---|
| Press Start 2P | Compact | 5/3/2/2 | 5/3/3/3 | 5/3/2/2 | 5/3/3/3 |
| Press Start 2P | Standard | 6/4/3/3 | 6/4/3/3 | 6/4/3/3 | 6/4/3/3 |
| Press Start 2P | Large | 8/4/4/3 | 8/4/3/3 | 8/5/4/4 | 8/5/3/4 |
| Micro 5 | Compact | 7/4/3/3 | 7/4/4/4 | 7/4/3/3 | 7/4/4/4 |
| Micro 5 | Standard | 8/6/4/4 | 8/6/4/4 | 8/6/4/4 | 8/6/4/4 |
| Micro 5 | Large | 11/7/6/4 | 9/7/4/4 | 11/7/6/6 | 11/7/6/6 |
| Jersey 15 | Compact | 4/2/1/1 | 3/2/1/1 | 5/3/2/2 | 5/3/2/2 |
| Jersey 15 | Standard | 4/2/1/1 | 4/2/1/1 | 6/4/3/2 | 6/4/3/2 |
| Jersey 15 | Large | 4/2/2/2 | 5/3/1/1 | 6/4/3/2 | 7/4/3/2 |

The detail row now keeps all five values in the 4x2 Press Start 2P Large
case (the old path hid the optional fifth value). A larger step is only
rejected when it cannot fit without cutting, overlapping, dropping a value or
leaving less than one pixel per outer/inner gap. The smallest resize sizes
(180x90 dp) and 2x2-like narrow cells can keep Large equal to Standard; the
settings note names that case instead of silently doing nothing.

**Large balance.** Large steps back to keep its visible row gaps in proportion
to Standard: no gap between neighbouring rows is smaller than two thirds of
the smallest Standard gap of the same widget, and the visible gaps above and
below the detail row differ by at most one tenth of its height. The balance
was measured on the placed text and icon boxes, then verified on the drawn
layout. Steps are taken back in order clock, then date row, then forecast;
clock and, where the widget allows it, at least one more row stay larger than
Standard. If that is impossible the row stays at Standard. The detail row for
Large is centred vertically in a block expanded by the same amount so its
reference texts still fit; the block height is stable across weather. On the
phone widget the final steps are Press Start 2P 8/5/3/4, Micro 5 11/7/5/6 and
Jersey 15 6/4/2/2 (Compact/Standard/Large before the balance: 8/5/3/4,
11/7/5/6 and 8/4/2/3). On 4x2 the Large steps are 8/4/3/3 for Press Start 2P,
9/7/4/4 for Micro 5 and 5/3/1/1 for Jersey 15.

**Compact minimum.** Every Compact text row (clock, date and place, detail,
forecast) keeps a cap height of at least 7 dp
(`WidgetLayoutPlanner.COMPACT_MIN_CAP_HEIGHT_DP`, about a 10 sp text). The
detail row's general 5.1 dp minimum stays, but 5.1 dp is only about a 7 sp
text and read too small on the phone. Each row starts from its previous
Compact proposal and steps up until it reaches 7 dp or the Standard step,
never above Standard; if Standard itself is below 7 dp, the row equals
Standard. The forecast text is never smaller than the detail text unless
Standard already has it smaller. Icons follow their text as before: an equal
step to Standard keeps the Standard icon scale. The old `legacyCompactFloor`
exception is gone. The old test assumed density 3.0 for the phone and accepted
Jersey 15 forecast 1x; at the real density 2.8125 that is 5.33 dp, and 7 dp
gives Jersey 15 4/2/2/2. On the real phone (1029x562, density 2.8125) Compact
is Press Start 2P 5/3/3/3, Micro 5 7/4/4/4 and Jersey 15 4/2/2/2; 4x2 is
Press Start 2P 5/3/3/3, Micro 5 7/4/4/4 and Jersey 15 3/2/1/1. Before -> after
this fix:

| Font | Phone before | Phone after | 4x2 before | 4x2 after |
|---|---|---|---|---|
| Press Start 2P | 5/3/2/2 | 5/3/3/3 | 5/3/2/2 | 5/3/3/3 |
| Micro 5 | 7/4/3/3 | 7/4/4/4 | 7/4/3/3 | 7/4/4/4 |
| Jersey 15 | 4/2/2/1 | 4/2/2/2 | 3/1/1/1 | 3/2/1/1 |

`WidgetDatePattern`'s progressively shorter dates must work in all three
settings, including the Large growing step: `measureDate` and the row-2 choice
use `dateFallbackTexts` and the row-2 minimum together.

**Merge with date formats.** `work/bildvergleich` added
`WidgetLayoutInput.dateFallbackTexts` and the row-2 shortening loop; this
branch adds the text-size targets and balance on top. Both behaviours are
kept: the row-2 loop caps at the chosen target for Compact/Large, uses the
row-2 minimum, and `measureDate` evaluates the same fallback candidates for
Large growth. Standard keeps both date shortening and its old path.

**Parity rule.** Compact and Large are checked against the Standard plan of
the same input after planning. Every text and icon that is non-empty in
Standard must be present; the place name may not be shortened more than in
Standard; the date may not use a shorter form; detail values and forecast days
may not be fewer; everything must stay inside the bitmap. A row that breaks
the rule goes back to the geometry of Standard; if it still breaks, the whole
plan is the Standard plan. This replaces the old fitting fallback; the stale
marker is kept small in Compact/Large so its appearance does not change row
steps.

**Checks.** `WidgetTextSizeTest` covers the tall launcher-size widget and
the 495x248 exception; `WidgetTextSizeBalanceTest` measures the visible gaps
of all three fonts on the phone, 4x2, 5x2, 5x3 and 4x1 widgets (Large gaps
against Standard, detail gaps above/below, clock and another row larger where
possible), checks the Compact 7 dp rule on the phone across densities 2.55 to
3.5 for all three fonts, the seven dp rule in the parity sweep and Jersey 15
phone 4/2/2/2, and runs
the 216-case matrix of three text sizes x six date formats x short/long place
x three fonts x phone/4x2 for no cuts, overlaps or missing temperature.
`WidgetDetailRowTest` (10,368 combinations), `WidgetFontSizingTest`,
`WidgetRowsTest`, `WidgetStyleRenderTest`, `WidgetLetterHeightTest`,
`WidgetIconOutlineTest`, `WidgetDateFormatLayoutTest` and the other date-format
tests of the merged branch cover clipping, stability, equal gaps, the 5.1 dp
minimum, the one-cell icon outline and all six date formats.
`WidgetTextSizeNoteTest` covers the placed-widget and preview note cases,
`WidgetLayoutRobustnessTest` covers temperature reservation and bitmap bounds
in the smallest and extreme sizes, and `WidgetTextSizeParityTest` covers the
reviewer case, the Compact/Large parity rule across the parameter sweep and
nearby state transitions. The new balance
and Compact tests failed on `3f3a810` (`micro5 phone detail gaps above 45
below 50, row height 45`; `Jersey 15 phone Compact steps expected
4/2/2/2 but was 4/2/2/1`). Re-recorded references: only Compact and Large
pictures changed; no Standard picture changed. All 52 widget goldens pass the
edge readability gate at 100% of ink border sides.

## 2026-12-30 - Short and full weekday date formats and a custom date format

**Date choices.** `WidgetDateFormat` gains `SHORT_WEEKDAY_NUMERIC`,
`FULL_WEEKDAY_NUMERIC` and the last entry `CUSTOM`. The two fixed formats
always write the numeric part as `dd.mm.yyyy` (two-digit day and month, this
order, independent of the locale). A short weekday always gets exactly one dot
after it: German `Mi., 30.12.2026` even though the CLDR short weekday already
contains a dot, English `Wed., 30.12.2026`. The full format reads `Mittwoch,
30.12.2026` / `Wednesday, 30.12.2026`. The existing three entries keep their
`DateFormat.getBestDateTimePattern` skeletons and default remains
`WEEKDAY_DAY_MONTH`.

**Custom format.** The last spinner entry shows `Custom` / `Eigenes Format`
instead of a sample date; all other entries keep showing the sample date
(2026-12-21) in their format. Choosing custom shows a text field initialized
with the stored valid pattern (default `ddd., dd.mm.yyyy`), the live example
for the sample date, and one line with the usable values. `WidgetDatePattern`
parses patterns itself and formats with fixed JDK patterns; user text is never
passed as a pattern string to `SimpleDateFormat` or `DateTimeFormatter`.
Tokens are case-insensitive: `d`, `dd`, `ddd`, `dddd`, `m`, `mm`, `mmm`,
`mmmm`, `yy`, `yyyy`, and `EEE`/`EEEE` for short/full weekday. `T`, `TT`, `TTT`, `TTTT`
are day/day-number/short/full weekday aliases and `J`, `JJ`, `JJJJ` are year
(full/two-digit/full) aliases, following German Excel date codes; they are
accepted in every language, so a saved German pattern stays valid after an
app language change. Everything that is not a token is literal, and single
quotes hold literal text (`''` produces one apostrophe). German short
weekdays keep their own dot unless the next literal starts with a dot, so
`ddd., dd.mm.yyyy` still produces `Mi., 30.12.2026`. Empty input, input
without a token, more than 30 characters, unknown tokens, an unclosed quote
and characters not present in all three bundled pixel fonts are rejected with
a short localized message at the field; line breaks and tabs in the field
immediately become a space, and other invisible characters are named by their
code point (`U+200B`). The widget keeps the last valid pattern while the
field shows the invalid text and message; text, cursor and error survive
rotation. Valid patterns save while typing (no Apply button), survive
rotation/restart/app update, and `resetWidgetDisplaySettings` removes both the
date format and the custom pattern key. A missing, unknown or broken stored
value falls back to the default format or default pattern; the pattern getter
and `WidgetDisplaySettings.fromStored` validate the stored value. The text
field and its panel are greyed out together with the date format while the
date row is off. `docs/DEVELOPMENT.md` lists the settings.

**Long row 2.** All three fonts, 4x2 and smaller widgets, English and German
were checked with long place names. Row 2 still shrinks text down to the
existing 5.1 dp readability minimum first; before going below that minimum
the date now shortens step by step in this order: full weekday to short
weekday, four-digit year to two digits, then without weekday (for example
`Wednesday, 30.12.2026` -> `Wed., 30.12.2026` -> `Wed., 30.12.26` ->
`30.12.26`). Custom patterns shorten long weekdays, four-digit years and
weekday tokens the same way. If even the shortest date and the place do not
fit, the split fallback keeps the date at its minimum and reserves the
temperature as its own part: only the place name is shortened (`..`) until it
fits next to the complete temperature, which is never cut, even for `-15°`
and `-105°` in the smallest widget. Nothing overlaps and the temperature
stays visible. Existing formats keep their previous layout path and all
committed reference pictures unchanged; the split fallback only shortens the
place name, never the temperature. `WidgetLabels` supplies the
candidate texts; `WidgetLayout.kt` only adds the optional fallback list and
the row-2 choice loop so the text-size work stays separate. The widget's
screen-reader description still uses the full selected date text, not the
shortened visible row-2 text. The provider contract v1 is unchanged.

**Tests.** `WidgetDatePatternTest` covers all tokens in both languages, quoted
literals, dot collapsing and every error; `WidgetFormatsTest` covers both new
fixed formats and renderer custom/fallback output; `WidgetDisplay080Test` and
`WidgetSettings080Test` cover stored values, fallback and reset;
`WidgetDateFormatSettingsTest` covers the field, live example, validation,
saving while typing, restart and reset in English and German;
`WidgetDateFormatLayoutTest` renders long dates with long places for all
fonts and smaller widgets, checks the shortening order and checks that the
screen reader keeps the full date. `WidgetDateFormatRobustnessTest` covers
language-independent German tokens, pasted whitespace and named invisible
characters, and invalid text/cursor/error across rotation. No reference
picture changed.

## 2026-12-31 - Widget taps open the weather source, Widget settings reconfigures

A tap on the clock or date keeps its alarm, calendar or chosen app target. All
weather zones (top, place, detail row and every forecast column, including
placeholders) go through the one non-exported invisible tap activity, which
decides at tap time and opens only while in front (Breezy lookup off the main
thread, toast after 800 ms, 10 s limit). With an installed Breezy Weather build
and weather from Breezy or a mode other than Open-Meteo-only, it opens Breezy's
main page at the widget's place, today's page for details, or the tapped day
for a forecast column (a placeholder counts like the place), using the
exported MainActivity actions and extras. Otherwise it opens the Open-Meteo
map link in the browser (place, precipitation for details, noon in the phone's
time zone written in UTC for another day), or shows the short Breezy-missing toast in Breezy-only
mode without Breezy. No target shows a short toast and nothing else; bitweather
itself is never a tap target, and TalkBack descriptions name the real source.
The widget is `reconfigurable` (not `configuration_optional`) and keeps a small
per-widget state file of first seen time and the silent first configure call;
a later configure call or an update marks the widget placed and opens
bitweather's Settings, while a new widget stays silent so Launcher3 still
calls the configure activity and learns its cell size.

## 2027-01-01 - Six more checked pixel fonts (0.10.0)

**List and default.** The fixed list in `app/src/main/assets/fonts.json` gains
Pixeloid Sans, ProggyClean, Monocraft, Scientifica, Tiny5 and Ark Pixel 10
after the three existing fonts. Press Start 2P stays the default; an unknown
or blank stored font id resolves to it exactly as before (tests in
`FontCatalogTest` and the provider fallback test). All nine fonts pass the
extended checks with 84 required characters (`0-9 A-Z a-z äöüÄÖÜß ° : . / - ,
% + ' é è ç ñ å ø`), integer grid units, whole `nativePx` values and the
native-vs-4x FreeType crispness proof with zero mismatched pixels.

**Licences first.** Pixeloid Sans is the unchanged original from the official
Pixeloid 1.0 archive, OFL 1.1 with Reserved Font Name "Pixeloid" (shipped
unchanged under its own name). ProggyClean is the unchanged original from
`bluescan/proggyfonts`, MIT License, no Reserved Font Name. Monocraft is the
unchanged v4.2.1 original, OFL 1.1, copyright Idrees Hassan, no Reserved Font
Name. Scientifica is the unchanged v2.3 original, OFL 1.1, copyright 2020
Akshay Oppiliappan, no Reserved Font Name (the font name table says 2021).
Tiny5 is the unchanged variable original from Google Fonts, OFL 1.1, no
Reserved Font Name; the author repository's current OFL text with the 2026
copyright line is shipped. Ark Pixel 10 is the unchanged proportional latin
TTF from the 2026.11.10 release, OFL 1.1, copyright 2021 TakWolf, no Reserved
Font Name. Licence texts sit next to each TTF and as identical copies in
`licenses/`; the bundled licence page lists all nine entries and ProggyClean
is noted as MIT in the app, README, development docs and third-party notices.

**Checks.** `check_font_grid.py` requires all 84 characters and, without
arguments, compares every bundled font with its `fonts.json` gridUnit, upm
and nativePx. `check_font_render.py` checks every bundled font and its
declared nativePx; a deliberately wrong nativePx makes both checks fail.
`check_fonts.py` validates OFL and MIT texts, tolerates real-world spelling
differences between the font name table and the official licence copyright
line while still requiring the holder tokens, pins the SHA-256 of all nine
font files, and checks every letter in `DRAWABLE_RANGES` against the font's
normal width or its required fallback entry (unneeded entries fail too). The
static regular Tiny5 from the author repository was checked and rejected
because its 13 advances and 78 glyph renderings differ from the bundled
variable default instance. The gate also runs `check_font_render.py`.

**Layout and letter fallbacks.** `WidgetLayout.kt` is byte-for-byte identical
to 0.9.0 (`git diff --stat 849f664 -- app/src/main/java/org/upbox/weatherwidget/WidgetLayout.kt`
is empty); the earlier layout changes were withdrawn. Fonts can
carry a `fallbacks` map in `fonts.json`; one application point in
`WidgetBitmapRenderer.prepare` maps every measured and drawn string through
`FontTextFallback` before layout, while screen-reader text, settings, provider
and stored data keep the original spelling. Old fonts have no list and return
the same String instance. ProggyClean needs 101 letter entries, Monocraft 12
and Scientifica 49 (all its double-width letters, including the four
ligatures); Pixeloid Sans, Tiny5 and Ark
Pixel 10 need none, and missing non-letter signs are listed in `docs/FONT.md`
instead of being replaced. The unchanged 0.9.0 layout has the following
pinned 4x2 fallback minimum values in `WidgetLetterHeightTest`: Pixeloid Sans
7 px and ProggyClean 8 px at 320 dpi, ProggyClean 16 px at 560 dpi, Monocraft
14 px at 480 dpi, Scientifica 7 px at 320 dpi, and Ark Pixel 10 7 px at
320 dpi and 14 px at 480 dpi; all other cases keep the full 5.1 dp minimum.
The forecast-icon test pins Press Start 2P's 0.9.0 16 px icon and 21 px
digits at 4x2 fallback and 440 dpi. `WidgetStyleRenderTest` pins the one
0.9.0 outline step-down on its 1080x420 plan: Monocraft at Standard uses 6
cells without outline and 5 with outline, while all other font and text-size
pairs keep the same clock step in Off, Shadow and Outline.

**Settings and references.** The font list stays the same vertical radio
group with pixel samples, now nine entries; the page scrolls on phones. An
alternative (a spinner or a two-column grid) was considered but not built to
keep the look of today. The 52 old widget and readability reference images
from 849f664 stay byte-identical. Two settings references changed only in
height because six new radio rows appear (`settings_en.png` 411x3997,
`settings_de.png` 411x4011). New references exist only for the six new fonts
(36 widget + 36 readability images); after recording them again with the
restored 0.9.0 layout none of the 126 reference files changed. The emulator
Maestro flow still selects the three original fonts and was not run for this
task.

## 2027-01-01 - Fourth icon pack and icon pack format v2

**Format v2.** Icon pack format v1 stays unchanged: 39 PNGs (26 weather at
16x16 and 13 metric at 8x8), version 1 in `pack.json`. Version 2 adds 26
larger weather drawings in `weather-large/`, all one square size from 20 to 32
pixels declared as integer `largeWeatherSize` in `pack.json` (missing or out of
range is refused, as is `weather-large/` in a v1 pack); all 26 must be present
and follow the same RGBA, hard alpha, 32-colour and under-4096-byte rules.
`metric/` stays 8x8. The 16x16 drawings stay because small widgets draw 16 or
32 px icons and provider contract v1 promises 16x16 and 8x8 PNGs and never
offers the larger files. User packs are copied and served with `weather-large/`
and replacing a v2 pack by a v1 pack removes the old larger files. Rejected:
v2 without 16x16 files (breaks provider contract), a built-in pack outside the
format (needs a second rule set), or redrawing all icons at 16x16 (loses the
fine parts). `bitweather 0.9.0` refuses v2 with "version is 2 (expected
integer 1)" and keeps the old pack; v1 packs and settings survive the update.

**Built-in pack.** The fourth built-in pack is "Pixel icons, based on Syed
Sarib" (id `syed`, de "Pixelsymbole nach Syed Sarib"), generated by
`scripts/gen_symbols23.py` and based on the CC BY 4.0 pixel set by Syed Sarib
with modified dark edges on sun and moon with star; the cloud silhouette,
colours and shading come from the set, all other weather icons, all 16x16
versions and all 8x8 metrics were drawn for bitweather. Lucide shapes carry
the ISC notice, and the moon also carries the Feather MIT notice. The colour
default pack stays the default.

**Layout and preview.** The widget plans with 16x16 boxes as before and then
`WidgetLargeIcons` swaps a weather drawing where the largest whole factor f
with `f * size <= 110 %` of the box is still `>= 85 %` of the box, falling
back to 16x16 when room is missing (current icon: right edge and middle line
stay, clear of clock, stale mark, top edge and row below; forecast: all days
change together, day name up by 2 and temperature down by 3 for 5 extra pixels,
must be narrower than the column). Each larger file is read and decoded once
per render; a missing, damaged or wrongly sized file falls back to the 16x16
file. Settings previews show the larger drawing for the new pack, reading all
four samples from `weather-large/` or all four from `weather/`, never a mix;
v1 packs keep their pixel-identical previews.

**Tests.** `IconPackValidatorTest`, `scripts/test_validate_iconpack.py`,
`BuiltinIconPackTest`, `IconPackStoreTest`, `WidgetLargeIconsTest`,
`ConfigActivityTest` and the new six `widget_syed_*` Roborazzi references
(4x2, 5x3 and phone on dark and light) cover the format, fallback, preview and
layout. `scripts/check.sh` validates the pack, runs `gen_symbols23.py --check`
and the readability gate includes the new references. Existing references stay
unchanged except the settings screens (fourth row).
