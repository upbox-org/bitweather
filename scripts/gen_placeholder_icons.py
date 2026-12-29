#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Generate a placeholder bitweather icon pack (format v1).

Every icon is a hand-authored RGBA pixel map expanded with Pillow. The output
is deterministic: the same inputs always produce the same PNG bytes, and each
file carries a PNG Comment chunk marking it as a placeholder.

With no arguments it writes all three built-in packs from the same shapes:
- default colour pack: app/src/main/assets/iconpack/
- white one-colour mono pack: app/src/main/assets/iconpack-mono/
- outline-free dark one-colour mono pack: app/src/main/assets/iconpack-dark/
Each contains pack.json, 26 weather PNGs (16x16) and 13 metric PNGs (8x8).

Usage:
    ~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py

For one explicit variant or the committed example pack (distinct mint/pink
palette):
    ~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py \
        --out-dir app/src/main/assets/iconpack-mono --variant mono-white
    ~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py \
        --out-dir docs/examples/iconpack-example \
        --pack-name "bitweather example" --palette example --no-preview

Requires Python 3 and Pillow (user-local venv under ~/tools).
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Dict, List, Tuple

try:
    from PIL import Image, ImageDraw, PngImagePlugin
except ImportError as exc:  # pragma: no cover - help text for humans
    raise SystemExit(
        "Pillow is required: create a venv under ~/tools and run "
        "`pip install --no-input pillow` in it, then run this script with "
        "that venv's python."
    ) from exc


RGBA = Tuple[int, int, int, int]

# Shared palette (also documented in docs/ICONS.md).
PALETTE: Dict[str, RGBA] = {
    ".": (0, 0, 0, 0),          # transparent
    "Y": (255, 209, 102, 255),  # sun
    "y": (255, 243, 176, 255),  # sun highlight
    "o": (244, 162, 97, 255),   # sun edge
    "M": (232, 238, 247, 255),  # moon
    "m": (184, 199, 224, 255),  # moon shade
    "S": (255, 209, 102, 255),  # star
    "W": (244, 247, 251, 255),  # cloud/light
    "w": (197, 211, 232, 255),  # cloud shade
    "d": (143, 168, 192, 255),  # cloud dark/storm
    "G": (143, 168, 192, 255),  # unknown cloud
    "g": (197, 211, 232, 255),  # unknown cloud shade
    "Q": (11, 21, 32, 255),     # question mark (deep navy)
    "B": (78, 168, 222, 255),   # rain
    "b": (167, 216, 245, 255),  # rain light
    "R": (47, 127, 191, 255),   # heavy rain
    "N": (255, 255, 255, 255),  # snow
    "I": (189, 224, 254, 255),  # ice/sleet
    "F": (197, 211, 232, 255),  # fog
    "L": (255, 209, 102, 255),  # lightning
    "l": (255, 183, 3, 255),    # lightning edge
    "H": (224, 251, 252, 255),  # hail
    "V": (167, 216, 245, 255),  # wind light
    "v": (78, 168, 222, 255),   # wind dark
}

# Alternative palette for the example pack so it is visibly different from the
# built-in default pack while keeping the exact same pixel maps.
EXAMPLE_PALETTE: Dict[str, RGBA] = {
    **PALETTE,
    "Y": (255, 120, 160, 255),
    "y": (255, 190, 210, 255),
    "o": (214, 80, 120, 255),
    "S": (255, 120, 160, 255),
    "W": (210, 255, 235, 255),
    "w": (150, 220, 190, 255),
    "d": (90, 150, 130, 255),
    "G": (90, 150, 130, 255),
    "g": (150, 220, 190, 255),
    "B": (255, 180, 80, 255),
    "b": (255, 215, 150, 255),
    "R": (230, 130, 30, 255),
    "N": (255, 255, 255, 255),
    "I": (255, 235, 200, 255),
    "H": (255, 245, 225, 255),
    "V": (180, 200, 255, 255),
    "v": (100, 130, 220, 255),
}

# Mono built-in variants: the same pixel maps reduced to one opaque colour.
MONO_WHITE: RGBA = (255, 255, 255, 255)  # #FFFFFF
MONO_DARK: RGBA = (11, 21, 32, 255)      # #0B1520 (outline-free dark mono)


