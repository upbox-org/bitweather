# Testing

`ManifestSecurityTest` checks backup, cleartext traffic, permissions and exported components of the merged manifest through the package manager.

All Robolectric tests run under `BitweatherTestApplication` (`app/src/test/resources/robolectric.properties`): WorkManager is initialized with an executor that never runs a worker, and requests to hosts other than localhost fail at once with a message saying tests must not use the internet. Robolectric's four Android SDK jars (API 32, 33, 35 and 36) are fetched by Gradle before the tests via `:app:writeRobolectricDeps`, which writes their resolved paths to `app/build/robolectric-deps.properties`; every unit test task gets that file as the `robolectric-deps.properties` system property. A test that asks for an SDK without a jar fails with Robolectric's `no artifacts found for org.robolectric:android-all-instrumented:<version>`; add the matching jar to `gradle/libs.versions.toml` and `app/build.gradle.kts`.

## Maestro UI tests

Maestro CLI 2.14.0 is installed outside the repository at
`~/.maestro/bin/maestro` and runs with the installed OpenJDK 21. Analytics is
disabled with `MAESTRO_CLI_NO_ANALYTICS=1` and
`MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED=true` (set again by the script);
`~/.maestro/analytics.json` has `"enabled": false`. The flows run on the
existing `bitweather-ui` AVD (Android 16 / API 36, no Google services,
1080x2400, 420 dpi, Wobblechair debug launcher). The image is userdebug, so
`scripts/ui-test.sh` runs `adb root` after boot: the helper needs root to set
the fixed AVD wall clock and to read Breezy's database for the daily-list log.
`bitweather-ui` is an exact copy of the earlier stock AVD; `scripts/ui-test.sh`
defaults to it (`BITWEATHER_AVD` overrides the AVD name).

A suitable AVD can be created from the Android SDK command line:

```bash
sdkmanager "platform-tools" "emulator" "system-images;android-36;default;x86_64"
avdmanager create avd -n bitweather-ui -d pixel_7 \
  -k "system-images;android-36;default;x86_64"
```

Use the Pixel 7 profile with 1080x2400 resolution at 420 dpi, 3072 MB RAM,
6 GB data, no Play Store and no Google APIs (the `default` x86_64 image is
userdebug, so `adb root` works). Install Breezy Weather 6.2.3
(`org.breezyweather`, versionCode 60203) from its release APK because the
`widget_taps` flow asserts Breezy's DetailsActivity and database, and use a
launcher with home-screen widget support (the reference AVD includes the
Wobblechair debug launcher, which is not part of this repository). The test
data and fixed fixtures are in the repository; nothing from this VM is needed.

`scripts/ui-test.sh` refuses to start with a clear `FAIL:` message while any
other emulator process (`qemu-system*`) is running that the script did not
start, including emulators for other AVD names. It never shares or stops a
foreign emulator. It holds the shared emulator only for its own run and stops
the emulator on exit, including failures.

### How to run

From the repository root:

```bash
bash scripts/ui-test.sh                  # boot bitweather-ui, all flows
bash scripts/ui-test.sh widget_taps      # one flow (with or without .yaml)
bash scripts/ui-test.sh fonts_and_packs rows_and_formats offline
                                         # several flows, one emulator boot
```

`scripts/ui-test.sh [flow ...]` builds the debug APK when needed, refuses to
start if another emulator process is already running, boots `bitweather-ui`
headless once (`BITWEATHER_AVD_PORT`, default `5556`), installs a fresh debug
APK and seeds the debug-only fixture before every flow, fixes the AVD clock,
runs the selected Maestro flows in the given order, and writes JUnit XML
(`out/maestro/junit-<flow>.xml`),
Maestro logs (`out/maestro/logs/<flow>.log`), raw artifacts
(`out/maestro/artifacts/<flow>/`), normalized screenshots
(`out/maestro/screens/<flow>/`), extracted crop bounds
(`out/maestro/bounds/<screenshot>.json`) and proof logs such as
`out/maestro/logs/widget_taps_breezy_daily.log`,
`out/maestro/logs/widget_taps_breezy_<case>.txt` and
`out/maestro/logs/widget_taps_nocrash.log`. It also logs screen-settle times in
`out/maestro/logs/screen_settle.log`. It prints `PASS` or `FAIL` for
every flow, keeps going after a failure, verifies the committed Maestro
screenshots and the widget palette check for captured widget areas, and stops
the emulator on exit, including failures.
Golden mismatch diffs go to `out/screenshots/`. If Maestro's device discovery
transiently does not see the emulator before a flow starts (shared adb
contention), the script prints a warning, waits for the device and retries
launching Maestro; a flow that actually started is never retried. The script is
intentionally not part of `scripts/check.sh` because a full run takes several
minutes.

### Deterministic weather fixture and fixed AVD clock (debug only)

