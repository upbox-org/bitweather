# Testing

## Maestro UI tests

Maestro CLI 2.14.0 is installed outside the repository at
`~/.maestro/bin/maestro` and runs with the installed OpenJDK 21. Analytics is
disabled with `MAESTRO_CLI_NO_ANALYTICS=1` and
`MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED=true` (set again by the script);
`~/.maestro/analytics.json` has `"enabled": false`. The flows run on the
existing `upbox-nogms` AVD (Android 16 / API 36, no Google services, 1080x2400,
420 dpi, Wobblechair debug launcher).

### How to run

From the repository root:

```bash
bash scripts/ui-test.sh                  # boot upbox-nogms, all flows
bash scripts/ui-test.sh widget_taps      # one flow (with or without .yaml)
```

`scripts/ui-test.sh [flow]` builds the debug APK when needed, boots the AVD
headless (`BITWEATHER_AVD_PORT`, default `5556`), installs a fresh debug APK
before every flow and seeds the debug-only fixture, runs the Maestro flow, and
writes JUnit XML (`out/maestro/junit-<flow>.xml`), Maestro logs
(`out/maestro/logs/<flow>.log`), raw artifacts
(`out/maestro/artifacts/<flow>/`) and normalized screenshots
(`out/maestro/screens/<flow>/`). It prints `PASS` or `FAIL` for every flow,
keeps going after a failure, verifies the committed home-screen goldens for
each flow and stops the emulator on exit, including failures. Golden mismatch
diffs go to `out/screenshots/`. If Maestro's device discovery transiently does
not see the emulator before a flow starts (shared adb contention), the script
prints a warning, waits for the device and retries launching Maestro; a flow
that actually started is never retried. The script is intentionally not part
of `scripts/check.sh` because a full run takes several minutes.

### Deterministic weather fixture (debug only)

Live weather depends on the network, so the debug build contains a fixture
hook that does not exist in release builds. A debug-only
`BroadcastReceiver` (`org.upbox.weatherwidget.debug.FixtureReceiver`,
action `org.upbox.weatherwidget.debug.FIXTURE`, optional boolean extra
`stale`) writes a fixed weather snapshot for Berlin (fixed temperature,
conditions, forecast, values and update time, with `stale=true` making it
five hours old), sets the fixed manual place, switches to `BREEZY_ONLY` and
redraws placed widgets. It makes the app files directory read-only after
writing the cache so a background refresh cannot replace the fixture. The
debug manifest additionally exports `ConfigActivity` for the resume helper
used between home-screen screenshots. Both exist only in
`app/src/debug/` and the debug manifest.

Release-build proof (run from the repository root after `source
scripts/env.sh`):

```bash
./gradlew --no-daemon --max-workers=2 :app:processReleaseManifest :app:compileReleaseKotlin
grep -R "FixtureReceiver\|debug.FIXTURE" app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml
grep -R -a "FixtureReceiver\|org.upbox.weatherwidget.debug.FIXTURE" app/build/intermediates/built_in_kotlinc/release/compileReleaseKotlin/classes
```

Both greps must print nothing (exit status 1). The fixture receiver and its
fixed data are present only in the debug source set.

### Flows

| Flow | What it exercises |
| --- | --- |
| `settings_en_de` | Main screen and weather settings in English, app language switched to German through the system App languages picker, main screen and settings verified in German, then restored to English. |
| `fonts_and_packs` | Selects each checked font (Press Start 2P, Micro 5, Jersey 15) and each built-in icon pack (default, mono, dark mono), verifies its name/status is shown and captures home screenshots that must differ. |
| `style_settings` | Selects every text colour preset, rejects an invalid hex value while keeping the previous colour, applies a valid custom hex value, switches text outline Off/Shadow/Outline and resets all display settings through the confirmation dialog (including Cancel). |
| `rows_and_formats` | Turns forecast, clock, date/place and detail rows off and back on, selects 3/4/5 forecast days, all date formats, 12-hour and 24-hour clocks and hPa/inHg/mmHg pressure units, with home screenshots and home changes verified. |
| `widget_pin` | Taps "Pin bitweather widget", accepts the launcher sheet and the system confirm dialog, verifies the fixture widget on the home screen and captures its screenshot. |
| `widget_taps` | Taps the widget clock, date, place and a forecast column; after each tap checks the opened top-resumed activity with `adb shell dumpsys activity activities` (written to `out/maestro/logs/widget_taps_<tap>.dumpsys.txt`) and presses Home. |
| `offline` | Enables airplane mode with the stale fixture, verifies the stale marker on the widget and in the settings `updatedAt`, taps Refresh now and verifies the stale cached data is still shown without a crash, then disables airplane mode. |

### Home-screen perceptual goldens

Home-screen screenshots are compared with the committed small PNGs in
`screenshots/maestro/` (paths listed in `scripts/maestro-goldens.txt`) using
`scripts/screenshots_diff.py`, a Python standard-library-only perceptual diff
(same approach as the launcher flows). Goldens are downscaled to 180 px wide
and compared on a 64x142 RGB grid. The status-bar clock, the launcher clock/date
row (home page 0) and the widget's clock text line are masked out before
comparison, so the current minute cannot cause flakiness; the weather icon,
date/place, detail and forecast rows remain compared. `fonts_and_packs`,
`style_settings` and `rows_and_formats` also use the `different` check to
prove that the expected widget states actually change inside the widget region.

