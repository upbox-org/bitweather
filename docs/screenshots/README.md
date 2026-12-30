# Screenshots

This directory contains icon contact sheets (approved colour art and
placeholder packs), settings screenshots and historical 0.8.2 emulator
screenshots of the standalone bitweather widget. The emulator widget pictures
here still show the default colour pack's old placeholder art; the current
0.9.0 emulator references with the approved colour art and thermometer are in
`screenshots/maestro/`. Widget images
refreshed for 0.8.2 use the default **Outline** style and were re-captured on
the `upbox-nogms` AVD (Android 16 / API 36, 1080×2400, 420 dpi) with the
bitweather 0.8.2 debug APK and the deterministic debug fixture: Berlin 8°C,
partly cloudy, feels like 6°C, humidity 72%, wind SW 18 km/h, precipitation
40% (the cached 8–10 PM window has passed, so render-time evaluation hides the
times while keeping the probability), pressure 1013 hPa (760 mmHg in the
mmHg capture), Tuesday 22 December 2026. Each default-style widget image is an
exact crop of the full-screen `adb exec-out screencap -p` capture (no scaling
or retouching; full captures remain in ignored `out/`), and its text matches
the widget's `uiautomator dump` accessibility description. Every statement
below covers both visible text and icons. The explicit-style captures
(`widget-black-outline-light.png`, `widget-white-shadow-dark.png`) remain
0.8.1/earlier evidence and are kept for their intended black-Outline and
white-Shadow scenarios.

## Refreshed default-style widget screenshots (0.8.2)

### `widget-080-forecast-row-off.png`

- **Setting / size / language:** Forecast row **off** (clock, date/place and detail rows on; default Outline), 1003×754 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:22 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); no forecast icons (forecast row hidden). All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-forecast-3-days.png`

- **Setting / size / language:** Forecast days **3** (default Outline), 1003×754 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:23 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 3 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-clock-12h.png`

- **Setting / size / language:** Time format **12-hour** (default Outline), 1003×754 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:23 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-pressure-mmhg.png`

- **Setting / size / language:** Pressure unit **mmHg** (cached 1013 hPa converted to 760 mmHg, default Outline), 1003×754 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:24 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 760. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-080-clock-tap-target.png`

- **Setting / size / language:** Clock tap target set to **Settings** (`com.android.settings/com.android.settings.Settings`, default Outline), 1003×754 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:24 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name). The companion settings crop `widget-080-clock-target-settings.png` remains the English 1080×530 settings crop showing `Tap targets`, `Clock tap target`, `Settings`, `Date tap target`, `System default` and `RESET DISPLAY SETTINGS`; the committed `widget-080-clock-tap-target.dumpsys.txt` records the earlier tap opening `com.android.settings/.Settings`.

### `widget-5x3-en.png`

- **Setting / size / language:** Default settings (5x3), 1003×754 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:24 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-5x3-de.png`

- **Setting / size / language:** Default settings (5x3), 1003×754 px, German.
- **Visible text (uiautomator description):** Wetter-Widget. Uhrzeit 23:25. Datum Di., 22. Dez.. Berlin, 8 Grad, teils bewölkt. Wetterdetails: Gefühlt 6°, Luftfeuchtigkeit 72%, Wind SW 18, Niederschlag 40%, Luftdruck 1013. Vorhersage Heute: Höchstwert 9 Grad, Tiefstwert 2 Grad, teils bewölkt. Vorhersage Mittwoch: Höchstwert 7 Grad, Tiefstwert 1 Grad, Regen. Vorhersage Donnerstag: Höchstwert 4 Grad, Tiefstwert -2 Grad, Schnee. Vorhersage Freitag: Höchstwert 6 Grad, Tiefstwert 0 Grad, Nebel. Vorhersage Samstag: Höchstwert 8 Grad, Tiefstwert 3 Grad, bewölkt.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-5x2-en.png`

- **Setting / size / language:** Default settings (5x2), 1003×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:25 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-5x2-de.png`

- **Setting / size / language:** Default settings (5x2), 1003×492 px, German.
- **Visible text (uiautomator description):** Wetter-Widget. Uhrzeit 23:26. Datum Di., 22. Dez.. Berlin, 8 Grad, teils bewölkt. Wetterdetails: Gefühlt 6°, Luftfeuchtigkeit 72%, Wind SW 18, Niederschlag 40%, Luftdruck 1013. Vorhersage Heute: Höchstwert 9 Grad, Tiefstwert 2 Grad, teils bewölkt. Vorhersage Mittwoch: Höchstwert 7 Grad, Tiefstwert 1 Grad, Regen. Vorhersage Donnerstag: Höchstwert 4 Grad, Tiefstwert -2 Grad, Schnee. Vorhersage Freitag: Höchstwert 6 Grad, Tiefstwert 0 Grad, Nebel. Vorhersage Samstag: Höchstwert 8 Grad, Tiefstwert 3 Grad, bewölkt.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-4x2-en.png`

- **Setting / size / language:** Default settings (4x2), 796×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:28 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 4 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-4x2-de.png`

- **Setting / size / language:** Default settings (4x2), 796×492 px, German.
- **Visible text (uiautomator description):** Wetter-Widget. Uhrzeit 23:28. Datum Di., 22. Dez.. Berlin, 8 Grad, teils bewölkt. Wetterdetails: Gefühlt 6°, Luftfeuchtigkeit 72%, Wind SW 18, Niederschlag 40%. Vorhersage Heute: Höchstwert 9 Grad, Tiefstwert 2 Grad, teils bewölkt. Vorhersage Mittwoch: Höchstwert 7 Grad, Tiefstwert 1 Grad, Regen. Vorhersage Donnerstag: Höchstwert 4 Grad, Tiefstwert -2 Grad, Schnee. Vorhersage Freitag: Höchstwert 6 Grad, Tiefstwert 0 Grad, Nebel. Vorhersage Samstag: Höchstwert 8 Grad, Tiefstwert 3 Grad, bewölkt.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 4 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-press-start-2p-4x2-en.png`

