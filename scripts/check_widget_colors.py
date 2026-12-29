#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that widget screenshots contain only exact palette colours.

Every pixel in the widget area must be one of:
  * the wallpaper colour (the dominant background colour of the crop),
  * the text colour of the state,
  * the text outline colour (pure black or white) and the icon outline colour
    (the contrast colour chosen for the active icon pack), or
  * a colour of the active icon pack, read from its opaque PNG pixels.

Any other colour means the widget was captured during an animation or the
launcher scaled the bitmap, which blends the pixel art. Both are defects for a
pixel widget.

Usage:
  check_widget_colors.py [--goldens] [NAME ...]
  check_widget_colors.py --source DIR --bounds DIR [NAME ...]
"""
from __future__ import annotations

import argparse
import collections
import json
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import screenshots_diff as diff  # noqa: E402

GOLDENS = ROOT / "screenshots" / "maestro"
REGIONS = GOLDENS / "regions.json"
ASSETS = ROOT / "app" / "src" / "main" / "assets"
PACK_DIRS = {
    "default": ASSETS / "iconpack",
    "mono": ASSETS / "iconpack-mono",
    "dark": ASSETS / "iconpack-dark",
}
WHITE = (255, 255, 255)
BLACK = (0, 0, 0)
AMBER = (255, 209, 102)
HEX_123ABC = (18, 58, 188)
STYLE_TEXT_COLORS = {
    "style_settings_preset_amber.png": AMBER,
    "style_settings_invalid_kept.png": AMBER,
    "style_settings_hex_123abc.png": HEX_123ABC,
    "style_settings_outline.png": HEX_123ABC,
    "style_settings_outline_off.png": HEX_123ABC,
}
STYLE_OUTLINE_OFF = {"style_settings_outline_off.png"}


def _paeth(a: int, b: int, c: int) -> int:
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    if pb <= pc:
        return b
    return c


def _read_rgba_png(data: bytes, label: str) -> tuple[int, int, bytes]:
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"{label}: not a PNG")
    pos = 8
    width = height = bit_depth = color_type = interlace = 0
    idat = bytearray()
    while pos + 8 <= len(data):
        length, chunk_type = struct.unpack(">I4s", data[pos:pos + 8])
        pos += 8
        chunk = data[pos:pos + length]
        pos += length + 4
        if chunk_type == b"IHDR":
            width, height, bit_depth, color_type, _, _, interlace = struct.unpack(
                ">IIBBBBB", chunk
            )
        elif chunk_type == b"IDAT":
            idat += chunk
        elif chunk_type == b"IEND":
            break
    if bit_depth != 8 or interlace != 0 or color_type != 6:
        raise ValueError(
            f"{label}: expected non-interlaced 8-bit RGBA PNG "
            f"(got bit depth {bit_depth}, color type {color_type}, interlace {interlace})"
        )
    raw = zlib.decompress(bytes(idat))
    stride = width * 4
    rows = bytearray(height * stride)
    previous = bytearray(stride)
    offset = 0
    for y in range(height):
        filter_type = raw[offset]
        offset += 1
        line = bytearray(raw[offset:offset + stride])
        offset += stride
        if filter_type == 1:
            for i in range(4, stride):
                line[i] = (line[i] + line[i - 4]) & 0xFF
        elif filter_type == 2:
            for i in range(stride):
                line[i] = (line[i] + previous[i]) & 0xFF
        elif filter_type == 3:
            for i in range(stride):
                left = line[i - 4] if i >= 4 else 0
                line[i] = (line[i] + ((left + previous[i]) >> 1)) & 0xFF
        elif filter_type == 4:
            for i in range(stride):
                left = line[i - 4] if i >= 4 else 0
                up = previous[i]
                up_left = previous[i - 4] if i >= 4 else 0
                line[i] = (line[i] + _paeth(left, up, up_left)) & 0xFF
        elif filter_type != 0:
            raise ValueError(f"{label}: unsupported PNG filter {filter_type}")
        rows[y * stride:(y + 1) * stride] = line
        previous = line
    return width, height, bytes(rows)


_PACK_COLOR_CACHE: dict[str, set[tuple[int, int, int]]] = {}


def pack_colors(pack: str) -> set[tuple[int, int, int]]:
    if pack in _PACK_COLOR_CACHE:
        return _PACK_COLOR_CACHE[pack]
    colors: set[tuple[int, int, int]] = set()
    for path in sorted(PACK_DIRS[pack].rglob("*.png")):
        width, height, rgba = _read_rgba_png(path.read_bytes(), str(path))
        assert width and height
        for i in range(0, len(rgba), 4):
            if rgba[i + 3] != 0:
                colors.add((rgba[i], rgba[i + 1], rgba[i + 2]))
    _PACK_COLOR_CACHE[pack] = colors
    return colors


def _luminance(color: tuple[int, int, int]) -> float:
    def linear(channel: int) -> float:
        value = channel / 255.0
        return (
            value / 12.92
            if value <= 0.04045
            else ((value + 0.055) / 1.055) ** 2.4
        )

    return (
        0.2126 * linear(color[0])
        + 0.7152 * linear(color[1])
        + 0.0722 * linear(color[2])
    )


def contrast_color(text_color: tuple[int, int, int]) -> tuple[int, int, int]:
    luminance = _luminance(text_color)
    with_white = 1.05 / (luminance + 0.05)
    with_black = (luminance + 0.05) / 0.05
    return WHITE if with_white >= with_black else BLACK


def contrast_color_for(colors: set[tuple[int, int, int]]) -> tuple[int, int, int]:
    if not colors:
        return BLACK
    worst_with_white = float("inf")
    worst_with_black = float("inf")
    for color in colors:
        luminance = _luminance(color)
        worst_with_white = min(worst_with_white, 1.05 / (luminance + 0.05))
        worst_with_black = min(worst_with_black, (luminance + 0.05) / 0.05)
    return WHITE if worst_with_white >= worst_with_black else BLACK


def state_palette(
    name: str, colors: collections.Counter
) -> tuple[set[tuple[int, int, int]], tuple[int, int, int]]:
    filename = Path(name).name
    text = STYLE_TEXT_COLORS.get(filename, WHITE)
    outline_off = filename in STYLE_OUTLINE_OFF
    if "_pack_mono" in filename:
        pack = "mono"
    elif "_pack_dark" in filename:
        pack = "dark"
    else:
        pack = "default"
    wallpaper = max(colors.items(), key=lambda item: (item[1], item[0]))[0]
    allowed = {wallpaper, text} | pack_colors(pack)
    if not outline_off:
        allowed.add(contrast_color(text))
        allowed.add(contrast_color_for(pack_colors(pack)))
    return allowed, wallpaper


def check_image(
    name: str, width: int, height: int, rgb: bytes
) -> tuple[list[tuple[tuple[int, int, int], int]], int]:
    if len(rgb) != width * height * 3:
        raise ValueError(
            f"{name}: RGB buffer size {len(rgb)} does not match {width}x{height}"
        )
    colors = collections.Counter(
        (rgb[i], rgb[i + 1], rgb[i + 2]) for i in range(0, len(rgb), 3)
    )
    allowed, _wallpaper = state_palette(name, colors)
    bad = [
        (color, count)
        for color, count in colors.items()
        if color not in allowed
    ]
    bad.sort(key=lambda item: (-item[1], item[0]))
    return bad, len(colors)


def failure_text(
    name: str,
    bad: list[tuple[tuple[int, int, int], int]],
    total_colors: int,
) -> str:
    sample = ", ".join(f"{color}x{count}" for color, count in bad[:5])
    if len(bad) > 5:
        sample += f", ... ({len(bad) - 5} more)"
    return (
        "FAIL: blended colours, captured during an animation or scaled: "
        f"{name} has {len(bad)} blended of {total_colors} colours: {sample}"
    )


def check_goldens(names: list[str]) -> int:
    regions = json.loads(REGIONS.read_text(encoding="utf-8"))
    widget_names = sorted(
        name for name, meta in regions.items() if meta.get("kind") == "widget"
    )
    if names:
        wanted = set(names)
        widget_names = [name for name in widget_names if name in wanted]
    failures = 0
    checked = 0
    for name in widget_names:
        path = GOLDENS / name
        if not path.is_file():
            print(f"FAIL: missing widget reference {name}")
            failures += 1
            continue
        width, height, rgb = diff.read_png(path)
        bad, total_colors = check_image(name, width, height, rgb)
        checked += 1
        if bad:
            print(failure_text(name, bad, total_colors))
            failures += 1
        else:
            print(f"PASS: exact colours {name} ({total_colors} colours)")
    if checked == 0 and failures == 0:
        print("FAIL: no widget reference image selected")
        return 1
    if failures:
        print(f"FAIL: {failures} widget reference(s) contain blended colours")
        return 1
    print(f"PASS: widget reference colours exact ({checked} images)")
    return 0


def check_captures(source: Path, bounds_dir: Path, names: list[str]) -> int:
    if not names:
        regions = json.loads(REGIONS.read_text(encoding="utf-8"))
        names = sorted(
            name
            for name, meta in regions.items()
            if meta.get("kind") == "widget"
        )
    failures = 0
    checked = 0
    skipped = 0
    for name in names:
        try:
            meta = diff.load_bounds(bounds_dir, name)
        except (FileNotFoundError, ValueError) as exc:
            print(f"FAIL: {exc}")
            failures += 1
            continue
        if meta.get("kind") != "widget":
            skipped += 1
            continue
        path = source / name
        if not path.is_file():
            print(f"FAIL: missing widget capture {path}")
            failures += 1
            continue
        width, height, rgb = diff.read_png(path)
        try:
            crop_w, crop_h, crop_rgb = diff.crop_rgb(rgb, width, height, meta["rect"])
        except ValueError as exc:
            print(f"FAIL: {name}: {exc}")
            failures += 1
            continue
        bad, total_colors = check_image(name, crop_w, crop_h, crop_rgb)
        checked += 1
        if bad:
            print(failure_text(name, bad, total_colors))
            failures += 1
        else:
            print(f"PASS: exact colours {name} ({total_colors} colours)")
    if failures:
        print(f"FAIL: {failures} widget capture(s) contain blended colours")
        return 1
    if checked == 0:
        print(f"PASS: no widget captures to check ({skipped} non-widget skipped)")
    else:
        print(
            f"PASS: widget capture colours exact ({checked} images, "
            f"{skipped} non-widget skipped)"
        )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--goldens", action="store_true")
    parser.add_argument("--source")
    parser.add_argument("--bounds")
    parser.add_argument("names", nargs="*")
    args = parser.parse_args()
    if args.source or args.bounds:
        if not args.source or not args.bounds:
            parser.error("--source and --bounds must be given together")
        return check_captures(Path(args.source), Path(args.bounds), args.names)
    return check_goldens(args.names)


if __name__ == "__main__":
    sys.exit(main())
