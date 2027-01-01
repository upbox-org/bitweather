# Make your own icon pack (no technical skills needed)

An icon pack changes the small pixel pictures that bitweather shows in its
standalone widget and exposes to third-party apps: the weather icons (sun,
rain, snow and so on) and the small symbols for feels-like, humidity, rain,
pressure, UV and wind direction. A pack is just a folder with PNG pictures and
a small `pack.json` text file. It never contains code.

## What you need

- A phone with bitweather 0.10.0 or newer installed for larger weather icons,
  or 0.9.0 or newer for a version 1 pack.
- A folder on your phone (or a way to move files to your phone).
- An AI chat that can write files or make a zip, or a pixel-art editor if you
  prefer drawing yourself.
- The format rules: give the AI [`ICONPACK_FORMAT.md`](ICONPACK_FORMAT.md), or
  copy the short prompt below.

## Copy-and-paste prompt for any AI chat

Copy everything in this box into the AI chat. Replace the name and style with
what you want.

```text
Make a complete bitweather icon pack folder as a zip file.

Pack name: "My Pixel Weather"
Author: "My name"
Licence: CC-BY-4.0

Follow the bitweather icon pack format v1 exactly:
- One folder containing pack.json directly inside it (not another subfolder).
- pack.json is UTF-8 JSON (at most 64 KB) with exactly these required keys:
  "format": "bitweather-iconpack", "version": 1 (integer),
  "name": "...", "author": "...", "license": "CC-BY-4.0".
  name, author and license must each be one line of at most 60 characters
  (no line breaks, tabs or other control characters).
- weather/ contains exactly these 26 files (13 names, each _day.png and _night.png):
  CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, HEAVY_RAIN, SNOW, SLEET, HAIL,
  THUNDER, WIND, UNKNOWN.
  Every weather PNG must be exactly 16x16 pixels.
- metric/ contains exactly these 13 files, each exactly 8x8 pixels:
  feels.png, humidity.png, precip.png, pressure.png, uv.png,
  wind_n.png, wind_ne.png, wind_e.png, wind_se.png, wind_s.png,
  wind_sw.png, wind_w.png, wind_nw.png.
- Wind arrows: the file name is where the wind comes from; the arrow points where it blows: N down, NE down left, E left, SE up left, S up, SW up right, W right, NW down right.
- Every PNG must be an 8-bit RGBA PNG, non-interlaced.
- Transparent background (alpha 0) and hard edges only: alpha must be only 0 or 255,
  no anti-aliasing, no soft shadows, no glow, no semi-transparent pixels.
- At most 32 distinct opaque colours per PNG. Use flat colours, no gradients.
- Each PNG must be under 4096 bytes.
- No extra files or folders at all (no scripts, source images, backups);
  at most 1000 files in the whole pack.
- If you can run scripts, run: python3 scripts/validate_iconpack.py <folder>
  and fix every FAIL until it prints PASS. Do not say it is done on FAIL.
  Do not change the validator or lower any rule; fix the PNGs and JSON instead.

Style: flat, high-contrast pixel art that is easy to read at small size:
bright yellow sun, light grey clouds, blue rain, white snow, pink lightning.
Give me the finished folder or zip with all 39 PNG files and pack.json.
```

If the AI cannot make a zip, ask it to create every file one by one with the
exact names above. Do not accept a single combined image or a contact sheet:
bitweather needs separate PNG files in `weather/` and `metric/`.

## Larger weather icons (optional, version 2, from 0.10.0)

A version 1 pack works as it is and is drawn unchanged. If you want more
detail in bigger widgets, you can add larger weather drawings as version 2.
Keep the 39 files of version 1 exactly as they are (`weather/` at 16x16 and
`metric/` at 8x8) and add a folder `weather-large/` with the same 26 weather
names (`CLEAR_day.png`, `CLEAR_night.png`, and so on for all 13 conditions).
Every file in `weather-large/` must be the same square size from 20 to 32
pixels, for example 23x23. In `pack.json` write `"version": 2` and
`"largeWeatherSize": 23` (an integer, not text). Either all 26 larger files
are there or the pack is refused. They follow the same rules as all PNGs:
8-bit RGBA, hard alpha 0 or 255, at most 32 opaque colours, under 4096 bytes.
`metric/` stays 8x8 in version 2.

