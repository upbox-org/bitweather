# Development

Technical notes for building, testing and understanding bitweather's
internals. The product overview is in [`../README.md`](../README.md).

## Project identity

- **Name:** bitweather
- **applicationId / namespace:** `org.upbox.weatherwidget` (fixed for ever:
  Android treats another ID as another app)
- **App label:** bitweather
- **Minimum Android version:** Android 8.0 (API 26); target and compile SDK 37
- **Licence:** GPL-3.0-or-later

## Architecture

bitweather is a standalone app. It fetches and caches weather data (Breezy
Weather if available, else Open-Meteo) and ships a resizable pixel-art
home-screen widget. The widget draws its complete clock, date, current
conditions, optional detail row and five-day forecast itself into one exact-size
ARGB bitmap, placed in `RemoteViews` with transparent tap zones, so it works in
any launcher. The launcher Wobblechair no longer embeds bitweather; that
integration was removed and the provider stays as a stable optional interface
for other apps.

The app stays dependency-light: no Glance, Compose, Play Services or proprietary
SDKs. It also keeps an optional read-only `ContentProvider` contract v1 that
exposes the cached snapshot, the pixel-grid font and 16x16 weather
icons to third-party apps. The standalone widget renders from the cache
directly and does not depend on the provider.

## Widget details

- **Standalone AppWidget:** `BitweatherWidgetProvider` with
  `res/xml/bitweather_widget_info.xml` (default 4x2, resizable horizontally and
  vertically, e.g. 5x2/5x3) renders one exact-size, pixel-crisp ARGB bitmap per
  update. Row 1 has the locale/12-24h clock, the current 16x16 icon and a
  `stale`/`veraltet` marker when data is stale; row 2 has the localized date and
  place plus current temperature; row 3 is the optional detail row; row 4 has
  forecast columns (today plus localized weekdays, 16x16 icons, high/low,
  skipping past dates).
- **Strict pixel grid:** all text uses whole multiples of the active font's
  `nativePx` (Press Start 2P 8, Micro 5 11, Jersey 15 27, Pixeloid Sans 9,
  ProggyClean 16, Monocraft 18, Scientifica 11, Tiny5 8, Ark Pixel 10 10) with
  antialiasing off, and weather and metric icons are scaled by
  nearest-neighbour integer factors. Fonts are a fixed, checked list in
  `app/src/main/assets/fonts.json`; user fonts are not supported.
- **Letter fallbacks:** each new font may list letters it lacks or draws too
  wide in `fonts.json` (`fallbacks`). The widget maps them once before layout
  measurement and drawing to base letters from the same font, while settings,
  provider, stored data and the screen-reader description keep the original
  spelling. The three original fonts have no list and are unchanged.
- **Layout planner:** text is measured with the active font's real advances and
  vertical ink metrics; sizes stay whole multiples of `nativePx` and step down
  rather than clip. The planner also redistributes height when rows are turned
  off. With all rows off, one line shows `bitweather`. Standard keeps its old
  plan; Compact steps below Standard where capital letters stay at least 7 dp
  high, otherwise the row keeps the Standard step, and Large grows every
  row it can with the free height without cutting, overlapping or dropping
  values. Large steps back in the order clock, date, forecast until its gaps
  stay at least two thirds of Standard's smallest gap and the detail row's gaps
  above and below differ by at most a tenth of its height; small icons follow
  the text step. When Large cannot grow in a widget size, the settings screen
  shows a short note under Text size. Long dates shorten through the row-2
  fallback list in all three settings, including the Large growing step.
- **Rows and formats:** switches for the clock row, date/place row, detail row
  and forecast row; 3, 4 or 5 forecast days; date formats (weekday and
  day-month, day-month only, numeric, short weekday with numeric date and year
  `Wed., 30.12.2026` / `Mi., 30.12.2026`, full weekday with numeric date and
  year `Wednesday, 30.12.2026` / `Mittwoch, 30.12.2026`, and a custom
  pattern); time format (system default, 12-hour, 24-hour); pressure unit
  (hPa, inHg, mmHg); wind unit (km/h, Beaufort); temperature unit (°C/°F);
  text size (Compact, Standard, Large; Compact makes clock, date and forecast
  smaller, Large uses free height for larger steps and icons follow their text);
  detail slots (Feels like, Humidity, Wind, Precipitation, Pressure, UV index,
  None).
  Defaults: all rows on, 5 forecast days, weekday date, system time, hPa, km/h,
  Standard, slots Feels like, Humidity, Wind, Precipitation, Pressure.
