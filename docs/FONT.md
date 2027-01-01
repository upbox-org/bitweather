# Pixel fonts

bitweather ships a fixed, checked list of pixel fonts. Users cannot add their
own fonts yet. The list lives in `app/src/main/assets/fonts.json`; every font
file and its licence text sit next to each other under
`app/src/main/assets/fonts/`.

Only fonts that pass **both** `scripts/check_font_grid.py` and
`scripts/check_font_render.py` are included, and only OFL or OSI-licensed
fonts are allowed. Fonts that fail are listed below with the reason and are not
packaged.

## Fixed list (`app/src/main/assets/fonts.json`)

Press Start 2P stays the default font.

```json
{
  "default": "press-start-2p",
  "fonts": [
    {
      "id": "press-start-2p",
      "name": "Press Start 2P",
      "license": "OFL-1.1",
      "gridUnit": 125,
      "upm": 1000,
      "nativePx": 8,
      "monospace": true,
      "file": "fonts/press_start_2p.ttf",
      "licenseFile": "fonts/PressStart2P-OFL.txt"
    },
    {
      "id": "micro5",
      "name": "Micro 5",
      "license": "OFL-1.1",
      "gridUnit": 150,
      "upm": 1650,
      "nativePx": 11,
      "monospace": false,
      "file": "fonts/micro5.ttf",
      "licenseFile": "fonts/Micro5-OFL.txt"
    },
    {
      "id": "jersey15",
      "name": "Jersey 15",
      "license": "OFL-1.1",
      "gridUnit": 50,
      "upm": 1350,
      "nativePx": 27,
      "monospace": false,
      "file": "fonts/jersey15.ttf",
      "licenseFile": "fonts/Jersey15-OFL.txt"
    }
  ]
}
```

The `default` id must be in `fonts`. Each entry has `id`, `name`, `license`
(an OFL or OSI SPDX id), `gridUnit`, `upm` (`unitsPerEm`), `nativePx`
(`upm / gridUnit`), `monospace`, and the asset paths of the TTF and its OFL text
in the same folder. The settings screen shows only this checked list. Press
Start 2P remains the default (`press-start-2p`).

## Current default: Press Start 2P Regular

- Font file: `app/src/main/assets/fonts/press_start_2p.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/PressStart2P-OFL.txt`
  (identical copy in `licenses/PressStart2P-OFL.txt`)
