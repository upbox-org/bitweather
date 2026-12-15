# Weather icons (placeholders)

> **PLACEHOLDER ART.** Every PNG currently in
> `app/src/main/res/drawable-nodpi/ic_weather_*.png` is a generated
> placeholder, not final art. They exist so the widget, snapshots and tests
> can be built and reviewed before real icons are drawn.

The icons are generated reproducibly by
[`scripts/gen_placeholder_icons.py`](../scripts/gen_placeholder_icons.py)
(Pillow, 16x16 RGBA pixel maps). See the contact sheet
[`screenshots/icons_placeholder_preview.png`](screenshots/icons_placeholder_preview.png).

## Files

All icons live in `app/src/main/res/drawable-nodpi/` so Android does not
density-scale them; the renderer draws them 1:1 into the low-resolution weather
bitmap and upscales the whole bitmap by an integer factor.

| File | Condition | Variant |
|---|---|---|
| `ic_weather_clear_day.png` | `CLEAR` | day |
| `ic_weather_clear_night.png` | `CLEAR` | night (current only) |
| `ic_weather_partly_cloudy_day.png` | `PARTLY_CLOUDY` | day |
| `ic_weather_partly_cloudy_night.png` | `PARTLY_CLOUDY` | night (current only) |
| `ic_weather_cloudy_day.png` | `CLOUDY` | day |
| `ic_weather_fog_day.png` | `FOG` | day |
| `ic_weather_drizzle_day.png` | `DRIZZLE` | day |
| `ic_weather_rain_day.png` | `RAIN` | day |
| `ic_weather_heavy_rain_day.png` | `HEAVY_RAIN` | day |
| `ic_weather_snow_day.png` | `SNOW` | day |
| `ic_weather_sleet_day.png` | `SLEET` | day |
| `ic_weather_hail_day.png` | `HAIL` | day |
| `ic_weather_thunder_day.png` | `THUNDER` | day |
| `ic_weather_wind_day.png` | `WIND` | day |
| `ic_weather_unknown_day.png` | `UNKNOWN` | day |

**Variant rule:** forecast icons always use the `_day` files, never night.
Only the current-condition icon may use a night file, and only for `CLEAR` and
`PARTLY_CLOUDY`. Every other condition falls back to its `_day` icon at night.

**Launcher provider:** the same 16x16 PNGs are served read-only through
`content://org.upbox.weatherwidget.data/v1/icon/<CONDITION>/<day|night>`
(contract v1; see [`PROVIDER.md`](PROVIDER.md)). `day` returns the `_day`
file; `night` follows the same rule as above (night only for `CLEAR` and
`PARTLY_CLOUDY`, day fallback otherwise), and daily/forecast use `day`.

## Format

- **Size:** 16 x 16 px exactly. No other size is supported by the current
  renderer (it draws the decoded bitmap 1:1 at 16x16 native pixels).
- **Format:** PNG, RGBA, 8-bit per channel, no interlacing.
- **Transparency:** required. The background (`alpha = 0`) must stay fully
  transparent; the widget itself has no background panel. Draw the icon
  silhouette and let the transparent pixels show the wallpaper through.
  Avoid semi-transparent halo/anti-aliasing pixels — this is pixel art; edges
  should be hard alpha 0 or 255.
- **Density:** files are in `drawable-nodpi`, so no `@2x`/`@3x` variants and
  no density buckets. The widget renderer handles integer upscaling.
- **Colours:** the placeholder palette is shared across the set (opaque RGB):
  - sun / lightning / stars: `#FFD166`, highlight `#FFF3B0`, edge `#F4A261`,
    lightning edge `#FFB703`
  - moon: `#E8EEF7`, shade `#B8C7E0`
  - cloud: `#F4F7FB`, shade `#C5D3E8`, dark/storm `#8FA8C0`
  - rain: `#4EA8DE`, light `#A7D8F5`, heavy `#2F7FBF`
  - snow: `#FFFFFF`, ice/hail/sleet: `#BDE0FE` / `#E0FBFC`
  - fog: `#C5D3E8`
  - unknown / placeholder cloud: `#8FA8C0` and `#C5D3E8`, question mark
    `#0B1520`
  Real art may use any palette, but keep strong silhouettes and enough contrast
  against both dark and light wallpapers (the widget has a 1 px dark text
  shadow, icons have none).

## Regenerating the placeholders

Pillow is a user-local tooling dependency, not an app dependency. In this
environment it lives in `~/tools/bitweather-icons-venv`:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py
```

To recreate that venv elsewhere:

```bash
python3 -m venv ~/tools/bitweather-icons-venv
~/tools/bitweather-icons-venv/bin/pip install --no-input pillow
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py
```

The script is deterministic: running it twice produces byte-identical PNGs
(pixel maps are sorted by file name; the PNG `Comment` chunk marks every file
as a placeholder). It writes the 15 PNGs into `drawable-nodpi/` and refreshes
`docs/screenshots/icons_placeholder_preview.png`. Use `--no-preview` or
`--out-dir` for other targets.

## Replacing them with Aseprite exports

**No Kotlin or layout code changes are needed** as long as the file names,
location, size and transparency stay the same:

1. In Aseprite, create/edit a 16 x 16 sprite (transparent background, RGBA).
   For pixel-perfect edges disable anti-aliasing and keep alpha binary.
2. Export as PNG with the exact existing name, e.g.
   `ic_weather_rain_day.png` (Aseprite: **File → Export → Export As…**,
   PNG, scale 100%, no background layer filled in unless it is the icon
   itself).
3. Overwrite the matching file in `app/src/main/res/drawable-nodpi/`.
   Keep `_day` for the forecast/day current icon and `_night` only for
   `clear`/`partly_cloudy`.
4. Rebuild: `source scripts/env.sh && bash scripts/check.sh`. Update the
   committed snapshots under `docs/screenshots/` by rerunning the Robolectric
   snapshot test (`./gradlew testDebugUnitTest --tests '*WeatherWidgetSnapshotTest*'`).
5. Commit the PNGs and refreshed snapshots. Do not edit `scripts/gen_placeholder_icons.py`
   back into the tree unless you intend to regenerate placeholders; if the
   real art must be reproducible too, add its `.aseprite` sources under
   `art/` separately.

The Kotlin resource map is explicit (`WeatherIcons.kt`): it references the 15
drawable names above as compiled resource IDs, so a renamed or missing file
fails the build instead of silently falling back.

## Replacement checklist

- [ ] 16 x 16 px, RGBA, binary alpha (transparent background)
- [ ] file name unchanged and in `drawable-nodpi/`
- [ ] day icons for all 13 conditions; night icons only for CLEAR and
      PARTLY_CLOUDY
- [ ] no anti-aliased halo pixels
- [ ] snapshots refreshed and visually reviewed
