# bitweather

An open-source Android weather app with a standalone pixel-art home-screen
widget and an optional read-only data provider for third-party apps.
`bitweather` is the working title.

- **applicationId / namespace:** `org.upbox.weatherwidget` (fixed, independent of the final name)
- **App label:** bitweather
- **Licence:** GPL-3.0-or-later

## Purpose

bitweather is a standalone app: it fetches and caches weather data (Breezy
Weather if available, else Open-Meteo) and ships a resizable pixel-art
home-screen widget that draws its complete clock, date, current conditions,
optional detail row and five-day forecast itself, so it works in any launcher.
It also keeps an optional read-only `ContentProvider` contract v1 that exposes
the cached snapshot, the placeholder pixel-grid font and 16x16 weather icons to
third-party apps. The launcher Wobblechair no longer embeds bitweather; that
integration was removed, and the provider stays as a stable optional interface
for other apps.

The app stays dependency-light: no Glance, Compose, Play Services or proprietary
SDKs.

## Status

`0.6.1` (versionCode `7`) aligns the documentation with the standalone widget,
adds localized English/German accessibility descriptions for the widget root and
every tap zone, and commits emulator screenshots at 4x2, 5x2 and 5x3 in both
languages (Standard text size, detail row on). The contract v1
`ContentProvider` is unchanged and remains an optional interface for
third-party apps.

`0.6.0` (versionCode `6`) added the standalone widget without changing contract
v1 in any way:

- **Standalone AppWidget:** `BitweatherWidgetProvider` with
  `res/xml/bitweather_widget_info.xml` (resizable, default 4x2, resizable to
  5x2/5x3) renders one exact-size, pixel-crisp ARGB bitmap per update inside
  `RemoteViews`. Row 1 has the locale/12-24h clock, the current 16x16 icon and
  a `stale`/`veraltet` marker when data is stale; row 2 has the localized date
  and place plus current temperature; row 3 is the optional detail row; row 4
  has five forecast columns (today + localized weekdays, 16x16 icons, high/low,
  skipping past dates).
- **Strict pixel grid:** all text uses whole multiples of the active font's
  `nativePx` (`Press Start 2P`, `nativePx = 8`) with antialiasing off, and
  weather/metric icons are scaled by nearest-neighbour integer factors.
- **Readable text scales:** **Text size** setting (`Compact` / `Standard` /
  `Large`) in bitweather settings. Standard uses larger defaults than the old
  launcher view, especially the detail row at 3x `nativePx` (24 px) with 16 or
  24 px metric icons whenever width allows, stepping down to 2x only on very
  narrow widgets. Compact prefers 5x/3x/2x/2x text (clock/row 2/detail/forecast)
  and Large prefers 8x/5x/4x/4x; the layout planner steps down by whole
  multiples when a widget is narrower or shorter.
- **Configurable detail row:** switch plus five slot pickers (Feels like,
  Humidity, Wind, Precipitation, Pressure, UV index, None), Wind unit
  (`km/h` / `Beaufort`) and Text size, all localized in English and German. The
  first four slots are fixed; the fifth is shown when active and all five fit.
  Defaults are Feels like, Humidity, Wind, Precipitation, Pressure (optional).
- **Tap zones:** transparent overlays over the bitmap: clock opens the alarm
  clock, date opens the calendar, place/temperature opens bitweather settings,
  each forecast column opens Breezy Weather's
  `ACTION_SHOW_DAILY_FORECAST` with a date-mapped `DAILY_INDEX` (preferring
  `org.breezyweather`, falling back to `org.breezyweather.debug`); without
  Breezy a toast explains it and bitweather settings opens.
- **Clock freshness and battery:** immediate updates on `TIME_SET`,
  `TIMEZONE_CHANGED`, `DATE_CHANGED`, `LOCALE_CHANGED`, `SCREEN_ON`, resize and
  every settings/pack/font/refresh change. While the app process is alive,
  exact `ACTION_TIME_TICK` updates (only when the screen is interactive) and
  screen-on/off events come from a dynamic receiver; a one-shot non-wakeup
  `AlarmManager` RTC alarm at the next minute boundary is kept as a fallback
  after process death. The alarm never wakes a sleeping device; a screen-off
  tick performs no redraw or I/O and only reschedules the next check, so there
  are no minute wakeups and no widget work while the screen is off. A
  configuration-change hook also redraws on app-specific locale changes.