Live weather and the calendar date must not change screenshots, so the debug
build contains a fixture hook that does not exist in release builds. A
debug-only `BroadcastReceiver`
(`org.upbox.weatherwidget.debug.FixtureReceiver`, action
`org.upbox.weatherwidget.debug.FIXTURE`, optional boolean extras `stale`,
`breezy` and `redraw`, plus string extra `align`; with `redraw` it redraws
first, without `redraw` it only scrolls the settings screen and answers)
writes a fixed weather snapshot for Berlin with fixed
date/time **Mon 2026-12-21 21:02 Europe/Berlin** (forecast dates
2026-12-21..2026-12-28, precipitation window 2026-12-21 20:00-22:00
+01:00, `updatedAt` fixed at 21:02 or 16:02 when `stale=true`). It always sets
`OPEN_METEO_ONLY` and leaves the app files directory writable. `ui-test.sh`
switches airplane mode on in `prepare_flow` before this broadcast for every
flow, including `widget_taps` and `widget_tap_cold`; WorkManager's network
constraint for `OPEN_METEO_ONLY` then waits for a network, so no refresh runs,
no cache write fails and no error is stored. `breezy=true` only sets source
`BREEZY` in the snapshot for the Breezy tap flows. Their day taps follow the
snapshot source and Breezy's own database, which works in airplane mode; no
read-only files directory is used. The offline flow uses the default
Open-Meteo fixture with its own airplane-mode sequence. The script switches
airplane mode off after every flow, including failures, and on abort. After
preparing a flow and again after a successful flow it checks that the stored
`last_error` in `shared_prefs/weather_settings.xml` is empty (except in
`offline`, which intentionally stores a network error). `redraw=true` only
re-renders placed widgets from the existing cache. The debug manifest
additionally exports `ConfigActivity` for the resume helper used between
home-screen screenshots. Both exist only in `app/src/debug/` and the debug
manifest.

No app clock override exists in either source set: the helper sets the AVD wall
clock (`settings put global auto_time 0` and `date 122121022026.00`, timezone
`Europe/Berlin`) right before the fixture redraw and home/widget capture; the
UI test script also fixes it before each flow. Golden captures therefore pass
on any calendar day even when the AVD starts on a different date.

Release-build proof (run from the repository root after `source
scripts/env.sh`; release greps must print nothing / exit 1, debug greps are the
positive control and must find the fixture and fixed clock):

```bash
./gradlew --no-daemon --max-workers=2 :app:assembleDebug :app:processReleaseManifest :app:compileReleaseKotlin
grep -R "FixtureReceiver\|DebugActivityHolder\|debug.FIXTURE\|debug.activity-holder\|FIXED_NOW_MILLIS\|2026-12-21T21:02" \
  app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml
grep -R -a "FixtureReceiver\|DebugActivityHolder\|org.upbox.weatherwidget.debug.FIXTURE\|FIXED_NOW_MILLIS\|EXTRA_BREEZY" \
  app/build/intermediates/built_in_kotlinc/release/compileReleaseKotlin/classes
grep -R "FixtureReceiver\|DebugActivityHolder\|debug.FIXTURE\|debug.activity-holder\|FIXED_NOW_MILLIS\|2026-12-21T21:02" \
  app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml \
  app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes
```

Robolectric's four `org.robolectric:android-all-instrumented` jars are also
test-only dependencies in `gradle/libs.versions.toml`, resolved by one
non-transitive configuration per version; `:app:writeRobolectricDeps` writes
their resolved paths before the tests, so no unit test downloads anything.
Maven Central limits downloads of these large jars per address (HTTP 429 for
24 hours). Local builds resolve exactly this module from `~/.m2` first through
a content-filtered `mavenLocal()`; a first-time builder downloads about 700 MB
once and then Gradle keeps them. GitHub workflows call
`scripts/ci_maven_mirror.sh` in a step of their own before the first
`./gradlew`: its user-level Gradle init script asks Google's Maven Central
mirror first and falls back to Maven Central for files the mirror does not
have, while `google()` and the plugin portal stay. The mirror address lives
only in that script, not in repository `*.gradle` or `*.gradle.kts` files,
because F-Droid's scanner rejects unknown Maven hosts there. The workflows
fetch the jars and compile the unit tests in a "Download dependencies" step
with up to three attempts (60 s and 120 s pauses); test steps stay
single-run.

Dependency proof (release must be empty, debugUnitTestRuntimeClasspath is the
positive control and must contain roborazzi/robolectric entries):

```bash
./gradlew --no-daemon --max-workers=2 :app:dependencies --configuration releaseRuntimeClasspath |
  grep -Ei 'roborazzi|robolectric|maestro'
./gradlew --no-daemon --max-workers=2 :app:dependencies --configuration debugUnitTestRuntimeClasspath |
  grep -Ei 'roborazzi|robolectric|maestro'
```

### Flows

