#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Generate bitweather's built-in and example icon packs (format v1).

Every icon is an RGBA pixel map expanded with Pillow. The output is
deterministic: the same inputs always produce the same PNG bytes. The colour
pack uses the approved colour art maps and palette; the white mono, dark mono
and example packs use the older placeholder maps and carry a PNG Comment chunk
marking them as placeholders.

With no arguments it writes the three placeholder-based built-in packs:
- default colour pack: app/src/main/assets/iconpack/
- white one-colour mono pack: app/src/main/assets/iconpack-mono/
- outline-free dark one-colour mono pack: app/src/main/assets/iconpack-dark/
Each contains pack.json, 26 weather PNGs (16x16) and 13 metric PNGs (8x8).

The approved colour art is based on "Pixel Weather, Particles & Overlays" by
Riclmbr (itch.io), released under CC0 1.0; additional icons were drawn for
bitweather. The original archive is not in this repository.

Usage:
    ~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py

For one explicit variant or the committed example pack (distinct mint/pink
palette, old placeholder maps):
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

# Shared placeholder palette for mono, dark mono and example packs (docs/ICONS.md).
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
# mono and dark mono packs while keeping the same placeholder pixel maps.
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

# Mono built-in variants: the older placeholder pixel maps reduced to one opaque colour.
MONO_WHITE: RGBA = (255, 255, 255, 255)  # #FFFFFF
MONO_DARK: RGBA = (11, 21, 32, 255)      # #0B1520 (outline-free dark mono)
COLOUR_ART_AUTHOR = "upbox-org, based on art by Riclmbr"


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
        "..WW....",
        "..WW.ww.",
        "..WW....",
        "..oo.ww.",
        "..oo....",
        ".oooo.w.",
        ".oYoo...",
        "..oo....",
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


# Approved art for the built-in colour pack only, converted from the approved
# PNGs to pixel maps with their own palette. The mono, dark mono and example
# packs keep the placeholder pixel maps and palette above. The original art's
# built-in dark outline is absent because the widget draws its own outline.
ART_PALETTE: Dict[str, RGBA] = {
    ".": (0, 0, 0, 0),
    "A": (74, 176, 240, 255),  # #4AB0F0
    "B": (102, 110, 136, 255),  # #666E88
    "C": (142, 152, 176, 255),  # #8E98B0
    "D": (142, 152, 200, 255),  # #8E98C8
    "E": (164, 174, 196, 255),  # #A4AEC4
    "F": (168, 212, 248, 255),  # #A8D4F8
    "G": (184, 192, 212, 255),  # #B8C0D4
    "H": (184, 192, 228, 255),  # #B8C0E4
    "I": (207, 214, 230, 255),  # #CFD6E6
    "J": (207, 232, 255, 255),  # #CFE8FF
    "K": (212, 220, 236, 255),  # #D4DCEC
    "L": (230, 192, 105, 255),  # #E6C069
    "M": (232, 244, 255, 255),  # #E8F4FF
    "N": (240, 74, 58, 255),  # #F04A3A
    "O": (244, 168, 42, 255),  # #F4A82A
    "P": (255, 154, 138, 255),  # #FF9A8A
    "Q": (255, 200, 58, 255),  # #FFC83A
    "R": (255, 216, 58, 255),  # #FFD83A
    "S": (255, 216, 72, 255),  # #FFD848
    "T": (255, 240, 176, 255),  # #FFF0B0
    "U": (255, 246, 192, 255),  # #FFF6C0
    "V": (255, 255, 255, 255),  # #FFFFFF
}