- **Custom date format:** the last date choice shows a text field with the
  current pattern (default `ddd., dd.mm.yyyy`), the live example for the sample
  date and the usable values. Tokens are case-insensitive: `d`, `dd`, `ddd`
  (short weekday), `dddd` (full weekday), `m`, `mm`, `mmm` (short month),
  `mmmm` (full month), `yy`, `yyyy`; `EEE`/`EEEE` are aliases for the weekday.
  In German, `T`, `TT`, `TTT`, `TTTT` follow Excel's German day codes
  and `J`, `JJ`, `JJJJ` the year codes. Everything
  else is literal; `'text'` is quoted literal text. Empty input, input without
  a token, more than 30 characters, an unknown token or an unclosed quote, and
  characters missing from the bundled pixel fonts are rejected with a short
  message at the field; the widget keeps the last valid pattern. Valid input
  is saved while typing, survives restart and update, and a broken stored
  value falls back to `ddd., dd.mm.yyyy`. Reset display settings restores the
  default date format and removes the custom pattern.
- **Long date and place row:** row 2 shrinks text down to its existing
  minimum first. If the date and place still do not fit side by side, the date
  is shortened step by step before the text goes below that minimum: full
  weekday to short weekday, then the four-digit year to two digits, then
  without the weekday (for example `Wednesday, 30.12.2026` -> `Wed.,
  30.12.2026` -> `Wed., 30.12.26` -> `30.12.26`). The place name keeps its
  existing fit rule, nothing overlaps, the temperature stays visible, and the
  screen-reader description keeps the full selected date, not the shortened
  visible text.
- **Detail row:** every value gets the width it needs, and digits are never lower
  than 5.1 dp (0.81 mm). If space is short, the fifth value goes first, then the
  percentage in front of a time, then the text gets smaller down to the minimum,
  then whole values go from the right. Precipitation reads `until 22:00` while it
  lasts, `60% from 23:00` when it is expected and `90% now` / `90% jetzt` for
  rain without a known end, using the chance of the hour containing the draw
  time; it stays visible while it is on or expected.
- **Unknown widget size:** some launchers do not report the size of a widget
  pinned from the app until they restart. On Android 12 and later bitweather
  then sends several sizes and the launcher picks the one that fits.
- **Several sizes at once:** launchers report the size for the upright and the
  landscape home screen. Every update contains a drawing for each, because the
  widget also redraws behind an app in landscape. No drawing is larger than the
  display, and a widget that cannot be drawn keeps its old picture.
- **Colours and outline:** text colour presets (white, black, amber, green,
  cyan, pink) plus validated `#RRGGBB`; icon colour original or same as text;
  text outline Off, Shadow or Outline. The default is Outline. Shadow and
  outline are one scaled font cell (`textPx / nativePx`) wide, hard-edged with
  alpha only 0 or 255, and use an automatically chosen black/white contrast
  colour. The layout reserves their width so nothing clips.
- **Icon packs:** four built-in packs under `app/src/main/assets/` (`iconpack/`
  colour default with the approved colour art from the CC0 1.0 origin,
  `iconpack-mono/` white mono and `iconpack-dark/` outline-free dark mono from
  the older placeholder maps, generated by `scripts/gen_placeholder_icons.py`,
  plus `iconpack-syed/` "Pixel icons, based on Syed Sarib" with 23x23
  `weather-large/` drawings, generated by `scripts/gen_symbols23.py`). Format
  v1 has 39 PNGs; format v2 adds the 26 larger weather drawings and
  `largeWeatherSize` in `pack.json`. User packs are data only (PNG and JSON),
  validated by the same rules as `scripts/validate_iconpack.py`, copied into
  app-private storage and picked with the system folder picker
  (`ACTION_OPEN_DOCUMENT_TREE`). An invalid pack keeps the previous pack
  active. No storage permission is requested. The smaller 16x16 and 8x8 files
  are always kept for the provider contract v1; the widget swaps in a larger
  drawing only where the layout rule of `WidgetLargeIcons` has room.
