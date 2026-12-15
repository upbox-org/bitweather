# bitweather

An open-source Android home-screen clock and weather widget in pixel-art style.
`bitweather` is the working title.

- **applicationId / namespace:** `org.upbox.weatherwidget` (fixed, independent of the final name)
- **App label:** bitweather
- **Licence:** GPL-3.0-or-later

## Purpose

bitweather provides the cached weather data, pixel-grid placeholder font and
weather icons for a launcher-native weather view through a documented
`ContentProvider`, and retains its earlier pixel-art `RemoteViews` clock +
weather widget as a frozen legacy widget. The app stays dependency-light: no
Glance, Compose, Play Services or proprietary SDKs.

## Status

`0.3.0` (versionCode `3`) makes bitweather the **data and asset source for a
launcher-native weather view** while keeping the earlier `RemoteViews` widgets
working as **legacy**:

- **Launcher weather provider (contract v1):** read-only `ContentProvider`
  authority `org.upbox.weatherwidget.data`, guarded by
  `org.upbox.weatherwidget.permission.READ_WEATHER` (dangerous, English/German
  label and description). It serves the cached snapshot JSON, the placeholder
  TTF and 16x16 weather PNGs and notifies descendants of
  `content://org.upbox.weatherwidget.data/v1` after refreshes/settings changes.
  Full contract, URIs, client permission flow and the `adb shell pm grant`
  command: [`docs/PROVIDER.md`](docs/PROVIDER.md).
- **Pixel-grid placeholder font:** `Press Start 2P` Regular replaced Pixelify
  Sans after checking candidate outlines with
  `scripts/check_font_grid.py`; `scripts/check_font_render.py` proves the
  native-px and 4x FreeType renders match pixel for pixel. Results, preview
  and replacement instructions: [`docs/FONT.md`](docs/FONT.md) and
  [`docs/font-preview.png`](docs/font-preview.png).
- **Legacy RemoteViews widget (frozen):** the 4x2 clock + weather widget and
  the 4x1 **Font test** spike widget remain built and working, but are frozen.
  **Reason:** `RemoteViews` cannot use custom fonts reliably — on the bootstrap
  emulator the `TextClock` fell back to the system default font while the
  bitmap half of the font test rendered the bundled font (emulator evidence:
  [`docs/emulator-font-test.png`](docs/emulator-font-test.png),
  [`docs/SPIKE.md`](docs/SPIKE.md)). The frozen widget layout change is
  `scaleType` `fitXY` → `fitCenter` in both widget layouts. New work belongs in
  the launcher-native view reading the provider.

The legacy widget shows:

- **Row 1:** large `HH:mm` clock (`TextClock` with the bundled Press Start 2P
  placeholder font) left; current condition icon right.
- **Row 2:** locale-aware date left (e.g. `Di., 15. Dez.`); `<place> <temp>°`
  right.
- **Row 3:** five equal forecast columns (today/weekday label, day-variant
  icon, `max°/min°`).
- Transparent background, white text with a 1 px dark shadow, a small amber
  `STALE` marker for cached data older than 3 hours, full TalkBack weather
  description, and tap targets for clock, date and weather (clock app,
  calendar at today, Breezy Weather if installed else the bitweather config
  activity, with config fallback when no app handles an intent).
- Clock/date are bound through the small `WidgetClockBinder` interface. On the
  bootstrap emulator (AOSP Launcher3, Android 16) the `TextClock` half of the
  font test fell back to the system default font while the bitmap half
  rendered the bundled font; that evidence is why the widget is now legacy and
  frozen. See [`docs/SPIKE.md`](docs/SPIKE.md) and
  [`docs/DECISIONS.md`](docs/DECISIONS.md).

The weather part is one low-resolution (144×72) transparent bitmap drawn with
the pixel font and 16×16 icons, upscaled by an integer factor derived from the
AppWidget min/max options with nearest-neighbour sampling and antialiasing
off, capped at 700 KiB (scale 4 max) below the RemoteViews/Binder bitmap
limit. Icons are generated placeholders (see [`docs/ICONS.md`](docs/ICONS.md)).

Review snapshots rendered by Robolectric native graphics are committed under
[`docs/screenshots/`](docs/screenshots/): weather-bitmap fixtures (sunny day,
rain, snow, clear night current, stale marker) and full-widget layout
previews. [`docs/TESTING.md`](docs/TESTING.md) is the short manual checklist
for testing on a real phone.

The weather data layer is exposed through **Widget settings & debug** in the
app (open the app → tap the button). It shows source mode, Breezy access
status, active source, raw cached values, `updatedAt`, last error, manual
coordinates, temperature unit, widget content opacity and a **Refresh now**
button.

## Data sources and caching

- **Breezy Weather** (optional): read through its official data-sharing
  `ContentProvider`. Contract, package names, permission and source references
  are documented in [`docs/BREEZY_PROVIDER.md`](docs/BREEZY_PROVIDER.md).
  The Breezy read permission is `org.breezyweather.READ_PROVIDER` (or
  `org.breezyweather.debug.READ_PROVIDER` for debug Breezy builds).
- **Open-Meteo** fallback: `https://api.open-meteo.com/v1/forecast` using
  OkHttp and kotlinx.serialization; coordinates are the last known Breezy place
  or the manual latitude/longitude from settings (no location permission in
  v1).
