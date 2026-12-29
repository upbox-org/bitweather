# README pictures

This folder holds the generated pictures used by [`../../README.md`](../../README.md).
Do not edit them by hand. Rebuild them from the committed reference screenshots
with:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/build_readme_images.py
```

`scripts/check.sh` runs the same script with `--check` and fails when these
files do not match the generator.

## Sources

- `hero.png`: `docs/screenshots/widget-5x3-en.png` (emulator screenshot at 5x3).
- `fonts.png`: `screenshots/roborazzi/widget_press-start-2p_4x2_en_standard.png`,
  `widget_micro5_4x2_en_standard.png` and `widget_jersey15_4x2_en_standard.png`.
- `icon-packs.png`: `screenshots/roborazzi/widget_press-start-2p_5x2_en_standard.png`,
  `widget_press-start-2p_5x2_en_style-mono-pack-dark.png` and
  `widget_press-start-2p_5x2_en_style-dark-pack-light.png`.
- `settings.png`: crop of
  `screenshots/maestro/settings_en_de/settings_en_de_settings_en.png`.

Every screenshot is pasted at 1:1 pixel size, without scaling or smoothing.
The card labels use the bundled Press Start 2P font (SIL OFL 1.1).

## Licence

The night-sky backdrop in every picture is drawn by
`scripts/build_readme_images.py` with plain Pillow rectangles. It is original
project artwork licensed under GPL-3.0-or-later, the same licence as the app.