- **Tap targets:** transparent overlays over the bitmap. The clock opens the
  alarm clock (`AlarmClock.ACTION_SHOW_ALARMS`) and the date opens the calendar
  at the current time (`content://com.android.calendar/time/<now>`); both can
  be set to an installed launchable app listed through a manifest `<queries>`
  `MAIN`/`LAUNCHER` entry (never `QUERY_ALL_PACKAGES`), and an uninstalled
  choice falls back to the system default. Every other zone (weather top,
  place, detail row and all forecast columns, including placeholders) goes
  through the non-exported, UI-less `BreezyForecastTapActivity`, which decides
  at tap time on a background thread (at most 10 s, a short toast after
  800 ms) and opens only while in front.
  - With an installed Breezy Weather build and weather from Breezy or a source
    mode other than Open-Meteo only, it opens Breezy: main page at the widget's
    place for place/current/placeholder taps (normal start page if no place is
    known), today's page for the detail row, and the tapped day for a forecast
    column.
  - Otherwise it opens the Open-Meteo map in the browser (`ACTION_VIEW` on
    `https://maps.open-meteo.com/` with `#8/LAT/LON` rounded to two decimals;
    `?variable=precipitation` for the detail row and
    `?time=YYYY-MM-DDTHHMM` in UTC for a forecast day other than today, noon in
    the phone's time zone). In Breezy-only mode without an installed
    Breezy build, a short toast says Breezy Weather is not installed and nothing
    opens.
  - A missing clock, calendar or browser target shows a short toast and nothing
    else; no tap falls back to bitweather's Settings. A tap on the widget never
    opens bitweather; the app opens only from the app list or the launcher's
    widget settings: touch and hold the widget and, depending on the launcher,
    drag it to **Widget settings** or let go and tap the pencil
    (`widgetFeatures="reconfigurable"`, with the silent first configure call
    distinguished from a later settings call in `WidgetConfigState`, marked
    placed by the pin callback and on app update).
  TalkBack descriptions name what the tap does (`Open Breezy Weather`,
  `Open weather map` or `Breezy Weather is not installed`).
- **Clock freshness and battery:** immediate updates on `TIME_SET`,
  `TIMEZONE_CHANGED`, `DATE_CHANGED`, `LOCALE_CHANGED`, `SCREEN_ON`, resize and
  every settings/pack/font/refresh change. For the full minute
  `WidgetClockTicker` sets one-shot non-wakeup alarms, which restart or unfreeze
  the app. There are two ways, chosen anew for every minute:
  - With the permission for exact alarms (`SCHEDULE_EXACT_ALARM` on Android 12
    and 12L, `USE_EXACT_ALARM` from Android 13 on; both are granted at
    installation and used for nothing else): one exact alarm at each full
    minute. It also comes in battery saver, where Android allows 72 per hour, so
    never set another exact alarm anywhere in the app.
  - Without it (Android 8 to 11, or taken away on Android 12): an inexact alarm
    a few seconds ahead, then the process waits for the minute. Battery saver
    holds it back unless the app is exempt from battery optimisation.

  While the screen is off nothing is drawn and the device is never woken; an
  alarm stays due, so Android delivers it as soon as the screen is on. There is
  no foreground service. Reasons and measurements
  are in [`DECISIONS.md`](DECISIONS.md), the measuring script is described in
  [`TESTING.md`](TESTING.md). A configuration-change hook also redraws on
  app-specific locale changes.
- **Accessibility:** localized plain-text English/German descriptions for the
  widget root and every tap zone; see `WidgetAccessibilityTest`.

## Widget resource numbers

After an app update some launchers keep the views they built from the old
version until they restart, and apply the new version's `RemoteViews` to them.
Both sides know each other only by resource numbers. If a view's number moved, a
tap on one forecast day opens another one. If the layout's number changed, such
a launcher can show an empty widget. So both stay as they were in 0.8.2, in two
files in `app/widget-ids/`:

- `stable-ids.txt` holds the numbers. The build passes it to aapt2
  (`--stable-ids`). All other resources are numbered freely.
- `views.txt` lists the same numbers with the type of each view and a checksum of
  the layout. Lines are only added, never changed or removed.

**When you change the widget layout,** think of a launcher that still has the old
views:

- The widget has one layout for good: `R.layout.widget_bitweather`, with its
  number in `stable-ids.txt`. Never add a second widget layout: a launcher that
  keeps the old views can leave the widget invisible after a layout switch.
- New views go into this one layout, each with a new number that is in neither
  file. Commands for a missing view are ignored, so the widget must be usable
  without it.
- A view is never removed, only hidden with `setViewVisibility(GONE)`. An old
  view that gets no more commands stays visible with its last tap.
- A view keeps its number, type and meaning. For another type, add a new view.
- Only commands reach the old views. Sizes, weights and order from the XML
  arrive when the launcher builds the widget again, so a new drawing must still
  fit the old tap areas.

`scripts/check_widget_ids.py` is red after every change of the layout and prints
the new checksum for `views.txt`. Comments and spacing do not count. It cannot
see whether a view kept its meaning.

**Do not rename** the classes in `FIXED_CLASSES` of that script: placed widgets,
icons on home screens and taps of the old version know them by name.

**Do not rename** the actions in `WidgetTapAction` or the values of `EXTRA_ACTION`,
`EXTRA_COLUMN` and `EXTRA_DATE` in `WidgetTapIntents`, from 0.9.0 on. After an app
update launchers keep the taps of the old version until the next redraw, and the
tap activity of the new version must still understand them. New actions may be
added; `WidgetTapIntentsTest` is red when a released name or key changes.

`check_static.sh` checks the files, `check.sh` and the release workflow also the
numbers in the finished APK.

## Data sources and caching

- **Breezy Weather** (optional): read through its official data-sharing
  `ContentProvider`. Contract, package names, permission and source references
  are documented in [`BREEZY_PROVIDER.md`](BREEZY_PROVIDER.md). The Breezy read
  permission is `org.breezyweather.READ_PROVIDER` (or
  `org.breezyweather.debug.READ_PROVIDER` for debug Breezy builds). Breezy data
  stays on the phone.
- **Open-Meteo** fallback: `https://api.open-meteo.com/v1/forecast` using OkHttp
  and kotlinx.serialization with `forecast_days=8`; coordinates are the last
  known Breezy place or the saved manual place from settings (no location
  permission in v1).
- **Place search:** `https://geocoding-api.open-meteo.com/v1/search` with
  `language` from the device locale, `count=5`, `format=json`; no API key. The
  manual fallback stores raw coordinates plus a user-editable display name.
- **Modes:** Automatic: Breezy Weather, otherwise Open-Meteo; Breezy Weather only;
  Open-Meteo only. Open-Meteo-only mode requires no Breezy place; Automatic
  tries Breezy first and only calls Open-Meteo when Breezy fails or is absent.
- **Cache:** last good result is stored as JSON in `files/weather_cache.json`,
  marked stale after 3 hours, and retained on refresh failures so a client
  never becomes empty when cached data exists.
- **Refresh:** WorkManager periodic work every 30 minutes (network constraint
  only for Open-Meteo-only mode), plus boot, app update, widget add/update and
  Breezy update-notifier triggers (at most one refresh in 5 minutes, later ones
  are postponed) and a manual **Refresh now**. Every refresh and
  settings change notifies `content://org.upbox.weatherwidget.data/v1`
  descendants.
- **Optional provider:** the same cache backs the contract v1 provider
  (`org.upbox.weatherwidget.data`, `READ_WEATHER`) offered to third-party apps;
  snapshot values are converted to the selected temperature unit on read and
  all cached daily entries are passed through unchanged. See
  [`PROVIDER.md`](PROVIDER.md).

No Google Play Services, Firebase, analytics or proprietary SDKs are used.
Third-party runtime dependencies are OkHttp (Apache-2.0), kotlinx.serialization
(Apache-2.0), AndroidX WorkManager (Apache-2.0) and Kotlin stdlib (Apache-2.0).
Test-only dependencies are JUnit 4.13.2 (EPL-1.0), Robolectric 4.16
(MIT/Apache-2.0) with its open-source test transitives and Roborazzi 1.82.0
(Apache-2.0); they are not packaged into the APK. Robolectric's four Android
SDK jars (`org.robolectric:android-all-instrumented` for APIs 32, 33, 35 and
36) are test-only dependencies in `gradle/libs.versions.toml`, one
non-transitive configuration per version; `:app:writeRobolectricDeps` writes
their resolved paths to `app/build/robolectric-deps.properties` before the
unit tests, so the tests download nothing and `releaseRuntimeClasspath` stays
unchanged. A test that needs another SDK version needs its jar added to the
version catalog and `app/build.gradle.kts`. Local builds take only this module
from `~/.m2` first (a first-time build downloads about 700 MB once and Gradle
keeps them); GitHub workflows run the Maven mirror init script. See
[Testing](TESTING.md#testing) for the limit and details.

## Requirements

- JDK 17 or 21 (the bootstrap was built with Temurin 21)
- Android SDK with:
  - `cmdline-tools` (latest)
  - platform **Android 17 / API 37** (`platforms;android-37.0`)
  - `build-tools;37.0.0`
  - `platform-tools` (for `adb`)
- Android SDK licences accepted
- Python 3.13.5 with Pillow 13.0.0 and fontTools 4.69.1 for the Python checks;
  create one virtual environment with:

  ```bash
  python3 -m venv .venv && .venv/bin/pip install --no-input Pillow==13.0.0 fontTools==4.69.1
  ```

  Activate it with `source .venv/bin/activate` before running `scripts/check.sh`
  (or set `BITWEATHER_PYTHON` and `BITWEATHER_FONT_PYTHON` to
  `.venv/bin/python`).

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
[`RELEASE.md`](RELEASE.md) for keystore creation, secret setup and tagging.

The README pictures in `docs/images/` (including the app icon rendered from the
adaptive-icon vector drawables) are generated from committed files by running:

```bash
python3 scripts/build_readme_images.py
```

The script needs Python with Pillow and only uses files committed in the
repository. `scripts/check.sh` runs the same script with `--check` to verify
that `docs/images/` is up to date. For `settings.png` it uses the Maestro
settings reference.

The example weather for the README references in `screenshots/example/` and
the launcher widget previews in `app/src/main/res/drawable-xxhdpi/widget_preview.png`
and `drawable-de-xxhdpi/widget_preview.png` comes from the shared
`ExampleWeather` object in
`app/src/test/java/org/upbox/weatherwidget/screenshot/ExampleWeather.kt`.
`ExampleWeatherImagesTest` renders and verifies all of those pictures with the
real renderer; run it with `-PbitweatherScreenshotMode=record` to rewrite them.
`scripts/build_widget_previews.py --check` verifies the committed drawables
against the renderer references and the 60 KB budget and is part of
`scripts/check.sh`.

To rebuild the README page screenshots locally, render `README.md` to HTML and
check it in light and dark mode at desktop and phone widths. The rendered page
is not part of the build gate.

## Toolchain notes

`scripts/env.sh` looks for a JDK 17 or 21 and for a usable Android SDK (with
`cmdline-tools/latest`, `platforms/` and `build-tools/`) in existing
environment variables and common install locations, then exports `JAVA_HOME`,
`ANDROID_HOME`, `ANDROID_SDK_ROOT` and `PATH`.

Tool versions are pinned in `gradle/libs.versions.toml` and the Gradle wrapper:

| Component | Version |
|---|---|
| Gradle wrapper | 9.9.4 (`retries=3`) |
| Android Gradle plugin | 9.5.3 (built-in Kotlin) |
| Kotlin serialization plugin | 2.2.10 (matches built-in Kotlin) |
| OkHttp | 4.12.0 |
| kotlinx.serialization JSON | 1.8.1 |
| AndroidX WorkManager | 2.11.2 |
| Robolectric (test only) | 4.16 |
| Robolectric Android SDK jars (test only) | API 32/33/35/36 `android-all-instrumented` `-i7` |
| Roborazzi (test only) | 1.82.0 |
| Android build tools | 37.0.0 (pinned) |
| compileSdk / targetSdk | 37 |
| minSdk | 26 |
| Java / Kotlin bytecode target | 17 |
| App version | 0.10.0 (versionCode 13) |

## Continuous integration

- `.github/workflows/build.yml` is a manual-only (`workflow_dispatch`) workflow
  that runs `lint`, `testDebugUnitTest` and `assembleDebug` and uploads the debug
  APK as the `bitweather-debug-apk` artifact. It is not triggered by pushes or
  pull requests.
- `.github/workflows/release.yml` triggers only on pushed `v*` tags. It runs
  lint/tests and `assembleRelease` with the four `BITWEATHER_*` secrets, names
  the APK `bitweather-<version>.apk` and attaches it to a **draft** GitHub
  release whose notes are the matching `CHANGELOG.md` section. Both workflows
  are linted locally with `actionlint`.
- Both workflows run `bash scripts/ci_maven_mirror.sh` in a step of its own
  before the first `./gradlew`, then a "Download dependencies" step:
  `:app:writeRobolectricDeps :app:compileDebugUnitTestKotlin`, at most three
  times with 60 s and 120 s pauses. The test steps stay single-run; the
  wrapper has `retries=3`. See [Testing](TESTING.md#testing) for the Maven
  mirror and the local `~/.m2` rule.

## Testing on a device

For the optional contract v1 provider, grant a third-party client package the
read permission as shown in [`PROVIDER.md`](PROVIDER.md) and verify
snapshot/font/icon URIs with `adb shell content query` or the client app. The
standalone widget needs no permission grant. The settings screen lets you
search for a city (needs network) or set a place via the advanced coordinate
fields, then tap **Refresh now**. Emulator UI flows, screenshot regression
tests, the readability gate and their commands are documented in
[`TESTING.md`](TESTING.md); report details are in
[`REPORT-0.8.1.md`](REPORT-0.8.1.md) and [`REPORT-0.8.2.md`](REPORT-0.8.2.md).
Emulator screenshots are described in
[`screenshots/README.md`](screenshots/README.md).

Install the debug APK:

```bash
source scripts/env.sh && \
  bash scripts/check.sh && \
  adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The committed test evidence consists of Robolectric provider tests (permission,
snapshot schema/units/place fallback, font snapshot keys and active font URI,
8-day forecast pass-through, icon URIs including metric icons, notifications),
font catalog/check-script consistency tests, icon pack validator/store tests,
geocoding fixture parsing, settings migration (0.7.0/0.8.0 choices kept, new
defaults, default Outline and stored Off/Shadow/Outline preserved), the
default/example pack validation and the doc-to-example-pack
check in `scripts/check.sh`, plus widget tests for integer nearest-neighbour
scaling, exact-size bitmap rendering with zero antialiasing, zero clipping at
4x2/5x2/5x3 for every checked font (Press Start 2P, Micro 5, Jersey 15,
Pixeloid Sans, ProggyClean, Monocraft, Scientifica, Tiny5, Ark Pixel 10) ×
Compact/Standard/Large × English/German, every row switch combination at 4x2,
5x2 and 5x3 with all nine fonts (equal visible row gaps and no edge contact
unless full), Micro 5 line-pitch checks, 3/4/5 forecast days,
English and German date/time formats (including 12 h/24 h), pressure
conversion, tap-target selection and uninstall fallback, reset confirmation
restoring defaults, colour parsing/validation, contrast choice,
alpha-preserving icon recolouring, one-cell text and icon outline/shadow
geometry at every scale, automatic icon contrast colour, zero clipping with
outline on, edge readability gate at >= 95% of ink border sides with contrast
3.0 including the black/white/mid-grey default matrix and permanent negative
tests, MainActivity version text, fixed-clock precipitation rendering, built-in
icon pack validation/selection, widget display settings, localized plain-text
content descriptions on the widget root and every tap zone in English and
German, provider font switching, tap-time Breezy date resolution (raw lists
starting yesterday/today/two days ago, no-temperature entries, missing date,
permission denial, slow start, timezone boundary, and activity forwarding), clock
ticker scheduling and the unchanged v1 provider contract.
Emulator home-screen screenshots are committed under
[`screenshots/`](screenshots/README.md): refreshed 0.8.2 default-style captures
(5x3 settings set with forecast row off, 3 forecast days, 12 h clock, mmHg detail
and a chosen clock tap target; 4x2/5x2/5x3 in English and German; per-font
4x2/5x2 English) rendered with the deterministic debug fixture and default
Outline, plus explicit black-text Outline on light and white-text Shadow on dark
captures, each with statements covering visible text and icons, clipping and
mixed-language status.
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
                              labels, Breezy forecast intents/tap resolver and clock ticker
  src/main/assets/fonts.json Fixed list of checked pixel fonts (default: press-start-2p; eight more)
  src/main/assets/fonts/     Checked TTFs and licence texts for all nine pixel fonts
  src/main/assets/iconpack/  Built-in colour pack with approved colour art (generated)
  src/main/assets/iconpack-mono/ Built-in white mono placeholder pack (generated)
  src/main/assets/iconpack-dark/ Built-in outline-free dark mono placeholder pack (generated)
  src/main/res/layout/       Config/debug, main and standalone widget layout
  src/main/res/xml/          AppWidget provider info (resizable 4x2 default)
  src/test/java/...          JVM + Robolectric tests (data, provider, icon packs,
                              settings, geocoding, widget rendering/layout/taps)
  src/test/resources/        Recorded Open-Meteo Berlin forecast and geocoding fixtures
app/widget-ids/              Fixed resource numbers of the widget layout and its views
docs/examples/iconpack-example/  Valid example icon pack (mint/pink placeholder palette, old shapes)
docs/BREEZY_PROVIDER.md      Breezy ContentProvider contract with source references
docs/PROVIDER.md             bitweather contract v1 provider, permission and adb grant
docs/DEVELOPMENT.md          This development guide
docs/FONT.md                 Fixed checked font list, candidate evaluation, crispness proof
docs/PACKS.md                Pack overview: data only, supported icon packs, fixed fonts
docs/ICONPACK_FORMAT.md      Exact icon pack format v1 and v2 spec for AI agents and authors
docs/ICONPACK_HOWTO.md       Plain-language icon pack guide with copy-paste AI prompt and v2 section
docs/font-preview.png        FreeType 4x sample sheet of the default pixel font
docs/DECISIONS.md            Toolchain, font, data-layer, provider and cleanup decisions
docs/ICONS.md                Icon pack formats, validation, colour art, pixel icons and placeholder packs
docs/RELEASE.md              Keystore, KeePassXC, GitHub secrets, tagging, Obtainium
docs/images/                 Generated README pictures (build with scripts/build_readme_images.py)
screenshots/example/         Renderer references for README pictures and widget-list previews
docs/screenshots/            Colour/placeholder icon contact sheets and 0.8.2 emulator widget screenshots
docs/REPORT-0.8.1.md         0.8.1 historical report with 0.8.2 correction notes
docs/REPORT-0.8.2.md         0.8.2 edge gate, scores, white before/after, golden changes
CHANGELOG.md                 Keep a Changelog history 0.1.0 to 0.8.2
gradle/libs.versions.toml    Version catalog
licenses/                    Third-party licence texts (nine font licences, pixel icons, Robolectric, Roborazzi)
scripts/env.sh               Toolchain discovery environment
scripts/check.sh             Lint + tests + assemble debug gate
scripts/check_static.sh      Python-only checks shared by check.sh and the release workflow
scripts/clock-check.sh       Measures real minute changes of the widget over adb (phone or emulator)
scripts/check_widget_ids.py  Checks the fixed numbers of the widget resources, in the sources and in APKs
scripts/check_links.py       Markdown link, anchor and backticked path checker (whole repository)
scripts/check_app_names.py   Checks README/HOWTO names and issue-form source options against strings.xml
scripts/check_licence_copies.py Checks shipped licence assets are identical to their repository copies
scripts/build_readme_images.py Deterministic generator for docs/images/ README pictures
scripts/build_widget_previews.py Copies/checks the launcher widget preview drawables
scripts/readability_report.py Edge readability gate (layout-plan ink masks)
scripts/readability_negative_test.py Permanent negative gate tests
scripts/assemble_readability_manifest.py Combine per-golden readability metadata
scripts/extract_changelog.py Release notes extraction for the release workflow
scripts/check_font_grid.py   Font outline pixel-grid checker (fontTools)
scripts/check_font_render.py FreeType native vs 4x crispness proof + preview
scripts/check_fonts.py       Checks fonts.json against bundled TTF files and the grid checker
scripts/gen_placeholder_icons.py  Deterministic Pillow generator for the colour, mono, dark and example packs
scripts/gen_symbols23.py     Deterministic Pillow generator for the Syed Sarib pixel icon pack (v2)
scripts/gen_app_icon.py     The app icon as a text drawing; writes the three ic_launcher drawables
scripts/check_app_icon.py   Checks the app icon: matches the script, grid, 66 dp circle, monochrome parts
scripts/validate_iconpack.py Icon pack format v1 and v2 validator (Pillow)
scripts/check_iconpack_docs.py Checks icon lists in ICONPACK_FORMAT.md, ICONS.md and ICONPACK_HOWTO.md against the example pack
.github/workflows/build.yml  Manual debug CI workflow
.github/workflows/release.yml Tag-triggered signed draft release workflow
```

## Licence details

bitweather is free software licensed under the GNU General Public License,
version 3 or (at your option) any later version (`GPL-3.0-or-later`). See
[`../LICENSE`](../LICENSE). Source files carry SPDX licence identifiers.

The bundled **Press Start 2P**, **Micro 5**, **Jersey 15**, **Pixeloid Sans**,
**Monocraft**, **Scientifica**, **Tiny5** and **Ark Pixel 10** pixel fonts are
licensed under the SIL Open Font License 1.1; **ProggyClean** is licensed under
the MIT License. Each licence text is next to its font at
`app/src/main/assets/fonts/` (identical copies in
[`../licenses/`](../licenses/)). Pixelify Sans (0.2.0) was removed in 0.3.0,
and Silkscreen and VT323 were rejected in 0.5.0, because they failed the
pixel-grid check (grid unit 1). Test-only Robolectric and Roborazzi and their
licence texts are documented in [`../licenses/README.md`](../licenses/README.md).

## Credits

- Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather).
- **Press Start 2P** by CodeMan38 / The Press Start 2P Project Authors,
  distributed via
  [google/fonts](https://github.com/google/fonts/tree/main/ofl/pressstart2p)
  under the SIL Open Font License 1.1. It is the default font.
- **Micro 5** and **Jersey 15** by The Soft Type Project Authors, distributed
  via [google/fonts](https://github.com/google/fonts) (`ofl/micro5`,
  `ofl/jersey15`) under the SIL Open Font License 1.1.
- **Pixeloid Sans** by GGBotNet, **ProggyClean** by Tristan Grimmer (MIT),
  **Monocraft** by Idrees Hassan, **Scientifica** by Akshay Oppiliappan,
  **Tiny5** by The Tiny5 Project Authors and **Ark Pixel 10** by TakWolf, from
  their authors' official sources under the SIL Open Font License 1.1 or MIT.
  All nine are part of the fixed checked list (see [`FONT.md`](FONT.md)).
- Built with the Android Open Source Project SDK, Kotlin and Gradle.