| Flow | What it exercises |
| --- | --- |
| `settings_en_de` | Main screen and settings in English, app language switched to German through the system App languages picker, main screen and settings verified in German, then restored to English. Asserts the widget preview, captures app-area goldens of the main and settings screens without the status bar. |
| `fonts_and_packs` | Selects the three original checked fonts (Press Start 2P, Micro 5, Jersey 15) and the three older built-in icon packs (Colour, Light one colour, Dark one colour) by control id, verifies its name and checked state and captures home screenshots that must differ (plus scrolled settings screenshots). The six 0.10.0 fonts and the fourth built-in pack are covered by the JVM references, not yet by this emulator flow; the Maestro settings and pack-list pictures need a new recording. |
| `style_settings` | Selects every text colour preset; checks that the own-colour field appears for Own colour and disappears for a preset; rejects an invalid hex value while keeping the previous colour; applies a valid custom hex value; switches text outline None/Shadow/Outline and resets all display settings through the confirmation dialog (including Cancel). |
| `rows_and_formats` | Turns forecast, clock, date/place and detail rows off and back on; checks the greyed-out forecast days, date format, time format and detail slot controls while their row is off; selects 3/4/5 forecast days, all date formats, 12-hour and 24-hour clocks, restores the system time format, and selects hPa/inHg/mmHg pressure units, with home screenshots and home changes verified. |
| `widget_pin` | Verifies the main screen preview and status, captures the main screen, then taps "Add widget", accepts the launcher sheet and the system confirm dialog, verifies the fixture widget on the home screen and captures its screenshot. |
| `widget_taps` | Uses the writable `OPEN_METEO_ONLY` fixture in airplane mode with snapshot source `BREEZY`. Before the flow, restores the recorded Breezy Weather 6.2.3 database `maestro/fixtures/breezyweather.db` (raw daily list starting 2026-12-20) because an emulator boot can refresh Breezy with the host date; the flow then prints the first dates of Breezy's raw daily list (must start with yesterday 2026-12-20 under the fixed clock, otherwise reports the case as NOT proven), grants Breezy read permission, taps the widget clock, date, place and forecast columns 0 (2026-12-21) and 2 (2026-12-23), asserting Breezy's MainActivity for the place, the **selected** date in DetailsActivity for the columns (Maestro `selected: true` + `containsChild`, plus saved screen-hierarchy evidence) and the top-resumed activity; revokes Breezy permission, taps column 2, asserts Breezy shows today (day 21); disables Breezy, taps the place and checks in logcat/dumpsys that the Open-Meteo map link intent was sent; scans logcat for crashes/ANRs. Saves dumpsys evidence under `out/maestro/logs/widget_taps_*.dumpsys.txt`. |
| `widget_settings` | Pins a widget and verifies no settings appear, long-presses the widget, taps the launcher's "Widget settings" within 60 s by a clock that is not set back (`first_settings_call.js` fails otherwise, because only then the pin callback is proven), asserts ConfigActivity is in front and Back leads to the home screen, takes screenshots; repeats the same after reinstalling the debug APK with `adb install -r`. |
| `widget_tap_cold` | Uses the same writable `OPEN_METEO_ONLY`/source `BREEZY` fixture in airplane mode. Restores the same Breezy database, force-stops Breezy and holds its next start for 3 s: a loop on the device waits for the new process and stops it with `SIGSTOP`, then continues it, so any app version meets the same slow start without a hook in the app. The first tap goes to forecast column 2 and must open 2026-12-23. `breezy_cold_check.js` reads the event log and fails unless this tap started Breezy through its provider and the start was really held. Then the same with 6 s and Home while waiting: the launcher must stay in front for 6 s after Breezy is running. Proof lines are in `out/maestro/logs/widget_tap_cold_proof.log`; the flow fails without them. |
| `offline` | Uses the default `OPEN_METEO_ONLY`/source `OPEN_METEO` writable fixture with its own airplane-mode sequence. Enables airplane mode, pins the widget and verifies the stale marker; opens settings, taps Refresh now, opens Diagnostics and verifies last error starts with `OPEN_METEO` and names a network failure, cached values stay, `updatedAt` stays the stale fixture value and the stale marker stays visible; disables airplane mode, taps Refresh now again and verifies a new `updatedAt` (fresh), `lastError` is `none` and the stale marker is gone on the widget. |
| `diagnostics` | Opens and closes the Diagnostics panel, verifies the privacy note, checks that the raw values show rounded coordinates (52.5, 13.4) and not the exact fixture values, and captures closed and open goldens. |

### Full-resolution Maestro screenshot goldens

All committed Maestro goldens in `screenshots/maestro/` (paths listed in
`scripts/maestro-goldens.txt`) are **full-resolution crops**, compared by
`scripts/screenshots_diff.py` (Python standard library only, no downscaling,
no clock masks):

- Home-screen screenshots are cropped to the exact bounds of the
  `org.upbox.weatherwidget:id/widget_root` node from the UI hierarchy, not
  fixed coordinates. Widget time/date, weather icon, details and forecast are
  all compared.