- **Contract v1 untouched:** the provider authority, permission, URIs, JSON
  shape/semantics and notification behaviour are unchanged.

The `0.5.0` (versionCode `5`) additive contract update remains:

- **Extra weather values:** `snapshot.current` may include `feelsLike`
  (follows `unit`), `humidity` (%), `windSpeed` (km/h), `windDir` (degrees the
  wind comes FROM), `pressure` (hPa at sea level) and `uv` (index). Values the
  source does not give are omitted, never `0` or a guess.
- **Precipitation window:** `snapshot.precip` describes the next 12 hours
  (`probMax` omitted if unknown, `startsAt`, `endsAt`, `ongoing`) in the
  place's time zone; wet means `>= 0.1 mm` per hour. One pure function with
  table tests, including the 2026-03-29 `Europe/Berlin` DST day.
- **Open-Meteo and Breezy mapping:** Open-Meteo requests the extra current
  variables plus hourly precipitation/probability; Breezy maps the extra fields
  its provider exposes and omits the rest. The debug screen shows the new
  values. Details: [`docs/PROVIDER.md`](docs/PROVIDER.md) section "Additive
  changes".

The previous `0.4.0` (versionCode `4`) cleanup remains:

- **Place search:** settings search cities through the Open-Meteo Geocoding API
  (`geocoding-api.open-meteo.com/v1/search`, device locale as `language`, no API
  key). Picking a result stores name, admin area, country, latitude and
  longitude. An **Advanced** fallback keeps raw coordinate entry plus a
  user-editable display name. Existing settings are migrated once on first
  start. The snapshot `place` is always human-readable and never `"Manual"`;
  blank names fall back to coordinates with 2 decimals.
- **Forecast length:** Open-Meteo is requested with `forecast_days=8` and the
  provider passes all cached daily entries through, keeping at least 5 days
  even with stale data (8 cached; 7 remain after a full day).
- **Optional weather data provider (contract v1) for third-party apps:**
  read-only `ContentProvider`
  authority `org.upbox.weatherwidget.data`, guarded by
  `org.upbox.weatherwidget.permission.READ_WEATHER` (dangerous, English/German
  label and description). It serves the cached snapshot JSON, the placeholder
  TTF and 16x16 weather PNGs and notifies descendants of
  `content://org.upbox.weatherwidget.data/v1` after refreshes/settings changes.
  Full contract, URIs, client permission flow and the `adb shell pm grant`
  command: [`docs/PROVIDER.md`](docs/PROVIDER.md).
- **Pixel-grid placeholder font:** Press Start 2P Regular was selected after
  outline-grid and FreeType crispness checks; `scripts/check_font_render.py`
  proves the native-px and 4x renders match pixel for pixel. Fonts are now a
  fixed, checked list in `app/src/main/assets/fonts.json`; Silkscreen and
  VT323 were tried and failed the grid check, so only Press Start 2P is
  included. The settings screen has a **Font** entry listing only the checked
  fonts; changing it notifies provider clients and updates the snapshot
  `font.nativePx`, optional `font.id` and `font.monospace`. Results, preview
  and rules: [`docs/FONT.md`](docs/FONT.md) and
  [`docs/font-preview.png`](docs/font-preview.png).
- **Legacy RemoteViews widgets removed:** the 4x2 clock/weather widget and the
  4x1 Font test spike were removed in 0.4.0 because `RemoteViews` could not
  reliably use the bundled pixel font in `TextClock`. 0.6.0 adds a new
  standalone widget that draws the pixel font itself into a bitmap instead of
  relying on `TextClock`. See [`CHANGELOG.md`](CHANGELOG.md) and
  [`docs/DECISIONS.md`](docs/DECISIONS.md).
- **Release preparation:** [`docs/RELEASE.md`](docs/RELEASE.md) explains
  keystore creation, KeePassXC, the four GitHub Actions secrets, tagging,
  Obtainium and the draft-release workflow in
  [`.github/workflows/release.yml`](.github/workflows/release.yml). Nothing is
  published by pushing to `main`; only a pushed `v*` tag builds a signed APK
  `bitweather-<version>.apk` and attaches it to a draft release.

