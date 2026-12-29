# Icon packs and placeholder icons

> For the short overview see [`PACKS.md`](PACKS.md), for the exact AI-facing
> format spec see [`ICONPACK_FORMAT.md`](ICONPACK_FORMAT.md) and for
> non-technical instructions see [`ICONPACK_HOWTO.md`](ICONPACK_HOWTO.md).

> **PLACEHOLDER ART.** The built-in default pack and the example pack contain
> generated placeholder PNGs, not final art. They exist so the icon-pack
> format v1, validator, folder-picker installation and provider contract can be
> built and reviewed before real icons are drawn.

The built-in 16×16 weather icons were moved out of
`app/src/main/res/drawable-nodpi/` into the default icon pack under
`app/src/main/assets/iconpack/`. The missing 8×8 metric icons are new
placeholder pixel maps. Three built-in packs are generated from the same pixel
maps by [`scripts/gen_placeholder_icons.py`](../scripts/gen_placeholder_icons.py)
(Pillow, hard-edged RGBA pixel maps): the colour **default** pack
(`app/src/main/assets/iconpack/`), a white one-colour **mono** pack
(`app/src/main/assets/iconpack-mono/`) and an outline-free dark one-colour
**dark mono** pack (`app/src/main/assets/iconpack-dark/`). Contact sheets:
[`screenshots/icons_placeholder_preview.png`](screenshots/icons_placeholder_preview.png),
[`screenshots/icons_placeholder_preview_mono.png`](screenshots/icons_placeholder_preview_mono.png)
and
[`screenshots/icons_placeholder_preview_dark.png`](screenshots/icons_placeholder_preview_dark.png).

## Icon pack format v1

An icon pack is a **folder of pure data**: PNG files and JSON only, never code.
The user picks the folder with Android's system folder picker
(`ACTION_OPEN_DOCUMENT_TREE`); no storage permission is requested.

```text
<pack-folder>/
  pack.json
  weather/
    CLEAR_day.png                 16x16 RGBA PNG
    CLEAR_night.png               16x16 RGBA PNG
    ... one _day.png and one _night.png for every Condition enum name ...
  metric/
    feels.png                     8x8 RGBA PNG
    humidity.png                  8x8 RGBA PNG
    precip.png                    8x8 RGBA PNG
    pressure.png                  8x8 RGBA PNG
    uv.png                        8x8 RGBA PNG
    wind_n.png                    8x8 RGBA PNG
    wind_ne.png                   8x8 RGBA PNG
    wind_e.png                    8x8 RGBA PNG
    wind_se.png                   8x8 RGBA PNG
    wind_s.png                    8x8 RGBA PNG
    wind_sw.png                   8x8 RGBA PNG
    wind_w.png                    8x8 RGBA PNG
    wind_nw.png                   8x8 RGBA PNG
  README.md                       optional (README, README.md or README.txt)
  LICENSE                         optional (LICENSE or LICENSE.txt)
```

### `pack.json`

```json
{
  "format": "bitweather-iconpack",
  "version": 1,
  "name": "My icon pack",
  "author": "Artist name",
  "license": "CC-BY-4.0"
}
```

All five fields are required: `format` must be `bitweather-iconpack`, `version`
must be the integer `1` (not a string), `name` and `author` must be non-empty
strings, and `license` must be a single SPDX identifier such as
`GPL-3.0-or-later`, `MIT` or `CC-BY-4.0`. Additional metadata keys are ignored.

### Weather icons (`weather/`)

Every `Condition` enum name needs exactly **16×16** files:

`CLEAR`, `PARTLY_CLOUDY`, `CLOUDY`, `FOG`, `DRIZZLE`, `RAIN`, `HEAVY_RAIN`,
`SNOW`, `SLEET`, `HAIL`, `THUNDER`, `WIND`, `UNKNOWN` — each as
`weather/<CONDITION>_day.png` and `weather/<CONDITION>_night.png`.

**Provider variant rule (unchanged contract v1):** weather/day URIs and daily
forecasts always use `_day`. Only the current-condition `night` URI uses
`_night`, and only for `CLEAR` and `PARTLY_CLOUDY`; the other conditions fall
back to `_day`. Every pack still must include all 13 `_night.png` files so a
pack is complete and future night variants need no format change.

### Metric icons (`metric/`)

Every pack needs exactly **8×8** files for `feels`, `humidity`, `precip`,
`pressure`, `uv`, and the eight wind-direction arrows `wind_n`, `wind_ne`,
`wind_e`, `wind_se`, `wind_s`, `wind_sw`, `wind_w`, `wind_nw`. They are served
through `content://org.upbox.weatherwidget.data/v1/icon/metric/<name>`.
The file name is where the wind comes from; the arrow points to where the wind
blows.

