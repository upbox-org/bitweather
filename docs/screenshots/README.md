# Screenshots

This directory contains the placeholder icon contact sheet and settings
screenshots, the emulator screenshots of the standalone bitweather widget, and
the icon-pack and font settings screenshots.

## Widget settings screenshots (0.8.0)

These emulator screenshots were captured on the `upbox-nogms` AVD (Android 16 /
API 36, 1080×2400, 420 dpi) with the Wobblechair debug launcher and bitweather
0.8.0 installed over the existing data. The launcher stayed German while the
widget and ConfigActivity were English; the widget used the real cached Breezy
Weather snapshot for Berlin (`updatedAt` 2026-12-20 22:26:10 +01:00, current
4°, cloudy; the fresh detail row shows `1°`, `96%`, `SW 11`, `12%`, `1000` hPa;
forecast Today 7°/4° cloudy, Mon 6°/1° fog, Tue 3°/2° fog, Wed 4°/4° fog,
Thu 8°/6° rain). Every widget screenshot below is a **1003×754 px** 5x3 widget
crop taken exactly from the full-screen `adb exec-out screencap -p` capture
(no scaling or retouching; full captures remain in ignored `out/`). Each is
the widget's default Press Start 2P Standard layout except for the single
named setting. Icon pixels are image assets, not text. The settings crop
`widget-080-clock-target-settings.png` is an exact **1080×530 px** crop of the
emulator settings screen. `uiautomator dump` was also read after each capture;
the widget root description matches the visible texts listed below.

### `widget-080-forecast-row-off.png`

- **Setting / size / language:** Forecast row **off** (clock, date/place and
  detail rows on; all other defaults), 5x3 cells, 1003×754 px, English widget
  text.
- **Visible text:** `10:32 PM`; `Sun, Dec 20`; `Berlin 4°`; detail row `1°`,
  `96%`, `SW 11`, `12%`, `1000`. No forecast labels or temperatures are drawn.
- **Clipped/overlapping/stretched text or icons:** none; the freed forecast
  height is shared between the remaining three rows by whole font-cell steps,
  text and icons keep their integer scales, and all text fits its row.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-forecast-3-days.png`

- **Setting / size / language:** Forecast days **3**, 5x3 cells, 1003×754 px,
  English widget text.
- **Visible text:** `10:31 PM`; `Sun, Dec 20`; `Berlin 4°`; detail row `1°`,
  `96%`, `SW 11`, `12%`, `1000`; forecast columns `Today 7°/4°`,
  `Mon 6°/1°`, `Tue 3°/2°` only. The three columns fill the row evenly; no
  Wednesday/Thursday column or `4°`/`8°`/`6°` forecast values are drawn.
- **Clipped/overlapping/stretched text or icons:** none; all labels,
  temperatures and icons sit inside their columns and the row.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-clock-12h.png`

- **Setting / size / language:** Time format **12-hour**, 5x3 cells,
  1003×754 px, English widget text.
- **Visible text:** `10:31 PM` (12-hour clock with PM marker); `Sun, Dec 20`;
  `Berlin 4°`; detail row `1°`, `96%`, `SW 11`, `12%`, `1000`; forecast
  `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`, `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping/stretched text or icons:** none.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-pressure-mmhg.png`

- **Setting / size / language:** Pressure unit **mmHg**, 5x3 cells,
  1003×754 px, English widget text.
- **Visible text:** `10:31 PM`; `Sun, Dec 20`; `Berlin 4°`; detail row `1°`,
  `96%`, `SW 11`, `12%`, `750` (the 1000 hPa cached pressure converted to
  mmHg); forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`, `Wed 4°/4°`,
  `Thu 8°/6°`.
- **Clipped/overlapping/stretched text or icons:** none; `750` fits the fifth
  detail slot.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-clock-tap-target.png` and `widget-080-clock-target-settings.png`

- **Setting / size / language:** Clock tap target set to the installed
  **Settings** app (`com.android.settings/com.android.settings.Settings`)
  through the settings screen's installed-app list; date target remains
  `System default`. Widget screenshot is 5x3 cells, 1003×754 px, English; the
  settings screenshot is English, 1080×530 px.
- **Visible text (widget):** `10:37 PM`; `Sun, Dec 20`; `Berlin 4°`; detail
  row `1°`, `96%`, `SW 11`, `12%`, `1000`; forecast `Today 7°/4°`,
  `Mon 6°/1°`, `Tue 3°/2°`, `Wed 4°/4°`, `Thu 8°/6°`.
- **Visible text (settings crop):** `Tap targets`; `Clock tap target`;
  `Settings`; `Date tap target`; `System default`; `RESET DISPLAY SETTINGS`.
- **Clipped/overlapping/stretched text or icons:** none in either crop; the
  selected app label and reset button fit their controls.
- **Mixed-language text:** none in the widget crop; the settings crop is
  entirely English.