The built-in weather and metric icons are generated placeholders in the
default icon pack under `app/src/main/assets/iconpack/` (see
[`docs/ICONS.md`](docs/ICONS.md)); the settings screen can validate and install
a user icon pack folder (pure PNG/JSON data) and switch back to the default
pack. The contact sheet is
[`docs/screenshots/icons_placeholder_preview.png`](docs/screenshots/icons_placeholder_preview.png).
The validated example pack lives in `docs/examples/iconpack-example/`.

### Packs: documentation

A pack is only data (PNG and JSON), never code. Icon packs are supported now;
fonts are a fixed checked list and user fonts are not supported yet.

- [`docs/PACKS.md`](docs/PACKS.md) - overview: what a pack is, why data only,
  what is supported now and what is not.
- [`docs/ICONPACK_FORMAT.md`](docs/ICONPACK_FORMAT.md) - exact format v1
  specification for AI agents and authors (file names, sizes, colour rules,
  checklist and validator loop).
- [`docs/ICONPACK_HOWTO.md`](docs/ICONPACK_HOWTO.md) - plain-language guide:
  what you need, a copy-and-paste AI prompt, moving files to the phone,
  installing through Settings > Icon pack, error messages and sharing/licence.

## Data sources and caching

- **Breezy Weather** (optional): read through its official data-sharing
  `ContentProvider`. Contract, package names, permission and source references
  are documented in [`docs/BREEZY_PROVIDER.md`](docs/BREEZY_PROVIDER.md).
  The Breezy read permission is `org.breezyweather.READ_PROVIDER` (or
  `org.breezyweather.debug.READ_PROVIDER` for debug Breezy builds).
- **Open-Meteo** fallback: `https://api.open-meteo.com/v1/forecast` using
  OkHttp and kotlinx.serialization with `forecast_days=8`; coordinates are the
  last known Breezy place or the saved manual place from settings (no location
  permission in v1).
- **Place search:** `https://geocoding-api.open-meteo.com/v1/search` with
  `language` from the device locale, `count=5`, `format=json`; no API key.
- **Modes:** Auto (Breezy, then Open-Meteo), Breezy only, Open-Meteo only.
- **Cache:** last good result is stored as JSON in `files/weather_cache.json`,
  marked stale after 3 hours, and retained on refresh failures so a client
  never becomes empty when cached data exists.
- **Refresh:** WorkManager periodic work every 30 minutes (network constraint
  only for Open-Meteo-only mode), plus boot and Breezy update-notifier triggers.
  Every refresh and settings change notifies
  `content://org.upbox.weatherwidget.data/v1` descendants.
- **Optional provider:** the same cache backs the contract v1 provider
  (`org.upbox.weatherwidget.data`, `READ_WEATHER`) offered to third-party apps;
  the standalone widget renders from the cache directly and does not depend on
  the provider. Snapshot values are converted to the selected temperature unit
  on read and all cached daily entries are passed through unchanged.

No Google Play Services, Firebase, analytics or proprietary SDKs are used.
Third-party runtime dependencies are OkHttp (Apache-2.0),
kotlinx.serialization (Apache-2.0), AndroidX WorkManager (Apache-2.0) and
Kotlin stdlib (Apache-2.0). Test-only dependencies are JUnit 4.13.2
(EPL-1.0) and Robolectric 4.16 (MIT/Apache-2.0) with its open-source test
transitives; Robolectric is not packaged into the APK.

## Requirements

- JDK 17 or 21 (the bootstrap was built with Temurin 21)
- Android SDK with:
  - `cmdline-tools` (latest)
  - platform **Android 17 / API 37** (`platforms;android-37.0`)
  - `build-tools;37.0.0`
  - `platform-tools` (for `adb`)
- Android SDK licences accepted

No Android Studio installation is required; the Gradle wrapper downloads
Gradle 9.9.4 on first use.

## Build steps

From the repository root:

```bash
source scripts/env.sh          # finds JDK 17/21 and the Android SDK, sets JAVA_HOME/ANDROID_HOME/PATH
bash scripts/check.sh          # lint + unit tests + debug APK; prints PASS or FAIL
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

To build without running lint and tests:

```bash
source scripts/env.sh
./gradlew --no-daemon assembleDebug
```

Release builds need the four signing environment variables
(`BITWEATHER_KEYSTORE_BASE64`, `BITWEATHER_KEYSTORE_PASSWORD`,
`BITWEATHER_KEY_ALIAS`, `BITWEATHER_KEY_PASSWORD`). Without all of them a
release build fails with a clear error instead of using the debug key. See
[`docs/RELEASE.md`](docs/RELEASE.md) for keystore creation, secret setup and
tagging.

### Toolchain notes

`scripts/env.sh` looks for a JDK 17 or 21 under `~/tools`, `/usr/lib/jvm` or an
existing `JAVA_HOME`, and for a usable Android SDK (with `cmdline-tools/latest`,
`platforms/` and `build-tools/`) in `ANDROID_HOME`, `ANDROID_SDK_ROOT`,
`~/tools/android-sdk`, `~/opt/android-sdk` or `~/Android/Sdk`.

Tool versions are pinned in `gradle/libs.versions.toml` and the Gradle wrapper:

| Component | Version |
|---|---|
| Gradle wrapper | 9.9.4 |
| Android Gradle plugin | 9.5.3 (built-in Kotlin) |
| Kotlin serialization plugin | 2.2.10 (matches built-in Kotlin) |
| OkHttp | 4.12.0 |
| kotlinx.serialization JSON | 1.8.1 |
| AndroidX WorkManager | 2.11.2 |
| Robolectric (test only) | 4.16 |
| Android build tools | 37.0.0 (pinned) |
| compileSdk / targetSdk | 37 |
| minSdk | 26 |
| Java / Kotlin bytecode target | 17 |
| App version | 0.6.1 (versionCode 7) |

### Continuous integration

- `.github/workflows/build.yml` is a manual-only (`workflow_dispatch`) workflow
  that runs `lint`, `testDebugUnitTest` and `assembleDebug` and uploads the debug
  APK as the `bitweather-debug-apk` artifact. It is not triggered by pushes or
  pull requests.
- `.github/workflows/release.yml` triggers only on pushed `v*` tags. It runs
  lint/tests and `assembleRelease` with the four `BITWEATHER_*` secrets, names
  the APK `bitweather-<version>.apk` and attaches it to a **draft** GitHub
  release whose notes are the matching `CHANGELOG.md` section. Both workflows
  are linted locally with `actionlint`.

## Testing on a device

For the optional contract v1 provider, grant a third-party client package the
read permission as shown in [`docs/PROVIDER.md`](docs/PROVIDER.md) and verify
snapshot/font/icon URIs with `adb shell content query` or the client app. The
standalone widget needs no permission grant. The settings screen lets you
search for a city (needs network) or set a place via the advanced coordinate
fields, then tap **Refresh now**.

Install the debug APK:

```bash
source scripts/env.sh
bash scripts/check.sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The committed test evidence consists of Robolectric provider tests (permission,
snapshot schema/units/place fallback, font snapshot keys and active font URI,
8-day forecast pass-through, icon URIs including metric icons, notifications),
font catalog/check-script consistency tests, icon pack validator/store tests,
geocoding fixture parsing, settings migration, the default/example pack
validation and the doc-to-example-pack check in `scripts/check.sh`, plus widget
tests for integer nearest-neighbour scaling, exact-size bitmap rendering with
zero antialiasing, zero clipping at 4x2/5x2/5x3 in Compact/Standard/Large and
English/German, widget display settings, localized plain-text content
descriptions on the widget root and every tap zone in English and German,
Breezy `DAILY_INDEX` mapping and tap intents, clock ticker scheduling and the
unchanged v1 provider contract. Six emulator home-screen screenshots with real
weather data are committed under [`docs/screenshots/`](docs/screenshots/README.md)
(4x2, 5x2 and 5x3 in English and German, Standard text size, detail row on)
with per-screenshot visible-text and clipping/mixed-language statements.
Real-device provider permission, geocoding search network calls, third-party
client font/icon rendering and release signing with the real keystore are not
verified on a physical device in this repository run.

## Repository layout