The widget still plans its layout for 16x16 icons and only uses a larger
drawing where it fits: 23x23 gives 46 px in a 48 px box, 69 px in a 64 or
80 px box and 92 px in a 96 px box, otherwise the 16x16 file stays. Draw the
larger icons for the outline the widget adds: at 16x16 it is 3 px wide, at
32x32 2 px, at 46x46 3 px, at 69x69 3 px and at 92x92 6 px. Keep few, large,
solid shapes with round outer edges and leave gaps of 4 to 5 cells, so the
outline does not close the details. A missing larger file is refused when the
pack is installed, so all 26 larger files must be present. Larger weather icons
(version 2) need bitweather 0.10.0 or newer; a version 1 pack also works in
0.9.0.

A small example `pack.json` for version 2:

```json
{
  "format": "bitweather-iconpack",
  "version": 2,
  "name": "My Pixel Weather",
  "author": "My name",
  "license": "CC-BY-4.0",
  "largeWeatherSize": 23
}
```

## How to get the files onto your phone

1. Save the zip or folder from the AI chat to your computer.
2. Unzip it so you have one folder that contains `pack.json`, `weather/` and
   `metric/` directly inside it.
3. Copy that folder to your phone. For example:
   - connect the phone with a USB cable and choose file transfer, then copy the
     folder into the phone's **Download** folder; or
   - upload the zip to cloud storage and download/unzip it on the phone.
4. Make sure the folder is not nested inside another folder by accident. When
   you open the folder on the phone you should see `pack.json`, not just
   another folder called `weather`.

If you have a computer with Python and the bitweather repository, you can
check the folder before copying it:

```bash
python3 scripts/validate_iconpack.py <folder>
```

It must print `PASS`.

## Install through Settings > Icon pack

1. Open the bitweather app.
2. Tap **Settings**.
3. Scroll to **Icon pack**.
4. Tap **Choose folder…**.
5. In the phone's folder picker, open the pack folder (the one that directly
   contains `pack.json`) and confirm the folder.
6. bitweather checks every file. On success a message names the installed pack,
   and the pack shows its name, author and licence in the **Icon pack** list.
7. To switch back, choose any built-in pack, for example **Colour**, in the
   **Icon pack** list; your installed pack stays in the list so you can select
   it again.

The old pack stays active if anything is wrong. Nothing is installed until
every check passes.

## What the error messages mean

The app lists each problem with the file name, what is wrong and how to fix
it. Common messages:

- **This folder has no pack.json. Choose the folder that contains pack.json
  directly.** — you picked a folder that contains another folder instead of
  `pack.json`. Open the pack folder itself and choose it; the app does not
  search subfolders.
- **folder contains N files; an icon pack may have at most 1000 files** — the
  folder has too many files. Remove extra files; a pack only needs `pack.json`,
  the 39 PNGs (65 with `weather-large/` in version 2) and optionally a readme
  and licence.
- **folder nesting is too deep (limit 8 levels)** — folders are nested too
  deeply. Keep `pack.json`, `weather/` and `metric/` at the top of the pack
  folder; at most 8 folder levels below the pack folder are allowed.
- **required file is missing** — a file is missing. Check the exact file names
  (capital letters matter: `CLEAR_day.png`, not `clear_day.png`).
- **largeWeatherSize is missing or not an integer / largeWeatherSize is N
  (expected an integer from 20 to 32)** — version 2 needs the integer edge
  length of the larger PNGs from 20 to 32 in `pack.json`. Use version 1 if
  you have no `weather-large/` files.
