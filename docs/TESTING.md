# Testing

## Roborazzi screenshot regression tests

The widget and ConfigActivity settings screen have Roborazzi screenshot
regression tests. They run on the JVM with Robolectric Native Graphics (SDK 36)
and render the real `WidgetBitmapRenderer` output, without an emulator or
mock renderer. Roborazzi 1.82.0 and Robolectric are `testImplementation`
dependencies only and are not on the release runtime classpath.

The committed goldens live in `screenshots/roborazzi/` (50 small PNGs). Widget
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
- Readability matrix with default settings: Press Start 2P, Micro 5 and
  Jersey 15 at 4x2 and 5x3 over black (`#000000`), white (`#FFFFFF`) and
  mid-grey (`#808080`) backgrounds: 18 files.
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

## Readability contrast gate

`scripts/readability_report.py` is a hard gate, not an informational report.
`scripts/check.sh` runs it after `scripts/screenshots.sh verify`; any golden
whose text or icon element has contrast below **3.0** fails the gate and exits
non-zero.

**Contrast definition.** The contrast of an element is the **better of** its
WCAG contrast against the image background **and** its contrast against its
own outline or shadow (when the selected style draws one). For a multi-colour
icon element, every opaque icon foreground colour is evaluated that way, and
the element's contrast is the minimum of those per-colour values. When the
outline mode is off, only the background contrast is available. A golden whose
style requires an outline or shadow must actually contain that decoration
colour in its pixels (unless it equals the background); the gate fails if the
decoration is missing. The gate does not lower the threshold and does not
exclude images or elements; rendering must make them pass.

The required default-settings matrix is captured as the 18 committed
`readability_<font>_<size>_<background>.png` goldens: all three checked fonts
(Press Start 2P, Micro 5, Jersey 15) at 4x2 and 5x3 over black, white and
mid-grey backgrounds, with default white text, original icon colours and
Shadow outline.

Run the gate directly (Python standard library only):

```bash
python3 scripts/readability_report.py
```

It prints the minimum contrast of text and icons for every golden and exits 0
only when every value is at least 3.0.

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
