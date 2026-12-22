# bitweather 0.8.1 — readability and layout report

This report covers findings **a–d** from the review of the 0.7.0 and 0.8.0
screenshots, the contrast gate added in 0.8.1, and the resulting golden and
screenshot changes.

> **Correction (bitweather 0.8.2).** The contrast table in this historical
> report was produced by the 0.8.1 colour-only gate, which compared element
> colours (foreground, outline/shadow, background) instead of measuring glyph
> or icon edges in the composed image. It therefore reported 21:1 for white
> text with Shadow on white even though only the right and bottom edges of each
> glyph were visible against the white background. The table below is kept
> unchanged as history and is superseded by the edge readability metric in
> [`REPORT-0.8.2.md`](REPORT-0.8.2.md) and [`TESTING.md`](TESTING.md).

## Findings

| Finding | Result |
|---|---|
| **a** `widget-black-outline-light.png`: pale icons almost invisible on `#EEF2F6`; outline/shadow applied to text only | **Fixed.** Icons now get a one-font-cell hard outline/shadow with an automatic contrast colour chosen from the icon's own colours. For the pale default pack the icon contrast colour is black, so the icons remain visible on `#EEF2F6` even when the black text has a white outline. Committed screenshot refreshed. |
| **b** `widget-4x2-de.png`: white text on a bright wallpaper area nearly unreadable; default had no shadow | **Fixed.** New installs default to Shadow (existing stored Off/Shadow/Outline values are preserved, tested by `SettingsMigrationTest`). Default white text and original icons now have a black one-cell hard shadow. Committed screenshot refreshed over a bright/dark wallpaper. |
| **c** `widget-080-forecast-row-off.png`: uneven visual gaps and detail row near the bottom edge | **Fixed.** Visible rows are tightened to their rendered content and all free height is distributed as equal gaps above, between and below the rows (integer remainder split between top/bottom). Rows do not touch the bitmap edge unless the layout is full. Tests cover every row combination at 4x2, 5x2 and 5x3 across all three fonts. Committed screenshot refreshed. |
| **d** `widget-micro5-4x2-en.png`: cramped small text with little line spacing | **Improved and verified.** Stacked forecast text lines have line pitch at least the measured ink height plus one font cell (Micro 5: 34 px ink + 3 px cell = 37 px minimum at textPx 33, including the no-icon case), and equal row gaps remove the stretched/cramped spacing. Micro 5 is still a small dense pixel font at 4x2 by its own glyph design; it is kept bundled and visible, not hidden. Committed screenshot refreshed; before/after below. |

## Before and after images

### a — `widget-black-outline-light.png` (5x3, light `#EEF2F6`, black text Outline)

Before: pale default icons had no outline and blended into the light
background.

![before a](report-0.8.1/before-a.png)

After: black text keeps its white one-cell outline; every icon now has its own
automatic black one-cell outline so the pale cloud bodies and coloured metric
icons are clearly visible.

![after a](report-0.8.1/after-a.png)

### b — `widget-4x2-de.png` (4x2 German, default settings, bright/dark wallpaper)

Before: default white text had no shadow and became unreadable over the bright
wallpaper area; icons had no decoration.

![before b](report-0.8.1/before-b.png)

After: default text and icons have a black one-cell hard shadow and remain
readable across both the bright and dark wallpaper areas.

![after b](report-0.8.1/after-b.png)

### c — `widget-080-forecast-row-off.png` (5x3, forecast row off)

Before: hidden forecast row produced uneven visual gaps and the detail row sat
low near the bottom edge.

![before c](report-0.8.1/before-c.png)

After: equal gaps above, between and below the three visible row blocks; the
detail row no longer touches or crowds the bottom edge; icons have their
automatic one-cell hard shadow.

![after c](report-0.8.1/after-c.png)

### d — `widget-micro5-4x2-en.png` (Micro 5, 4x2, English)

Before: cramped spacing with the old proportional row boxes and undecorated
icons.

![before d](report-0.8.1/before-d.png)

After: equal row gaps, black one-cell icon shadows, and at least ink-height +
one-font-cell line pitch between forecast text lines. Micro 5 remains small
and dense at 4x2 by font design, but spacing is now regular and legible.

![after d](report-0.8.1/after-d.png)

## Minimum contrast: before and after

> **Superseded / misleading table (see correction above).** These values
> reflect the old colour-only calculation, not visible edge contrast. In
> particular the white-background rows claiming 21.00 text contrast are wrong
> for the actual rendered Shadow glyphs; the corrected edge-based scores are
> in [`REPORT-0.8.2.md`](REPORT-0.8.2.md).


Contrast definition used by `scripts/readability_report.py` and
`docs/TESTING.md`: the contrast of an element is the **better of** its WCAG
contrast against the image background **and** its contrast against its own
outline or shadow (when one is drawn). For a multi-colour icon, each icon
colour is evaluated that way and the element value is the minimum over its
colours. Threshold: **3.0**.

All values below are minimum WCAG contrast for the element; “before” is the
0.7.0/0.8.0 rendering (icons had no decoration), “after” is 0.8.1. Text/icon
values for the black/white/mid-grey default matrix use the default snapshot
colours and all three fonts at 4x2 and 5x3 (after values are identical across
all 18 matrix goldens).

