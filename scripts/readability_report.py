#!/usr/bin/env python3
"""Informational WCAG contrast report for the committed screenshot goldens.

For every golden PNG in screenshots/roborazzi this prints the minimum WCAG
contrast ratio of text pixels and of icon pixels against the image background.
It reads the committed PNGs with the Python standard library only and never
fails the build; it is a readability signal, not a regression gate.

Usage:
  python3 scripts/readability_report.py [--goldens DIR]
"""
from __future__ import annotations

import argparse
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_GOLDENS = ROOT / "screenshots" / "roborazzi"

# Theme palette used by ConfigActivity (app/src/main/res/values/colors.xml).
SCREEN_TEXT_COLORS = {
    0xFFFFFF,  # app_text
    0x8FA8C0,  # app_muted
    0xFFD166,  # app_accent
}
AMBER = 0xFFD166
WHITE = 0xFFFFFF
BLACK = 0x000000
DARK_PACK_COLOR = 0x0B1520
MONO_PACK_COLOR = 0xFFFFFF


def _paeth(a: int, b: int, c: int) -> int:
    p = a + b - c
    pa = abs(p - a)
    pb = abs(p - b)
    pc = abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    if pb <= pc:
        return b
    return c


def read_png(path: Path) -> tuple[int, int, bytes]:
    """Decode an 8-bit non-interlaced PNG into packed RGB bytes."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"{path}: not a PNG")
    pos = 8
    width = height = bit_depth = color_type = interlace = 0
    palette = b""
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
        elif chunk_type == b"PLTE":
            palette = chunk
        elif chunk_type == b"IDAT":
            idat += chunk
        elif chunk_type == b"IEND":
            break
    if bit_depth != 8 or interlace != 0:
        raise ValueError(
            f"{path}: unsupported PNG (bit depth {bit_depth}, interlace {interlace})"
        )
    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}.get(color_type)
    if channels is None:
        raise ValueError(f"{path}: unsupported PNG color type {color_type}")
    raw = zlib.decompress(bytes(idat))
    stride = width * channels
    rows = bytearray(height * stride)
    previous = bytearray(stride)
    offset = 0
    for y in range(height):
        filter_type = raw[offset]
        offset += 1
        line = bytearray(raw[offset:offset + stride])
        offset += stride
        if filter_type == 1:
            for i in range(channels, stride):
                line[i] = (line[i] + line[i - channels]) & 0xFF
        elif filter_type == 2:
            for i in range(stride):
                line[i] = (line[i] + previous[i]) & 0xFF
        elif filter_type == 3:
            for i in range(stride):
                left = line[i - channels] if i >= channels else 0
                line[i] = (line[i] + ((left + previous[i]) >> 1)) & 0xFF
        elif filter_type == 4:
            for i in range(stride):
                left = line[i - channels] if i >= channels else 0
                up = previous[i]
                up_left = previous[i - channels] if i >= channels else 0
                line[i] = (line[i] + _paeth(left, up, up_left)) & 0xFF
        elif filter_type != 0:
            raise ValueError(f"{path}: unsupported PNG filter {filter_type}")
        rows[y * stride:(y + 1) * stride] = line
        previous = line

    rgb = bytearray(width * height * 3)
    if color_type == 6:
        for i in range(width * height):
            rgb[i * 3:i * 3 + 3] = rows[i * 4:i * 4 + 3]
    elif color_type == 2:
        rgb[:] = rows
    elif color_type == 0:
        for i in range(width * height):
            v = rows[i]
            rgb[i * 3:i * 3 + 3] = bytes((v, v, v))
    elif color_type == 4:
        for i in range(width * height):
            v = rows[i * 2]
            rgb[i * 3:i * 3 + 3] = bytes((v, v, v))
    elif color_type == 3:
        for i in range(width * height):
            index = rows[i] * 3
            rgb[i * 3:i * 3 + 3] = palette[index:index + 3]
    return width, height, bytes(rgb)


def relative_luminance(rgb: int) -> float:
    def linear(channel: int) -> float:
        value = channel / 255.0
        return value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4

    r = (rgb >> 16) & 0xFF
    g = (rgb >> 8) & 0xFF
    b = rgb & 0xFF
    return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)


def contrast_ratio(first: int, second: int) -> float:
    l1 = relative_luminance(first)
    l2 = relative_luminance(second)
    lighter = max(l1, l2)
    darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)


def hex_color(rgb: int) -> str:
    return f"#{rgb:06X}"


def image_colors(width: int, height: int, rgb: bytes) -> tuple[int, set[int]]:
    """Return the corner background color and the set of all pixel colors."""
    background = (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]
    colors: set[int] = set()
    # View the packed RGB bytes as 24-bit triples; step through slices.
    stride = width * 3
    for y in range(height):
        row = rgb[y * stride:(y + 1) * stride]
        for i in range(0, stride, 3):
            colors.add((row[i] << 16) | (row[i + 1] << 8) | row[i + 2])
    return background, colors


def classify_widget(
    name: str,
    background: int,
    colors: set[int],
) -> tuple[set[int], set[int]]:
    """Return (text pixel colors, icon pixel colors) for a widget golden."""
    if "style-black-outline-light" in name or "style-dark-pack-light" in name:
        primary = BLACK
        decoration = WHITE
    else:
        primary = WHITE
        decoration = BLACK
    text_colors = {primary}
    if "_stale" in name:
        text_colors.add(AMBER)
    pixel_colors = colors - {background}
    if "style-mono-pack-dark" in name:
        icon_colors = {MONO_PACK_COLOR} & pixel_colors
    elif "style-dark-pack-light" in name:
        icon_colors = {DARK_PACK_COLOR} & pixel_colors
    elif "rows-all-off" in name:
        # All rows (including every icon) are off; only the brand text remains.
        icon_colors = set()
    else:
        excluded = text_colors | {decoration}
        icon_colors = {color for color in pixel_colors if color not in excluded}
        if background == DARK_PACK_COLOR:
            # The default pack has #0B1520 outline pixels. On a background of
            # the same colour they are invisible, which is exactly the 1.00
            # contrast this report should surface.
            icon_colors.add(DARK_PACK_COLOR)
    text_pixels = text_colors & pixel_colors
    return text_pixels, icon_colors


def min_contrast(colors: set[int], background: int) -> float | None:
    if not colors:
        return None
    return min(contrast_ratio(color, background) for color in colors)


def analyze(path: Path) -> tuple[int, float | None, float | None, int, int]:
    width, height, rgb = read_png(path)
    background, colors = image_colors(width, height, rgb)
    if path.name.startswith("settings_"):
        text_colors = SCREEN_TEXT_COLORS & (colors - {background})
        icon_colors: set[int] = set()
    else:
        text_colors, icon_colors = classify_widget(path.name, background, colors)
    text_contrast = min_contrast(text_colors, background)
    icon_contrast = min_contrast(icon_colors, background)
    return background, text_contrast, icon_contrast, len(text_colors), len(icon_colors)


def format_contrast(value: float | None) -> str:
    return "n/a" if value is None else f"{value:.2f}"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--goldens", default=str(DEFAULT_GOLDENS))
    args = parser.parse_args()
    goldens = Path(args.goldens)
    images = sorted(goldens.glob("*.png"))
    if not images:
        print(f"No golden PNGs found in {goldens}")
        return 0

    print("Informational WCAG contrast report (text and icon pixels vs background)")
    print()
    print(
        f"{'image':<62} {'background':<10} {'min text':>9} {'min icon':>9} "
        f"{'text colors':>11} {'icon colors':>11}"
    )
    print("-" * 118)
    below = []
    for path in images:
        background, text_contrast, icon_contrast, text_count, icon_count = analyze(path)
        print(
            f"{path.name:<62} {hex_color(background):<10} "
            f"{format_contrast(text_contrast):>9} {format_contrast(icon_contrast):>9} "
            f"{text_count:>11} {icon_count:>11}"
        )
        if text_contrast is not None and text_contrast < 3.0:
            below.append((path.name, "text", text_contrast))
        if icon_contrast is not None and icon_contrast < 3.0:
            below.append((path.name, "icon", icon_contrast))

    print()
    if below:
        print("Values below 3.0:")
        for name, kind, value in below:
            print(f"  {name}: {kind} {value:.2f}")
    else:
        print("No text or icon contrast values below 3.0.")
    print()
    print("Information only: this report never fails the build.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
