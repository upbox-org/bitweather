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

`0.1.0` is a bootstrap release (versionCode `1`). It contains the project
scaffold, the build/check tooling, one 4x1 spike widget called **Font test** and
the weather data layer.

The font spike asks a single question: does a `TextClock` inside a
`RemoteViews` widget honour a custom bundled pixel font on a real launcher?
The widget shows the time twice: on the left in a `TextClock`, and on the right
rendered into a bitmap with the same font as a control. See
[`docs/SPIKE.md`](docs/SPIKE.md) for the device test procedure and
[`docs/DECISIONS.md`](docs/DECISIONS.md) for the design log. On the bootstrap
emulator (AOSP Launcher3, Android 16) the `TextClock` half of the font test
fell back to the system default font while the bitmap half rendered Pixelify
Sans; the real-phone test is still pending via `docs/SPIKE.md`.

The weather widget itself is not built yet; the data layer is wired up and
exposed through **Weather data & debug** in the app (open the app → tap the
button). It shows source mode, Breezy access status, active source, raw cached
values, `updatedAt`, last error, manual coordinates and a **Refresh now**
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
Kotlin stdlib (Apache-2.0).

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
| Android build tools | 37.0.0 (pinned) |
| compileSdk / targetSdk | 37 |
| minSdk | 26 |
| Java / Kotlin bytecode target | 17 |
| App version | 0.1.0 (versionCode 1) |

### Continuous integration

`.github/workflows/build.yml` is a manual-only (`workflow_dispatch`) workflow
that runs `lint`, `testDebugUnitTest` and `assembleDebug` and uploads the debug
APK as the `bitweather-debug-apk` artifact. It is not triggered by pushes or
pull requests. The workflow is linted locally with `actionlint`.

## Testing on a device

Install the debug APK and add the **Font test** widget to the home screen:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then follow [`docs/SPIKE.md`](docs/SPIKE.md) for what to look for and how to
report the A/B result.

## Repository layout

```text
app/                         Android application module
  src/main/java/...          MainActivity, ConfigActivity, Font test widget and data layer
  src/main/res/font/         Bundled Pixelify Sans font
  src/test/java/...          JVM unit tests for scaling, schedule math, mapping, parsers, cache and repository
  src/test/resources/        Recorded Open-Meteo Berlin fixture
docs/BREEZY_PROVIDER.md      Breezy ContentProvider contract with source references
docs/DECISIONS.md            Toolchain, font and data-layer decisions
docs/SPIKE.md                On-device font test instructions
gradle/libs.versions.toml    Version catalog
licenses/                    Third-party licence texts (Pixelify Sans OFL)
scripts/env.sh               Toolchain discovery environment
scripts/check.sh             Lint + tests + assemble debug gate
.github/workflows/build.yml  Manual CI workflow
```

## Licence

bitweather is free software licensed under the **GNU General Public License,
version 3 or (at your option) any later version** (`GPL-3.0-or-later`). See
[`LICENSE`](LICENSE). Source files carry SPDX licence identifiers.

The bundled **Pixelify Sans** font is licensed under the SIL Open Font License
1.1; its licence text is in
[`licenses/PixelifySans-OFL.txt`](licenses/PixelifySans-OFL.txt).

## Credits

- Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather),
  whose clock/weather widget this project rebuilds in pixel-art style.
- **Pixelify Sans** by The Pixelify Sans Project Authors
  (<https://github.com/eifetx/Pixelify-Sans>), distributed via
  [google/fonts](https://github.com/google/fonts/tree/main/ofl/pixelifysans)
  under the SIL Open Font License 1.1.
- Built with the Android Open Source Project SDK, Kotlin and Gradle.