def mono_palette(base: Dict[str, RGBA], colour: RGBA) -> Dict[str, RGBA]:
    """Keep transparency and replace every opaque colour with one colour."""
    return {
        key: ((0, 0, 0, 0) if value[3] == 0 else colour)
        for key, value in base.items()
    }


CONDITIONS = (
    "CLEAR",
    "PARTLY_CLOUDY",
    "CLOUDY",
    "FOG",
    "DRIZZLE",
    "RAIN",
    "HEAVY_RAIN",
    "SNOW",
    "SLEET",
    "HAIL",
    "THUNDER",
    "WIND",
    "UNKNOWN",
)

# 16x16 placeholder pixel maps. Key is "<CONDITION>_day" or "<CONDITION>_night".
# PLACEHOLDER ART: replace with real exports using the same file names.
WEATHER_ICONS: Dict[str, List[str]] = {
    "CLEAR_day": [
        ".......YY.......",
        ".......YY.......",
        "..YY........YY..",
        "..YY........YY..",
        "......yYYY......",
        ".....yYYYYY.....",
        "....yYYYYYYo....",
        "YY..yYYYYYYo..YY",
        "YY..YYYYYYYo..YY",
        "....YYYYYYYo....",
        ".....YYYYYYo....",
        "......YYYYo.....",
        "..YY........YY..",
        "..YY........YY..",
        ".......YY.......",
        ".......YY.......",
    ],
    "CLEAR_night": [
        "................",
        "................",
        ".......MMMM.S...",
        ".....MMMM.......",
        "....MMM.........",
        "...MMMm...S.....",
        "..MMMm..........",
        "..MMm...........",
        "..MMm......S....",
        "..MMM...........",
        "...MMMm.........",
        "....MMMMM.......",
        ".....MMMMMM.....",
        ".......MMMMM....",
        "................",
        "................",
    ],
    "PARTLY_CLOUDY_day": [
        ".......YY.......",
        ".......YY.......",
        "..YY........YY..",
        "..YY.yYYY...YY..",
        "....yYYYYY......",
        "...YYYYYYYo.....",
        "..YYYYYYYYoWWW..",
        "..YYYYYYYoWWWWW.",
        "...YYYYo.WWWWWWW",
        "....ooo.WWWWWWWW",
        "........WWWWWWWW",
        ".......wwwwwwwww",
        "........wwwwwww.",
        "................",
        "................",
        "................",
    ],
    "PARTLY_CLOUDY_night": [
        "................",
        ".......MMM......",
        ".....MMM.....S..",
        "....MMM.........",
        "...MMm..........",
        "..MMm...........",
        "..MMm....WWW....",
        "..MMm..WWWWWWW..",
        "..MMM.WWWWWWWWW.",
        "...MMmWWWWWWWWWW",
        "...MMMMWWWWWWWWW",
        "....MMMMwwwwwwww",
        ".....MMMMMwwwww.",
        ".......MMMMM....",
        "................",
        "................",
    ],
    "CLOUDY_day": [
        "................",
        "................",
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..wwwwwwwwwwww..",
        "....wwwwwwww....",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
    ],
    "FOG_day": [
        "................",
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..wwwwwwwwwwww..",
        "................",
        "..FFFFFFFFFFFF..",
        ".FFFFFFFFFFFFFF.",
        "...FFFFFFFFFF...",
        ".FFFFFFFFFFFFFF.",
        "....FFFFFFFF....",
        "..FFFFFFFFFFFF..",
        "................",
        "................",
    ],
    "DRIZZLE_day": [
        "................",
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..wwwwwwwwwwww..",
        "....wwwwwwww....",
        "................",
        ".....b....b.....",
        "................",
        "...b....b....b..",
        "................",
        ".....b....b.....",
        "................",
        "................",
    ],
    "RAIN_day": [
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..wwwwwwwwwwww..",
        "...wwwwwwwwww...",
        "................",
        "....b...b...b...",
        "....B...B...B...",
        ".....B...B...B..",
        ".....B...B...B..",
        "......b...b...b.",
        "......B...B...B.",
        "................",
    ],
    "HEAVY_RAIN_day": [
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..dddddddddddd..",
        "....dddddddd....",
        "................",
        "...R..R..R..R...",
        "...B..B..B..B...",
        "...R..R..R..R...",
        "...B..B..B..B...",
        "..R..R..R..R....",
        "..B..B..B..B....",
        "..R..R..R..R....",
        "..B..B..B..B....",
    ],
    "SNOW_day": [
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..wwwwwwwwwwww..",
        "....wwwwwwww....",
        "................",
        "....N......N....",
        "...NNN....NNN...",
        "....N......N....",
        "................",
        ".....N..N..N....",
        "................",
        "................",
    ],
    "SLEET_day": [
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..wwwwwwwwwwww..",
        "....wwwwwwww....",
        "................",
        "....B...N...B...",
        "....B..NNN..B...",
        "....B...N...B...",
        ".....b..N..b....",
        ".....N..N..N....",
        "......B...B.....",
        "................",
    ],
    "HAIL_day": [
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..wwwwwwwwwwww..",
        "....wwwwwwww....",
        "................",
        "....HH....HH....",
        "....HH....HH....",
        "................",
        "......II....II..",
        "......II....II..",
        "................",
        "................",
    ],
    "THUNDER_day": [
        ".....WWWWWW.....",
        "...WWWWWWWWWW...",
        "..WWWWWWWWWWWW..",
        ".WWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWW.",
        "..dddddddddddd..",
        "....dddddddd....",
        ".......LL.......",
        "......LLL.......",
        ".....LLLL.......",
        ".......LL.......",
        "......LLl.......",
        ".....LLl........",
        "....LLLL........",
        ".....ll.........",
        "................",
    ],
    "WIND_day": [
        "................",
        "................",
        "...VVVVVVVVV....",
        "............VV..",
        "...........VV...",
        "....vvvvvvvvvvv.",
        "................",
        "..VVVVVVVVVVVV..",
        "............VV..",
        "...........VV...",
        "................",
        ".....VVVVVVVV...",
        "...........VV...",
        "............V...",
        "................",
        "................",
    ],
    "UNKNOWN_day": [
        "................",
        "................",
        ".....GGGGGG.....",
        "...GGGGGGGGGG...",
        "..GGGGQQQQGGGG..",
        ".GGGGQGGGGQGGGG.",
        ".GGGGGGGGGQGGGG.",
        ".GGGGGGGGQGGGGG.",
        ".GGGGGGGQQGGGGG.",
        "..ggggggQQgggg..",
        "....gggggggg....",
        "................",
        "................",
        "................",
        "................",
        "................",
    ],
}

