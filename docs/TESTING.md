# Testing

## Roborazzi screenshot regression tests

The widget and ConfigActivity settings screen have Roborazzi screenshot
regression tests. They run on the JVM with Robolectric Native Graphics (SDK 36)
and render the real `WidgetBitmapRenderer` output, without an emulator or
mock renderer. Roborazzi 1.82.0 and Robolectric are `testImplementation`
dependencies only and are not on the release runtime classpath.

The committed goldens live in `screenshots/roborazzi/` (32 small PNGs). Widget
goldens use a fixed snapshot, fixed clock `2026-12-20 21:02` in
`Europe/Berlin`, fixed locale (`en` or `de`), canonical widget sizes
(4x2 = 864x420, 5x2 = 1080x420, 5x3 = 1080x630 at density 2.75) and a fixed
solid background. Files are named by their parameters:

- Fonts Press Start 2P, Micro 5 and Jersey 15 at 4x2, 5x2 and 5x3 in English
  and German (Standard text, detail row on, original icons, white text, dark
  background): 18 files.
- Press Start 2P 4x2 in Compact and Large: 2 files.
- Styling: black text outline on light, white text shadow on dark, outline on
  mid-grey, mono pack on dark, dark pack on light: 5 files.
- Rows: forecast off, detail off, all off, 3 forecast days: 4 files.
- Stale marker: 1 file.
- ConfigActivity settings screen in English and German: 2 files.

### How to run

From the repository root:

```bash
./scripts/screenshots.sh record
./scripts/screenshots.sh verify
```

Both commands source `scripts/env.sh` themselves. Run `scripts/screenshots.sh
--help` for the usage text. `verify` compares widget bitmaps with tolerance 0
(the widget renderer is deterministic); a mismatch writes `*_compare.png` and
`*_actual.png` images to `out/screenshots/` and fails the run. The
`settings_*.png` screens are also compared with Roborazzi's pixel-exact check.
`scripts/check.sh` runs `scripts/screenshots.sh verify` as part of the quality
gate.

To print the informational readability report:

```bash
python3 scripts/readability_report.py
```

It reads the committed PNGs with the Python standard library, prints the
minimum WCAG contrast ratio of text pixels and icon pixels against the
background for every golden, and lists values below 3.0. It is informational
only and never fails.

### Re-record rule

Re-record screenshot goldens only for an intended visual change. Run
`./scripts/screenshots.sh record` for that change and list every changed image
in the report. Never re-record goldens just to make a failing `verify` pass for
an unintended change.

### Verification limits

These goldens verify deterministic software rendering of the widget bitmap
and the settings layout under Robolectric Native Graphics. They do not verify
real-device drawing, launcher icon or widget resizing, system font fallback,
wallpaper transparency, or real tap-target behaviour; those remain manual
device checks.