- App/settings screenshots are cropped to the app area between the system
  status bar and navigation bar (bounds derived from the hierarchy/system
  window nodes, not fixed coordinates), so the status-bar clock is excluded.
- Each golden screenshot is preceded in the flow by an optional failing
  `extendedWaitUntil` (`visible: "BOUNDS_<screenshot>_NOT_PRESENT"`,
  `timeout: 200`, `optional: true`) using a short timeout so Maestro saves the
  screen hierarchy for that step without failing the flow.
  `scripts/extract_maestro_bounds.py` maps the marker in `commands.json` to
  the saved hierarchy JSON and writes `out/maestro/bounds/<screenshot>.json`
  (crop rect plus widget tap-zone rects for the regions manifest). The same
  mechanism records Breezy selected-day evidence from `BREEZY_<name>_DAY_<n>`
  markers.
- **Widget pictures** compare against the state palette without snapping to
  one nearest colour: a capture pixel is equal when at least one palette
  colour is at most 8 per channel away from both the raw reference pixel and
  the capture pixel; where the reference pixel is near no palette colour, the
  capture pixel must match it exactly. The palette is the
  wallpaper colour, text colour, text/icon outline contrast colours and the
  opaque colours of the active icon pack PNGs. This absorbs the emulator
  software GPU's invisible rounding (max 6 observed) when the launcher draws
  the page with a matrix that is not a plain whole-number shift; there are
  two resting states and it can switch between runs. Any other RGB channel
  difference makes a pixel changed and one changed pixel fails. **Settings
  screenshots stay exact without snapping.** `scripts/screenshots_diff.py
  different` keeps snapping both widget states independently and then
  comparing exactly, so two states that differ only by a nearby colour still
  count as different; it accepts `--threshold` only as `0`, and any non-zero
  value is rejected explicitly. `wait_until_still` continues to compare raw
  screencaps exactly and is unchanged.
- **Known limit:** a text colour change of up to 8 in one channel snaps back
  to the palette and therefore still passes the Maestro emulator comparison.
  A change of 10 in one channel fails. Exact colours are checked by the
  Roborazzi references, which stay exact with `maxDistance = 0`. Palette
  colours closer than 16 per channel are reported by
  `scripts/test_widget_colors.py`; the palette is the colour pack's 22
  colours, so it has close pairs (for example `(207,214,230)`/`(212,220,236)`,
  distance 6), and a wrong colour in that overlap could snap to either.
- Every reference state was captured at least three times and the captures
  were compared with each other to measure noise. The per-state noise table
  is in the report for this change; no global tolerance is allowed if a state
  ever shows noise (make the capture deterministic or exclude an exact region
  with a written reason instead).
- `fonts_and_packs`, `style_settings` and `rows_and_formats` also use the same
  cropped rule in the `different` check to prove the expected widget states
  actually change. The flows scroll the settings page only through the debug
  receiver (`maestro/_scroll_to.yaml` with `TARGET` calls
  `GET /scroll-to?id=NAME`, which aligns without clock or redraw and uses the
  same double request and `before` check before a short visible check on that
  id); `scrollUntilVisible` and finger swipes are not used on the settings
  page, so scrolling it with a finger is not covered by these flows. The
  `offline_refresh_failed` capture is aligned to
  `config_section_weather_heading` before the screenshot.
- `maestro/_home_widget.yaml` calls the helper only to set the clock (one
  combined adb shell call), send the redraw broadcast and press
  `KEYCODE_HOME`. Maestro then waits once with a hard `extendedWaitUntil` on
  `org.upbox.weatherwidget:id/widget_root` (20 s). The former optional wait
  and `repeat` not-visible checks always cost several seconds even when the
  widget was already visible and never executed a retry in the recorded runs;
  the single hard wait still covers slow draws and fails clearly when the
  widget is missing.
- `maestro/_app_page.yaml` runs directly before `settle_screen.js` for every
  app-page screenshot (kind `settings` in `regions.json`, plus
  `widget_pin_main` and the two diagnostics pictures). It calls `/app-page`
  (the same clock and redraw code as `/home-widget`, without `KEYCODE_HOME`);
  `FixtureReceiver`'s redraw extra also calls `WeatherDataProvider.notifyChanged`
  so the open activity re-renders its sticky preview. For scrolled settings
  pictures the flow passes `ALIGN=<view entry name>` through `runFlow` env;
  `/app-page?align=NAME` sends the extra; its answer is
  `before=N scrollY=M`, with a non-zero broadcast result when `scrollY` is not
  the target. The helper fails on a non-zero result, waits until the screen is
  still, sends the align request a second time and fails when the second
  `before` differs from the first `scrollY` (or the position moved). A target
  that lies deeper than the page can scroll (for example
  `config_diagnostics_heading` on the closed diagnostics page) ends at the
  bottom of the page. The five
  aligned pictures are `fonts_and_packs_settings_font` (`config_font_label`),
  `fonts_and_packs_settings_packs` (`config_icon_pack_label`),
  `offline_refresh_failed` (`config_section_weather_heading`), and both
  `diagnostics_closed` and `diagnostics_open` (`config_diagnostics_heading`).
  The subflow then waits until `main_preview_image` or `config_preview_image`
  has a content description containing `Time 9:02 PM` or `Uhrzeit 21:02`,
  proving the new bitmap is on screen before the exact screenshot is taken.
  The flows use `_scroll_to.yaml` (same align request without clock change or
  redraw) before assertions and taps; `scripts/check_maestro_flows.py` rejects
  `scrollUntilVisible` in every flow and names `_scroll_to.yaml` instead.
