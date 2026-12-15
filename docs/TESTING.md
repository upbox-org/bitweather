# Manual test checklist (legacy bitweather 0.2.0 widget)

> **Legacy/frozen widget.** The RemoteViews widget is frozen in 0.3.0 because
> RemoteViews cannot use custom fonts reliably (TextClock falls back to the
> system font on the emulator; see [`SPIKE.md`](SPIKE.md)). The launcher-native
> weather view reads the contract v1 provider documented in
> [`PROVIDER.md`](PROVIDER.md); this checklist only covers the frozen widget.

Short on-device checklist for Dennis. The automated gate (`bash scripts/check.sh`)
and the Robolectric snapshots in [`screenshots/`](screenshots/) cannot prove how a
real launcher inflates `RemoteViews`, resolves fonts, sizes widgets, or launches
other apps. This checklist covers those gaps.

## 1. Build and install

From `/srv/projects/bitweather`:

```bash
source scripts/env.sh
bash scripts/check.sh
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

What each step does:

- `source scripts/env.sh` exports `JAVA_HOME`, `ANDROID_HOME` and `PATH`
  (including `adb`).
- `bash scripts/check.sh` runs lint, JVM/Robolectric tests, the snapshot tests
  and `assembleDebug`; it prints `PASS` and writes
  `app/build/outputs/apk/debug/app-debug.apk`.
- `adb devices` lists attached phones. Unlock the phone and accept **Allow USB
  debugging**; the device should show `device` (not `unauthorized`/`offline`).
  With several devices add `-s <serial>` after `adb`.
- `adb install -r` installs/reinstalls `org.upbox.weatherwidget` and keeps
  existing data (cached snapshot and settings). Drop `-r` or run
  `adb uninstall org.upbox.weatherwidget` for a clean install.

For a fresh install without cached data, open the **bitweather** app, tap
**Widget settings & debug**, make sure you have data:

- **Open-Meteo only**: works with the default Berlin coordinates (52.52,
  13.41) or your saved manual coordinates; needs internet for **Refresh now**.
- **Auto / Breezy only**: grant Breezy access if Breezy Weather is installed
  (see [`BREEZY_PROVIDER.md`](BREEZY_PROVIDER.md)).
- Tap **Refresh now** and confirm `updatedAt` shows fresh data and the raw
  snapshot JSON is not empty. The source mode, manual coordinates, °C/°F and
  widget content opacity controls live on this same screen; the previous
  debug values (active source, updatedAt, last error, raw JSON) are still there.

## 2. Add the widget

1. Open **bitweather** → tap **Pin bitweather widget** (accept the launcher
   prompt), **or** long-press the home screen → **Widgets** → **bitweather** →
   drag the widget out.
2. It should default to **4 × 2** cells and be resizable in both directions.
3. Check the layout (compare with `docs/screenshots/full_widget_sunny_day.png`):
   - **Row 1:** large `HH:mm` clock on the left in the pixel font; current
     condition icon on the right. If current condition is CLEAR or
     PARTLY_CLOUDY and it is night, the current icon shows the moon variant;
     otherwise it shows the day icon.
   - **Row 2:** locale date on the left (German phone: e.g. `Di., 15. Dez.`);
     `<place> <temp>°` on the right.
   - **Row 3:** 5 equal forecast columns, each with today (`Heute`/`Today`) or
     short weekday, a day-variant icon (never a night icon), and `max°/min°`.
   - Transparent background (wallpaper shows through; no panel or border);
     white text with a 1 px dark shadow. Check on both dark and light
     wallpaper.
   - Icons are 16×16 placeholders for now (see [`ICONS.md`](ICONS.md)).
4. Enable TalkBack and focus the weather area: the content description should
   read the full weather text (place, condition, current temperature, all
   five forecast days with max/min, and stale status if applicable).

**Font fallback caveat:** the clock and date are `TextClock` views with
`@font/press_start_2p` behind `WidgetClockBinder`. On the earlier bootstrap
emulator the launcher dropped the custom font on a `TextClock`; that is why
the interface exists and why the widget is now legacy/frozen. Please record
whether the clock/date are pixelated on your launcher, and complete
[`SPIKE.md`](SPIKE.md) for the font test widget.

## 3. Test the tap targets

From the home screen with the widget visible:

- **Tap the clock (row 1 left):** the default clock/alarm app should open
  showing alarms (`AlarmClock.ACTION_SHOW_ALARMS`). If no app handles it, the
  bitweather settings activity should open instead (no crash).
- **Tap the date (row 2 left):** the default calendar app should open at
  today's date (`content://com.android.calendar/time/<now>`). With no calendar
  app, bitweather settings should open (no crash).
