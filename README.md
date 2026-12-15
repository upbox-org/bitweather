# bitweather

An open-source Android home-screen clock and weather widget in pixel-art style.
`bitweather` is the working title.

- **applicationId / namespace:** `org.upbox.weatherwidget` (fixed, independent of the final name)
- **App label:** bitweather
- **Licence:** GPL-3.0-or-later

## Purpose

A small, dependency-light Android widget that shows the time and weather as a
crisp pixel-art panel. The widget deliberately uses platform `RemoteViews` only
(no Glance, no Compose), so it can render on any compatible launcher without a
large UI stack.

## Status

`0.2.0` (versionCode `2`) contains the real pixel-art clock + weather widget
(4x2 default, resizable), the weather data layer, the debug/config screen and
the earlier 4x1 **Font test** spike widget for the pending real-phone font
test.

The widget shows:

- **Row 1:** large `HH:mm` clock (`TextClock` with the bundled Pixelify Sans
  font) left; current condition icon right.
- **Row 2:** locale-aware date left (e.g. `Di., 15. Dez.`); `<place> <temp>°`
  right.
- **Row 3:** five equal forecast columns (today/weekday label, day-variant
  icon, `max°/min°`).
- Transparent background, white text with a 1 px dark shadow, a small amber
  `STALE` marker for cached data older than 3 hours, full TalkBack weather
  description, and tap targets for clock, date and weather (clock app,
  calendar at today, Breezy Weather if installed else the bitweather config
  activity, with config fallback when no app handles an intent).
- Clock/date are bound through the small `WidgetClockBinder` interface so the
  TextClock implementation can be swapped later if the real-phone font spike
  shows launchers drop the bundled font. See [`docs/SPIKE.md`](docs/SPIKE.md)
  for the device font test procedure and [`docs/DECISIONS.md`](docs/DECISIONS.md)
  for the design log. On the bootstrap emulator (AOSP Launcher3, Android 16)
  the `TextClock` half of the font test fell back to the system default font
  while the bitmap half rendered Pixelify Sans; the real-phone test is still
  pending.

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
  Breezy update-notifier broadcast receiver.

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
| App version | 0.2.0 (versionCode 2) |

### Continuous integration

`.github/workflows/build.yml` is a manual-only (`workflow_dispatch`) workflow
that runs `lint`, `testDebugUnitTest` and `assembleDebug` and uploads the debug
APK as the `bitweather-debug-apk` artifact. It is not triggered by pushes or
pull requests. The workflow is linted locally with `actionlint`.

## Testing on a device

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
  src/main/res/font/         Bundled Pixelify Sans font
  src/main/res/drawable-nodpi/ Placeholder 16x16 weather icons (RGBA PNG)
  src/main/res/layout/       Widget layouts and config/debug screen
  src/main/res/xml/          AppWidget provider info (4x2, resizable)
  src/test/java/...          JVM + Robolectric tests, icons/taps/provider/snapshots
  src/test/resources/        Recorded Open-Meteo Berlin fixture
docs/BREEZY_PROVIDER.md      Breezy ContentProvider contract with source references
docs/DECISIONS.md            Toolchain, font, data-layer and 0.2.0 widget decisions
docs/ICONS.md                Placeholder icon names, format, palette, Aseprite replacement
docs/SPIKE.md                On-device font test instructions
docs/TESTING.md              0.2.0 real-device manual checklist
docs/screenshots/            Committed Robolectric native-graphics snapshots
gradle/libs.versions.toml    Version catalog
licenses/                    Third-party licence texts (Pixelify Sans OFL, Robolectric)
scripts/env.sh               Toolchain discovery environment
scripts/check.sh             Lint + tests + assemble debug gate
scripts/gen_placeholder_icons.py  Deterministic Pillow generator for placeholder icons
.github/workflows/build.yml  Manual CI workflow
```

## Licence

bitweather is free software licensed under the **GNU General Public License,
version 3 or (at your option) any later version** (`GPL-3.0-or-later`). See
[`LICENSE`](LICENSE). Source files carry SPDX licence identifiers.

The bundled **Pixelify Sans** font is licensed under the SIL Open Font License
1.1; its licence text is in
[`licenses/PixelifySans-OFL.txt`](licenses/PixelifySans-OFL.txt).
Test-only Robolectric is distributed under the MIT License (with
Apache-2.0-licensed portions); see [`licenses/README.md`](licenses/README.md).

## Credits

- Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather),
  whose clock/weather widget this project rebuilds in pixel-art style.
- **Pixelify Sans** by The Pixelify Sans Project Authors
  (<https://github.com/eifetx/Pixelify-Sans>), distributed via
  [google/fonts](https://github.com/google/fonts/tree/main/ofl/pixelifysans)
  under the SIL Open Font License 1.1.
- Built with the Android Open Source Project SDK, Kotlin and Gradle.