- The emulator AVD must have `app.lawnchair.upbox.debug` as HOME launcher.
  `scripts/ui-test.sh` requires it at boot (it repairs a missing role with
  `cmd role add-role-holder --user 0 android.app.role.HOME
  app.lawnchair.upbox.debug`, logs it and checks again, otherwise fails with a
  clear message), then waits for `loading workspace complete` from `LoaderTask`
  before the first pin (warns and continues if the line is missing because
  logcat may have been cleared).
- On every failed flow (and boot failure), before anything is stopped or
  logcat cleared, `scripts/ui_evidence.py` saves a screenshot, `logcat -b all`,
  `dumpsys window`, `dumpsys activity activities`, exit-info of the launcher
  and the three app packages, `dumpsys activity oom`, `/proc/meminfo`, `dumpsys meminfo -s`,
  `dumpsys appwidget`, `dumpsys role` and the extracted widget deletion lines
  into `out/evidence/`. If the launcher reports `Deleting widget not found in
  db: appWidgetId=...` or `Removing invalid widget: id=...`, the flow is
  repeated once and `flow-results.txt` says
  `REPEAT <flow> repeated because the launcher deleted the widget`; a second
  deletion is a failure. `scripts/test_ui_evidence.py` and
  `scripts/test_ui_flow_logic.py` cover these paths offline with a fake adb.
- `scripts/ui-test.sh` supports `BITWEATHER_UI_GOLDEN_MODE=record` with
  `BITWEATHER_UI_GOLDENS_DIR=DIR` to record flow crops into `DIR` instead of
  `screenshots/maestro`, and verify mode against such a recorded directory.
- Do not call `uiautomator dump` or otherwise use UiAutomation from
  `scripts/maestro_helper.py` or flow JavaScript: Maestro's driver owns the
  single UiAutomation connection while a flow runs, and registering another
  one fails with `IllegalStateException: UiAutomationService ... already
  registered`.
- Before every `takeScreenshot` the flows call the helper endpoint
  `/settle-screen` (`maestro/settle_screen.js`). It takes two raw screencaps
  (`adb exec-out screencap`, skipping the status-bar rows) at least 300 ms
  apart and compares the pixels exactly. Raw bytes avoid slow PNG encode/decode
  on a loaded host. It repeats until two consecutive screenshots match; after
  45 s it fails with `screen did not settle` (logged in `screen_settle.log`).
  `scripts/ui-test.sh` puts the last `FAIL` line from `helper.log` into
  `flow-results.txt` so helper failures do not show only as `Unknown error`.
- `GET /no-crash` reads logcat from the device flow-start time
  (`flow-start-time.txt` written by `ui-test.sh` from `date +%s.%N`) using
  `logcat -d -b main,system,crash -T <start> -v epoch`. A dead or timed-out
  adb, an empty answer, or a buffer that does not reach back to the start
  fails the check instead of passing. `ui-test.sh` enlarges the log buffer to
  16 MB (`logcat -G 16M`) at boot and before each flow so the ring buffer
  reaches back to the flow start. The helper also reads
  `dumpsys activity exit-info` for `org.upbox.weatherwidget`,
  `org.breezyweather` and `org.breezyweather.debug` using the shared parser
  in `scripts/crash_check.py` (`reason=4 (CRASH)`, `reason=5 (CRASH_NATIVE)`
  or `reason=6 (ANR)` at or after the flow start fail). The PASS line names
  the logcat line count, time span and checked packages. `ui_evidence.py` uses
  the same exit-info parser and writes `exit_info_crashes.txt`.
- `scripts/check_widget_colors.py` verifies that every pixel in a widget area
  is within 8 per channel of the state palette (wallpaper, text, text/icon
  outline contrast colours, or an opaque colour of the active icon pack PNGs).
  Any colour further away fails with `FAIL: mixed colours: the picture was
  scaled or shifted by part of a pixel`; this covers GPU rounding up to 8 and
  rejects a scaled or fractionally shifted capture. `scripts/check.sh` runs it
  for the committed widget references (without emulator) and
  `scripts/ui-test.sh` runs it for each captured widget area.
  `scripts/test_widget_colors.py` proves all 26 references pass, a clean
  reference passes, a 0.999 scaled capture and a quarter-pixel shifted capture
  fail, one removed 3x3 letter cell fails, a text colour change of 8 passes
  (known limit) and a change of 10 fails; it also reports palette close pairs.