# 8x8 metric placeholder pixel maps (product placeholders, pixel grid, hard edges).
METRIC_ICONS: Dict[str, List[str]] = {
    "feels": [
        "...oo...",
        "...oo...",
        "..oYYo..",
        "..oYYo..",
        "..oYYo..",
        ".oYYYYo.",
        ".oYYYYo.",
        "..oooo..",
    ],
    "humidity": [
        "...BB...",
        "...BB...",
        "..BBBB..",
        "..BbBB..",
        ".BBbBBB.",
        ".BBbBBB.",
        "..BBBB..",
        "...BB...",
    ],
    "precip": [
        "..WWWW..",
        ".WWWWWW.",
        ".wwwwww.",
        "........",
        "..B..B..",
        ".B..B...",
        "..B..B..",
        "........",
    ],
    "pressure": [
        "..dddd..",
        ".d....d.",
        "d...B..d",
        "d...B..d",
        "d...B..d",
        "d..B...d",
        ".d.B..d.",
        "..dddd..",
    ],
    "uv": [
        "...YY...",
        ".Y.YY.Y.",
        "..YYYY..",
        "YYooooYY",
        "YYooooYY",
        "..YYYY..",
        ".Y.YY.Y.",
        "...YY...",
    ],
}

# The file name is where the wind comes from; the arrow is where it blows.
# Base arrows for wind from north (points down) and north-east (points down
# left); the other six directions are exact 90-degree rotations.
WIND_N = [
    "...vv...",
    "...vv...",
    "...VV...",
    "...VV...",
    "VV.VV.VV",
    ".VVVVVV.",
    "..VVVV..",
    "...VV...",
]
WIND_NE = [
    "......vv",
    ".....vv.",
    "....VV..",
    "...VV...",
    "..VV....",
    "VVV.....",
    "VV......",
    "VVV.....",
]