Record and verify as part of `scripts/screenshots.sh`:

```bash
./scripts/screenshots.sh record   # Roborazzi goldens + Maestro home goldens
./scripts/screenshots.sh verify   # also verifies Maestro goldens when out/maestro/screens exists
```

`scripts/check.sh` runs `screenshots.sh verify`, so it checks the Maestro
goldens when emulator output exists and reports them skipped on a clean clone.
Re-record rule (same as Roborazzi): change screenshot goldens only for an
intended visual change, run `./scripts/screenshots.sh record`, and list every
changed image in the report. Never re-record goldens just to make an
unintended `verify` failure pass.

### Flake rule

Every flow must pass in three consecutive full runs of `scripts/ui-test.sh`.
A flow that fails once in three is flaky: fix the root cause (deterministic
fixture, waits, selector, masking) or report it; do not retry silently or
weaken assertions. The script does not retry failed flows.

### Verification limits

These flows verify the app on the existing `upbox-nogms` emulator only. They
do not verify real-device behaviour, OEM launchers, other emulator images,
real live-weather network updates, or release signing. The fixture contents
and fixed forecast are test data, not live weather.

## Roborazzi screenshot regression tests

The widget and ConfigActivity settings screen have Roborazzi screenshot
regression tests. They run on the JVM with Robolectric Native Graphics (SDK 36)
and render the real `WidgetBitmapRenderer` output, without an emulator or
mock renderer. Roborazzi 1.82.0 and Robolectric are `testImplementation`
dependencies only and are not on the release runtime classpath.

The committed goldens live in `screenshots/roborazzi/` (50 small PNGs). Widget
goldens use a fixed snapshot, fixed clock `2026-12-20 21:02` in
`Europe/Berlin`, fixed locale (`en` or `de`), canonical widget sizes
(4x2 = 864x420, 5x2 = 1080x420, 5x3 = 1080x630 at density 2.75) and a fixed
solid background. Files are named by their parameters:

- Fonts Press Start 2P, Micro 5 and Jersey 15 at 4x2, 5x2 and 5x3 in English
  and German (Standard text, detail row on, original icons, white text, dark
  background): 18 files.
- Press Start 2P 4x2 in Compact and Large: 2 files.
- Styling: black text outline on light, white text shadow on dark, outline on
  mid-grey, mono pack on dark, dark pack on light: 5 files.
- Rows: forecast off, detail off, all off, 3 forecast days: 4 files.
- Stale marker: 1 file.
- Readability matrix with default settings: Press Start 2P, Micro 5 and
  Jersey 15 at 4x2 and 5x3 over black (`#000000`), white (`#FFFFFF`) and
  mid-grey (`#808080`) backgrounds: 18 files.
- ConfigActivity settings screen in English and German: 2 files.

### How to run

From the repository root:

```bash
./scripts/screenshots.sh record
./scripts/screenshots.sh verify
```

Both commands source `scripts/env.sh` themselves. Run `scripts/screenshots.sh
--help` for the usage text. `verify` compares widget bitmaps with tolerance 0
(the widget renderer is deterministic); a mismatch writes `*_compare.png` and
`*_actual.png` images to `out/screenshots/` and fails the run. The
`settings_*.png` screens are also compared with Roborazzi's pixel-exact check.
`scripts/check.sh` runs `scripts/screenshots.sh verify` as part of the quality
gate.

## Readability contrast gate

`scripts/readability_report.py` is a hard gate, not an informational report.
`scripts/check.sh` runs it after `scripts/screenshots.sh verify`; any golden
whose text or icon element has contrast below **3.0** fails the gate and exits
non-zero.

**Contrast definition.** The contrast of an element is the **better of** its
WCAG contrast against the image background **and** its contrast against its
own outline or shadow (when the selected style draws one). For a multi-colour
icon element, every opaque icon foreground colour is evaluated that way, and
the element's contrast is the minimum of those per-colour values. When the
outline mode is off, only the background contrast is available. A golden whose
style requires an outline or shadow must actually contain that decoration
colour in its pixels (unless it equals the background); the gate fails if the
decoration is missing. The gate does not lower the threshold and does not
exclude images or elements; rendering must make them pass.

The required default-settings matrix is captured as the 18 committed
`readability_<font>_<size>_<background>.png` goldens: all three checked fonts
(Press Start 2P, Micro 5, Jersey 15) at 4x2 and 5x3 over black, white and
mid-grey backgrounds, with default white text, original icon colours and
Shadow outline.

Run the gate directly (Python standard library only):

```bash
python3 scripts/readability_report.py
```

It prints the minimum contrast of text and icons for every golden and exits 0
only when every value is at least 3.0.

### Re-record rule

Re-record screenshot goldens only for an intended visual change. Run
`./scripts/screenshots.sh record` for that change and list every changed image
in the report. Never re-record goldens just to make a failing `verify` pass for
an unintended change.

### Verification limits

These goldens verify deterministic software rendering of the widget bitmap
and the settings layout under Robolectric Native Graphics. They do not verify
real-device drawing, launcher icon or widget resizing, system font fallback,
wallpaper transparency, or real tap-target behaviour; those remain manual
device checks.