```text
app/                         Android application module
  src/main/java/.../data/    Weather models, Breezy/Open-Meteo/geocoding clients,
                              cache, repository, settings, provider contract,
                              widget display settings
  src/main/java/...          MainActivity, ConfigActivity, WeatherIcons, standalone
                              widget provider, bitmap renderer, layout planner,
                              labels, Breezy forecast intents and clock ticker
  src/main/assets/iconpack/  Built-in default icon pack (pack.json, 16x16 weather, 8x8 metric PNGs)
  src/main/assets/fonts.json Fixed list of checked pixel fonts (default: press-start-2p)
  src/main/assets/fonts/     Checked Press Start 2P TTF and OFL text next to it
  src/main/res/layout/       Config/debug, main and standalone widget layout
  src/main/res/xml/          AppWidget provider info (resizable 4x2 default)
  src/test/java/...          JVM + Robolectric tests (data, provider, icon packs,
                              settings, geocoding, widget rendering/layout/taps)
  src/test/resources/        Recorded Open-Meteo Berlin forecast and geocoding fixtures
docs/examples/iconpack-example/  Valid example icon pack (mint/pink placeholder palette)
docs/BREEZY_PROVIDER.md      Breezy ContentProvider contract with source references
docs/PROVIDER.md             bitweather contract v1 provider, permission and adb grant
docs/FONT.md                 Fixed checked font list, candidate evaluation, crispness proof
docs/PACKS.md                Pack overview: data only, supported icon packs, fixed fonts
docs/ICONPACK_FORMAT.md      Exact icon pack format v1 spec for AI agents and authors
docs/ICONPACK_HOWTO.md       Plain-language icon pack guide with copy-paste AI prompt
docs/font-preview.png        FreeType 4x sample sheet of the placeholder pixel font
docs/DECISIONS.md            Toolchain, font, data-layer, provider and cleanup decisions
docs/ICONS.md                Icon pack format v1, validation, placeholders and replacement guide
docs/RELEASE.md              Keystore, KeePassXC, GitHub secrets, tagging, Obtainium
docs/screenshots/            Placeholder icon contact sheet and six widget screenshots
CHANGELOG.md                 Keep a Changelog history 0.1.0 to 0.6.1
gradle/libs.versions.toml    Version catalog
licenses/                    Third-party licence texts (Press Start 2P OFL, Robolectric)
scripts/env.sh               Toolchain discovery environment
scripts/check.sh             Lint + tests + assemble debug gate
scripts/extract_changelog.py Release notes extraction for the release workflow
scripts/check_font_grid.py   Font outline pixel-grid checker (fontTools)
scripts/check_font_render.py FreeType native vs 4x crispness proof + preview
scripts/check_fonts.py       Checks fonts.json against bundled TTF files and the grid checker
scripts/gen_placeholder_icons.py  Deterministic Pillow generator for placeholder packs
scripts/validate_iconpack.py Icon pack format v1 validator (Pillow)
scripts/check_iconpack_docs.py Checks every file named in ICONPACK_FORMAT.md exists in the example pack
.github/workflows/build.yml  Manual debug CI workflow
.github/workflows/release.yml Tag-triggered signed draft release workflow
```

## Licence

bitweather is free software licensed under the **GNU General Public License,
version 3 or (at your option) any later version** (`GPL-3.0-or-later`). See
[`LICENSE`](LICENSE). Source files carry SPDX licence identifiers.

The bundled **Press Start 2P** placeholder font is licensed under the SIL Open
Font License 1.1; its licence text is next to the font at
`app/src/main/assets/fonts/PressStart2P-OFL.txt` (identical copy in
[`licenses/PressStart2P-OFL.txt`](licenses/PressStart2P-OFL.txt)). Pixelify
Sans (0.2.0) was removed in 0.3.0, and Silkscreen and VT323 were rejected in
0.5.0, because they failed the pixel-grid check (grid unit 1).
Test-only Robolectric is distributed under the MIT License (with
Apache-2.0-licensed portions); see [`licenses/README.md`](licenses/README.md).

## Credits

- Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather).
- **Press Start 2P** by CodeMan38 / The Press Start 2P Project Authors,
  distributed via
  [google/fonts](https://github.com/google/fonts/tree/main/ofl/pressstart2p)
  under the SIL Open Font License 1.1. It is a placeholder until replaced by
  the project's own pixel-grid font (see [`docs/FONT.md`](docs/FONT.md)).
- Built with the Android Open Source Project SDK, Kotlin and Gradle.
