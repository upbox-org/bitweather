# README pictures

This folder holds the pictures used by [`../../README.md`](../../README.md).
The app icon, `styles.png` and `settings.png` are generated. Do not edit them
by hand. Rebuild them from the committed reference files with Python and
Pillow:

```bash
python3 scripts/build_readme_images.py
```

`scripts/check.sh` runs the same script with `--check`. It fails when the
generated files do not match, when the phone pictures are not exactly the five
expected 1116x570 RGB PNGs with only `IHDR`, `IDAT` and `IEND` chunks, or when
one of them is not used in the README.

## Sources

- `app-icon.png`: rendered from the adaptive app icon and its vector drawables
  in `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` and
  `app/src/main/res/drawable/ic_launcher_*.xml`.
- `styles.png`: two tiles on dawn and day skies from
  `screenshots/example/readme_styles_mono_5x2_en.png` and
  `readme_styles_dark_light_5x2_en.png`; transparent gaps separate the tiles.
  Its tile labels use the app strings "Light, one colour" and
  "Dark, one colour".
- `settings.png`:
  `screenshots/maestro/settings_en_de/settings_en_de_settings_en.png` (title,
  live preview, Weather section and status line).
- `phone-widget.png`, `phone-press-start-2p.png`, `phone-micro5.png`,
  `phone-large.png` and `phone-date.png`: screenshots of the app on the
  maintainer's phone, cropped to the widget at 1:1 pixel size from
  `(0, 165)` to `(1116, 735)`. They are not rebuilt by the script. Each is a
  1116x570 RGB PNG without metadata chunks.

The `screenshots/example/` references for `styles.png` come from the shared
`ExampleWeather` fixture in `ExampleWeatherImagesTest`, rendered by the real
widget renderer with a transparent background; the same fixture drives the
launcher previews in `app/src/main/res/drawable-xxhdpi/` and
`drawable-de-xxhdpi/`. The widgets are pasted at 1:1 pixel size without scaling
or smoothing. The labels use the bundled Press Start 2P font (SIL Open Font
License 1.1).

## Licence

The sky in `styles.png` is drawn by `scripts/build_readme_images.py` with plain
Pillow rectangles, and the app icon is rendered from the project's own vector
drawables. They are original project artwork licensed under GPL-3.0-or-later,
the same licence as the app. The phone pictures are screenshots of the app on
the maintainer's phone, cropped to the widget. They are not rebuilt artwork;
the app shown in them is licensed under GPL-3.0-or-later.