- **Setting / size / language:** Font **Press Start 2P** (Standard, 4x2), 796×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:28 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 4 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-press-start-2p-5x2-en.png`

- **Setting / size / language:** Font **Press Start 2P** (Standard, 5x2), 1003×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:26 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-micro5-4x2-en.png`

- **Setting / size / language:** Font **Micro 5** (Standard, 4x2), 796×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:29 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-micro5-5x2-en.png`

- **Setting / size / language:** Font **Micro 5** (Standard, 5x2), 1003×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:27 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-jersey15-4x2-en.png`

- **Setting / size / language:** Font **Jersey 15** (Standard, 4x2), 796×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:29 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

### `widget-jersey15-5x2-en.png`

- **Setting / size / language:** Font **Jersey 15** (Standard, 5x2), 1003×492 px, English.
- **Visible text (uiautomator description):** Weather widget. Time 11:27 PM. Date Tue, Dec 22. Berlin, 8 degrees, partly cloudy. Weather details: Feels like 6°, Humidity 72%, Wind SW 18, Precipitation 40%, Pressure 1013. Forecast Today: high 9 degrees, low 2 degrees, partly cloudy. Forecast Wednesday: high 7 degrees, low 1 degrees, rain. Forecast Thursday: high 4 degrees, low -2 degrees, snow. Forecast Friday: high 6 degrees, low 0 degrees, fog. Forecast Saturday: high 8 degrees, low 3 degrees, cloudy.
- **Icons:** current weather icon (`PARTLY_CLOUDY_day`); 5 detail-row metric icons: feels-like thermometer (`feels`), humidity drop (`humidity`), wind arrow (`wind_sw`), precipitation (`precip`), pressure gauge (`pressure`); 5 forecast icons: `PARTLY_CLOUDY_day`, `RAIN_day`, `SNOW_day`, `FOG_day`, `CLOUDY_day`. All icons are from the default colour pack and carry the automatic black one-cell hard Outline ring (default Outline style); none is clipped, stretched or overlapping text.
- **Clipped/overlapping/stretched text or icons:** none; all text and icons stay inside their rows and the bitmap.
- **Mixed-language text:** none (`Berlin` is the place name).

## Findings / explicit style screenshots (0.8.1)

### `widget-black-outline-light.png`

- **Setting / size / language:** black text `#000000` with **Outline** on,
  original default icon colours, over the light wallpaper `#EEF2F6`, 5x3 cells,
  **1003×754 px**, English (0.8.1 capture).
- **Contrast:** automatic white `#FFFFFF` one-cell outline around black text;
  icons automatically choose black `#000000` one-cell outlines from their own
  pale colours.
- **Visible text:** `6:18 PM`; `Mon, Dec 21`; `Berlin 5°`; detail `3°`, `96%`,
  `S 7`, `6%`, `1007`; forecast `Today 6°/3°`, `Tue 4°/3°`, `Wed 4°/4°`,
  `Thu 9°/8°`, `Fri 10°/10°`.
- **Icons:** current pale cloud, five detail metric icons and five forecast
  weather icons from the default pack, all with their automatic black one-cell
  hard Outline ring; no icon is clipped or overlaps text.
- **Readability / mixed language:** black text and icons are readable on the
  light background with their outlines; no mixed-language text (`Berlin` is the
  place name).

### `widget-white-shadow-dark.png`

- **Setting / size / language:** white text `#FFFFFF` with **Shadow** on,
  original default icon colours, over the dark wallpaper `#0B1520`, 5x3 cells,
  **1003×754 px**, English (historical capture).
- **Contrast:** automatic black `#000000` one-cell drop shadow for white text
  and automatic black one-cell hard drop shadows for the colour icons.
- **Visible text:** `9:46 PM`; `Sun, Dec 20`; `Berlin 5°`; detail `3°`, `96%`,
  `S 3`, `12%`, `999`; forecast `Today 7°/4°`, `Mon 6°/1°`, `Tue 3°/2°`,
  `Wed 4°/4°`, `Thu 8°/6°`.
- **Icons:** current cloud, five detail metric icons and five forecast weather
  icons from the default colour pack, each with its automatic black one-cell
  hard drop shadow; none is clipped or overlaps text.
- **Readability / mixed language:** white text and icons are readable on the
  dark background through their shadows; no mixed-language text (`Berlin` is
  the place name).

## Other committed screenshots

- `widget-080-clock-target-settings.png` — English 1080×530 settings crop from
  the 0.8.0 capture showing `Tap targets`, `Clock tap target`, `Settings`,
  `Date tap target`, `System default` and `RESET DISPLAY SETTINGS`; no widget
  icons appear in this settings crop.
- `font-list.png` — emulator screenshot of the settings **Font** entry listing
  only the checked fonts from `app/src/main/assets/fonts.json`.
- `iconpack-settings.png` — settings screen after installing the example icon
  pack on the emulator.
- `icons_colour_preview.png`, `icons_placeholder_preview_mono.png` and
  `icons_placeholder_preview_dark.png` — contact sheets generated by
  `scripts/gen_placeholder_icons.py` (nearest-neighbour upscale) showing every
  16×16 weather icon and every 8×8 metric icon with its label. The colour
  sheet is the approved colour art; the mono and dark sheets are the older
  placeholder packs.

## Regenerate

From the repository root:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py
```