- **Modes:** Auto (Breezy, then Open-Meteo), Breezy only, Open-Meteo only.
- **Cache:** last good result is stored as JSON in `files/weather_cache.json`,
  marked stale after 3 hours, and retained on refresh failures so a widget
  never becomes empty when cached data exists.
- **Refresh:** WorkManager periodic work every 30 minutes (network constraint
  only for Open-Meteo-only mode), plus boot and widget-added triggers, and a
  Breezy update-notifier broadcast receiver. Every refresh and settings change
  notifies `content://org.upbox.weatherwidget.data/v1` descendants.
- **Provider:** the same cache backs the launcher contract v1 provider
  (`org.upbox.weatherwidget.data`, `READ_WEATHER`); snapshot values are
  converted to the selected temperature unit on read.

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
| App version | 0.3.0 (versionCode 3) |

### Continuous integration

`.github/workflows/build.yml` is a manual-only (`workflow_dispatch`) workflow
that runs `lint`, `testDebugUnitTest` and `assembleDebug` and uploads the debug
APK as the `bitweather-debug-apk` artifact. It is not triggered by pushes or
pull requests. The workflow is linted locally with `actionlint`.

## Testing on a device

The 4x2 widget and Font test spike below are **legacy/frozen** (see Status).
For the launcher provider, grant a client package the read permission as shown
in [`docs/PROVIDER.md`](docs/PROVIDER.md) and verify snapshot/font/icon URIs
with `adb shell content query` or the client app.

Install the debug APK:

```bash
source scripts/env.sh
bash scripts/check.sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Follow [`docs/TESTING.md`](docs/TESTING.md) for the real-widget checklist
(add the 4x2 widget, tap clock/date/weather, resize, °C/°F and opacity,
airplane-mode stale marker) and [`docs/SPIKE.md`](docs/SPIKE.md) for the
pending **Font test** widget A/B result. Snapshot PNGs in
[`docs/screenshots/`](docs/screenshots/) let you review the pixel look without
a device.

## Repository layout

```text
app/                         Android application module
  src/main/java/...          MainActivity, ConfigActivity, WeatherWidgetProvider,
                              WeatherBitmapRenderer, WeatherIcons, WidgetClock,
                              WidgetTapIntents, WidgetSizing, Font test widget and data layer
  src/main/res/font/         Bundled Press Start 2P placeholder pixel font (OFL 1.1)
  src/main/res/drawable-nodpi/ Placeholder 16x16 weather icons (RGBA PNG)
  src/main/res/layout/       Legacy widget layouts and config/debug screen
  src/main/res/xml/          AppWidget provider info (4x2, resizable)
  src/test/java/...          JVM + Robolectric tests, provider/font/icons/widget/snapshots
  src/test/resources/        Recorded Open-Meteo Berlin fixture
docs/BREEZY_PROVIDER.md      Breezy ContentProvider contract with source references
docs/PROVIDER.md             bitweather contract v1 provider, permission and adb grant
docs/FONT.md                 Pixel-grid font evaluation, crispness proof, replacement guide
docs/font-preview.png        FreeType 4x sample sheet of the placeholder pixel font
docs/DECISIONS.md            Toolchain, font, data-layer, provider and legacy-widget decisions
docs/ICONS.md                Placeholder icon names, format, palette, Aseprite replacement
docs/SPIKE.md                Historical on-device font test instructions (legacy widget)
docs/TESTING.md              Legacy-widget real-device manual checklist
docs/screenshots/            Committed Robolectric native-graphics snapshots
gradle/libs.versions.toml    Version catalog
licenses/                    Third-party licence texts (Press Start 2P OFL, Robolectric)
scripts/env.sh               Toolchain discovery environment
scripts/check.sh             Lint + tests + assemble debug gate
scripts/check_font_grid.py   Font outline pixel-grid checker (fontTools)
scripts/check_font_render.py FreeType native vs 4x crispness proof + preview
scripts/gen_placeholder_icons.py  Deterministic Pillow generator for placeholder icons
.github/workflows/build.yml  Manual CI workflow
```

## Licence

bitweather is free software licensed under the **GNU General Public License,
version 3 or (at your option) any later version** (`GPL-3.0-or-later`). See
[`LICENSE`](LICENSE). Source files carry SPDX licence identifiers.

The bundled **Press Start 2P** placeholder font is licensed under the SIL Open
Font License 1.1; its licence text is in
[`licenses/PressStart2P-OFL.txt`](licenses/PressStart2P-OFL.txt). Pixelify
Sans (0.2.0) was removed in 0.3.0 because it failed the pixel-grid check.
Test-only Robolectric is distributed under the MIT License (with
Apache-2.0-licensed portions); see [`licenses/README.md`](licenses/README.md).

## Credits

- Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather),
  whose clock/weather widget this project rebuilds in pixel-art style.
- **Press Start 2P** by CodeMan38 / The Press Start 2P Project Authors,
  distributed via
  [google/fonts](https://github.com/google/fonts/tree/main/ofl/pressstart2p)
  under the SIL Open Font License 1.1. It is a placeholder until replaced by
  the project's own pixel-grid font (see [`docs/FONT.md`](docs/FONT.md)).
- Built with the Android Open Source Project SDK, Kotlin and Gradle.
