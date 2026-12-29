# Make your own icon pack (no technical skills needed)

An icon pack changes the small pixel pictures that bitweather shows in its
standalone widget and exposes to third-party apps: the weather icons (sun,
rain, snow and so on) and the small symbols for feels-like, humidity, rain,
pressure, UV and wind direction. A pack is just a folder with PNG pictures and
a small `pack.json` text file. It never contains code.

## What you need

- A phone with bitweather 0.9.0 or newer installed.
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
  the 39 PNGs and optionally a readme and licence.
- **folder nesting is too deep (limit 8 levels)** — folders are nested too
  deeply. Keep `pack.json`, `weather/` and `metric/` at the top of the pack
  folder; at most 8 folder levels below the pack folder are allowed.
- **required file is missing** — a file is missing. Check the exact file names
  (capital letters matter: `CLEAR_day.png`, not `clear_day.png`).
- **image is 32x32, expected exactly 16x16** (or **8x8**) — the picture was
  made or exported at the wrong size. Resize/re-export it at exactly 16×16
  (weather) or 8×8 (metric) pixels.
- **has semi-transparent pixel(s)... alpha must be only 0 or 255** — the
  picture has soft/anti-aliased edges. Turn off anti-aliasing/shadows/glow and
  export again with hard transparent or opaque pixels.
- **uses N distinct opaque colours, more than the maximum of 32** — the picture
  has too many colours. Reduce it to 32 flat colours or fewer and export again.
- **file is ... bytes, which is not under 4 KB (4096 bytes)** — the PNG is too
  large. Simplify it, reduce colours and export without extra metadata.
- **file is larger than the limit of 65536 bytes (64 KB)** — `pack.json`, the
  readme or the licence is too large. Keep `pack.json` to the short five keys
  and shorten the readme/licence file.
- **pack.json is nested too deeply (more than 16 levels)** — remove nested
  arrays/objects from `pack.json`; it only needs the five flat keys.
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
  the five keys and has no extra commas or comments.
- **format is ... / version is ... / name or author is missing / license ...
  is not a single SPDX identifier / name has ... characters; the maximum is 60
  / contains a line break or control character** — fix `pack.json` using the
  example in the prompt: `"format": "bitweather-iconpack"`, `"version": 1`,
  non-empty name/author and one licence id without spaces, each at most 60
  characters on one line.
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