| Case / background | Text before | Text after | Icons before | Icons after |
|---|---:|---:|---:|---:|
| Default settings, black `#000000` | 21.00 | 21.00 | 7.98 | 7.98 |
| Default settings, white `#FFFFFF` | 21.00 | 21.00 | **1.07** | 7.98 |
| Default settings, mid-grey `#808080` | 21.00 | 21.00 | **1.50** | 7.98 |
| Default settings, dark `#0B1520` (old standard goldens) | 21.00 | 21.00 | 6.99 | 7.98 |
| Black text Outline, light `#EEF2F6` (finding a) | 21.00 | 21.00 | **1.05** | 7.98 |
| White text Shadow, dark `#0B1520` (finding b style) | 21.00 | 21.00 | 6.99 | 7.98 |
| White text Outline, mid-grey `#808080` | 21.00 | 21.00 | **1.50** | 7.98 |
| Dark pack, light `#EEF2F6` | 21.00 | 21.00 | 16.34 | 18.38 |
| Mono pack, dark `#0B1520` | 21.00 | 21.00 | 18.38 | 21.00 |
| Stale marker + white text, dark `#0B1520` | 14.56 | 14.56 | 6.99 | 7.98 |

`WidgetRowsTest` additionally checks the Micro 5 line pitch (ink height + one
font cell) for all row combinations at 4x2, 5x2 and 5x3 and the no-icon case;
`WidgetStyleRenderTest` checks pixel-exact one-cell icon shadow/outline geometry
and the automatic contrast choice for default, dark and tinted packs;
`BitweatherWidgetProviderTest` checks foreground icon pixels and shadow pixels;
`SettingsMigrationTest` checks the Shadow default and preserved stored choices.

## Golden changes

Re-recorded with `./scripts/screenshots.sh record` after the layout and icon
decoration changes. Every changed existing widget golden changed for the same
two intended reasons: (1) visible rows are tightened and the free height is
distributed into equal gaps above/between/below rows, and (2) icons gain their
automatic one-cell hard shadow/outline (which also reserves a cell in icon
layout bounds). The settings screens are unchanged (no UI change), and
`widget_press-start-2p_5x3_en_rows-all-off.png` is unchanged because the single
centered `bitweather` line has the same pixels.

Changed existing goldens (29):

- `screenshots/roborazzi/widget_jersey15_4x2_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_jersey15_4x2_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_jersey15_5x2_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_jersey15_5x2_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_jersey15_5x3_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_jersey15_5x3_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_micro5_4x2_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_micro5_4x2_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_micro5_5x2_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_micro5_5x2_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_micro5_5x3_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_micro5_5x3_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_4x2_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_4x2_en_compact.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_4x2_en_large.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_4x2_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x2_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x2_en_stale.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x2_en_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x2_en_style-black-outline-light.png` — equal row gaps + automatic black icon outline (pale icons now readable on light)
- `screenshots/roborazzi/widget_press-start-2p_5x2_en_style-dark-pack-light.png` — equal row gaps + automatic white icon shadow on dark pack
- `screenshots/roborazzi/widget_press-start-2p_5x2_en_style-mono-pack-dark.png` — equal row gaps + automatic black icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x2_en_style-outline-mid-grey.png` — equal row gaps + automatic black icon outline
- `screenshots/roborazzi/widget_press-start-2p_5x2_en_style-white-shadow-dark.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x3_de_standard.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x3_en_rows-detail-off.png` — equal gaps with detail row hidden + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x3_en_rows-forecast-3-days.png` — equal row gaps + icon shadow
- `screenshots/roborazzi/widget_press-start-2p_5x3_en_rows-forecast-off.png` — equal gaps with forecast row hidden + icon shadow (finding c)
- `screenshots/roborazzi/widget_press-start-2p_5x3_en_standard.png` — equal row gaps + icon shadow

New goldens (18, all new files, default settings readability matrix):

- `screenshots/roborazzi/readability_press-start-2p_4x2_{black,white,mid-grey}.png`
- `screenshots/roborazzi/readability_press-start-2p_5x3_{black,white,mid-grey}.png`
- `screenshots/roborazzi/readability_micro5_4x2_{black,white,mid-grey}.png`
- `screenshots/roborazzi/readability_micro5_5x3_{black,white,mid-grey}.png`
- `screenshots/roborazzi/readability_jersey15_4x2_{black,white,mid-grey}.png`
- `screenshots/roborazzi/readability_jersey15_5x3_{black,white,mid-grey}.png`

Updated committed emulator screenshots in `docs/screenshots/`:
`widget-black-outline-light.png`, `widget-4x2-de.png`,
`widget-080-forecast-row-off.png`, and `widget-micro5-4x2-en.png` (all
re-captured on the 0.8.1 debug build on `upbox-nogms`, with updated per-image
statements in `docs/screenshots/README.md`). The before copies of those four
files are preserved in `docs/report-0.8.1/before-*.png`.

## Verification notes and limits

- The readability gate is a JVM/PNG test of deterministic rendered goldens; it
  does not prove real-device launcher compositing, OEM wallpaper transparency
  or device-specific font fallback. Real-device visual verification remains
  manual.
- Micro 5 at 4x2 remains visually small/dense because of its pixel glyph
  design; the measured line pitch and equal row gaps are clean and tested, and
  the font is neither removed nor hidden.