- `scripts/test_maestro_helper.py` tests the helper offline with real
  emulator `dumpsys` excerpts and fake adb/screencap layer: status-bar height
  from `dumpsys window displays` and the early-boot `dumpsys window windows`
  fallback, raw screencap settle ignoring status-bar changes, waiting through
  changing frames and timing out with `screen did not settle`, plus the crash
  check (dead/empty adb, crash followed by 5000 lines, crash only in
  exit-info, old exit-info ignored, buffer not reaching flow start, clean
  pass). `scripts/test_ui_flow_logic.py` runs with a fake adb and without a
  built APK (`BITWEATHER_UI_LIB_ONLY=1`), checks the helper FAIL line in
  `flow-results.txt`, the stored `last_error` check, airplane-mode cleanup and
  that failed flows make `finish_flows` exit non-zero.
- `scripts/test_visual_checks.py` is part of `scripts/check.sh`, uses only the
  standard library and works on the committed goldens. It requires EQUAL for
  every golden with itself and an unchanged copy; DIFFERENT for a widget-erased
  mutant, a main-weather-icon-erased mutant, a forecast column shifted by one
  font cell (24 px: Press Start 2P nativePx 8 × forecast multiple 3), 12 h vs
  24 h, inHg vs mmHg, 3 vs 5 days, every font pair and every pack pair; and
  compares every pair of committed goldens, failing unless they are DIFFERENT
  or belong to an explicit equal group listed in the script with a reason
  (for example the default display state, invalid hex keeping amber, or the
  English main screen in the default fixture with fixed 9:02 PM preview).
  For every committed
  widget reference (all Maestro widget goldens and all Roborazzi widget
  goldens) it also builds and requires DIFFERENT for: erasing the last 20 px
  of a text line, erasing one single character, changing one pixel, shifting
  a text line by one pixel, and changing the text colour slightly. Every
  committed golden, settings included, gets a single changed background pixel
  check. It also checks that a one-channel difference of 1 fails, that the
  CLI rejects `--threshold 0.001`, that no caller passes `--threshold`, and
  that screenshots_diff exposes no tolerance constants.

Record and verify as part of `scripts/screenshots.sh`:

```bash
./scripts/screenshots.sh record   # Roborazzi goldens + full-res Maestro crops + regions.json
./scripts/screenshots.sh verify   # also verifies Maestro goldens when out/maestro/screens exists
```

`scripts/check.sh` runs `screenshots.sh verify` and
`scripts/test_visual_checks.py`, so it checks the Maestro goldens when
emulator output exists and reports them skipped on a clean clone. The gate exports `TZ=UTC` before
running anything, matching GitHub's release workflow; a test that needs another
zone sets it itself. The Gradle test task keys its cache on `TZ`, so a stored
result from another zone is not reused. Re-record
rule (same as Roborazzi): change screenshot goldens only for an intended
visual change, run `./scripts/screenshots.sh record`, and list every changed
image in the report. Never re-record goldens just to make an unintended
`verify` failure pass.

### Flake rule

Every flow must pass in three consecutive full runs of `scripts/ui-test.sh`.
A flow that fails once in three is flaky: fix the root cause (deterministic
fixture, fixed AVD clock, waits, selector, deterministic scroll) or report it;
do not retry silently or weaken assertions. The script does not retry failed
flows.

### Verification limits

These flows verify the app on the existing `bitweather-ui` emulator only. They
do not verify real-device behaviour, OEM launchers, other emulator images,
real live-weather network updates, or release signing. The fixture contents,
the recorded Breezy database fixture and the fixed forecast are test data, not
live weather. The Breezy day cases restore `maestro/fixtures/breezyweather.db`
(recorded from Breezy Weather 6.2.3 on that AVD) before the flow, log the first
dates of its daily list and report the case as not proven if that list does
not start with yesterday (2026-12-20) under the fixed clock. The fixed AVD
clock is emulator test state set by the helper; no app behaviour depends on
it.

## Clock check on a real phone or emulator

The Maestro flows run with a fixed clock, so they cannot see a late minute
change. `scripts/clock-check.sh` measures it with the running clock:

```bash
bash scripts/clock-check.sh                       # home, app, screen, kill
bash scripts/clock-check.sh --minutes 10 home app # longer
bash scripts/clock-check.sh late timezone doze    # phases that change settings
```

