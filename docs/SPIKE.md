# Font test spike — device test instructions

> **Historical spike / legacy widget.** This test was originally run with
> Pixelify Sans. In 0.3.0 the placeholder font was replaced by Press Start 2P
> (`res/font/press_start_2p.ttf`) and the RemoteViews widgets were frozen as
> legacy (reason: RemoteViews cannot use custom fonts; TextClock falls back —
> see the emulator evidence below). The instructions below use the current
> placeholder font resource name; the evidence section keeps the historical
> font name.

**Question:** does a `TextClock` inside a `RemoteViews` home-screen widget
honour a custom bundled font (`res/font/press_start_2p.ttf`) on a real launcher?

The 4x1 **Font test** widget shows the same `HH:mm` time twice:

- **A TextClock** (left half): a platform `TextClock` with
  `android:fontFamily="@font/press_start_2p"` in the layout XML. This is the
  half under test.
- **B Bitmap** (right half): the control. The provider draws the time into a
  `Bitmap` with `Canvas` using the same Press Start 2P `Typeface`, with
  antialiasing off, bitmap filtering off and integer nearest-neighbour
  upscaling, then sets it with `RemoteViews.setImageViewBitmap`. This proves
  the font is packaged and renders as pixel art.

Both halves force the 24-hour `HH:mm` pattern so they show the same string.

## 1. Build and install

From the repository root (`/srv/projects/bitweather`):

```bash
source scripts/env.sh
bash scripts/check.sh
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

What each part does:

- `source scripts/env.sh` — exports `JAVA_HOME`, `ANDROID_HOME` and `PATH`
  (puts `adb` and the Android SDK tools on `PATH`).
- `bash scripts/check.sh` — runs lint, unit tests and `assembleDebug`; it
  prints `PASS` and writes `app/build/outputs/apk/debug/app-debug.apk`.
- `adb devices` — lists attached devices. Unlock the phone and accept the
  "Allow USB debugging" prompt; you should see your device as `device`
  (not `unauthorized` or `offline`).
- `adb install` — sends the APK to the device's package manager and installs
  it.
- `-r` — replaces an already installed copy of `org.upbox.weatherwidget` while
  keeping its data. It does not affect other apps. Drop `-r` for a clean
  install, or run `adb uninstall org.upbox.weatherwidget` first.
- `app/build/outputs/apk/debug/app-debug.apk` — the debug-built APK from step 2.

If more than one device is connected, add `-s <serial>` after `adb`, using the
serial shown by `adb devices`.

Expected install output: `Performing Streamed Install` followed by `Success`.

## 2. Add the "Font test" widget

1. Open the **bitweather** app (launcher icon and app label `bitweather`).
2. Tap **Pin Font test widget**. If the launcher supports widget pinning, it
   asks you to confirm; accept.
3. If the launcher does not support pinning (the app shows a message saying so),
   add it manually: long-press an empty area of the home screen → **Widgets** →
   find **bitweather** → drag **Font test** (4x1) onto the home screen.
4. Place it on a home-screen page with a dark or mid-tone wallpaper if
   possible; the widget has a dark navy background with a 2 px border, a
   yellow `A TextClock` label on the left and `B Bitmap` on the right.

The widget requests one home-screen row and four columns (4x1). If your
launcher is narrower, allow it to span the full row.

The bitmap half is redrawn by an inexact alarm at the start of each minute
(with a 15 s window). It can lag the live TextClock by a moment, or longer if
the phone is in Doze. When comparing the two halves, compare the font shapes,
not just whether the minutes match.

## 3. What to look for

Look at the two clock times side by side:

- **B Bitmap** is the control and must always be in the pixel font: chunky
  square pixels, square corners, stepped diagonals, squared-off colon dots.
- **A TextClock** is the question mark.

### Outcome 1 — "A works"

The left time uses the **same pixel font** as the right: same square pixel
grid, stepped shapes, pixel corners and matching digit/colon forms. The two
halves may differ slightly in size or spacing (the left uses `22sp` text, the
right is an integer-scaled bitmap), but the letterforms clearly belong to the
same pixel font.

### Outcome 2 — "A falls back to default font"

The left time renders in the **system default font** (Roboto-like): smooth
curves, rounded or tapering strokes, normal `1`, `2`, `4` shapes, round colon
dots — visibly different from the pixelated right half. The right half is
still pixelated. This means `TextClock` in `RemoteViews` dropped the custom
`fontFamily` (or the launcher's RemoteViews inflation path did not resolve
`@font/press_start_2p`).

### Other outcomes (report as "other")

- **Both halves are default/smooth** — the bitmap/control failed too; this is a
  bug in the spike renderer or font packaging, not a `TextClock` answer.
- **A shows a pixel font but the wrong shapes/weight** — report that with a
  screenshot; it is partial behaviour (the current placeholder is Press Start
  2P, not the historical Pixelify Sans).
- **Widget is clipped, labels overlap the time, or B is blank** — report with
  a screenshot and launcher details.
- **Widget is missing from the widget picker** — report device/launcher and
  install output.

## 4. Capture a screenshot

With the widget visible on the home screen:

```bash
adb exec-out screencap -p > font-test.png
```

`exec-out` streams raw bytes without Windows line-ending translation; `screencap
-p` writes a PNG; the shell redirect saves it as `font-test.png` in the current
directory. The file can be attached to your report.

## 5. How to report the result

Send back:

```text
Device:                 (e.g. Pixel 8, Samsung Galaxy S24)
Android version / build: (Settings → About phone; e.g. Android 16, BP2A.250705.008)
Launcher (name/version): (e.g. Pixel Launcher, One UI Home, Lawnchair 14)
Result:                 A works  |  A falls back to default font  |  other
Screenshot:             font-test.png (attach)
Notes:                  (optional: size/spacing differences, stale bitmap,
                         widget resized, dark/light wallpaper)