ART_WEATHER_ICONS: Dict[str, List[str]] = {
    "CLEAR_day": [
        "................",
        "................",
        "........Q.......",
        "........Q.......",
        "....Q.......Q...",
        "......OOOOO.....",
        ".....OOSSSOO....",
        ".....OSUSSSO....",
        "..QQ.OSSSSSO.QQ.",
        ".....OSSSSSO....",
        ".....OOSSSOO....",
        "......OOOOO.....",
        "....Q.......Q...",
        "........Q.......",
        "........Q.......",
        "................",
    ],
    "CLEAR_night": [
        "................",
        "................",
        "......T.....V...",
        "....TT..........",
        "...TTT..........",
        "..LTT...........",
        "..TTT.........V.",
        ".LTTT...........",
        ".LTTTT..........",
        ".LLTTTT....V....",
        "..LTTTTT........",
        "..LLTTTTTTTTT...",
        "...LLTTTTTTT....",
        "....LLLTTTL.....",
        "......LLL.......",
        "................",
    ],
    "CLOUDY_day": [
        "................",
        "................",
        "......III.......",
        ".....IIIII......",
        "..EIIIIIIIIEE...",
        "..IIIIIIIIIIE...",
        "..IIIIIIVVVII...",
        "..EEEEEVVVVVE...",
        "..EEKVVVVVVVVKK.",
        "....VVVVVVVVVVK.",
        "....VVVVVVVVVVV.",
        "....KKKKKKKKKKK.",
        "....KKKKKKKKKKK.",
        "................",
        "................",
        "................",
    ],
    "CLOUDY_night": [
        "................",
        "................",
        "......III.......",
        ".....IIIII......",
        "..EIIIIIIIIEE...",
        "..IIIIIIIIIIE...",
        "..IIIIIIVVVII...",
        "..EEEEEVVVVVE...",
        "..EEKVVVVVVVVKK.",
        "....VVVVVVVVVVK.",
        "....VVVVVVVVVVV.",
        "....KKKKKKKKKKK.",
        "....KKKKKKKKKKK.",
        "................",
        "................",
        "................",
    ],
    "DRIZZLE_day": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "................",
        "....A...A...A...",
        "................",
        "......A...A.....",
        "................",
        "................",
    ],
    "DRIZZLE_night": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "................",
        "....A...A...A...",
        "................",
        "......A...A.....",
        "................",
        "................",
    ],
    "FOG_day": [
        "................",
        ".......III......",
        "......IIIII.....",
        "...EIIIIIIIIEE..",
        "...IIIIIIIIIIE..",
        "...IIIIIIIIIII..",
        "...EEEEEEEEEEE..",
        "...EEEEEEEEEEE..",
        "................",
        "................",
        "..IIIIIIIIIII...",
        "................",
        "....IIIIIIIIIII.",
        "................",
        ".IIIIIIIIII.....",
        "................",
    ],
    "FOG_night": [
        "................",
        ".......III......",
        "......IIIII.....",
        "...EIIIIIIIIEE..",
        "...IIIIIIIIIIE..",
        "...IIIIIIIIIII..",
        "...EEEEEEEEEEE..",
        "...EEEEEEEEEEE..",
        "................",
        "................",
        "..IIIIIIIIIII...",
        "................",
        "....IIIIIIIIIII.",
        "................",
        ".IIIIIIIIII.....",
        "................",
    ],
    "HAIL_day": [
        "................",
        "................",
        ".......GGG......",
        "......GGGGG.....",
        "...CGGGGGGGGCC..",
        "...GGGGGGGGGGC..",
        "...GGGGGGGGGGG..",
        "...CCCCCCCCCCC..",
        "...CCCCCCCCCCC..",
        "................",
        "...MM.....MM....",
        "...MF.....MF....",
        "......MM....MM..",
        "......MF....MF..",
        "...MM....MM.....",
        "...MF....MF.....",
    ],
    "HAIL_night": [
        "................",
        "................",
        ".......GGG......",
        "......GGGGG.....",
        "...CGGGGGGGGCC..",
        "...GGGGGGGGGGC..",
        "...GGGGGGGGGGG..",
        "...CCCCCCCCCCC..",
        "...CCCCCCCCCCC..",
        "................",
        "...MM.....MM....",
        "...MF.....MF....",
        "......MM....MM..",
        "......MF....MF..",
        "...MM....MM.....",
        "...MF....MF.....",
    ],
    "HEAVY_RAIN_day": [
        "................",
        "................",
        ".......GGG......",
        "......GGGGG.....",
        "...CGGGGGGGGCC..",
        "...GGGGGGGGGGC..",
        "...GGGGGGGGGGG..",
        "...CCCCCCCCCCC..",
        "...CCCCCCCCCCC..",
        "................",
        "....A..A..A..A..",
        "....A..A..A..A..",
        "...A..A..A..A...",
        "...A..A..A..A...",
        "..A..A..A..A....",
        "................",
    ],
    "HEAVY_RAIN_night": [
        "................",
        "................",
        ".......GGG......",
        "......GGGGG.....",
        "...CGGGGGGGGCC..",
        "...GGGGGGGGGGC..",
        "...GGGGGGGGGGG..",
        "...CCCCCCCCCCC..",
        "...CCCCCCCCCCC..",
        "................",
        "....A..A..A..A..",
        "....A..A..A..A..",
        "...A..A..A..A...",
        "...A..A..A..A...",
        "..A..A..A..A....",
        "................",
    ],
    "PARTLY_CLOUDY_day": [
        "......Q.........",
        "......Q.........",
        "..Q.......Q.....",
        "...Q.OOO.Q......",
        "....OSSSO.......",
        "...OSUSSSO......",
        "QQ.OSSSSSO.QQ...",
        "...OSSSSVVV.....",
        "....OSSVVVVV....",
        "...QKVVVVVVVVKK.",
        "..Q.VVVVVVVVVVK.",
        "....VVVVVVVVVVV.",
        "....KKKKKKKKKKK.",
        "....KKKKKKKKKKK.",
        "................",
        "................",
    ],
    "PARTLY_CLOUDY_night": [
        "................",
        "................",
        "................",
        "...TT...........",
        "...TT...........",
        "..TTT...........",
        "..TTT...........",
        "..TTTT..HHH.....",
        "...TTTTHHHHH....",
        "...TDHHHHHHHHDD.",
        "....HHHHHHHHHHD.",
        "....HHHHHHHHHHH.",
        "....DDDDDDDDDDD.",
        "....DDDDDDDDDDD.",
        "................",
        "................",
    ],
    "RAIN_day": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "....A...A...A...",
        "....A...A...A...",
        "................",
        "......A...A.....",
        "......A...A.....",
        "................",
    ],
    "RAIN_night": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "....A...A...A...",
        "....A...A...A...",
        "................",
        "......A...A.....",
        "......A...A.....",
        "................",
    ],
    "SLEET_day": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "....V......A....",
        "...VVV.....A....",
        "....V...V.......",
        "...A...VVV..A...",
        "...A....V...A...",
        "................",
    ],
    "SLEET_night": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "....V......A....",
        "...VVV.....A....",
        "....V...V.......",
        "...A...VVV..A...",
        "...A....V...A...",
        "................",
    ],
    "SNOW_day": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "....V.......V...",
        "...VVV.....VVV..",
        "....V...V...V...",
        ".......VVV......",
        "........V.......",
        "................",
    ],
    "SNOW_night": [
        "................",
        "................",
        ".......VVV......",
        "......VVVVV.....",
        "...KVVVVVVVVKK..",
        "...VVVVVVVVVVK..",
        "...VVVVVVVVVVV..",
        "...KKKKKKKKKKK..",
        "...KKKKKKKKKKK..",
        "................",
        "....V.......V...",
        "...VVV.....VVV..",
        "....V...V...V...",
        ".......VVV......",
        "........V.......",
        "................",
    ],
    "THUNDER_day": [
        "................",
        ".......CCC......",
        "......CCCCC.....",
        "...BCCCCCCCCBB..",
        "...CCCCCCCCCCB..",
        "...CCCCCCCCCCC..",
        "...BBBBBBBBBBB..",
        "...BBBBBBBBBBB..",
        "................",
        "........RR......",
        "....A..RR...A...",
        "....A.RRRR..A...",
        "........RR......",
        ".......RR.......",
        "......RR........",
        "......R.........",
    ],
    "THUNDER_night": [
        "................",
        ".......CCC......",
        "......CCCCC.....",
        "...BCCCCCCCCBB..",
        "...CCCCCCCCCCB..",
        "...CCCCCCCCCCC..",
        "...BBBBBBBBBBB..",
        "...BBBBBBBBBBB..",
        "................",
        "........RR......",
        "....A..RR...A...",
        "....A.RRRR..A...",
        "........RR......",
        ".......RR.......",
        "......RR........",
        "......R.........",
    ],
    "UNKNOWN_day": [
        "................",
        "................",
        ".......GGG......",
        "......GGGGG.....",
        "...CGGGGGGGGCC..",
        "...GGGGGGGGGGC..",
        "...GGGGGGGGGGG..",
        "...CCCCCCCCCCC..",
        "...CCCCCCCCCCC..",
        "................",
        ".......VV.......",
        "......V..V......",
        ".........V......",
        "........V.......",
        "................",
        "........V.......",
    ],
    "UNKNOWN_night": [
        "................",
        "................",
        ".......GGG......",
        "......GGGGG.....",
        "...CGGGGGGGGCC..",
        "...GGGGGGGGGGC..",
        "...GGGGGGGGGGG..",
        "...CCCCCCCCCCC..",
        "...CCCCCCCCCCC..",
        "................",
        ".......VV.......",
        "......V..V......",
        ".........V......",
        "........V.......",
        "................",
        "........V.......",
    ],
    "WIND_day": [
        "................",
        "............J...",
        "............J...",
        "...........J....",
        ".JJJJJJJJJJ.....",
        "...............V",
        "...............V",
        "..............V.",
        ".VVVVVVVVVVVVV..",
        "..........J.....",
        "..........J.....",
        ".........J......",
        ".JJJJJJJJ.......",
        "................",
        "................",
        "................",
    ],
    "WIND_night": [
        "................",
        "............J...",
        "............J...",
        "...........J....",
        ".JJJJJJJJJJ.....",
        "...............V",
        "...............V",
        "..............V.",
        ".VVVVVVVVVVVVV..",
        "..........J.....",
        "..........J.....",
        ".........J......",
        ".JJJJJJJJ.......",
        "................",
        "................",
        "................",
    ],
}