- **Tap the weather area (current icon top-right, place/temp right, or any
  forecast column):** Breezy Weather should open if installed
  (`org.breezyweather` or `org.breezyweather.debug`); otherwise the bitweather
  settings activity opens. Try with Breezy uninstalled/disabled to confirm the
  fallback.
- Also try tapping through the transparent area around the content; taps
  should not fall through to the wallpaper/launcher.

## 4. Resize

Long-press the widget → resize handles. Make it narrower/wider and
taller/shorter (try 3×2, 4×3, 5×2):

- Clock/date and weather bitmap stay aligned on the same rows.
- Everything scales in integer steps (chunky square pixels, no blurry
  bilinear scaling). The bitmap is capped below the RemoteViews/Binder
  bitmap limit (scale max 4, 576×288 px at 144×72 native).
- No clipped text or overlapping rows; the whole layout should stay readable.
- Rotate the phone / change portrait-landscape if your launcher reports
  different width bounds.

## 5. Config activity controls

Open **bitweather** → **Widget settings & debug** (or tap the weather area when
Breezy is not installed):

- Switch between **°C** and **°F**: the widget temp and forecast ranges update
  immediately; the raw cached JSON stays in Celsius.
- Move the **Widget content opacity** slider: widget content fades while the
  background stays transparent. `0%` hides content; setting it back to `100%`
  restores it.
- Change source mode / save coordinates / **Refresh now**: widget refreshes
  from the new cache and the debug values update.

## 6. Airplane mode / stale data

1. With a good cached snapshot on the widget, turn on **Airplane mode**
   (or disable Wi-Fi and mobile data).
2. Make the cached snapshot stale:
   - either wait until `updatedAt` is more than 3 hours old, or
   - temporarily set the phone's date/time forward by 4 hours (and later set
     it back to automatic). The widget listens for `TIME_SET` and redraws.
3. Open **Widget settings & debug** → **Refresh now** (offline). The debug
   screen should show the refresh error and keep the cached values; the widget
   must **not** go empty. It should keep showing the cached place, temp and
   forecasts and show the small amber **STALE** marker in row 1 (see
   `docs/screenshots/full_widget_rain_stale.png`).
4. Re-enable network, tap **Refresh now**: data becomes fresh again and the
   STALE marker disappears.
5. Optional fresh-install edge case: with no cached data at all, the widget
   shows `No data` / `No weather data` plus the pixel clock/date rather than
   crashing.

## 7. Review without a device

The committed PNGs in [`screenshots/`](screenshots/) are rendered by
Robolectric with native graphics:

- `weather_sunny_day.png`, `weather_rain.png`, `weather_snow.png`,
  `weather_clear_night.png`: the weather bitmap only (transparent bitmap and
  clock/date omitted; composited on `#0B1520` in the PNG so white text is
  readable). `weather_stale_marker.png` shows the stale marker.
- `full_widget_sunny_day.png`, `full_widget_rain.png`, `full_widget_snow.png`,
  `full_widget_clear_night.png`, `full_widget_rain_stale.png`: the complete
  `RemoteViews` layout including the `TextClock` clock/date overlays, rendered
  at 4× scale in a 656×289 px box (250×110 dp at 420 dpi). Clock/date text is
  pinned to `12:00` / `Di., 15. Dez.` for the review image.

Regenerate them with:

```bash
source scripts/env.sh
./gradlew --no-daemon testDebugUnitTest \
  --tests '*WeatherWidgetSnapshotTest*' \
  --tests '*FullWidgetPreviewTest*'
```

These snapshots are a rendering sanity check, not a substitute for step 1–6.

## What is still unverified without a real device

- Launcher `RemoteViews` inflation and real launcher widget sizing/option
  values (`OPTION_APPWIDGET_MIN/MAX_WIDTH/HEIGHT`), integer-scale centering
  and padding on OEM launchers/home screens.
- `TextClock` honouring the bundled Press Start 2P placeholder font in the
  real widget path (`docs/SPIKE.md`) and live minute/date ticking in the
  launcher.
- Real tap resolution and `PendingIntent` launches to the phone's clock,
  calendar and Breezy Weather apps, Android 11+ package-visibility `<queries>`
  behaviour, and fallbacks on devices without those apps.
- RemoteViews Binder bitmap limits and large-widget behaviour on real devices
  (the test asserts the 700 KiB cap and 4× limit on JVM/Robolectric).
- Opacity rendering in real `TextClock` shadows and on light wallpapers.
- Real Breezy Weather provider access / Open-Meteo network refresh, and exact
  Doze behaviour of the 15-minute inexact redraw alarm for the stale marker.
