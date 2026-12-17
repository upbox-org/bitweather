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
    }
  ]
}
```

The `default` id must be in `fonts`. Each entry has `id`, `name`, `license`
(an OFL or OSI SPDX id), `gridUnit`, `upm` (`unitsPerEm`), `nativePx`
(`upm / gridUnit`), `monospace`, and the asset paths of the TTF and its OFL text
in the same folder. The settings screen shows only this checked list.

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

Candidate hashes checked on 2026-12-17:

- Silkscreen: `c845473330b94c2079ce9af01c51ac8ba2d99c24f4d14c039843bbb8e642ebd8`
  (failed: grid unit 1; render check also fails because it requires the grid
  check first)
- VT323: `cf4de751ada78ceac033dbe16a687742939995b77bc2a052ae17a4957958594d`
  (failed: grid unit 1; render check also fails because it requires the grid
  check first)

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
(`FT_LOAD_NO_HINTING`) and antialiasing off (`FT_LOAD_TARGET_MONO`), at
`nativePx = 8` and at `4x nativePx = 32`. The 4x render is downsampled by 4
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

All three scripts print `PASS` on the committed font. `scripts/check_fonts.py`
also proves `fonts.json` matches the bundled TTF files, that each licence text
is next to its font, and that `gridUnit`, `upm`, `nativePx` and `monospace`
match the checker output. `scripts/check.sh` runs it. The venv contains
fontTools 4.69.1, freetype-py 2.5.1 and Pillow 13.0.0 (all OSI-licensed;
development-time tools only, not packaged in the APK).

## Adding a checked font (maintainers only)

Dennis owns the final pixel font. Until then, the fixed list stays small and
checked; there is no user-font upload.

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

## Why the old font was replaced

Pixelify Sans (0.2.0) had outline coordinates that were not multiples of a
common non-trivial grid (grid unit 1, meaning `nativePx = 1000`). At small
pixel sizes it therefore depended on rasterization rather than landing on an
exact pixel grid. Press Start 2P's 125-unit grid maps one glyph cell to exactly
one pixel at `nativePx = 8`, which gives the objective crispness proof above.