ART_METRIC_ICONS: Dict[str, List[str]] = {
    "feels": [
        "..VV....",
        "..VV.KK.",
        "..VV....",
        "..NN.KK.",
        "..NN....",
        ".NNNN.K.",
        ".NPNN...",
        "..NN....",
    ],
    "humidity": [
        "...AA...",
        "...AA...",
        "..AAAA..",
        "..AMAA..",
        ".AAMAAA.",
        ".AAMAAA.",
        "..AAAA..",
        "...AA...",
    ],
    "precip": [
        "..VVVV..",
        ".VVVVVV.",
        ".KKKKKK.",
        "........",
        "..A..A..",
        "..A..A..",
        "........",
        "....A...",
    ],
    "pressure": [
        "..EEEE..",
        ".E....E.",
        "E...N..E",
        "E...N..E",
        "E...N..E",
        "E..N...E",
        ".E.N..E.",
        "..EEEE..",
    ],
    "uv": [
        "...QQ...",
        ".Q.QQ.Q.",
        "..SSSS..",
        "QQSUUSQQ",
        "QQSUUSQQ",
        "..SSSS..",
        ".Q.QQ.Q.",
        "...QQ...",
    ],
    "wind_e": [
        "...M....",
        "..MM....",
        ".MM.....",
        "MMMMMMAA",
        "MMMMMMAA",
        ".MM.....",
        "..MM....",
        "...M....",
    ],
    "wind_n": [
        "...AA...",
        "...AA...",
        "...MM...",
        "...MM...",
        "MM.MM.MM",
        ".MMMMMM.",
        "..MMMM..",
        "...MM...",
    ],
    "wind_ne": [
        "......AA",
        ".....AA.",
        "....MM..",
        "...MM...",
        "..MM....",
        "MMM.....",
        "MM......",
        "MMM.....",
    ],
    "wind_nw": [
        "A.......",
        "AA......",
        ".AM.....",
        "..MM....",
        "...MM...",
        "....MM.M",
        ".....MMM",
        ".....MMM",
    ],
    "wind_s": [
        "...MM...",
        "..MMMM..",
        ".MMMMMM.",
        "MM.MM.MM",
        "...MM...",
        "...MM...",
        "...AA...",
        "...AA...",
    ],
    "wind_se": [
        "MMM.....",
        "MMM.....",
        "M.MM....",
        "...MM...",
        "....MM..",
        ".....MA.",
        "......AA",
        ".......A",
    ],
    "wind_sw": [
        ".....MMM",
        "......MM",
        ".....MMM",
        "....MM..",
        "...MM...",
        "..MM....",
        ".AA.....",
        "AA......",
    ],
    "wind_w": [
        "....M...",
        "....MM..",
        ".....MM.",
        "AAMMMMMM",
        "AAMMMMMM",
        ".....MM.",
        "....MM..",
        "....M...",
    ],
}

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