### File rules (all required PNGs)

- **Format:** PNG, 8-bit RGBA (colour type 6), non-interlaced.
- **Size:** weather exactly 16×16 px; metric exactly 8×8 px.
- **Transparency:** alpha must be only `0` or `255` (hard edges, no
  anti-aliasing, soft shadows or glow). Opaque pixels form the silhouette.
- **Colours:** at most 32 distinct opaque RGB colours per file (transparent
  pixels do not count).
- **File size:** strictly under 4 KB (at most 4095 bytes) per file.
- **No extra files:** only `pack.json`, the required PNGs, and optional
  `README`/`README.md`/`README.txt` and `LICENSE`/`LICENSE.txt` at the pack
  root. Any other file (code, scripts, extra PNGs, hidden files) fails
  validation.

## Validation

### Script

```bash
~/tools/bitweather-icons-venv/bin/python scripts/validate_iconpack.py \
    app/src/main/assets/iconpack
```

The script prints `PASS` or `FAIL` for every rule and file, names the offending
file, explains what is wrong and how to fix it, and exits `0` only when every
check passes. `scripts/check.sh` validates the three built-in packs (colour
default, white mono and outline-free dark mono) and the example pack before
running Gradle.

### Inside the app

The settings screen has an **Icon pack** entry that lists, as selectable
options next to each other:

- the three **built-in packs** generated from the same shapes — `bitweather
  default` (colour), `bitweather mono` (white, one opaque colour) and
  `bitweather dark mono` (outline-free dark, one opaque colour);
- the **installed user pack** (`bitweather example` or any pack installed from
  a folder), or a disabled "Installed icon pack: none" entry when no folder has
  been installed yet;
- **Choose folder…**, which opens the system folder picker
  (`ACTION_OPEN_DOCUMENT_TREE`, no storage permission). The app reads the
  selected tree, validates it with the same rules as the Python script
  (`IconPackValidator.kt`), and copies a valid pack into app-private storage
  (`files/iconpacks/custom/`). Validation errors are listed plainly in the
  settings screen; on any validation or storage error the previous pack stays
  active.

Selecting a built-in keeps any installed user pack on disk so it remains
selectable. Existing stored selections keep working: `default` is the colour
built-in, `custom` is the installed pack, and unknown values fall back to
`default`. Changing the pack calls `notifyChange` on
`content://org.upbox.weatherwidget.data/v1` (descendants) and redraws placed
widgets. The provider serves whichever built-in or installed pack is active.

## Built-in packs

All three built-in packs share the same 39 pixel maps (26 weather 16×16 and 13
metric 8×8), the same transparent silhouettes, hard alpha 0/255, and the same
metadata author `upbox-org` and license `GPL-3.0-or-later`. Each passes
`scripts/validate_iconpack.py` and the Kotlin validator tests:

| Selection id | Asset folder | pack.json name | Art |
|---|---|---|---|
| `default` | `app/src/main/assets/iconpack/` | `bitweather default` | colour placeholder palette |
| `mono` | `app/src/main/assets/iconpack-mono/` | `bitweather mono` | white `#FFFFFF`, exactly 1 opaque colour per PNG |
| `dark` | `app/src/main/assets/iconpack-dark/` | `bitweather dark mono` | outline-free dark `#0B1520`, exactly 1 opaque colour per PNG |

`scripts/check.sh` validates all three built-in packs and the committed example
pack. Both mono variants are generated by recolouring the same pixel maps, not
by redrawing shapes: every non-transparent pixel becomes the single variant
colour and transparent pixels stay transparent.

## Default pack (built-in, colour)

Location: `app/src/main/assets/iconpack/`. Metadata: name `bitweather default`,
author `upbox-org`, license `GPL-3.0-or-later`. It passes
`scripts/validate_iconpack.py` and the Kotlin validator tests.

All weather icons are the previous placeholder pixel maps. Night files for
conditions other than `CLEAR` and `PARTLY_CLOUDY` are placeholder copies of
their day maps. The 13 metric icons are **new placeholders** (8×8 pixel maps,
hard edges):

