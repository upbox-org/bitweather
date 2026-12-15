# Placeholder pixel font

bitweather ships a placeholder pixel font whose glyph outlines lie exactly on
a pixel grid. The same TTF is served to clients through
`content://org.upbox.weatherwidget.data/v1/font`; the snapshot JSON reports its
native pixel size as `font.nativePx`.

## Current placeholder: Press Start 2P Regular

- File: `app/src/main/res/font/press_start_2p.ttf`
- Upstream: <https://github.com/google/fonts/tree/main/ofl/pressstart2p>
- Source file: `PressStart2P-Regular.ttf`
  (<https://raw.githubusercontent.com/google/fonts/main/ofl/pressstart2p/PressStart2P-Regular.ttf>)
- SHA-256: `034c77f1f05ec89421e4a63f0e3a4ca1ecf852cc6d2bf611f126f275728e017d`
- Licence: SIL Open Font License 1.1,
  `licenses/PressStart2P-OFL.txt` (copied unchanged from upstream `OFL.txt`).
- `unitsPerEm`: `1000`
- Grid unit: `125` font units (every point coordinate of all required glyphs is
  a multiple of 125, including decomposed composite glyphs)
- Native px size: `8` (`unitsPerEm / grid = 1000 / 125 = 8`)
- Required glyph set: `0123456789`, `A-Z`, `a-z`, `äöüÄÖÜß`, `°`, `:`, `.`,
  `/`, `-` (74 characters, 74 unique glyphs, 1388 outline points, all 1388 on
  grid; all 74 advance widths are multiples of 125)
- The widget/provider constant `WeatherDataContract.FONT_NATIVE_PX` is `8`.

## Candidate evaluation

All candidates are OFL 1.1 fonts downloaded from
`github.com/google/fonts` (`main` branch) on 2026-12-15 and checked with
`scripts/check_font_grid.py` (fontTools 4.69.1). Variable fonts are instanced
first with `fontTools.varLib.instancer.instantiateVariableFont`; the script
does this automatically at `wght=400` (or the nearest in-range value) before
inspecting outlines. A grid unit of 1 is the trivial integer lattice and is
rejected, since it gives `nativePx = unitsPerEm` rather than a pixel grid.

| Candidate | Style / instance | unitsPerEm | Outline points | Grid unit | nativePx (`unitsPerEm / grid`) | Required glyphs | Points on grid | Result |
|---|---|---:|---:|---:|---:|---:|---:|---|
| Pixelify Sans (`PixelifySans[wght].ttf`, instanced at `wght=400`) | variable 400–700 | 1000 | 1440 | 1 | 1000 | 74/74 | 1440/1440 on trivial grid, no coarse grid | **FAIL** (grid unit 1) |
| Silkscreen (`Silkscreen-Regular.ttf`) | static Regular | 1000 | 1228 | 1 | 1000 | 74/74 | 1228/1228 on trivial grid, no coarse grid | **FAIL** (grid unit 1) |
| VT323 (`VT323-Regular.ttf`) | static Regular | 1000 | 6794 | 1 | 1000 | 74/74 | 6794/6794 on trivial grid, no coarse grid | **FAIL** (grid unit 1) |
| **Press Start 2P** (`PressStart2P-Regular.ttf`) | static Regular | 1000 | 1388 | **125** | **8** | 74/74 | **1388/1388 (100.0000%)** | **PASS** |

The script prints `grid unit`, `native px size (unitsPerEm / grid)` and
`PASS` only when every required glyph is present, 100% of all used outline
points lie on a non-trivial grid, `unitsPerEm / grid` is a whole pixel size,
and all used advance widths lie on the grid. Pixelify Sans was the previous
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

Commands (from the repository root, using the user-local tooling venv):

```bash
~/tools/fonttools-venv/bin/python scripts/check_font_grid.py
~/tools/fonttools-venv/bin/python scripts/check_font_render.py
```

Both print `PASS` on the committed font. The venv contains fontTools 4.69.1,
freetype-py 2.5.1 and Pillow 13.0.0 (all OSI-licensed; development-time tools
only, not packaged in the APK).

## Replacing the placeholder with your own font

Dennis owns the final pixel font. The placeholder is deliberately
replaceable without changing the provider contract.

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
3. **Drop it into the app.** Put the TTF in `app/src/main/res/font/` (replace
   `press_start_2p.ttf` or add a new lowercase resource name and update
   `R.font.press_start_2p` in `WeatherBitmapRenderer.kt`/`PixelClockRenderer.kt`
   and `@font/press_start_2p` in the two widget layouts if you rename it; the
   legacy widget is frozen apart from font resource changes, see
   `docs/DECISIONS.md`). If `nativePx` changes, update
   `WeatherDataContract.FONT_NATIVE_PX` so the snapshot JSON `font.nativePx`
   matches the new font. Put the font's OFL-compatible licence text in
   `licenses/` and update `licenses/README.md`, `README.md` and
   `docs/DECISIONS.md`.
4. **Run both check scripts** with the font path (they default to the font in
   `app/src/main/res/font/`):

   ```bash
   ~/tools/fonttools-venv/bin/python scripts/check_font_grid.py app/src/main/res/font/<your-font>.ttf
   ~/tools/fonttools-venv/bin/python scripts/check_font_render.py app/src/main/res/font/<your-font>.ttf
   ```

   Both must print `PASS`. The render script rewrites
   `docs/font-preview.png`; review it if you like, but acceptance is the
   objective pixel-for-pixel equality, not visual judgement. Commit the font,
   licence, preview and any constant/docs updates, then run
   `source scripts/env.sh && bash scripts/check.sh` and refresh the
   Robolectric snapshots if the bitmap appearance changed.

## Why the old font was replaced

Pixelify Sans (0.2.0) had outline coordinates that were not multiples of a
common non-trivial grid (grid unit 1, meaning `nativePx = 1000`). At the
widget's small pixel sizes it therefore depended on rasterization rather than
landing on an exact pixel grid. Press Start 2P's 125-unit grid maps one glyph
cell to exactly one pixel at `nativePx = 8`, which gives the objective
crispness proof above.