- **required file is missing** in `weather-large/` — all 26 larger files are
  needed, or none. Add the named file at exactly `largeWeatherSize` pixels.
- **image is 32x32, expected exactly 16x16** (or **8x8**, or `largeWeatherSize` x `largeWeatherSize` for `weather-large/`) - the picture was
  made or exported at the wrong size. Resize/re-export it at exactly the
  required size.
- **has semi-transparent pixel(s)... alpha must be only 0 or 255** — the
  picture has soft/anti-aliased edges. Turn off anti-aliasing/shadows/glow and
  export again with hard transparent or opaque pixels.
- **uses N distinct opaque colours, more than the maximum of 32** — the picture
  has too many colours. Reduce it to 32 flat colours or fewer and export again.
- **file is ... bytes, which is not under 4 KB (4096 bytes)** — the PNG is too
  large. Simplify it, reduce colours and export without extra metadata.
- **file is larger than the limit of 65536 bytes (64 KB)** — `pack.json`, the
  readme or the licence is too large. Keep `pack.json` to the short keys and
  shorten the readme/licence file.
- **pack.json is nested too deeply (more than 16 levels)** — remove nested
  arrays/objects from `pack.json`; it only needs the short flat keys, plus
  `largeWeatherSize` in version 2.
- **PNG header has bit depth ... colour type ... requires 8-bit RGBA** — the
  PNG is not a normal RGBA image (for example it is indexed/palette or RGB
  without transparency). Export as 8-bit RGBA PNG, not interlaced.
- **file is not a valid PNG** — the file is corrupt or not really a PNG. Export
  it again as PNG.
- **PNG is missing IHDR, IDAT or IEND chunks / PNG chunk data is truncated** —
  the PNG file is incomplete (for example its end was cut off). Save the
  picture again in the drawing program and export it as PNG.
- **PNG chunk ... has a damaged CRC checksum** — the PNG bytes are damaged
  (for example edited by hand or an incomplete copy). Export the picture again
  from your editor.
- **image is completely transparent; it has no visible pixels** — the icon is
  empty. Draw at least one opaque pixel in the picture.
- **unexpected file in icon pack** — the folder contains something extra
  (a script, source file, extra PNG or another folder). Remove it; only
  `pack.json`, the required PNGs and optional readme/licence are allowed.
  Files like `.DS_Store`, `Thumbs.db`, `desktop.ini` and the `__MACOSX` folder
  are ignored automatically.
- **pack.json is not valid JSON** — fix the usual causes: a comma after the
  last entry, a missing quotation mark, or a comment. The Python validator
  prints the line and column. A valid `pack.json` uses double quotes around
  its keys and has no extra commas or comments.
- **format is ... / version is ... / name or author is missing / license ...
  is not a single SPDX identifier / name has ... characters; the maximum is 60
  / contains a line break or control character** — fix `pack.json` using the
  example in the prompt: `"format": "bitweather-iconpack"`, `"version": 1`,
  non-empty name/author and one licence id without spaces, each at most 60
  characters on one line; version 2 also needs integer `largeWeatherSize`
  from 20 to 32.
- The app shows at most 10 problems and then "and N more"; the Python validator
  prints every problem. Long file names and values are shortened with `…` at
  80 characters.
- **Could not save the icon pack to app storage... The previous pack was
  kept** — the phone could not store a copy (usually not enough free space).
  Free some space and try again.
- **Could not read the selected folder** — the folder picker did not give
  access. Tap **Choose folder…** and pick the folder again. The app then adds
  a short reason in English.

## Sharing your pack

You can share your finished folder as a zip file on GitHub, GitLab, a forum,
a chat group or with friends. Please choose a licence for your pack and write
it in `pack.json` (`"license"` is one SPDX id, for example `CC-BY-4.0`,
`CC0-1.0`, `MIT` or `GPL-3.0-or-later`). Add a licence file in the pack folder
if you like. By sharing you confirm that you made the art or have permission
to share it under that licence.
