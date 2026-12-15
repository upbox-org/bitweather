#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Generate the placeholder weather icons for bitweather.

Every icon is a hand-authored 16x16 RGBA pixel map expanded with Pillow and
written to app/src/main/res/drawable-nodpi/. The output is deterministic: the
same inputs always produce the same PNG bytes, and the files carry a PNG
Comment chunk marking them as placeholders. Replace the PNGs with Aseprite
exports under the same names without touching app code (see docs/ICONS.md).

Usage:
    ~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py

Requires Pillow (install user-local, e.g. into a venv under ~/tools).
"""

from __future__ import annotations

import argparse
from pathlib import Path
from typing import Dict, Iterable, List, Tuple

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

# 16x16 placeholder pixel maps. One map per Condition day variant plus night
# variants for CLEAR and PARTLY_CLOUDY. PLACEHOLDER ART: replace with real
# Aseprite exports using the same file names.
ICONS: Dict[str, List[str]] = {
    "ic_weather_clear_day": [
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
    "ic_weather_clear_night": [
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
    "ic_weather_partly_cloudy_day": [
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
    "ic_weather_partly_cloudy_night": [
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
    "ic_weather_cloudy_day": [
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
    "ic_weather_fog_day": [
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
    "ic_weather_drizzle_day": [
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
    "ic_weather_rain_day": [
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
    "ic_weather_heavy_rain_day": [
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
    "ic_weather_snow_day": [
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
    "ic_weather_sleet_day": [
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
    "ic_weather_hail_day": [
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
    "ic_weather_thunder_day": [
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
    "ic_weather_wind_day": [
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
    "ic_weather_unknown_day": [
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


def validate_icon(name: str, rows: Iterable[str]) -> List[str]:
    lines = list(rows)
    if len(lines) != 16:
        raise ValueError(f"{name}: expected 16 rows, got {len(lines)}")
    for y, line in enumerate(lines):
        if len(line) != 16:
            raise ValueError(f"{name}: row {y} has length {len(line)}, expected 16")
        unknown = sorted(set(line) - set(PALETTE))
        if unknown:
            raise ValueError(f"{name}: row {y} has unknown palette chars {unknown}")
    return lines


def render_icon(name: str) -> Image.Image:
    rows = validate_icon(name, ICONS[name])
    image = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    pixels = image.load()
    for y, line in enumerate(rows):
        for x, char in enumerate(line):
            pixels[x, y] = PALETTE[char]
    return image


def save_icon(image: Image.Image, path: Path) -> None:
    info = PngImagePlugin.PngInfo()
    info.add_text(
        "Comment",
        "PLACEHOLDER icon generated by scripts/gen_placeholder_icons.py; "
        "replace with Aseprite export under the same file name.",
    )
    # No optimize/compress-level variation between Pillow builds beyond zlib;
    # the pixel maps are the source of truth and are deterministic.
    image.save(path, format="PNG", pnginfo=info)


def save_preview(images: Dict[str, Image.Image], path: Path) -> None:
    """Write a review contact sheet (upscaled 6x on a dark card grid)."""
    scale = 6
    cell_w = 16 * scale
    cell_h = 16 * scale
    label_h = 18
    cols = 5
    rows = (len(images) + cols - 1) // cols
    margin = 12
    gap = 10
    bg = (11, 21, 32, 255)
    cell_bg = (14, 27, 42, 255)
    width = margin * 2 + cols * cell_w + (cols - 1) * gap
    height = margin * 2 + rows * (cell_h + label_h) + (rows - 1) * gap
    sheet = Image.new("RGBA", (width, height), bg)
    draw = ImageDraw.Draw(sheet)
    for index, (name, image) in enumerate(images.items()):
        col = index % cols
        row = index // cols
        x = margin + col * (cell_w + gap)
        y = margin + row * (cell_h + label_h + gap)
        draw.rectangle([x - 1, y - 1, x + cell_w, y + cell_h], fill=cell_bg)
        upscaled = image.resize((cell_w, cell_h), resample=Image.Resampling.NEAREST)
        sheet.alpha_composite(upscaled, (x, y))
        label = name.removeprefix("ic_weather_")
        draw.text((x, y + cell_h + 3), label, fill=(197, 211, 232, 255))
    path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(path, format="PNG")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--out-dir",
        type=Path,
        default=None,
        help="Output directory for the PNGs (default: app/src/main/res/drawable-nodpi)",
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
    out_dir = args.out_dir or (root / "app/src/main/res/drawable-nodpi")
    preview = args.preview or (root / "docs/screenshots/icons_placeholder_preview.png")
    out_dir.mkdir(parents=True, exist_ok=True)

    images: Dict[str, Image.Image] = {}
    for name in sorted(ICONS):
        image = render_icon(name)
        save_icon(image, out_dir / f"{name}.png")
        images[name] = image
        print(f"wrote {out_dir / (name + '.png')}")

    if not args.no_preview:
        save_preview(images, preview)
        print(f"wrote {preview}")


if __name__ == "__main__":
    main()