It needs only bash and adb: no repository, no root and no debug build, so the
one file can be copied to any computer. Place the widget on the home screen
first. The script reads the identity of the widget's `RemoteViews` in `dumpsys
appwidget`, which changes with every redraw, and compares the time of each
change with the full minute. It fails if a redraw comes more than 2 s after the
minute or after switching the screen on, or if the widget is drawn while the
screen is off. It changes no app data and restores every setting it touches.
The `hour24` phase needs root, because only the system may announce that
change. `saver` must pass on Android 12 and later; on Android 8 to 11 it fails
unless the app is exempt from battery optimisation.

The script also prints the load of the device and whether the system froze the
app: on an overloaded emulator a late redraw says nothing about the app, and
without freezing the easy case was measured. The emulator's processor never
really sleeps, so waking from deep sleep has to be checked on a phone.

Last measured on 2026-12-29 on the Android 16 emulator without Google services,
with battery saver on: 0.31 to 0.65 s after the minute, 2.05 s for the first
minute after the process was killed, 1.1 s after switching the screen on. Not
measured: a real phone, deep sleep, and Android 8 to 15. The full table is in
`docs/DECISIONS.md` under "Clock at the full minute and day tap with Breezy
stopped".

## Roborazzi screenshot regression tests

The widget and ConfigActivity settings screen have Roborazzi screenshot
regression tests. They run on the JVM with Robolectric Native Graphics (SDK 36)
and render the real `WidgetBitmapRenderer` output, without an emulator or
mock renderer. `FontProofScreenshotTest` writes opt-in review sheets for the
six 0.10.0 fonts to `BITWEATHER_FONT_PROOF_DIR`; without that variable it
writes nothing in the normal gate. Roborazzi 1.82.0 and Robolectric are `testImplementation`
dependencies only and are not on the release runtime classpath.

The committed goldens live in `screenshots/roborazzi/` (132 PNGs plus
`readability_manifest.json` with layout-plan bounds and foreground ink masks).
Widget goldens use a fixed snapshot, fixed clock `2026-12-20 21:02` in
`Europe/Berlin`, fixed locale (`en` or `de`), canonical widget sizes
(4x2 = 864x420, 5x2 = 1080x420, 5x3 = 1080x630 at density 2.75) and a fixed
solid background. Files are named by their parameters:

- All nine fonts (Press Start 2P, Micro 5, Jersey 15, Pixeloid Sans,
  ProggyClean, Monocraft, Scientifica, Tiny5, Ark Pixel 10) at 4x2, 5x2 and
  5x3 in English and German (Standard text, detail row on, original icons,
  white text, dark background): 54 files.
- Press Start 2P 4x2 in Compact and Large: 2 files.
- Styling: black text outline on light, white text shadow on dark, outline on
  mid-grey, mono pack on dark, dark pack on light: 5 files.
- Rows: forecast off, detail off, all off, 3 forecast days: 4 files.
- Stale marker: 1 file.
- Precipitation now ("until 22:00") and later ("60% from 23:00") at 4x2 in
  English and German: 4 files. The fixed snapshot of all other goldens is dry.
- Readability matrix with default settings: all nine fonts at 4x2 and 5x3
  over black (`#000000`), white (`#FFFFFF`) and mid-grey (`#808080`)
  backgrounds: 54 files.
- ConfigActivity settings screen in English and German: 2 files.
- The built-in Pixel icons pack with its 23x23 larger drawings at 4x2, 5x3 and
  phone, each on dark and light background: 6 files. They also pass the edge
  readability gate and contain the readability metadata.

### How to run

From the repository root:

```bash
./scripts/screenshots.sh record
./scripts/screenshots.sh verify
```

Both commands source `scripts/env.sh` themselves. Run `scripts/screenshots.sh
--help` for the usage text. `verify` compares widget bitmaps with Roborazzi's
custom pixel-exact options: `SimpleImageComparator(maxDistance = 0f)` and
`ThresholdValidator(0f)` (the widget renderer is deterministic). Roborazzi's
default comparator ignored normalised RGB distances up to 0.007 (a one-step
change in a 0-255 channel is 1/255 = 0.0039), which was found by changing one
pixel by 1 in a temporary golden copy and seeing `verify` pass; with the exact
comparator the same mutation fails. A mismatch writes `*_compare.png` and
`*_actual.png` images to `out/screenshots/` and fails the run. The
`settings_*.png` screens are compared with the same exact options.
The screenshot tests also emit per-image readability metadata into
`out/screenshots/readability-metadata/`; `scripts/screenshots.sh` assembles it
with `scripts/assemble_readability_manifest.py` into
`screenshots/roborazzi/readability_manifest.json` on `record`, and on `verify`
requires the committed manifest to match the freshly generated one.
`scripts/check.sh` runs `scripts/screenshots.sh verify` as part of the quality
gate.

## Detail row size and content check

`WidgetDetailRowTest` runs with the unit tests and therefore in
`scripts/check.sh`. It plans the widget with the real fonts and resources, but
does not draw it, for 31,104 combinations of font, widget size, density,
language, clock format, values and precipitation state. It fails when a text of
the detail row is lower than 5.1 dp (0.81 mm, rounded to whole pixels), when a
value is cut off or touches the next one, when rows overlap, when the row is
empty, or when the precipitation value is missing while precipitation is on or
expected. More tests check other text sizes, outlines, densities and the
smallest widget, and that clock, date, forecast and icon size stay the same in
every weather.