```

Please use one of these two exact labels for the main result:

- **A works** — if the left `TextClock` shows the pixel font.
- **A falls back to default font** — if the left `TextClock` shows the
  system default font while the right `B Bitmap` is pixelated.

This tells us whether the final widget can rely on `TextClock` with a bundled
font, or must draw the clock (or at least its font) as a bitmap / another
mechanism instead.

## 6. Clean up (optional)

```bash
adb uninstall org.upbox.weatherwidget
```

This removes the app and its widget from the device.

## Bootstrap verification status (emulator only)

The bootstrap environment had no physical phone, so it installed the debug APK
on a **local headless emulator**: Pixel 7 profile, AOSP Android 16 (API 36)
default x86_64 image, AOSP Launcher3, 420 dpi. The widget was pinned through
the app's button and added by Launcher3 as a 4x1 widget.

Observed there (screenshot in [`emulator-font-test.png`](emulator-font-test.png)):

- **A TextClock fell back to the system default font** (Roboto-like) and showed
  `02:54`.
- **B Bitmap worked** and showed `02:54` in Pixelify Sans.
- The compiled layout in the APK did contain
  `android:fontFamily="@font/press_start_2p"` and the font resource
  `font/pixelify_sans` resolved to `res/font/pixelify_sans.ttf` (the 0.2.0
  placeholder; replaced by Press Start 2P in 0.3.0), so the fallback was in
  the RemoteViews/TextClock rendering path on this launcher, not a missing
  attribute in the layout.
- One screenshot caught B showing `02:53` while A already showed `02:54`; the
  alarm update arrived shortly afterwards. This matches the documented refresh
  lag of the spike's inexact one-minute alarm.

**This is an emulator result on AOSP Launcher3, not a real-phone result.**
Dennis's phone test above is still the acceptance step, because launchers differ
in how they inflate widget `RemoteViews` and resolve app font resources. If the
phone shows **A falls back to default font** as well, the final widget should
not rely on `TextClock` for the custom pixel font.

Other bootstrap verification: `bash scripts/check.sh` printed `PASS`, the lint
SARIF report contains zero issues, and `actionlint` reported no problems for
`.github/workflows/build.yml`. GitHub Actions was not triggered.
