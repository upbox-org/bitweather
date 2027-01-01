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

Press Start 2P stays the default font. The fixed list has nine fonts since
0.10.0: the three original entries followed by Pixeloid Sans, ProggyClean,
Monocraft, Scientifica, Tiny5 and Ark Pixel 10.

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
    },
    {
      "id": "pixeloid-sans",
      "name": "Pixeloid Sans",
      "license": "OFL-1.1",
      "gridUnit": 204,
      "upm": 1836,
      "nativePx": 9,
      "monospace": false,
      "file": "fonts/pixeloid_sans.ttf",
      "licenseFile": "fonts/PixeloidSans-OFL.txt"
    },
    {
      "id": "proggyclean",
      "name": "ProggyClean",
      "license": "MIT",
      "gridUnit": 128,
      "upm": 2048,
      "nativePx": 16,
      "monospace": true,
      "file": "fonts/proggyclean.ttf",
      "licenseFile": "fonts/ProggyClean-MIT.txt"
    },
    {
      "id": "monocraft",
      "name": "Monocraft",
      "license": "OFL-1.1",
      "gridUnit": 60,
      "upm": 1080,
      "nativePx": 18,
      "monospace": true,
      "file": "fonts/monocraft.ttf",
      "licenseFile": "fonts/Monocraft-OFL.txt"
    },
    {
      "id": "scientifica",
      "name": "Scientifica",
      "license": "OFL-1.1",
      "gridUnit": 100,
      "upm": 1100,
      "nativePx": 11,
      "monospace": true,
      "file": "fonts/scientifica.ttf",
      "licenseFile": "fonts/Scientifica-OFL.txt"
    },
    {
      "id": "tiny5",
      "name": "Tiny5",
      "license": "OFL-1.1",
      "gridUnit": 128,
      "upm": 1024,
      "nativePx": 8,
      "monospace": false,
      "file": "fonts/tiny5.ttf",
      "licenseFile": "fonts/Tiny5-OFL.txt"
    },
    {
      "id": "ark-pixel-10",
      "name": "Ark Pixel 10",
      "license": "OFL-1.1",
      "gridUnit": 100,
      "upm": 1000,
      "nativePx": 10,
      "monospace": false,
      "file": "fonts/ark_pixel_10.ttf",
      "licenseFile": "fonts/ArkPixel10-OFL.txt"
    }
  ]
}
```

The `default` id must be in `fonts`. Each entry has `id`, `name`, `license`
(an OFL or OSI SPDX id), `gridUnit`, `upm` (`unitsPerEm`), `nativePx`
(`upm / gridUnit`), `monospace`, and the asset paths of the TTF and its licence
text in the same folder. The six 0.10.0 entries also carry a `fallbacks` object
(described under "Letter fallbacks"); the three original entries have none.
The settings screen shows only this checked list. Press Start 2P remains the
default (`press-start-2p`).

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
- Monospace: `true` (all 84 required glyph advance widths are `1000` units)
- Required glyph set: `0123456789`, `A-Z`, `a-z`, `äöüÄÖÜß`, `°`, `:`, `.`,
  `/`, `-`, `,`, `%`, `+`, `'`, `éèçñåø` (84 characters, 84 unique glyphs,
  1616 outline points, all 1616 on grid; all 84 advance widths are multiples
  of 125)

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
- Grid unit: `150` font units (1150/1150 outline points on grid = 100.0000%)
- Native px size: `11` (`1650 / 150 = 11`)
- Monospace: `false` (proportional; required advances are multiples of 150)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 1150 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 11 and
  4x (native 343x13 ink 727 px, 4x 1372x52 ink 11632 px, nearest downsample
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
- Grid unit: `50` font units (2434/2434 outline points on grid = 100.0000%)
- Native px size: `27` (`1350 / 50 = 27`)
- Monospace: `false` (proportional; required advances are multiples of 50)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 2434 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 27 and
  4x (native 980x27 ink 7094 px, 4x 3920x108 ink 113504 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 1050 / descent -300 font units; glyph ink reaches
  yMin -200 (4 px below baseline at nativePx 27), so the layout planner reserves
  the real descent and never clips descenders.

## Pixeloid Sans Regular (0.10.0)

- Font file: `app/src/main/assets/fonts/pixeloid_sans.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/PixeloidSans-OFL.txt`
  (identical copy in `licenses/PixeloidSans-OFL.txt`)
- Source: <https://ggbot.itch.io/pixeloid-font> (`Pixeloid_Font_1_0.zip`,
  `TrueType (.ttf)/PixeloidSans.ttf`, unchanged original)
- SHA-256 font: `6c74e947e13eac61b3199cfe85ae78d3b27865aec4b9b4b39a05d34518d3bb3e`
- SHA-256 OFL text: `de7a71bd2d330c09aaadb38cd09eda3c62693a55350e288b43dac73f4a5e67a8`
- Licence: SIL Open Font License 1.1, Copyright 2020-2025 GGBotNet, with
  Reserved Font Name "Pixeloid". The unchanged original file is shipped under
  its own name; the font name table carries the copyright line in a shorter
  form.
- `unitsPerEm`: `1836`
- Grid unit: `204` font units (1672/1672 outline points on grid = 100.0000%)
- Native px size: `9` (`1836 / 204 = 9`)
- Monospace: `false` (proportional)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 1672 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 9 and 4x
  (native 490x13 ink 1120 px, 4x 1960x52 ink 17920 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 1836 / descent -408 font units; glyph ink extends
  to yMin -408 and yMax 1836 (2 px below and 9 px above the baseline at
  nativePx 9), so the layout planner reserves the real descent.

## ProggyClean (0.10.0)

- Font file: `app/src/main/assets/fonts/proggyclean.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/ProggyClean-MIT.txt`
  (identical copy in `licenses/ProggyClean-MIT.txt`)
- Source: <https://github.com/bluescan/proggyfonts>
  (`ProggyOriginal/ProggyClean.ttf`, unchanged original)
- SHA-256 font: `527d2a443ce051f93f7e77b855609722b8cb220a9f104b4aa037be5c90b71324`
- SHA-256 MIT text: `fe61d069df303c697e04200f5f8232c2cb09dd3572f4357b323469f7d592d142`
- Licence: MIT License, Copyright 2004, 2005 Tristan Grimmer. No Reserved Font
  Name is declared. The font name table only names the author; the licence
  text is the repository's `LICENSE` file.
- `unitsPerEm`: `2048`
- Grid unit: `128` font units (5232/5232 outline points on grid = 100.0000%)
- Native px size: `16` (`2048 / 128 = 16`)
- Monospace: `true` (wide: 7 px per character at nativePx 16)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 5232 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 16 and
  4x (native 623x15 ink 1308 px, 4x 2492x60 ink 20928 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 1216 / descent -448 font units; glyph ink extends
  to yMin -384 and yMax 1280 (3 px below and 10 px above the baseline at
  nativePx 16).

## Monocraft (0.10.0)

- Font file: `app/src/main/assets/fonts/monocraft.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/Monocraft-OFL.txt`
  (identical copy in `licenses/Monocraft-OFL.txt`)
- Source: <https://github.com/IdreesInc/Monocraft/releases/tag/v4.2.1>
  (`Monocraft-ttf.zip`, `Monocraft-ttf/Monocraft.ttf`, version 4.2, unchanged
  original)
- SHA-256 font: `c3906e842d1b7e99947abcc5ae3c8b409abf8cefd1006cbba1890f1096e132f2`
- SHA-256 OFL text: `f69c147003e052dbc9d96c40a9f73647e72766cfda95a597b94ed827fe25acb1`
- Licence: SIL Open Font License 1.1, Copyright 2022 Idrees Hassan. No
  Reserved Font Name is declared.
- `unitsPerEm`: `1080`
- Grid unit: `60` font units (1562/1562 outline points on grid = 100.0000%)
- Native px size: `18` (`1080 / 60 = 18`)
- Monospace: `true` (12 px per character at nativePx 18)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 1562 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 18 and
  4x (native 1068x24 ink 4484 px, 4x 4272x96 ink 71744 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 1200 / descent -240 font units; glyph ink extends
  to yMin -240 and yMax 1080 (4 px below and 18 px above the baseline at
  nativePx 18). The coarse 14-cell capitals are handled by the existing
  coarse-font rule.

## Scientifica (0.10.0)

- Font file: `app/src/main/assets/fonts/scientifica.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/Scientifica-OFL.txt`
  (identical copy in `licenses/Scientifica-OFL.txt`)
- Source: <https://github.com/oppiliappan/scientifica/releases/tag/v2.3>
  (`scientifica.tar`, `scientifica/ttf/scientifica.ttf`, unchanged original)
- SHA-256 font: `d7a1f4aca83b2a7c8536a60d39eadf0fe1ff511898d36349caa78b9f8b8ae3f8`
- SHA-256 OFL text: `5fe3133335d5a3a32865f2b5cc133ed092c12aa65fcde525b68045e14312cd61`
- Licence: SIL Open Font License 1.1, Copyright 2020 Akshay Oppiliappan. No
  Reserved Font Name is declared. The font name table has the year 2021; the
  unchanged upstream licence text keeps its 2020 line.
- `unitsPerEm`: `1100`
- Grid unit: `100` font units (1408/1408 outline points on grid = 100.0000%)
- Native px size: `11` (`1100 / 100 = 11`)
- Monospace: `true` (5 px per character at nativePx 11)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 1408 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 11 and
  4x (native 447x13 ink 1023 px, 4x 1788x52 ink 16368 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 900 / descent -200 font units; glyph ink extends
  to yMin -200 and yMax 900 (2 px below and 9 px above the baseline at
  nativePx 11).

## Tiny5 Regular (0.10.0)

- Font file: `app/src/main/assets/fonts/tiny5.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/Tiny5-OFL.txt`
  (identical copy in `licenses/Tiny5-OFL.txt`)
- Source: <https://github.com/google/fonts/tree/main/ofl/tiny5>
  (`Tiny5[BLED,JITT,ROND,wdth,wght].ttf`, unchanged original variable font)
- SHA-256 font: `588626f2c1b164f55927c0d8123f4bc134651aad7d257da68fc19b0824b0d8fa`
- SHA-256 OFL text: `6e24408062bb54fdc755e7701306f4e8bdc115d472c0e8b2f789e063038fa836`
  (the author repository's current `OFL.txt`, which carries the same 2026
  copyright line as the font)
- Licence: SIL Open Font License 1.1, Copyright 2026 The Tiny5 Project Authors.
  No Reserved Font Name is declared. The original variable file is bundled
  unchanged; the checks use its default instance (`wght=400`, other axes at
  their defaults), which is also what Android draws without variation
  settings.
- Static regular check: the Google Fonts folder has no static file. The author
  repository's `fonts/ttf/Tiny5-Regular.ttf` is static (version 3.003, SHA-256
  `299ecc71a7b6ac31038abd2d26a5b2384fb4c4663d2781103278b0c5d098019e`), but
  it is not the same design: compared with the default instance of the bundled
  variable file it differs in 13 advances and in 78 of the 305 rendered
  `DRAWABLE_RANGES` characters at nativePx 8. It was therefore not adopted.
- `unitsPerEm`: `1024`
- Grid unit: `128` font units (11951/11951 outline points on grid = 100.0000%)
- Native px size: `8` (`1024 / 128 = 8`)
- Monospace: `false` (proportional; 4 px digits at nativePx 8)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 11951 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 8 and 4x
  (native 364x12 ink 703 px, 4x 1456x48 ink 11248 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 896 / descent -256 font units; glyph ink extends
  to yMin -256 and yMax 1024 (2 px below and 8 px above the baseline at
  nativePx 8). Its five-cell capitals are the smallest of the checked fonts.

## Ark Pixel 10 proportional latin (0.10.0)

- Font file: `app/src/main/assets/fonts/ark_pixel_10.ttf`
- Licence text next to the font: `app/src/main/assets/fonts/ArkPixel10-OFL.txt`
  (identical copy in `licenses/ArkPixel10-OFL.txt`)
- Source: <https://github.com/TakWolf/ark-pixel-font/releases/tag/2026.11.10>
  (`ark-pixel-font-10px-proportional-ttf-v2026.11.10.zip`,
  `ark-pixel-10px-proportional-latin.ttf`, unchanged original)
- SHA-256 font: `4dc4cd4c4f4017856e3e9b1c1f8d2b5c6f0e84159bacb4729a25cd12f7ee864f`
- SHA-256 OFL text: `3ab41567e68e3988ba1ef16dd2644eca95ca5648ea12e7d46e6287fc0bbe5aee`
- Licence: SIL Open Font License 1.1, Copyright 2021 TakWolf. No Reserved Font
  Name is declared. The release archive ships this `OFL.txt`; the upstream
  build scripts additionally carry an MIT notice.
- `unitsPerEm`: `1000`
- Grid unit: `100` font units (1598/1598 outline points on grid = 100.0000%)
- Native px size: `10` (`1000 / 100 = 10`)
- Monospace: `false` (proportional; 5 px digits at nativePx 10)
- Required glyph set: 84/84 present, 84 unique glyphs, 0 empty, 1598 points
- `check_font_grid.py`: PASS; `check_font_render.py`: PASS at nativePx 10 and
  4x (native 476x14 ink 1058 px, 4x 1904x56 ink 16928 px, nearest downsample
  mismatched pixels 0)
- Font metrics: hhea ascent 1100 / descent -300 font units; glyph ink extends
  to yMin -300 and yMax 900 (3 px below and 9 px above the baseline at
  nativePx 10).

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
| **Press Start 2P** (`PressStart2P-Regular.ttf`) | static Regular | 1000 | 1616 | **125** | **8** | 84/84 | **1616/1616 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (default)** |
| **Micro 5** (`Micro5-Regular.ttf`) | static Regular | 1650 | 1150 | **150** | **11** | 84/84 | **1150/1150 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included** |
| **Jersey 15** (`Jersey15-Regular.ttf`) | static Regular | 1350 | 2434 | **50** | **27** | 84/84 | **2434/2434 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included** |
| **Pixeloid Sans** (`PixeloidSans.ttf`) | static Regular | 1836 | 1672 | **204** | **9** | 84/84 | **1672/1672 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (0.10.0)** |
| **ProggyClean** (`ProggyClean.ttf`) | static Regular | 2048 | 5232 | **128** | **16** | 84/84 | **5232/5232 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (0.10.0)** |
| **Monocraft** (`Monocraft.ttf`) | static Regular | 1080 | 1562 | **60** | **18** | 84/84 | **1562/1562 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (0.10.0)** |
| **Scientifica** (`scientifica.ttf`) | static Regular | 1100 | 1408 | **100** | **11** | 84/84 | **1408/1408 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (0.10.0)** |
| **Tiny5** (`Tiny5[BLED,JITT,ROND,wdth,wght].ttf`) | variable, default instance | 1024 | 11951 | **128** | **8** | 84/84 | **11951/11951 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (0.10.0)** |
| **Ark Pixel 10** (`ark-pixel-10px-proportional-latin.ttf`) | static Regular | 1000 | 1598 | **100** | **10** | 84/84 | **1598/1598 (100.0000%)** | **PASS** | **PASS** (0 mismatched pixels) | **included (0.10.0)** |

The candidate rows for Pixelify Sans, Silkscreen and VT323 above were recorded
with the earlier 74-character requirement; the current check requires 84
characters including `, % + ' é è ç ñ å ø` and every bundled font meets it.

Candidate hashes checked on 2026-12-17 (the six 0.10.0 additions were
re-checked on 2027-01-01 against the official sources above):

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
- Pixeloid Sans: `6c74e947e13eac61b3199cfe85ae78d3b27865aec4b9b4b39a05d34518d3bb3e`
  (OFL text `de7a71bd2d330c09aaadb38cd09eda3c62693a55350e288b43dac73f4a5e67a8`;
  passed both checks, included in 0.10.0)
- ProggyClean: `527d2a443ce051f93f7e77b855609722b8cb220a9f104b4aa037be5c90b71324`
  (MIT text `fe61d069df303c697e04200f5f8232c2cb09dd3572f4357b323469f7d592d142`;
  passed both checks, included in 0.10.0)
- Monocraft: `c3906e842d1b7e99947abcc5ae3c8b409abf8cefd1006cbba1890f1096e132f2`
  (OFL text `f69c147003e052dbc9d96c40a9f73647e72766cfda95a597b94ed827fe25acb1`;
  passed both checks, included in 0.10.0)
- Scientifica: `d7a1f4aca83b2a7c8536a60d39eadf0fe1ff511898d36349caa78b9f8b8ae3f8`
  (OFL text `5fe3133335d5a3a32865f2b5cc133ed092c12aa65fcde525b68045e14312cd61`;
  passed both checks, included in 0.10.0)
- Tiny5: `588626f2c1b164f55927c0d8123f4bc134651aad7d257da68fc19b0824b0d8fa`
  (OFL text `6e24408062bb54fdc755e7701306f4e8bdc115d472c0e8b2f789e063038fa836`;
  passed both checks, included in 0.10.0)
- Ark Pixel 10: `4dc4cd4c4f4017856e3e9b1c1f8d2b5c6f0e84159bacb4729a25cd12f7ee864f`
  (OFL text `3ab41567e68e3988ba1ef16dd2644eca95ca5648ea12e7d46e6287fc0bbe5aee`;
  passed both checks, included in 0.10.0)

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
0123456789 ABCDEFGHIJKLMNOPQRSTUVWXYZ abcdefghijklmnopqrstuvwxyz äöüÄÖÜß °:./-,%+' éèçñåø
```

with FreeType 2.13.2 (freetype-py 2.5.1), hinting off
(`FT_LOAD_NO_HINTING`) and antialiasing off (`FT_LOAD_TARGET_MONO`), at each font's native pixel size
(8 for Press Start 2P, 11 for Micro 5, 27 for Jersey 15, 9 for Pixeloid Sans,
16 for ProggyClean, 18 for Monocraft, 11 for Scientifica, 8 for Tiny5 and 10
for Ark Pixel 10) and at 4x that size. The 4x render is downsampled by 4 with
nearest-neighbour sampling and must equal the native render pixel for pixel.
Passing a single font path to `check_font_render.py` also writes the readable
4x sample sheet [`docs/font-preview.png`](font-preview.png).

Commands (from the repository root, using the user-local tooling venv; with no
font argument the grid script checks every TTF in `app/src/main/assets/fonts/`
against its `fonts.json` entry and the render script checks every bundled font
against its declared `nativePx`):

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
match the checker output. `scripts/check.sh` runs both `check_fonts.py` and
`check_font_render.py`. The venv contains
fontTools 4.69.1, freetype-py 2.5.1 and Pillow 13.0.0 (all OSI-licensed;
development-time tools only, not packaged in the APK).

Per-font render check results on 2026-12-20 (FreeType 2.13.2 / freetype-py
2.5.1, hinting off, antialias off):

| Font | nativePx | Native render | 4x render | Downsample mismatches | Result |
|---|---:|---|---|---:|---|
| Press Start 2P | 8 | 713x10 px, 1953 ink px | 2852x40 px, 31248 ink px | 0 | PASS |
| Micro 5 | 11 | 343x13 px, 727 ink px | 1372x52 px, 11632 ink px | 0 | PASS |
| Jersey 15 | 27 | 980x27 px, 7094 ink px | 3920x108 px, 113504 ink px | 0 | PASS |
| Pixeloid Sans | 9 | 490x13 px, 1120 ink px | 1960x52 px, 17920 ink px | 0 | PASS |
| ProggyClean | 16 | 623x15 px, 1308 ink px | 2492x60 px, 20928 ink px | 0 | PASS |
| Monocraft | 18 | 1068x24 px, 4484 ink px | 4272x96 px, 71744 ink px | 0 | PASS |
| Scientifica | 11 | 447x13 px, 1023 ink px | 1788x52 px, 16368 ink px | 0 | PASS |
| Tiny5 | 8 | 364x12 px, 703 ink px | 1456x48 px, 11248 ink px | 0 | PASS |
| Ark Pixel 10 | 10 | 476x14 px, 1058 ink px | 1904x56 px, 16928 ink px | 0 | PASS |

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
nine checked fonts x Compact/Standard/Large x 4x2/5x2/5x3 x English/German at
both the canonical test sizes (864x420, 1080x420, 1080x630 at 2.75 density) and
the actual launcher cell sizes from the committed screenshots (796x492,
1003x492, 1003x754) — 324 combinations: every bitmap has only alpha 0/255,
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
row combination at 4x2, 5x2 and 5x3 across all nine fonts.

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

The list is fixed and checked: Press Start 2P is the default, and Micro 5,
Jersey 15, Pixeloid Sans, ProggyClean, Monocraft, Scientifica, Tiny5 and Ark
Pixel 10 are bundled. Users cannot load their own fonts.

1. **Draw the glyphs on a pixel grid.** Use a consistent square cell grid and
   draw integer-cell pixels only (no fractional/freehand curves or offsets).
   Cover the required characters: digits `0-9`, `A-Z`, `a-z`, `äöüÄÖÜß`, `°`,
   `:`, `.`, `/`, `-`, `,`, `%`, `+`, `'`, `éèçñåø` (84 characters). Keep each
   advance width a whole number of cells. Put all glyphs on the same
   baseline/em box.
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
   `app/src/main/assets/fonts/` and its licence text (OFL or MIT) next to it in
   the same folder, with an identical copy in `licenses/`.
   Add an entry to `app/src/main/assets/fonts.json` with `id`, `name`,
   `license`, `gridUnit`, `upm`, `nativePx`, `monospace`, `file` and
   `licenseFile` plus optional `fallbacks` for letters the font lacks or
   draws too wide, add the licence entry to `LicenceText.kt`, the licence
   strings, the settings UI id map, all licence docs and the pinned SHA-256 in
   `scripts/check_fonts.py`, then run:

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

## Nine fonts and the 4x2 widget (0.10.0)

The fixed list now has nine checked fonts. All layout checks use the same
whole-multiple, non-antialiased, letter-height-matched rules:
Press Start 2P (nativePx 8, cap 7 cells), Micro 5 (11, 5), Jersey 15 (27, 15),
Pixeloid Sans (9, 7), ProggyClean (16, 8), Monocraft (18, 14), Scientifica
(11, 7), Tiny5 (8, 5) and Ark Pixel 10 (10, 7).

- **Layout stays 0.9.0.** `WidgetLayout.kt` is unchanged byte for byte. The
  new fonts use the existing whole-multiple layout rules without a font
  switch. Monocraft (nativePx 18, 14-cell capitals, 12 px monospace advance)
  and ProggyClean (nativePx 16, 7 px advance) are wide on 4x2; all placement
  boxes stay inside the rows and the 4x2, 5x2, 5x3, launcher, phone and small
  widget checks pass without clipping.
- **Tiny5** keeps its unchanged variable original; checks and Android draw
  the default instance (wght 400, other axes default). Its five-cell capitals
  make the 4x2 clock and detail row dense.
- **Accented and wider letters** use the per-font fallback lists above so
  every measured and drawn character comes from the same font; missing signs
  are not replaced and are listed there.
- `WidgetLetterHeightTest`, `WidgetDetailRowTest` (31,104 combinations),
  `WidgetFontSizingTest` (324 renders), `WidgetRowsTest` (all nine fonts, all
  16 row combinations at 4x2/5x2/5x3), `WidgetTextSizeTest`,
  `WidgetTextSizeBalanceTest`, `WidgetTextSizeParityTest` and
  `WidgetDateFormatLayoutTest` cover all nine fonts. The unchanged 0.9.0
  layout has a few forecast minima below 5.1 dp on the 4x2 fallback size;
  the exact cases and values are pinned in `WidgetLetterHeightTest` and
  listed in [`TESTING.md`](TESTING.md), including Pixeloid Sans 7 px and
  ProggyClean 8 px at 320 dpi. The negative check with a deliberately wrong
  `nativePx` in `fonts.json` fails both `scripts/check_font_grid.py` and
  `scripts/check_font_render.py`.
- All 52 existing widget and readability reference pictures stay
  byte-identical; only the two settings reference pictures grew with the six
  extra font rows, and new reference pictures were added for the new fonts
  only.

## Letter fallbacks (0.10.0)

`app/src/main/assets/fonts.json` may carry a `fallbacks` object per font. The
six 0.10.0 entries have one (empty where no replacement is needed); the three
original entries have no list, so `FontTextFallback.apply` returns the very
same `String` instance for them. `WidgetBitmapRenderer.prepare` applies the
list once to every text before layout measurement and drawing: clock, date and
date fallbacks, place and temperature, stale marker, detail text/short text/
reference, forecast label/temperature and brand. The measured and drawn text
is the same string. The screen-reader description, settings, provider and
stored snapshot keep the original spelling. Decomposition supplies most base
letters; entries such as `Ł -> L`, `đ -> d`, `Œ -> OE` and `Ĳ -> IJ` are
explicit, and two-letter replacements are used only where the font has no
usable single glyph or in a monospace font a letter is wider than one cell.

| Font | Fallback entries | Examples |
|---|---:|---|
| Pixeloid Sans | 0 | no missing or too-wide letters |
| ProggyClean | 101 | Latin Extended-A missing; `Ł -> L`, `Ř -> R`, `Ş -> S`, `Œ -> OE`, `Ĳ -> IJ` |
| Monocraft | 12 | `Đ -> D`, `đ -> d`, `Ħ -> H`, `ħ -> h`, `Į -> I`, `į -> i`, `Ŋ -> N`, `ŋ -> n`, `Ŗ -> R`, `ŗ -> r`, `Ų -> U`, `ų -> u` |
| Scientifica | 49 | double advance (11 instead of 5 cells) mapped to base letters; also `Œ -> OE`, `œ -> oe`, `Ĳ -> IJ`, `ĳ -> ij` |
| Tiny5 | 0 | no missing or too-wide letters |
| Ark Pixel 10 | 0 | no missing or too-wide letters |

Signs that are not letters are never replaced; the missing ones per font are
listed here:
- Pixeloid Sans (11): U+02C6, U+02C7, U+02D8, U+02D9, U+02DA, U+02DB, U+02DC,
  U+02DD, U+0300, U+0301, U+0326.
- ProggyClean (24): the 11 above plus U+2013, U+2014, U+2018, U+2019, U+201A,
  U+201C, U+201D, U+201E, U+2022, U+2026, U+2039, U+203A, U+2122.
- Monocraft (10): U+02C6, U+02C7, U+02D8, U+02DA, U+02DB, U+02DC, U+02DD,
  U+0300, U+0301, U+0326.
- Scientifica (9): U+02C6, U+02D8, U+02D9, U+02DB, U+02DC, U+02DD, U+0300,
  U+0301, U+0326.
- Tiny5: none.
- Ark Pixel 10 (14): U+02C6, U+02C7, U+02D8, U+02D9, U+02DA, U+02DB, U+02DC,
  U+02DD, U+0300, U+0301, U+0326, U+2039, U+203A, U+20AC.

`scripts/check_fonts.py` measures every letter in `DRAWABLE_RANGES`: in a
monospace font it must be exactly one cell wide, otherwise at most 1.5 times
the larger of its base width and the median ASCII letter width, or have
exactly one needed fallback entry. A missing entry, an unneeded entry
(including any sign entry), or a target that is not the right base letter in
the same font fails. It also pins the SHA-256 of all nine font files.

## Why the old font was replaced

Pixelify Sans (0.2.0) had outline coordinates that were not multiples of a
common non-trivial grid (grid unit 1, meaning `nativePx = 1000`). At small
pixel sizes it therefore depended on rasterization rather than landing on an
exact pixel grid. Press Start 2P's 125-unit grid maps one glyph cell to exactly
one pixel at `nativePx = 8`, which gives the objective crispness proof above.
