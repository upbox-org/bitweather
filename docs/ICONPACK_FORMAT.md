# bitweather icon pack format v1

This file is the exact specification for AI agents and pack authors. Follow it
literally. An icon pack is **pure data**: PNG images and JSON only, never code.

Generate the complete folder, then run the validator and fix every failure:

```bash
python3 scripts/validate_iconpack.py <folder>
```

**Repeat until it prints `PASS`. Do not report the pack as done on `FAIL`.**
Never edit `scripts/validate_iconpack.py` or lower the rules to make a pack
pass. Fix the pack files instead.

AI-drawn pixel art often has **anti-aliasing** (semi-transparent pixels) and
**wrong sizes** (for example 24×24 or 32×32 instead of 16×16 or 8×8). It can
also have too many colours, files of 4 KB or more, or extra files. Fix these
problems by redrawing or re-exporting the PNGs with the exact sizes, a limited
flat palette and hard edges, using the validator's messages as feedback. Do
not weaken the rules or the checker.

## Folder tree

The folder itself is the pack. `pack.json` must be directly inside it, not in a
subfolder.

```text
<pack-folder>/
  pack.json
  weather/
    CLEAR_day.png
    CLEAR_night.png
    PARTLY_CLOUDY_day.png
    PARTLY_CLOUDY_night.png
    CLOUDY_day.png
    CLOUDY_night.png
    FOG_day.png
    FOG_night.png
    DRIZZLE_day.png
    DRIZZLE_night.png
    RAIN_day.png
    RAIN_night.png
    HEAVY_RAIN_day.png
    HEAVY_RAIN_night.png
    SNOW_day.png
    SNOW_night.png
    SLEET_day.png
    SLEET_night.png
    HAIL_day.png
    HAIL_night.png
    THUNDER_day.png
    THUNDER_night.png
    WIND_day.png
    WIND_night.png
    UNKNOWN_day.png
    UNKNOWN_night.png
  metric/
    feels.png
    humidity.png
    precip.png
    pressure.png
    uv.png
    wind_n.png
    wind_ne.png
    wind_e.png
    wind_se.png
    wind_s.png
    wind_sw.png
    wind_w.png
    wind_nw.png
  README.md
  LICENSE
```

Folders may be nested at most 8 levels below the pack folder; deeper folders
are refused. Normally `pack.json`, `weather/` and `metric/` sit directly at the
top of the pack folder.

A readme and a licence file are optional (the example pack contains both). In
the root folder `readme`, `license` and `licence` are accepted in any upper and
lower case, without extension or with `.md` or `.txt` (for example
`readme.md`, `LICENCE`, `License.txt`); no other readme/licence name or location
is accepted. Files that computers create themselves are ignored: every file
or folder whose name starts with a dot (`.DS_Store`, `.nomedia`,
`._CLEAR_day.png`), `Thumbs.db`, `desktop.ini` and the folder `__MACOSX`. They
are never opened or copied and cause no error. Do not add any other file or
folder. Scripts, source images, extra PNGs and backup files all fail
validation. A pack may have at most 1000 files (including pack.json and the 39
PNGs).

## `pack.json`

`pack.json` is a strict UTF-8 JSON object of at most 65,536 bytes (64 KB) with
these five required keys. A UTF-8 byte order mark at the start is accepted.
Keep the JSON flat: nesting more than 16 levels deep is refused before parsing.
No trailing comma after the last entry, no missing quotation marks and no
comments. The folder must contain `pack.json` directly; bitweather does not
search subfolders for it.

```json
{
  "format": "bitweather-iconpack",
  "version": 1,
  "name": "My icon pack",
  "author": "Artist name",
  "license": "CC-BY-4.0"
}
```

- `format` must be exactly `"bitweather-iconpack"`.
- `version` must be the integer `1` (not the string `"1"`).
- `name`, `author` and `license` must be non-empty strings of at most **60
  Unicode characters** (code points, including emoji) on one line, with no line
  breaks, tabs or other control characters.
- `license` must be one single SPDX licence id, for example `MIT`,
  `CC-BY-4.0`, `CC0-1.0` or `GPL-3.0-or-later` (no spaces).
- Extra metadata keys are ignored.

## File names and sizes

### Weather icons: `weather/` — every file exactly 16×16 pixels

There are 13 condition names, and every condition needs both a day and a night
file (26 files total):