- **Clock tap result on the emulator:** tapping the widget clock zone at
  `(300,550)` launched the chosen app. `adb shell dumpsys activity activities`
  recorded `topResumedActivity=ActivityRecord{... com.android.settings/.Settings}`,
  `launchedFromPackage=org.upbox.weatherwidget`, and the launcher intent
  `act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER]
  cmp=com.android.settings/.Settings`; the relevant excerpt is committed as
  `widget-080-clock-tap-target.dumpsys.txt`.

## Font and widget-style screenshots (0.7.0)

These emulator screenshots were captured on the `upbox-nogms` AVD (Android 16 /
API 36, 1080×2400, 420 dpi) with the Wobblechair debug launcher on its 5×6 grid
and the real cached Breezy Weather snapshot for Berlin (updated
`2026-12-20T20:47:48+01:00`, current 5°, cloudy). The widget's app-specific
locale was `en-US` while the launcher stayed German, so the widget text is
English; each committed image below is the exact widget region cropped from the
full-screen `adb exec-out screencap -p` capture (no scaling or retouching; full
captures remain in ignored `out/`). Every widget's root and tap-zone
descriptions were also read back with `uiautomator dump` and match the visible
texts. All screenshots below use Standard text size and the detail row on.

### Font screenshots (English, 4x2 and 5x2)

Every one of the six font images shows the same complete text list:
clock `9:42 PM`, date `Sun, Dec 20`, place/temperature `Berlin 5°`; detail row
`3°`, `96%`, `S 3`, `12%`, `999`; forecast columns `Today 7°/4°`,
`Mon 6°/1°`, `Tue 3°/2°`, `Wed 4°/4°`, `Thu 8°/6°`. Icon pixels are image
assets, not text. None has clipped, truncated or overlapping text, none has
mixed-language text, and all text is legible in its font.

#### `widget-press-start-2p-4x2-en.png`

- **Font / size / language:** Press Start 2P (nativePx 8, default), 4x2 cells,
  **796×492 px**, English.
- **Visible text:** `9:42 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none.
- **Mixed-language text:** none.

#### `widget-press-start-2p-5x2-en.png`

- **Font / size / language:** Press Start 2P (nativePx 8, default), 5x2 cells,
  **1003×492 px**, English.
- **Visible text:** `9:42 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none.
- **Mixed-language text:** none.

#### `widget-micro5-4x2-en.png`

- **Font / size / language:** Micro 5 (nativePx 11, proportional), 4x2 cells,
  **796×492 px**, English.
- **Visible text:** `9:42 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none.
- **Mixed-language text:** none.

#### `widget-micro5-5x2-en.png`

- **Font / size / language:** Micro 5 (nativePx 11, proportional), 5x2 cells,
  **1003×492 px**, English.
- **Visible text:** `9:42 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none.
- **Mixed-language text:** none.

#### `widget-jersey15-4x2-en.png`

- **Font / size / language:** Jersey 15 (nativePx 27, proportional), 4x2 cells,
  **796×492 px**, English.
- **Visible text:** `9:42 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none.
- **Mixed-language text:** none.

#### `widget-jersey15-5x2-en.png`

- **Font / size / language:** Jersey 15 (nativePx 27, proportional), 5x2 cells,
  **1003×492 px**, English.
- **Visible text:** `9:42 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none.
- **Mixed-language text:** none.

### Text colour and outline screenshots

