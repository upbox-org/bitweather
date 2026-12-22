# bitweather 0.8.2 — wrong forecast day, readable 0.8.2 defaults and edge gate

This report covers the 0.8.2 changes:

1. Breezy forecast taps resolve the widget column's ISO date against Breezy's
   own raw daily list at tap time instead of sending an index into bitweather's
   cached snapshot list.
2. The default text/icon outline becomes **Outline** (all eight neighbours, one
   font cell); the readability gate is replaced with an edge metric measured on
   the final composed image; and three permanent negative tests prove that it
   fails when readability is actually broken.
3. The main screen builds its version line from `BuildConfig.VERSION_NAME`,
   and precipitation times from a cached snapshot are evaluated at render time.

Contract v1 (`org.upbox.weatherwidget.data`, `READ_WEATHER`, permission, URIs
and snapshot/icon/font payloads) is unchanged.

## A. Wrong forecast day in Breezy

### Cause

When bitweather's cached snapshot came from Open-Meteo while Breezy was
installed, tapping a forecast column sent Breezy the index of that day in
bitweather's filtered snapshot list. Breezy interprets `DAILY_INDEX` as an
index into **its own** `dailyForecast` list, which may start with yesterday
(Maestro `widget_taps` step-055 opened Breezy on yesterday, 20 Dec, after
tapping Today, 21 Dec). `BreezyParser` also drops raw daily entries without a
temperature, so even its list length/layout cannot be used for the raw index.

### Fix

- `BreezyForecastTapActivity` is a non-exported, UI-less activity
  (`android:exported="false"`, translucent theme, `noHistory`,
  `excludeFromRecents`). The widget's forecast tap PendingIntent opens it with
  the column number and the column's ISO date (`EXTRA_COLUMN`,
  `EXTRA_DATE`); no guessed `DAILY_INDEX` is put into any pending intent.
- At tap time it selects the installed Breezy variant the same way
  `BreezySource` does (standard preference, granted permission first) and reads
  the provider through the shared `BreezyProviderAccess` queries: version
  major 0, `locations?limit=5` (current-position row preferred, else first),
  then `weather?id=<location>` with the same query parameters. It uses that
  location's timezone and parses the raw `daily[].date` array directly with a
  dedicated raw DTO; entries without temperature or missing dates still occupy
  their array index.
- It resolves the first raw index whose local date equals the requested ISO
  date and sends that index in `org.breezyweather[.debug].ACTION_SHOW_DAILY_FORECAST`.
- If the provider is unreadable/incompatible/permission-denied, the query
  exceeds 1 s (`BreezyForecastResolver.TIMEOUT_MILLIS = 1000`), or the date is
  absent, it sends `DAILY_INDEX = -1` and never a guessed index.
- If Breezy is not installed, widget taps keep the existing fallback broadcast
  (`WidgetActionReceiver` toast + bitweather settings).

### Breezy source citation for `-1`

The Breezy version installed on the `upbox-nogms` AVD is **Breezy Weather
6.2.3** (`versionCode 60203`, package `org.breezyweather`; its source clone is
at commit `cf26da4c6b396a6afda796552e999686a59d99cd`, matching
`breezy-weather-data-sharing-lib@628de1cfd5395e4501da3470e95b1d3fe59ee907`).

- `app/src/main/kotlin/org/breezyweather/ui/details/DetailsViewModel.kt`,
  lines **96–102**:
  ```kotlin
  initialIndex = dailyIndex.let {
      if (it == null || it == -1 || it >= weather!!.dailyForecast.size) {
          weather!!.todayIndex ?: 0
      } else {
          it
      }
  }
  ```
  Line 97 sends `-1` to `weather!!.todayIndex ?: 0` (today).
- `domain/src/main/kotlin/breezyweather/domain/weather/model/Weather.kt`,
  lines **56–59**, defines `todayIndex` as the first daily forecast whose date
  is newer than now minus one day (otherwise null, falling back to index 0).

The same source read the `KEY_DAILY_INDEX` extra in
`app/src/main/kotlin/org/breezyweather/ui/main/MainActivity.kt` lines 756–759
and forwarded it through `IntentHelper.startDailyWeatherActivity` lines
96–113 to `DetailsActivity`.

### Unit tests (`BreezyForecastTapTest`)

