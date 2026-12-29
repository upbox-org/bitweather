# README pictures

This folder holds the generated pictures used by [`../../README.md`](../../README.md).
Do not edit them by hand. Rebuild them from the committed reference screenshots
with Python and Pillow:

```bash
python3 scripts/build_readme_images.py
```

`scripts/check.sh` runs the same script with `--check` and fails when these
files do not match the generator.

## Sources

- `hero.png`: `screenshots/roborazzi/widget_press-start-2p_5x2_en_standard.png`
  (21:02 rain, Press Start 2P) on a drawn night sky.
- `styles.png`: four tiles on night, dusk, dawn and day skies from
  `screenshots/roborazzi/widget_jersey15_4x2_en_standard.png`,
  `widget_micro5_4x2_en_standard.png`,
  `widget_press-start-2p_5x2_en_style-mono-pack-dark.png` and
  `widget_press-start-2p_5x2_en_style-dark-pack-light.png`; transparent gaps
  separate the tiles.
- `settings.png`: crop of
  `screenshots/maestro/settings_en_de/settings_en_de_settings_en.png`.

The plain background colour of each widget reference is removed by exact
equality, so the drawn sky shows through. The widgets are pasted at 1:1 pixel
size without scaling or smoothing. The labels use the bundled Press Start 2P
font (SIL Open Font License 1.1).

## Licence

The skies in `hero.png` and `styles.png` are drawn by
`scripts/build_readme_images.py` with plain Pillow rectangles. They are
original project artwork licensed under GPL-3.0-or-later, the same licence as
the app.