| Condition | Day file | Night file |
|---|---|---|
| `CLEAR` | `weather/CLEAR_day.png` | `weather/CLEAR_night.png` |
| `PARTLY_CLOUDY` | `weather/PARTLY_CLOUDY_day.png` | `weather/PARTLY_CLOUDY_night.png` |
| `CLOUDY` | `weather/CLOUDY_day.png` | `weather/CLOUDY_night.png` |
| `FOG` | `weather/FOG_day.png` | `weather/FOG_night.png` |
| `DRIZZLE` | `weather/DRIZZLE_day.png` | `weather/DRIZZLE_night.png` |
| `RAIN` | `weather/RAIN_day.png` | `weather/RAIN_night.png` |
| `HEAVY_RAIN` | `weather/HEAVY_RAIN_day.png` | `weather/HEAVY_RAIN_night.png` |
| `SNOW` | `weather/SNOW_day.png` | `weather/SNOW_night.png` |
| `SLEET` | `weather/SLEET_day.png` | `weather/SLEET_night.png` |
| `HAIL` | `weather/HAIL_day.png` | `weather/HAIL_night.png` |
| `THUNDER` | `weather/THUNDER_day.png` | `weather/THUNDER_night.png` |
| `WIND` | `weather/WIND_day.png` | `weather/WIND_night.png` |
| `UNKNOWN` | `weather/UNKNOWN_day.png` | `weather/UNKNOWN_night.png` |

Names are case-sensitive. All 26 files are required even though the provider
currently only shows night icons for `CLEAR` and `PARTLY_CLOUDY`; the other
conditions fall back to their day icon.

### Metric icons: `metric/` — every file exactly 8×8 pixels

| File | Meaning |
|---|---|
| `metric/feels.png` | feels-like / apparent temperature |
| `metric/humidity.png` | relative humidity |
| `metric/precip.png` | precipitation |
| `metric/pressure.png` | sea-level pressure |
| `metric/uv.png` | UV index |
| `metric/wind_n.png` | wind from north |
| `metric/wind_ne.png` | wind from north-east |
| `metric/wind_e.png` | wind from east |
| `metric/wind_se.png` | wind from south-east |
| `metric/wind_s.png` | wind from south |
| `metric/wind_sw.png` | wind from south-west |
| `metric/wind_w.png` | wind from west |
| `metric/wind_nw.png` | wind from north-west |

The wind file name is where the wind comes from; the arrow in the picture points to where the wind blows: `wind_n` down, `wind_ne` down left, `wind_e` left, `wind_se` up left, `wind_s` up, `wind_sw` up right, `wind_w` right, `wind_nw` down right.

## Colour and PNG rules (all 39 PNG files)

- **Format:** PNG, 8-bit RGBA (colour type 6), non-interlaced. Do not use
  palette/indexed PNGs, RGB without alpha, greyscale or JPEG.
- **Size:** exactly 16×16 for weather icons, exactly 8×8 for metric icons.
- **Transparency:** alpha must be only `0` (fully transparent) or `255`
  (fully opaque). No semi-transparent pixels, anti-aliased edges, soft
  shadows, glows or faded pixels. Use a transparent background (`alpha = 0`);
  opaque pixels form the hard-edged silhouette. Every icon must have at least
  one opaque pixel: a completely transparent image is refused.
- **PNG chunks:** the CRC checksum of every PNG chunk must be intact. A damaged
  PNG is refused and must be re-exported. The PNG must be complete: all chunks
  through IEND must be present; a missing or cut-off end is refused, so save
  the picture again in the drawing program and export it as PNG.
- **Colours:** at most 32 distinct opaque RGB colours per file. Transparent
  pixels do not count. Use flat colours, no gradients or noise.
- **File size:** each PNG must be strictly under 4096 bytes (at most 4095
  bytes). Export without unnecessary metadata, reduce the palette or simplify
  the sprite if it is too large.
- **Text file size:** `pack.json`, the readme and the licence may each be at
  most 65,536 bytes (64 KB). A larger file is refused without loading it.
- **No extra files:** only `pack.json`, the 26 weather PNGs, the 13 metric
  PNGs, and the optional root readme/licence files are allowed. Computer files
  starting with a dot, `Thumbs.db`, `desktop.ini` and `__MACOSX` are ignored.
  The whole pack may have at most 1000 files.

## Checklist

- [ ] `pack.json` exists at the pack root with `format: "bitweather-iconpack"`,
      integer `version: 1`, non-empty `name`, `author` and one SPDX `license`
      (each at most 60 characters, one line, no control characters)
- [ ] `weather/` contains all 13 conditions with `_day.png` and `_night.png`
      (26 files), each exactly 16×16 pixels
- [ ] `metric/` contains all 13 metric files, each exactly 8×8 pixels
- [ ] every PNG is 8-bit RGBA (colour type 6), non-interlaced
- [ ] alpha is only 0 or 255 everywhere (hard edges, no anti-aliasing)
- [ ] every icon has at least one opaque pixel (not completely transparent)
- [ ] every PNG chunk CRC is intact and the PNG has a complete end (IEND)
- [ ] no folder is nested more than 8 levels below the pack folder
- [ ] each file has at most 32 distinct opaque colours
- [ ] each PNG is under 4096 bytes and `pack.json`, readme and licence are at
      most 65,536 bytes
- [ ] no extra files or folders (no code, scripts, extra PNGs or backup files)
- [ ] at most 1000 files in the whole pack
- [ ] `python3 scripts/validate_iconpack.py <folder>` prints `PASS`
- [ ] if it prints `FAIL`, fix the pack and run it again; do not report done
      until it prints `PASS`

A complete valid example folder is in
[`examples/iconpack-example/`](examples/iconpack-example/).