The same class writes the lowest digits of every row per font, widget size and
density to `app/build/reports/widget-text-height.tsv`, and the icon sizes to
`widget-detail-icons.tsv`. This is information, not a limit. A test on the JVM
cannot say how readable the text is on a real display.

`WidgetLetterHeightTest` checks that Micro 5 looks about as large as Press Start
2P, that date and forecast stay above the minimum with every other bundled
font, that forecast icons are not squeezed by larger text, and that date and
place are at least two digits apart. The unchanged 0.9.0 layout pins exact
values at the 4x2 fallback size (250x110 dp): Pixeloid Sans 7 px and
ProggyClean 8 px at 320 dpi, ProggyClean 16 px at 560 dpi, Monocraft 14 px at
480 dpi, Scientifica 7 px at 320 dpi, Ark Pixel 10 7 px at 320 dpi and 14 px
at 480 dpi; all other cases keep the full 5.1 dp minimum. Press Start 2P at
440 dpi keeps its 0.9.0 16 px forecast icon and 21 px digits.

`FontFallbackTest` covers the per-font fallback lists: the old fonts return
the same String instance, ProggyClean, Monocraft and Scientifica map missing
or double-width letters, and the renderer draws the mapped spelling while
its screen-reader description keeps the original place name and custom date
literal. `WidgetStyleRenderTest` keeps the one-cell shadow and outline checks
for all nine fonts; with the unchanged 0.9.0 layout only Monocraft at Standard
on its 1080x420 plan steps the Outline clock down from 6 to 5 cells to fit the
outline envelope, and the test pins those two values.

## Edge readability gate

`scripts/readability_report.py` is a hard gate, not an informational report,
and replaces the old colour-only contrast calculation (the 0.8.1 table in
[`REPORT-0.8.1.md`](REPORT-0.8.1.md) was misleading because it never inspected
glyph edges). `scripts/check.sh` runs it after `scripts/screenshots.sh verify`,
then runs the permanent negative gate tests. Any widget golden with an element
below **95 percent** of its ink border sides at WCAG contrast **3.0** fails the
gate and exits non-zero.

**Edge metric definition.** Each committed widget golden has layout-plan
metadata in `readability_manifest.json`: every text run and every icon is a
separate element with its bounds from `WidgetLayoutPlan` and a foreground-only
ink mask (decoration excluded; icons use the union of all opaque icon pixels).
For each element, take every side of every ink pixel whose 4-neighbour is
non-ink, and compute the WCAG contrast between the ink pixel and that neighbour
in the final composed PNG (background colour included). The element score is
the percentage of those border sides with contrast >= 3.0. For icons only the
outer silhouette against non-icon pixels (background or its own outline/shadow)
counts; internal colour changes inside an icon are not edges. Every text run
and every icon must reach **>= 95.0%**, including every element in the
54-image default-settings matrix (all nine fonts at 4x2 and 5x3 over black
`#000000`, white `#FFFFFF` and mid-grey `#808080`).

**Negative tests.** `scripts/readability_negative_test.py` runs the real gate
against three fixtures generated by the screenshot tests into
`out/readability-negative/` and fails unless the gate fails each one:

1. `a-shadow-on-white`: white text/icons with Shadow on a white background
   (only right/bottom edges contrast, so the gate must fail).
2. `b-main-icon-undecorated-white`: Outline on text and icons except the main
   weather icon left undecorated on white; the gate must fail specifically on
   `currentIcon` and no other element.
3. `c-forecast-icon-undecorated-white`: Outline on everything except one
   single forecast icon left undecorated on white; the gate must fail
   specifically on `forecast[0].icon` and no other element.

Run the gate and negative tests directly (Python standard library only):

```bash
python3 scripts/readability_report.py
python3 scripts/readability_negative_test.py
```

White text with Shadow on white measures around 25–48% per text run (well
below 95%), while default Outline measures 100% on text and at least 96.9% on
every matrix icon. Settings UI screenshots (`settings_*.png`) are pixel-exact
Roborazzi goldens but are not widget layout-plan elements and are reported as
skipped by this edge gate.

### Re-record rule

Re-record screenshot goldens only for an intended visual change. Run
`./scripts/screenshots.sh record` for that change and list every changed image
in the report. Never re-record goldens just to make a failing `verify` pass for
an unintended change. The `record` command also writes the updated
`readability_manifest.json`; `verify` fails if the committed manifest differs.

### Verification limits

These goldens verify deterministic software rendering of the widget bitmap
and the settings layout under Robolectric Native Graphics. They do not verify
real-device drawing, launcher icon or widget resizing, system font fallback,
wallpaper transparency, or real tap-target behaviour; those remain manual
device checks.
