# Decisions

Decision log for the bitweather bootstrap. Dates are UTC.

## 2026-12-15 — Toolchain and build

**Environment.** The shared build host already had a user-local JDK and Android
SDK, so nothing needed `sudo` and no duplicate SDK was installed:

- JDK: Temurin 21.0.12.1+1 LTS (`/home/dennis/opt/jdk-21.0.12.1+1`)
- Android SDK: `/home/dennis/opt/android-sdk`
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

## 2026-12-15 — Pixel font choice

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

All required characters — `0-9 A-Z a-z ä ö ü Ä Ö Ü ß °` — are present in both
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
the left half answers the question. See `docs/SPIKE.md`.

## 2026-12-15 — Font spike observation on the bootstrap emulator

Before Dennis's phone test, the debug APK was installed on a local headless
emulator (Pixel 7 profile, AOSP Android 16 / API 36 default x86_64 image,
AOSP Launcher3, 420 dpi) and the widget was pinned via the app's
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
for the expected likely outcome but does not replace Dennis's phone test in
`docs/SPIKE.md`, since OEM launchers may behave differently. If confirmed on the
phone, the final widget must draw the clock with the pixel font via bitmap (or
another mechanism that does not rely on `TextClock`'s `fontFamily`).

## 2026-12-15 — Weather data layer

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
boot, when a widget is added/updated, when settings change, and on Breezy's
`ACTION_UPDATE_NOTIFIER` broadcast (optional data-sharing integration).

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
