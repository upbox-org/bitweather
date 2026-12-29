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

- `hero.png`: `screenshots/example/readme_hero_5x2_en.png` (21:02 on
  Mon 2026-12-21, Press Start 2P) on a drawn night sky.
- `styles.png`: four tiles on night, dusk, dawn and day skies from
  `screenshots/example/readme_styles_jersey15_4x2_en.png`,
  `readme_styles_micro5_4x2_en.png`, `readme_styles_mono_5x2_en.png` and
  `readme_styles_dark_light_5x2_en.png`; transparent gaps separate the tiles.
- `settings.png`: crop of
  `screenshots/maestro/settings_en_de/settings_en_de_settings_en.png`.

The `screenshots/example/` references come from the shared `ExampleWeather`
fixture in `ExampleWeatherImagesTest`, rendered by the real widget renderer
with a transparent background; the same fixture drives the launcher previews
in `app/src/main/res/drawable-xxhdpi/` and `drawable-de-xxhdpi/`. The widgets
are pasted at 1:1 pixel size without scaling or smoothing. The labels use the
bundled Press Start 2P font (SIL Open Font License 1.1).

## Licence

The skies in `hero.png` and `styles.png` are drawn by
`scripts/build_readme_images.py` with plain Pillow rectangles. They are
original project artwork licensed under GPL-3.0-or-later, the same licence as
the app.