Each test resolves a fixture list and asserts the **date behind the returned
index** (for found indices, the local date of `rawDailyDates[index]`; for `-1`
it models Breezy's `todayIndex ?: 0` rule with a fixed clock):

- raw list starting yesterday (index 1 → 21 Dec);
- raw list starting today (index 0 → 21 Dec);
- raw list starting two days ago (index 2 → 21 Dec);
- an entry without temperature before the target keeps its raw index 1 while
  `BreezyParser` drops it (index 0 in the parser list);
- missing date sends `-1` → Breezy's today index (21 Dec);
- permission denied returns `-1` without querying the provider → today;
- timezone boundary (Europe/Berlin dates at 23:30Z on the previous UTC day)
  resolves index 1 → 21 Dec using the location timezone;
- slow provider (1.5 s) times out at the 1 s limit → `-1` → today;
- unreadable provider (`null` weather cursor) → `-1` → today;
- current-position location row is selected with the same `id=current`
  weather query as `BreezySource`;
- `BreezyForecastTapActivity` forwards the resolved index (and `-1` for a
  missing date) to the package-specific Breezy action and is non-exported.

## B. Readability

### Default Outline and stored choices

`SharedPrefsWeatherSettings.widgetOutlineMode` and
`WidgetDisplaySettings.fromStored` default to **Outline** when no choice is
stored. Explicitly stored `off`, `shadow` or `outline` values stay unchanged;
Shadow remains selectable. `SettingsMigrationTest` covers a fresh default and
all three stored values.

### Outline layout impact report

Compared with the previous Shadow default, Outline reserves one extra font
cell on the left and top (all eight neighbours) instead of right/bottom only.
Layout plans were compared for Press Start 2P, Micro 5 and Jersey 15 at 4x2,
5x2 and 5x3, English and German, Compact/Standard/Large.

- **Text step-downs (no clipping):**
  - Micro 5, **Large**, 4x2 and 5x2 (en/de): forecast label/temperature step
    down from 4 to 3 font-cell multiples (`textPx` 44 → 33). Micro 5 5x3 and
    Compact/Standard sizes are unchanged.
  - Jersey 15, **4x2 and 5x2**, all text sizes (en/de): all five detail-row
    texts step down from 2 to 1 font-cell multiple (`textPx` 54 → 27).
  - Jersey 15, **5x3**, Standard and Large (en/de): forecast
    label/temperature step down from 3 to 2 multiples (`textPx` 81 → 54);
    Compact 5x3 is unchanged.
  - Press Start 2P: no step-downs at any tested size/locale/text size.
- **Hidden slots:** none caused by Outline. Switching Shadow → Outline kept
  the same visible detail-slot count and forecast-icon count at every tested
  size/font/text size (the planner still hides the optional fifth slot when the
  content/width does not fit, identically in both styles).

### Edge readability gate

`scripts/readability_report.py` no longer compares only element colours. The
screenshot tests now emit `screenshots/roborazzi/readability_manifest.json`
with, for every widget golden, the layout plan's element bounds and the
foreground-only ink mask of **each text run and each icon separately**.
`WidgetBitmapRenderer.render(..., collectInkMasks = true)` records those masks
from the actual glyph/icon foreground drawing (decoration excluded).

For each element and each ink-pixel side (4-neighbour) that borders non-ink,
the gate measures WCAG contrast between the ink pixel and the neighbouring
pixel in the final composed PNG. The element score is the percentage of those
border sides with contrast >= 3.0. For icons the ink mask is the union of all
opaque icon pixels, so only the outer silhouette against background/decoration
is measured (colour changes inside an icon are not edges). **PASS requires
>= 95.0% for every element.** The gate still requires all 18 default-settings
matrix goldens (3 fonts × 4x2/5x3 × black/white/#808080) and checks every
other widget golden with manifest metadata; settings UI screenshots are not
widget layout-plan renders and are reported as skipped.

Reference checks: white text with Shadow on white scores around 25–48% per
element/aggregate (no element reaches 95%), while Outline scores **100%** for
every text run and for every matrix icon except Micro 5 4x2 white/mid-grey
icons at **96.9%** (still >= 95%).

### Matrix scores with default settings (Outline)

Lowest text and lowest icon score per element over the 18 default-settings
matrix goldens:

| Matrix image | Background | Lowest text | Lowest icon | Result |
|---|---|---:|---:|---|
| `readability_press-start-2p_4x2_black.png` | `#000000` | 100.0% | 100.0% | PASS |
| `readability_press-start-2p_4x2_white.png` | `#FFFFFF` | 100.0% | 100.0% | PASS |
| `readability_press-start-2p_4x2_mid-grey.png` | `#808080` | 100.0% | 100.0% | PASS |
| `readability_press-start-2p_5x3_black.png` | `#000000` | 100.0% | 100.0% | PASS |
| `readability_press-start-2p_5x3_white.png` | `#FFFFFF` | 100.0% | 100.0% | PASS |
| `readability_press-start-2p_5x3_mid-grey.png` | `#808080` | 100.0% | 100.0% | PASS |
| `readability_micro5_4x2_black.png` | `#000000` | 100.0% | 100.0% | PASS |
| `readability_micro5_4x2_white.png` | `#FFFFFF` | 100.0% | 96.9% | PASS |
| `readability_micro5_4x2_mid-grey.png` | `#808080` | 100.0% | 96.9% | PASS |
| `readability_micro5_5x3_black.png` | `#000000` | 100.0% | 100.0% | PASS |
| `readability_micro5_5x3_white.png` | `#FFFFFF` | 100.0% | 100.0% | PASS |
| `readability_micro5_5x3_mid-grey.png` | `#808080` | 100.0% | 100.0% | PASS |
| `readability_jersey15_4x2_black.png` | `#000000` | 100.0% | 100.0% | PASS |
| `readability_jersey15_4x2_white.png` | `#FFFFFF` | 100.0% | 100.0% | PASS |
| `readability_jersey15_4x2_mid-grey.png` | `#808080` | 100.0% | 100.0% | PASS |
| `readability_jersey15_5x3_black.png` | `#000000` | 100.0% | 100.0% | PASS |
| `readability_jersey15_5x3_white.png` | `#FFFFFF` | 100.0% | 100.0% | PASS |
| `readability_jersey15_5x3_mid-grey.png` | `#808080` | 100.0% | 100.0% | PASS |

### White-background before and after (all three fonts)

Before (0.8.1 default Shadow on white; only right/bottom edges appear):

- Press Start 2P 4x2: `report-0.8.2/before-white-press-start-2p-4x2.png`
- Press Start 2P 5x3: `report-0.8.2/before-white-press-start-2p-5x3.png`
- Micro 5 4x2: `report-0.8.2/before-white-micro5-4x2.png`
- Micro 5 5x3: `report-0.8.2/before-white-micro5-5x3.png`
- Jersey 15 4x2: `report-0.8.2/before-white-jersey15-4x2.png`
- Jersey 15 5x3: `report-0.8.2/before-white-jersey15-5x3.png`

After (0.8.2 default Outline on white, all eight neighbours):

- Press Start 2P 4x2: `report-0.8.2/after-white-press-start-2p-4x2.png`
- Press Start 2P 5x3: `report-0.8.2/after-white-press-start-2p-5x3.png`
- Micro 5 4x2: `report-0.8.2/after-white-micro5-4x2.png`
- Micro 5 5x3: `report-0.8.2/after-white-micro5-5x3.png`
- Jersey 15 4x2: `report-0.8.2/after-white-jersey15-4x2.png`
- Jersey 15 5x3: `report-0.8.2/after-white-jersey15-5x3.png`

### Permanent negative tests (part of `scripts/check.sh`)

The screenshot tests render three deliberately broken fixtures into
`out/readability-negative/`; `scripts/readability_negative_test.py` runs the
real gate on each and requires a non-zero exit:

- **(a) Shadow on white:** fails (many text and icon elements below 95%,
  e.g. current icon 33.7%, detail[0] text 25.0%).
- **(b) Outline on text/icons but the main weather icon undecorated on white:**
  fails **only** on `currentIcon` (0.0%, 0/588 sides); every text run and other
  icon passes.
- **(c) Outline on everything except one single forecast icon undecorated on
  white:** fails **only** on `forecast[0].icon` (0.0%, 0/132 sides).

## C. Small fixes

- **Main screen version:** `main_status` is now `Version %1$s` in English and
  German and `MainActivity` formats it with `BuildConfig.VERSION_NAME`
  (`0.8.2`). The old feature list is gone; `MainActivityTest` asserts the
  displayed text and the absence of the old feature list.
- **Precipitation times at render time:** `WidgetDetail.precipitationText`
  receives `nowMillis` from `WidgetRenderState.nowMillis` via
  `WidgetDetail.contents`. If the cached window's end is at or before now, both
  times are hidden while the probability stays (`60%`); if the start passed
  and the end is still ahead, it is shown as ongoing (`60% -17`); a not-yet-
  started window keeps its range (`60% 15-17`). Fixed-clock unit tests cover
  before start, start boundary, after start, end boundary, after end, ongoing,
  open end and missing probability.

## Golden changes (each with reason)

Re-recorded with the Roborazzi screenshot tests after the intentional
default-outline change (Shadow → Outline) and the new manifest writer:

- `readability_*_{4x2,5x3}_{black,white,mid-grey}.png` (18 files): default
  settings now use Outline for text and icons; layout reserves one cell on all
  sides. Scores in the table above.
- `widget_press-start-2p_4x2_en_{standard,compact,large}.png`,
  `widget_press-start-2p_4x2_de_standard.png`,
  `widget_press-start-2p_5x2_en_{standard,stale}.png`,
  `widget_press-start-2p_5x3_{en,de}_standard.png`,
  `widget_press-start-2p_5x3_en_rows-{all-off,detail-off,forecast-3-days,forecast-off}.png`:
  default style changed from Shadow to Outline (text and icons).
- `widget_press-start-2p_5x2_en_style-mono-pack-dark.png`: this style case used
  the default outline mode, now Outline instead of Shadow (text and mono
  icons).
- `widget_micro5_{4x2,5x2,5x3}_{en,de}_standard.png`: default style changed
  from Shadow to Outline; forecast text step-down noted above at 4x2 Large
  (standard goldens show current layout).
- `widget_jersey15_{4x2,5x2,5x3}_{en,de}_standard.png`: default style changed
  from Shadow to Outline; detail/forecast step-downs noted above.
- `settings_en.png`, `settings_de.png`: the settings radio selection changed
  from Shadow to Outline because the default changed.
- `readability_manifest.json` is new: layout-plan element bounds and ink masks
  for every widget golden (meta file, not a pixel golden).

Unchanged explicit-style goldens: `widget_press-start-2p_5x2_en_style-black-outline-light.png`
(already Outline), `style-outline-mid-grey.png` (already Outline),
`style-white-shadow-dark.png` (explicit Shadow), and `style-dark-pack-light.png`
(explicit Shadow).

## Committed emulator screenshots

Refreshed affected default-style images in `docs/screenshots/` on the
`upbox-nogms` AVD with the 0.8.2 debug APK and the deterministic debug fixture
(default Outline; cached precipitation window already ended so the detail row
shows `40%` without times; `uiautomator` descriptions match the captured
text):

- `widget-080-forecast-row-off.png`, `widget-080-forecast-3-days.png`,
  `widget-080-clock-12h.png`, `widget-080-pressure-mmhg.png`,
  `widget-080-clock-tap-target.png`;
- `widget-5x3-en.png`, `widget-5x3-de.png`, `widget-5x2-en.png`,
  `widget-5x2-de.png`, `widget-4x2-en.png`, `widget-4x2-de.png`;
- `widget-press-start-2p-4x2-en.png`, `widget-press-start-2p-5x2-en.png`,
  `widget-micro5-4x2-en.png`, `widget-micro5-5x2-en.png`,
  `widget-jersey15-4x2-en.png`, `widget-jersey15-5x2-en.png`.

Every refreshed entry in `docs/screenshots/README.md` now states both visible
text and icons (plus clipping/mixed-language status). The explicit-style
captures `widget-black-outline-light.png` and `widget-white-shadow-dark.png`
are unaffected and kept, with the white-Shadow statement also covering icons.

## Verification limits

- The edge gate works on deterministic Roborazzi-rendered widget bitmaps. It
  does not verify a real launcher, OEM wallpaper compositing, device font
  fallback or real-device accessibility.
- The settings screen goldens remain pixel-exact Roborazzi checks but are not
  widget layout-plan elements, so the edge metric does not score them.
- Breezy source verification is from the 6.2.3 source at commit `cf26da4` and
  the unit fixtures; the real provider interaction on the emulator is checked
  by the Maestro flow when run, and remains unverified on a physical device.