Both use Press Start 2P (nativePx 8), Standard text size, detail row on, and a
5x3 widget (1003×754 px) captured over a solid full-screen emulator wallpaper
(the wallpaper pixels are visible through the widget's transparent background).
The launcher itself stayed German; the widget was rendered with its app-specific
`en-US` locale, and each committed crop contains only the English widget text.

#### `widget-black-outline-light.png`

- **Setting / size:** black text (`#000000`) with **Outline** on, original icon
  colours, over the light wallpaper `#EEF2F6`, 5x3 cells, **1003×754 px**.
- **Contrast:** automatically chosen white `#FFFFFF` one-cell outline around the
  black text.
- **Visible text:** `9:45 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none; outline does not clip at row or bitmap
  edges.
- **Readability / mixed language:** all text is clearly readable black-on-light
  with the white outline; no mixed-language text.

#### `widget-white-shadow-dark.png`

- **Setting / size:** white text (`#FFFFFF`) with **Shadow** on, original icon
  colours, over the dark wallpaper `#0B1520`, 5x3 cells, **1003×754 px**.
- **Contrast:** automatically chosen black `#000000` one-cell drop shadow.
- **Visible text:** `9:46 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none; shadow does not clip at row or bitmap
  edges.
- **Readability / mixed language:** all text is clearly readable white-on-dark
  with the black shadow; no mixed-language text.

## Standalone widget screenshots (0.6.1)

The six `widget-<size>-<language>.png` files are emulator screenshots of the
standalone home-screen widget at 4x2, 5x2 and 5x3 cells in English and German
system language. They were captured on the `upbox-nogms` AVD (Android 16 /
API 36, 1080x2400, 420 dpi) with the launcher on a 5x6 grid. The widget was
placed on the home screen with real cached Breezy Weather data for Berlin
(`source=BREEZY`, snapshot `updatedAt=2026-12-20T20:47:48+01:00`), **Standard**
text size and the **detail row on**. Each committed image is the exact widget
region cropped from the full-screen `adb exec-out screencap -p` home-screen
capture (no scaling or retouching); the full-screen captures remain in the
ignored `out/` directory. The widget root and every tap zone were also checked
through `uiautomator dump` for the localized accessibility descriptions.

For every image below, all icon pixels are image assets (no text), and the
visible text list is complete. No image has clipped, truncated or overlapping
text, and no image has mixed-language text.

### `widget-4x2-en.png`

- **Size:** 4x2 cells, 796×492 px.
- **Language:** English (system locale `en-US`).
- **Visible text:** `9:02 PM` (clock), `Sun, Dec 20` (date), `Berlin 5°`
  (place/temperature); detail row `3°`, `96%`, `S 3`, `12%`, `999`; forecast
  columns `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`, `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none; all text fits inside its row and cell.
- **Mixed-language text:** none (all localized text is English; `Berlin` is
  the place name).

### `widget-4x2-de.png`

- **Size:** 4x2 cells, 796×492 px.
- **Language:** German (system locale `de-DE`).
- **Visible text:** `21:10` (clock), `So., 20. Dez.` (date), `Berlin 5°`
  (place/temperature); detail row `3°`, `96%`, `S 3`, `12%`, `999`; forecast
  columns `Heute 7°/4°`, `Mo. 6°/1°`, `Di. 3°/2°`, `Mi. 4°/4°`, `Do. 8°/6°`.
- **Clipped/overlapping text:** none; all text fits inside its row and cell.
- **Mixed-language text:** none (all localized text is German; `Berlin` is the
  place name).

### `widget-5x2-en.png`

- **Size:** 5x2 cells, 1003×492 px.
- **Language:** English (system locale `en-US`).
- **Visible text:** `9:01 PM` (clock), `Sun, Dec 20` (date), `Berlin 5°`
  (place/temperature); detail row `3°`, `96%`, `S 3`, `12%`, `999`; forecast
  columns `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`, `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none; all text fits inside its row and cell.
- **Mixed-language text:** none (all localized text is English; `Berlin` is
  the place name).

### `widget-5x2-de.png`

- **Size:** 5x2 cells, 1003×492 px.
- **Language:** German (system locale `de-DE`).
- **Visible text:** `21:11` (clock), `So., 20. Dez.` (date), `Berlin 5°`
  (place/temperature); detail row `3°`, `96%`, `S 3`, `12%`, `999`; forecast
  columns `Heute 7°/4°`, `Mo. 6°/1°`, `Di. 3°/2°`, `Mi. 4°/4°`, `Do. 8°/6°`.
- **Clipped/overlapping text:** none; all text fits inside its row and cell.
- **Mixed-language text:** none (all localized text is German; `Berlin` is the
  place name).

### `widget-5x3-en.png`

- **Size:** 5x3 cells, 1003×754 px.
- **Language:** English (system locale `en-US`).
- **Visible text:** `9:03 PM` (clock), `Sun, Dec 20` (date), `Berlin 5°`
  (place/temperature); detail row `3°`, `96%`, `S 3`, `12%`, `999`; forecast
  columns `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`, `Wed 4°/4°`, `Thu 8°/6°`.
- **Clipped/overlapping text:** none; all text fits inside its row and cell.
- **Mixed-language text:** none (all localized text is English; `Berlin` is
  the place name).

### `widget-5x3-de.png`

- **Size:** 5x3 cells, 1003×754 px.
- **Language:** German (system locale `de-DE`).
- **Visible text:** `21:11` (clock), `So., 20. Dez.` (date), `Berlin 5°`
  (place/temperature); detail row `3°`, `96%`, `S 3`, `12%`, `999`; forecast
  columns `Heute 7°/4°`, `Mo. 6°/1°`, `Di. 3°/2°`, `Mi. 4°/4°`, `Do. 8°/6°`.
- **Clipped/overlapping text:** none; all text fits inside its row and cell.
- **Mixed-language text:** none (all localized text is German; `Berlin` is the
  place name).

## Placeholder icons

`icons_placeholder_preview.png`, `icons_placeholder_preview_mono.png` and
`icons_placeholder_preview_dark.png` are the contact sheets generated by
`scripts/gen_placeholder_icons.py` (nearest-neighbour upscale): every 16×16
weather placeholder (`<CONDITION>_day` / `_night`) and every 8×8 metric
placeholder with its label, for the built-in colour, white mono and
outline-free dark mono packs. See [`../ICONS.md`](../ICONS.md). The
`iconpack-settings.png` screenshot shows the settings screen after installing
the example icon pack on the emulator.

`font-list.png` is the emulator screenshot of the settings screen **Font**
entry: it lists only the checked font (Press Start 2P) from the fixed list in
`app/src/main/assets/fonts.json`. See [`../FONT.md`](../FONT.md).

## Regenerate

From the repository root:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py
```