def rotate_cw(rows: List[str]) -> List[str]:
    size = len(rows)
    return [
        "".join(rows[size - 1 - x][y] for x in range(size))
        for y in range(size)
    ]


def build_wind_maps() -> Dict[str, List[str]]:
    maps: Dict[str, List[str]] = {}
    cardinal = WIND_N
    for name in ("wind_n", "wind_e", "wind_s", "wind_w"):
        maps[name] = cardinal
        cardinal = rotate_cw(cardinal)
    diagonal = WIND_NE
    for name in ("wind_ne", "wind_se", "wind_sw", "wind_nw"):
        maps[name] = diagonal
        diagonal = rotate_cw(diagonal)
    return maps


def validate_pixel_map(name: str, rows: List[str], palette: Dict[str, RGBA]) -> None:
    size = len(rows)
    if size not in (8, 16):
        raise ValueError(f"{name}: expected 8 or 16 rows, got {size}")
    for y, line in enumerate(rows):
        if len(line) != size:
            raise ValueError(
                f"{name}: row {y} has length {len(line)}, expected {size}: {line!r}"
            )
        unknown = sorted(set(line) - set(palette))
        if unknown:
            raise ValueError(f"{name}: row {y} has unknown palette chars {unknown}")


def render_pixel_map(rows: List[str], palette: Dict[str, RGBA]) -> Image.Image:
    size = len(rows)
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    pixels = image.load()
    for y, line in enumerate(rows):
        for x, char in enumerate(line):
            pixels[x, y] = palette[char]
    return image