| File | Meaning | Status |
|---|---|---|
| `metric/feels.png` | "feels like" / apparent temperature (thermometer) | placeholder |
| `metric/humidity.png` | relative humidity (water drop) | placeholder |
| `metric/precip.png` | precipitation (cloud with drops) | placeholder |
| `metric/pressure.png` | sea-level pressure (gauge) | placeholder |
| `metric/uv.png` | UV index (sun) | placeholder |
| `metric/wind_n.png` | wind from north (arrow points down) | placeholder |
| `metric/wind_ne.png` | wind from north-east (arrow points down left) | placeholder |
| `metric/wind_e.png` | wind from east (arrow points left) | placeholder |
| `metric/wind_se.png` | wind from south-east (arrow points up left) | placeholder |
| `metric/wind_s.png` | wind from south (arrow points up) | placeholder |
| `metric/wind_sw.png` | wind from south-west (arrow points up right) | placeholder |
| `metric/wind_w.png` | wind from west (arrow points right) | placeholder |
| `metric/wind_nw.png` | wind from north-west (arrow points down right) | placeholder |

Shared placeholder palette (opaque RGB):

- sun / lightning / stars: `#FFD166`, highlight `#FFF3B0`, edge `#F4A261`,
  lightning edge `#FFB703`
- moon: `#E8EEF7`, shade `#B8C7E0`
- cloud: `#F4F7FB`, shade `#C5D3E8`, dark/storm `#8FA8C0`
- rain: `#4EA8DE`, light `#A7D8F5`, heavy `#2F7FBF`
- snow: `#FFFFFF`, ice/hail/sleet: `#BDE0FE` / `#E0FBFC`
- fog: `#C5D3E8`
- unknown / placeholder cloud: `#8FA8C0` / `#C5D3E8`, question mark `#0B1520`

Each PNG carries a PNG `Comment` chunk marking it as a placeholder.

## Example pack

[`examples/iconpack-example/`](examples/iconpack-example/) is a valid checked-in
pack that passes the same validator. It reuses the placeholder pixel maps with
a distinct mint/pink palette so installing it visibly and byte-wise changes
the icons served by the provider. Use it to test the folder picker:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py \
    --out-dir docs/examples/iconpack-example \
    --pack-name "bitweather example" --palette example --no-preview
```

## Regenerating the placeholders

Pillow is a user-local tooling dependency, not an app dependency. In this
environment it lives in `~/tools/bitweather-icons-venv`:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py
```

The script is deterministic. With no arguments it writes all three built-in
packs and their contact sheets from the same shapes:

- `app/src/main/assets/iconpack/` — colour default (`bitweather default`)
- `app/src/main/assets/iconpack-mono/` — white mono (`bitweather mono`)
- `app/src/main/assets/iconpack-dark/` — outline-free dark mono (`bitweather dark mono`)
- each pack has `pack.json`, 26 weather PNGs
  (`weather/<CONDITION>_day.png` and `_night.png`) and 13 metric PNGs
  (`metric/<name>.png`)
- refreshed contact sheets:
  `docs/screenshots/icons_placeholder_preview.png`,
  `docs/screenshots/icons_placeholder_preview_mono.png` and
  `docs/screenshots/icons_placeholder_preview_dark.png` (16×16 and 8×8
  placeholders, nearest-neighbour upscale)

To regenerate a single variant or pack explicitly:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py \
    --out-dir app/src/main/assets/iconpack-mono --variant mono-white
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py \
    --out-dir app/src/main/assets/iconpack-dark --variant mono-dark --no-preview
```

To recreate the venv elsewhere:

```bash
python3 -m venv ~/tools/bitweather-icons-venv
~/tools/bitweather-icons-venv/bin/pip install --no-input pillow
```

## Replacing placeholders with real art

**No Kotlin changes are needed** as long as the pack stays format v1:

1. Create the icons at 16×16 (weather) or 8×8 (metric), transparent
   background, RGBA, hard 0/255 alpha (disable anti-aliasing).
2. Export with the exact required names into `weather/` and `metric/`.
3. Either replace the built-in pack in `app/src/main/assets/iconpack/` and run
   `scripts/validate_iconpack.py`, or distribute the folder as a user-installable
   icon pack and install it from **Settings → Icon pack → Choose folder…**.
4. Rebuild/check: source `scripts/env.sh` and run `bash scripts/check.sh`.
5. For distributed packs include `pack.json` with the real `name`, `author` and
   SPDX `license`; include `README`/`LICENSE` if needed.

## Replacement checklist

- [ ] `pack.json` has format `bitweather-iconpack`, version `1`, name, author
      and SPDX license
- [ ] all 13 conditions have 16×16 `_day.png` and `_night.png`
- [ ] all 13 metric names have 8×8 PNGs
- [ ] built-in colour, white mono and dark mono packs all pass the validator
- [ ] 8-bit RGBA, non-interlaced, hard alpha 0/255
- [ ] at most 32 distinct opaque colours per file
- [ ] each file under 4096 bytes
- [ ] no extra files except optional README/LICENSE
- [ ] `scripts/validate_iconpack.py` prints PASS
- [ ] snapshots/preview refreshed and visually reviewed