- Upstream: <https://github.com/google/fonts/tree/main/ofl/pressstart2p>
- Source file: `PressStart2P-Regular.ttf`
  (<https://raw.githubusercontent.com/google/fonts/main/ofl/pressstart2p/PressStart2P-Regular.ttf>)
- SHA-256: `034c77f1f05ec89421e4a63f0e3a4ca1ecf852cc6d2bf611f126f275728e017d`
- Licence: SIL Open Font License 1.1
- `unitsPerEm`: `1000`
- Grid unit: `125` font units (every point coordinate of all required glyphs is
  a multiple of 125, including decomposed composite glyphs)
- Native px size: `8` (`unitsPerEm / grid = 1000 / 125 = 8`)
- Monospace: `true` (all 74 required glyph advance widths are `1000` units)
- Required glyph set: `0123456789`, `A-Z`, `a-z`, `äöüÄÖÜß`, `°`, `:`, `.`,
  `/`, `-` (74 characters, 74 unique glyphs, 1388 outline points, all 1388 on
  grid; all 74 advance widths are multiples of 125)

## Micro 5 Regular

- Font file: `app/src/main/assets/fonts/micro5.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/Micro5-OFL.txt`
  (identical copy in `licenses/Micro5-OFL.txt`)
- Upstream: <https://github.com/google/fonts/tree/main/ofl/micro5>
- Source file: `Micro5-Regular.ttf`
  (<https://raw.githubusercontent.com/google/fonts/main/ofl/micro5/Micro5-Regular.ttf>)
- SHA-256 font: `08a08c0d10129d2ecd869ff2f8914fcbf32487d3cbee3568b2a2957866dfdac8`
- SHA-256 OFL text: `b4c75058634d557a621406c8eb5e243fe02d5ac9c49e0a4567eee8d65295fad8`
- Licence: SIL Open Font License 1.1 (Copyright 2023 The Soft Type Project
  Authors)
- `unitsPerEm`: `1650`
- Grid unit: `150` font units (954/954 outline points on grid = 100.0000%)
- Native px size: `11` (`1650 / 150 = 11`)
- Monospace: `false` (proportional; required advances range 300 to 900 font
  units, all multiples of 150)
- Required glyph set: 74/74 present, 74 unique glyphs, 0 empty, 954 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 11 and
  4x (native 300x10 ink 648 px, 4x 1200x40 ink 10368 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 1190 / descent -460 font units; glyph ink extends
  to xMin -150 and yMin -150 (1 px left/below at nativePx 11), so the layout
  planner reserves the real left overhang and descent.

## Jersey 15 Regular

- Font file: `app/src/main/assets/fonts/jersey15.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/Jersey15-OFL.txt`
  (identical copy in `licenses/Jersey15-OFL.txt`)
- Upstream: <https://github.com/google/fonts/tree/main/ofl/jersey15>
- Source file: `Jersey15-Regular.ttf`
  (<https://raw.githubusercontent.com/google/fonts/main/ofl/jersey15/Jersey15-Regular.ttf>)
- SHA-256 font: `dbe00479d62bb3b9fcf0d28f88a021ffc4bd7b01d6ad5c6f74b5fa371bb210ed`
- SHA-256 OFL text: `436d5836064cec796c7ddde6fb4faeabdb6f2f17443a24a30d0c38b75d13f922`
- Licence: SIL Open Font License 1.1 (Copyright 2023 The Soft Type Project
  Authors)
- `unitsPerEm`: `1350`
- Grid unit: `50` font units (2032/2032 outline points on grid = 100.0000%)
- Native px size: `27` (`1350 / 50 = 27`)
- Monospace: `false` (proportional; required advances range 250 to 850 font
  units, all multiples of 50)
- Required glyph set: 74/74 present, 74 unique glyphs, 0 empty, 2032 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 27 and
  4x (native 861x26 ink 6352 px, 4x 3444x104 ink 101632 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 1050 / descent -300 font units; glyph ink reaches
  yMin -200 (4 px below baseline at nativePx 27), so the layout planner reserves
  the real descent and never clips descenders.

## Candidate evaluation

All candidates are OFL 1.1 fonts from `github.com/google/fonts` (`main`
branch), downloaded and re-checked on 2026-12-17 with fontTools 4.69.1 and
FreeType 2.13.2 (freetype-py 2.5.1). Variable fonts are instanced first with
`fontTools.varLib.instancer.instantiateVariableFont` at `wght=400` (or the
nearest in-range value) before inspecting outlines. A grid unit of 1 is the
trivial integer lattice and is rejected, since it gives `nativePx = unitsPerEm`
rather than a pixel grid.

| Candidate | Style / instance | unitsPerEm | Outline points | Grid unit | nativePx | Required glyphs | Points on grid | `check_font_grid.py` | `check_font_render.py` | Result |
|---|---|---:|---:|---:|---:|---:|---:|---|---|---|
| Pixelify Sans (`PixelifySans[wght].ttf`, instanced at `wght=400`) | variable 400–700 | 1000 | 1440 | 1 | 1000 | 74/74 | 1440/1440 on trivial grid, no coarse grid | **FAIL** (grid unit 1, trivial integer lattice) | **FAIL** (stops at grid check) | not included |
| Silkscreen (`Silkscreen-Regular.ttf`) | static Regular | 1000 | 1228 | 1 | 1000 | 74/74 | 1228/1228 on trivial grid, no coarse grid | **FAIL** (grid unit 1, trivial integer lattice) | **FAIL** (stops at grid check) | not included |
| VT323 (`VT323-Regular.ttf`) | static Regular | 1000 | 6794 | 1 | 1000 | 74/74 | 6794/6794 on trivial grid, no coarse grid | **FAIL** (grid unit 1, trivial integer lattice) | **FAIL** (stops at grid check) | not included |
| **Press Start 2P** (`PressStart2P-Regular.ttf`) | static Regular | 1000 | 1388 | **125** | **8** | 74/74 | **1388/1388 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (default)** |
| **Micro 5** (`Micro5-Regular.ttf`) | static Regular | 1650 | 954 | **150** | **11** | 74/74 | **954/954 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included** |
| **Jersey 15** (`Jersey15-Regular.ttf`) | static Regular | 1350 | 2032 | **50** | **27** | 74/74 | **2032/2032 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included** |

Candidate hashes checked on 2026-12-17:

- Silkscreen: `c845473330b94c2079ce9af01c51ac8ba2d99c24f4d14c039843bbb8e642ebd8`
  (failed: grid unit 1; render check also fails because it requires the grid
  check first)
- VT323: `cf4de751ada78ceac033dbe16a687742939995b77bc2a052ae17a4957958594d`
  (failed: grid unit 1; render check also fails because it requires the grid
  check first)
- Micro 5: `08a08c0d10129d2ecd869ff2f8914fcbf32487d3cbee3568b2a2957866dfdac8`
  (OFL text `b4c75058634d557a621406c8eb5e243fe02d5ac9c49e0a4567eee8d65295fad8`;
  passed both checks, included in 0.7.0)
- Jersey 15: `dbe00479d62bb3b9fcf0d28f88a021ffc4bd7b01d6ad5c6f74b5fa371bb210ed`
  (OFL text `436d5836064cec796c7ddde6fb4faeabdb6f2f17443a24a30d0c38b75d13f922`;
  passed both checks, included in 0.7.0)

No new candidate failed in 0.7.0: both Micro 5 and Jersey 15 passed the grid and
render checks and their OFL texts sit next to the fonts.

`scripts/check_font_grid.py` prints `grid unit`, `native px size
(unitsPerEm / grid)` and `PASS` only when every required glyph is present, 100%
of all used outline points lie on a non-trivial grid, `unitsPerEm / grid` is a
whole pixel size, and all used advance widths lie on the grid. The render
script refuses a font that fails the grid check; Pixelify Sans was the previous
0.2.0 font and fails this test; it was replaced by Press Start 2P for 0.3.0.

## Crispness proof

`scripts/check_font_render.py` renders the test string:

```text
0123456789 ABCDEFGHIJKLMNOPQRSTUVWXYZ abcdefghijklmnopqrstuvwxyz äöüÄÖÜß °:./-
```

with FreeType 2.13.2 (freetype-py 2.5.1), hinting off
(`FT_LOAD_NO_HINTING`) and antialiasing off (`FT_LOAD_TARGET_MONO`), at each font's native pixel size
(8 for Press Start 2P, 11 for Micro 5, 27 for Jersey 15) and at 4x that size.
The 4x render is downsampled by 4
with nearest-neighbour sampling and must equal the native render pixel for
pixel. It also writes the readable 4x sample sheet
[`docs/font-preview.png`](font-preview.png).

Commands (from the repository root, using the user-local tooling venv; with no
font argument the grid script checks every TTF in `app/src/main/assets/fonts/`
and the render script checks the first one):

```bash
~/tools/fonttools-venv/bin/python scripts/check_font_grid.py
~/tools/fonttools-venv/bin/python scripts/check_font_render.py
~/tools/fonttools-venv/bin/python scripts/check_fonts.py
```

To check a candidate outside the app before deciding whether to include it,
pass its path explicitly and run both scripts:

```bash
~/tools/fonttools-venv/bin/python scripts/check_font_grid.py /path/to/Candidate.ttf
~/tools/fonttools-venv/bin/python scripts/check_font_render.py /path/to/Candidate.ttf
```

All three scripts print `PASS` on the committed fonts. `scripts/check_fonts.py`
also proves `fonts.json` matches the bundled TTF files, that each licence text
is next to its font, and that `gridUnit`, `upm`, `nativePx` and `monospace`
match the checker output. `scripts/check.sh` runs it. The venv contains
fontTools 4.69.1, freetype-py 2.5.1 and Pillow 13.0.0 (all OSI-licensed;
development-time tools only, not packaged in the APK).

Per-font render check results on 2026-12-20 (FreeType 2.13.2 / freetype-py
2.5.1, hinting off, antialias off):

| Font | nativePx | Native render | 4x render | Downsample mismatches | Result |
|---|---:|---|---|---:|---|
| Press Start 2P | 8 | PASS | PASS | 0 | PASS |
| Micro 5 | 11 | 300x10 px, 648 ink px | 1200x40 px, 10368 ink px | 0 | PASS |
| Jersey 15 | 27 | 861x26 px, 6352 ink px | 3444x104 px, 101632 ink px | 0 | PASS |

## Widget layout with nativePx 11 and 27 (0.7.0)

The widget layout planner no longer assumes a monospace 8 px font. It measures
every string with the active font's real advances and vertical ink metrics
(`AndroidTextMetrics`, same non-antialiased Paint settings as drawing) and
produces integer boxes for any positive `nativePx`. All text sizes remain whole
multiples of the active font's `nativePx`; proportional glyph advances are never
forced to a square cell. Outline decorations reserve exactly one scaled font
cell (`multiple = textPx / nativePx` bitmap pixels): one cell on the right and
bottom for a drop shadow, one cell on all four sides for an outline. The planner
steps text down by whole `nativePx` multiples when needed and hides the optional
fifth detail slot unless all five fit; it never clips or antialiases.

The extended `WidgetFontSizingTest` renders and scans every combination of the
three checked fonts x Compact/Standard/Large x 4x2/5x2/5x3 x English/German at
both the canonical test sizes (864x420, 1080x420, 1080x630 at 2.75 density) and
the actual launcher cell sizes from the committed screenshots (796x492,
1003x492, 1003x754) — 108 combinations: every bitmap has only alpha 0/255,
every text size is a positive multiple of the font's `nativePx`, and all
placement boxes stay inside their rows and the bitmap. Step-downs are reported
here (role actual/preferred, detail slots visible; fixture detail strings are
`3°`, `77%`, `SW 19`, `2%`, `1013`). The detail values in this table are from
0.8.2; since 2026-12-29 the detail row has a minimum text size and its own rules
for giving way, see "Readable detail row" in [`DECISIONS.md`](DECISIONS.md):

| Font | Text size | Widgets | Locale | Step-downs |
|---|---|---|---|---|
| Press Start 2P | Large | 4x2 | en | clock 8/8, row2 5/5, detail 4/4, forecast 3/4, detail slots 4/5 |
| Press Start 2P | Large | 4x2 | de | clock 8/8, row2 4/5, detail 4/4, forecast 3/4, detail slots 4/5 |
| Press Start 2P | Standard | 4x2-launcher (796x492) | en, de | clock 6/6, row2 4/4, detail 3/3, forecast 3/3, detail slots 4/5 |
| Press Start 2P | Large | 4x2-launcher (796x492) | en, de | clock 8/8, row2 4/5, detail 4/4, forecast 3/4, detail slots 4/5 |
| Press Start 2P | Large | 5x2-launcher (1003x492), 5x3-launcher (1003x754) | en, de | clock 8/8, row2 5/5, detail 4/4, forecast 3/4, detail slots 4/5 |
| Press Start 2P | Compact, Standard, Large | all remaining combinations not listed above | en, de | none; all preferred multiples and 5/5 detail slots fit |
| Micro 5 | any | any | en, de | none; all preferred scales and 5/5 detail slots fit |
| Jersey 15 | Compact | 4x2, 5x2 | en, de | clock 4/5, row2 2/3, detail 2/2, forecast 1/2, detail slots 5/5 |
| Jersey 15 | Compact | 5x3 and all launcher sizes | en, de | none |
| Jersey 15 | Standard | 4x2, 5x2 | en, de | clock 4/6, row2 2/4, detail 2/3, forecast 1/3, detail slots 5/5 |
| Jersey 15 | Standard | 4x2-launcher (796x492), 5x2-launcher (1003x492) | en, de | clock 5/6, row2 3/4, detail 2/3, forecast 2/3, detail slots 5/5 |
| Jersey 15 | Standard | 5x3-launcher (1003x754) | en, de | clock 6/6, row2 4/4, detail 3/3, forecast 3/3, detail slots 4/5 |
| Jersey 15 | Standard | 5x3 canonical | en, de | none |
| Jersey 15 | Large | 4x2, 5x2 | en, de | clock 4/8, row2 2/5, detail 2/4, forecast 1/4, detail slots 5/5 |
| Jersey 15 | Large | 4x2-launcher, 5x2-launcher | en, de | clock 5/8, row2 3/5, detail 2/4, forecast 2/4, detail slots 5/5 |
| Jersey 15 | Large | 5x3 | en, de | clock 6/8, row2 4/5, detail 3/4, forecast 3/4, detail slots 5/5 |
| Jersey 15 | Large | 5x3-launcher (1003x754) | en, de | clock 7/8, row2 5/5, detail 3/4, forecast 3/4, detail slots 4/5 |

In the emitted emulator screenshots at 4x2/5x2 the cached fixture has shorter
detail strings (`S 3`, `12%`, `999`), so the committed Press Start 2P 4x2
screenshot shows all five detail slots; the launcher-size test above uses the
longer `SW 19`/`1013` items and hides the optional fifth slot rather than
clipping. Jersey 15's 27 px native cell means its preferred scales step down on shorter
widgets; on 5x3 its Compact and Standard text keep the full preferred sizes.
No combination of the checked fonts, sizes, widgets and locales hides the fifth
detail slot except Press Start 2P Large 4x2, and none clips text or introduces
partial alpha. Emulator screenshots for each font at 4x2 and 5x2 are recorded
in [`screenshots/README.md`](screenshots/README.md).


Since 2026-12-29 other fonts are matched to the letter height of Press Start 2P, so
the steps of Micro 5 and Jersey 15 in this table are historical. See "Letter
height instead of equal steps" in [`DECISIONS.md`](DECISIONS.md).

## Micro 5 line pitch and equal row gaps (0.8.1)

The layout planner now tightens every visible row rectangle to its rendered
content (text plus icon decoration) and distributes all remaining vertical
height as equal gaps above, between and below the rows; any odd integer pixel
is split between the outer margins. Rows therefore never touch the bitmap edge
unless the layout is full, and hiding a row produces evenly spaced remaining
rows instead of stretched proportional boxes. `WidgetRowsTest` verifies every
row combination at 4x2, 5x2 and 5x3 across all three fonts.

Micro 5's measured ink height can exceed one em cell (`ascent + descent = 34`
at textPx 33 where `nativePx * 3 = 33`, for example), so stacked forecast
label/temperature lines use a line pitch of at least the measured ink height
plus one font cell (`cell = textPx / nativePx`); the same minimum applies when
no forecast icon sits between the two text lines. `WidgetRowsTest` checks every
row combination at 4x2, 5x2 and 5x3 plus the no-icon case. Micro 5 stays small
and dense at 4x2 by its glyph design, but no longer has cramped line spacing:
labels, icons and temperatures keep the minimum pitch and the row gaps are
equal. The before/after emulator captures are in `docs/REPORT-0.8.1.md`.

## Adding a checked font (maintainers only)

The list is fixed and checked: Press Start 2P is the default, Micro 5 and
Jersey 15 are bundled. Users cannot load their own fonts.

1. **Draw the glyphs on a pixel grid.** Use a consistent square cell grid and
   draw integer-cell pixels only (no fractional/freehand curves or offsets).
   Cover the required characters: digits `0-9`, `A-Z`, `a-z`, `äöüÄÖÜß`, `°`,
   `:`, `.`, `/`, `-`. Keep each advance width a whole number of cells. Put
   all glyphs on the same baseline/em box.
2. **Convert/export a TTF with an open-source font editor.** Use
   [FontForge](https://fontforge.org/) or
   [BitsNPicas](https://github.com/kreativekorp/bitsnpicas) (both OSS).
   Choose `unitsPerEm` and a cell/grid unit so that
   `unitsPerEm / grid = nativePx` is a whole number (for example
   `unitsPerEm = 1000`, cell grid `125` gives `nativePx = 8`; `unitsPerEm = 800`,
   cell grid `100` also gives `nativePx = 8`). Make sure every outline point
   coordinate (on-curve and off-curve, including composite glyphs) and every
   advance width is an exact multiple of the cell grid. Do not rely on hinting
   to snap glyphs; the proof runs with hinting off.
   - If you work from a variable font, instance it first at the intended
     weight (the check script instances variable fonts at `wght=400` if they
     still have an `fvar` table), or export a static TTF.
3. **Run both check scripts on the candidate file.** Only a candidate that
   passes both checks may be added. Do not loosen the checks. Reject any font
   whose licence is not OFL or OSI-approved.
4. **If it passes, add the files to the fixed list.** Put the TTF in
   `app/src/main/assets/fonts/` and its OFL text next to it in the same folder.
   Add an entry to `app/src/main/assets/fonts.json` with `id`, `name`,
   `license`, `gridUnit`, `upm`, `nativePx`, `monospace`, `file` and
   `licenseFile`, then run:

   ```bash
   ~/tools/fonttools-venv/bin/python scripts/check_fonts.py
   source scripts/env.sh && bash scripts/check.sh
   ```

   Add the font's licence note to `licenses/README.md`, `README.md` and this
   file. If a candidate fails, do not add its files or `fonts.json` entry;
   record it in the table above with the reason.
5. **Provider behaviour.** The selected font is stored in settings. The
   provider serves the active font at
   `content://org.upbox.weatherwidget.data/v1/font`, reports its `nativePx`,
   `id` and `monospace` under `snapshot.font`, and notifies clients after a
   font change.

## Text size setting in the layout (0.9.0)

The historical table above shows the 0.8.2 step-downs before letter-height
matching. Since 2026-12-30 the text size setting is no longer only a set of
preferred multiples:

- **Standard** keeps the existing layout path unchanged in every case. No
  Standard reference picture changes.
- **Compact** is anchored on Standard and picks the largest whole step below
  it for clock, date row and forecast that stays within the old Compact
  letter-height floor and the 7 dp minimum below. It is
  therefore visibly smaller in those rows whenever a lower readable step
  exists.
- **Large** starts at Standard and uses the free vertical height to grow each
  row by whole steps up to the old Large letter-height upper. It decides row
  by row (clock, date, forecast, detail) without cutting, overlapping or
  dropping a value; the detail row only grows when its reference texts fit.
  To balance the drawn layout, Large steps back in the order clock, date row,
  forecast until every neighbouring visible gap is at least two thirds of the
  smallest Standard gap of the same widget; the visible gaps above and below
  the detail row differ by at most a tenth of its height. Clock and, where the
  widget allows it, at least one more row stay larger than Standard. On the
  smallest widgets where no larger step fits, Large stays at Standard and the
  settings screen shows one short line under Text size explaining it.
- **Compact minimum.** Every Compact row, the detail row included, keeps
  capital letters at least 7 dp high; where no smaller step reaches that, the
  row keeps the Standard step. Jersey 15 on the phone is therefore 4/2/2/2,
  with the Standard forecast icon.
- Small icons follow their row's text step relative to Standard (smaller with
  Compact, larger with Large, unchanged when the text step is unchanged). The
  detail icon outline stays at the Standard reference cell for stability.

On canonical 4x2 (864x420 at 2.75 density) the current steps with the 24-hour
clock (clock/date/detail/forecast) are: Press Start 2P 5/3/3/3, 6/4/3/3, 8/4/3/3;
Micro 5 7/4/4/4, 8/6/4/4, 9/7/4/4; Jersey 15 3/2/1/1, 4/2/1/1, 5/3/1/1
(Compact, Standard, Large). On 5x3 (1080x630) they are Press Start 2P
5/3/3/3, 6/4/3/3, 8/5/3/4; Micro 5 7/4/4/4, 8/6/4/4, 11/7/6/6; Jersey 15
5/3/2/2, 6/4/3/2, 7/4/3/2 (English Large 7/4/3/3). On the tall phone widget
Jersey 15 is 4/2/2/2 Compact, 5/3/2/2 Standard and 6/4/2/2 Large (English
6/3/2/3). Whole pixel multiples of
`nativePx` remain mandatory, and all three settings shorten long dates through
`dateFallbackTexts` down to the row-2 minimum. See "Text size changes the
text" in [`DECISIONS.md`](DECISIONS.md) for the full tables and checks.

## Why the old font was replaced

Pixelify Sans (0.2.0) had outline coordinates that were not multiples of a
common non-trivial grid (grid unit 1, meaning `nativePx = 1000`). At small
pixel sizes it therefore depended on rasterization rather than landing on an
exact pixel grid. Press Start 2P's 125-unit grid maps one glyph cell to exactly
one pixel at `nativePx = 8`, which gives the objective crispness proof above.