def save_icon(image: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    info = PngImagePlugin.PngInfo()
    info.add_text(
        "Comment",
        "PLACEHOLDER icon generated by scripts/gen_placeholder_icons.py; "
        "replace with a real export under the same file name.",
    )
    image.save(path, format="PNG", pnginfo=info)


def save_preview(images: List[Tuple[str, Image.Image]], path: Path) -> None:
    """Write a review contact sheet (nearest-neighbour on a dark grid)."""
    cell = 96
    label_h = 18
    cols = 6
    rows = (len(images) + cols - 1) // cols
    margin = 12
    gap = 10
    bg = (11, 21, 32, 255)
    cell_bg = (14, 27, 42, 255)
    width = margin * 2 + cols * cell + (cols - 1) * gap
    height = margin * 2 + rows * (cell + label_h) + (rows - 1) * gap
    sheet = Image.new("RGBA", (width, height), bg)
    draw = ImageDraw.Draw(sheet)
    for index, (name, image) in enumerate(images):
        col = index % cols
        row = index // cols
        x = margin + col * (cell + gap)
        y = margin + row * (cell + label_h + gap)
        draw.rectangle([x - 1, y - 1, x + cell, y + cell], fill=cell_bg)
        upscaled = image.resize((cell, cell), resample=Image.Resampling.NEAREST)
        sheet.alpha_composite(upscaled, (x, y))
        draw.text((x, y + cell + 3), name, fill=(197, 211, 232, 255))
    path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(path, format="PNG")


def generate_pack(
    out_dir: Path,
    pack_name: str,
    author: str,
    license_id: str,
    palette: Dict[str, RGBA],
    preview: Path,
    write_preview: bool,
) -> None:
    weather_maps: Dict[str, List[str]] = {}
    for condition in CONDITIONS:
        day_key = f"{condition}_day"
        if day_key not in WEATHER_ICONS:
            raise ValueError(f"missing day map for {condition}")
        day_rows = WEATHER_ICONS[day_key]
        night_key = f"{condition}_night"
        night_rows = WEATHER_ICONS.get(night_key, day_rows)
        validate_pixel_map(day_key, day_rows, palette)
        validate_pixel_map(night_key, night_rows, palette)
        weather_maps[f"{condition}_day"] = day_rows
        weather_maps[f"{condition}_night"] = night_rows

    metric_maps: Dict[str, List[str]] = dict(METRIC_ICONS)
    metric_maps.update(build_wind_maps())
    for name in sorted(metric_maps):
        validate_pixel_map(name, metric_maps[name], palette)

    pack = {
        "format": "bitweather-iconpack",
        "version": 1,
        "name": pack_name,
        "author": author,
        "license": license_id,
    }
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "pack.json").write_text(
        json.dumps(pack, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )
    print(f"wrote {out_dir / 'pack.json'}")

    preview_items: List[Tuple[str, Image.Image]] = []
    for name in sorted(weather_maps):
        image = render_pixel_map(weather_maps[name], palette)
        path = out_dir / "weather" / f"{name}.png"
        save_icon(image, path)
        preview_items.append((name, image))
        print(f"wrote {path}")

    for name in sorted(metric_maps):
        image = render_pixel_map(metric_maps[name], palette)
        path = out_dir / "metric" / f"{name}.png"
        save_icon(image, path)
        preview_items.append((f"metric/{name}", image))
        print(f"wrote {path}")

    if write_preview:
        save_preview(preview_items, preview)
        print(f"wrote {preview}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--out-dir",
        type=Path,
        default=None,
        help="Output icon pack folder (default: all three built-in asset packs)",
    )
    parser.add_argument(
        "--pack-name",
        default=None,
        help="Value of pack.json name",
    )
    parser.add_argument(
        "--author",
        default="upbox-org",
        help="Value of pack.json author",
    )
    parser.add_argument(
        "--license",
        default="GPL-3.0-or-later",
        help="SPDX license id in pack.json",
    )
    parser.add_argument(
        "--palette",
        choices=("default", "example"),
        default="default",
        help="Palette variant (example uses a distinct mint/pink palette)",
    )
    parser.add_argument(
        "--variant",
        choices=("color", "mono-white", "mono-dark"),
        default=None,
        help="Generated pack variant (default color, white mono or dark mono)",
    )
    parser.add_argument(
        "--preview",
        type=Path,
        default=None,
        help="Contact sheet path (default: docs/screenshots/icons_placeholder_preview.png)",
    )
    parser.add_argument(
        "--no-preview",
        action="store_true",
        help="Do not write the contact sheet.",
    )
    args = parser.parse_args()

    root = Path(__file__).resolve().parent.parent
    default_preview = root / "docs/screenshots/icons_placeholder_preview.png"

    if (
        args.out_dir is None
        and args.pack_name is None
        and args.variant is None
        and args.palette == "default"
        and args.preview is None
    ):
        builtins = [
            (
                root / "app/src/main/assets/iconpack",
                "bitweather default",
                PALETTE,
                default_preview,
            ),
            (
                root / "app/src/main/assets/iconpack-mono",
                "bitweather mono",
                mono_palette(PALETTE, MONO_WHITE),
                root / "docs/screenshots/icons_placeholder_preview_mono.png",
            ),
            (
                root / "app/src/main/assets/iconpack-dark",
                "bitweather dark mono",
                mono_palette(PALETTE, MONO_DARK),
                root / "docs/screenshots/icons_placeholder_preview_dark.png",
            ),
        ]
        for out_dir, name, palette, preview in builtins:
            generate_pack(
                out_dir=out_dir,
                pack_name=name,
                author=args.author,
                license_id=args.license,
                palette=palette,
                preview=preview,
                write_preview=not args.no_preview,
            )
        return

    variant = args.variant
    if variant is None and args.palette == "example":
        palette = EXAMPLE_PALETTE
        default_name = "bitweather default"
        default_preview_path = default_preview
    elif variant == "mono-white":
        palette = mono_palette(PALETTE, MONO_WHITE)
        default_name = "bitweather mono"
        default_preview_path = default_preview.with_name("icons_placeholder_preview_mono.png")
    elif variant == "mono-dark":
        palette = mono_palette(PALETTE, MONO_DARK)
        default_name = "bitweather dark mono"
        default_preview_path = default_preview.with_name("icons_placeholder_preview_dark.png")
    else:
        palette = PALETTE
        default_name = "bitweather default"
        default_preview_path = default_preview

    out_dir = args.out_dir or (root / "app/src/main/assets/iconpack")
    preview = args.preview or default_preview_path
    generate_pack(
        out_dir=out_dir,
        pack_name=args.pack_name or default_name,
        author=args.author,
        license_id=args.license,
        palette=palette,
        preview=preview,
        write_preview=not args.no_preview,
    )


if __name__ == "__main__":
    main()