def save_icon(image: Image.Image, path: Path, *, placeholder: bool = True) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    if not placeholder:
        image.save(path, format="PNG")
        return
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
    *,
    art: bool = False,
) -> None:
    weather_source = ART_WEATHER_ICONS if art else WEATHER_ICONS
    weather_maps: Dict[str, List[str]] = {}
    for condition in CONDITIONS:
        day_key = f"{condition}_day"
        if day_key not in weather_source:
            raise ValueError(f"missing day map for {condition}")
        day_rows = weather_source[day_key]
        night_key = f"{condition}_night"
        night_rows = weather_source.get(night_key, day_rows)
        validate_pixel_map(day_key, day_rows, palette)
        validate_pixel_map(night_key, night_rows, palette)
        weather_maps[f"{condition}_day"] = day_rows
        weather_maps[f"{condition}_night"] = night_rows

    if art:
        metric_maps: Dict[str, List[str]] = dict(ART_METRIC_ICONS)
    else:
        metric_maps = dict(METRIC_ICONS)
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
        json.dumps(pack, indent=2, ensure_ascii=False) + ("" if art else "\n"),
        encoding="utf-8",
    )
    print(f"wrote {out_dir / 'pack.json'}")

    preview_items: List[Tuple[str, Image.Image]] = []
    for name in sorted(weather_maps):
        image = render_pixel_map(weather_maps[name], palette)
        path = out_dir / "weather" / f"{name}.png"
        save_icon(image, path, placeholder=not art)
        preview_items.append((name, image))
        print(f"wrote {path}")

    for name in sorted(metric_maps):
        image = render_pixel_map(metric_maps[name], palette)
        path = out_dir / "metric" / f"{name}.png"
        save_icon(image, path, placeholder=not art)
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
        help="Output icon pack folder (default: all three placeholder-based built-in asset packs)",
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
        help="Contact sheet path (default: docs/screenshots/icons_colour_preview.png)",
    )
    parser.add_argument(
        "--no-preview",
        action="store_true",
        help="Do not write the contact sheet.",
    )
    args = parser.parse_args()

    root = Path(__file__).resolve().parent.parent
    default_preview = root / "docs/screenshots/icons_colour_preview.png"

    if (
        args.out_dir is None
        and args.pack_name is None
        and args.variant is None
        and args.palette == "default"
        and args.preview is None
    ):
        colour_author = args.author
        if colour_author == "upbox-org":
            colour_author = COLOUR_ART_AUTHOR
        builtins = [
            (
                root / "app/src/main/assets/iconpack",
                "bitweather default",
                colour_author,
                ART_PALETTE,
                default_preview,
                True,
            ),
            (
                root / "app/src/main/assets/iconpack-mono",
                "bitweather mono",
                args.author,
                mono_palette(PALETTE, MONO_WHITE),
                root / "docs/screenshots/icons_placeholder_preview_mono.png",
                False,
            ),
            (
                root / "app/src/main/assets/iconpack-dark",
                "bitweather dark mono",
                args.author,
                mono_palette(PALETTE, MONO_DARK),
                root / "docs/screenshots/icons_placeholder_preview_dark.png",
                False,
            ),
        ]
        for out_dir, name, author, palette, preview, art in builtins:
            generate_pack(
                out_dir=out_dir,
                pack_name=name,
                author=author,
                license_id=args.license,
                palette=palette,
                preview=preview,
                write_preview=not args.no_preview,
                art=art,
            )
        return

    variant = args.variant
    art = False
    author = args.author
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
        palette = ART_PALETTE
        art = True
        if author == "upbox-org":
            author = COLOUR_ART_AUTHOR
        default_name = "bitweather default"
        default_preview_path = default_preview

    out_dir = args.out_dir or (root / "app/src/main/assets/iconpack")
    preview = args.preview or default_preview_path
    generate_pack(
        out_dir=out_dir,
        pack_name=args.pack_name or default_name,
        author=author,
        license_id=args.license,
        palette=palette,
        preview=preview,
        write_preview=not args.no_preview,
        art=art,
    )


if __name__ == "__main__":
    main()
