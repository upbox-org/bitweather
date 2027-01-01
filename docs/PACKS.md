# Packs

A pack is a folder of **data only**: PNG images and JSON files. A pack never
contains code, scripts, links, HTML or anything that the app runs. bitweather
reads a pack as plain files and checks every file before it uses it.

## Why data only?

- **Safe:** installing a pack cannot run code on your phone.
- **Simple:** a pack is just pictures and a small JSON file, so anyone can make
  one with a pixel-art editor or an AI chat.
- **Inspectable:** you can open every file and see exactly what is inside.
- **Portable:** the same folder works on every phone and can be shared as a
  zip file.

## What is supported now

**Icon packs** are supported. An icon pack contains the 16×16 weather icons and
the 8×8 metric icons (feels like, humidity, precipitation, pressure, UV and the
eight wind directions). Format v2 packs may also contain 26 larger weather
drawings in `weather-large/` at one square size from 20 to 32 pixels, declared
with `version: 2` and `largeWeatherSize`. **Settings → Icon pack** lists four
built-in packs (colour default, white mono, outline-free dark mono and pixel
icons based on Syed Sarib), any installed user pack and **Choose folder…**.
You can install your own folder there. Only valid icon packs are accepted; if
anything is wrong, the old pack stays active.

- Exact format for authors and AI agents:
  [`ICONPACK_FORMAT.md`](ICONPACK_FORMAT.md)
- Step-by-step guide for everyone:
  [`ICONPACK_HOWTO.md`](ICONPACK_HOWTO.md)
- Valid example folder:
  [`examples/iconpack-example/`](examples/iconpack-example/)
- Internal design and icon art notes: [`ICONS.md`](ICONS.md)

## What is not supported yet

- **Font packs / your own fonts:** not supported. Fonts are a fixed, checked
  list in `app/src/main/assets/fonts.json`. Only fonts that pass the pixel-grid
  and render checks are included; users cannot add font files yet. See
  [`FONT.md`](FONT.md).
- **Code, scripts, widgets or themes in a pack:** never supported. Packs are
  data only.
