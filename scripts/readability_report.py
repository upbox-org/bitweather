#!/usr/bin/env python3
"""Hard WCAG contrast gate for the committed screenshot goldens.

For every golden PNG in screenshots/roborazzi this prints the minimum WCAG
contrast ratio of text and icon elements. The contrast of an element is the
better of its contrast against the image background and its contrast against
its own outline or shadow (when the style has one). Any value below 3.0 fails
the gate with exit status 1.

It reads the committed PNGs with the Python standard library only.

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
MIN_CONTRAST = 3.0


class MissingDecorationError(Exception):
    """Expected outline/shadow pixels are absent from a golden."""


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
    stride = width * 3
    for y in range(height):
        row = rgb[y * stride:(y + 1) * stride]
        for i in range(0, stride, 3):
            colors.add((row[i] << 16) | (row[i + 1] << 8) | row[i + 2])
    return background, colors


def contrast_color(foreground: int) -> int:
    """Same automatic black/white contrast choice as WidgetColor.contrastColor."""
    luminance = relative_luminance(foreground)
    with_white = 1.05 / (luminance + 0.05)
    with_black = (luminance + 0.05) / 0.05
    return WHITE if with_white >= with_black else BLACK


def classify_widget(
    name: str,
    background: int,
    colors: set[int],
) -> tuple[set[int], set[int], set[int], set[int]]:
    """Return (text colors, text decorations, icon colors, icon decorations).

    Goldens composite the widget over a solid background. Text and icon
    colours are known from the golden's style parameters; icon decoration
    colours follow the automatic black/white contrast choice for the pack.
    """
    if "style-black-outline-light" in name:
        text_colors = {BLACK}
        text_decorations = {WHITE}
        icon_pack = "default"
        icon_decorations = {BLACK}
    elif "style-outline-mid-grey" in name:
        text_colors = {WHITE}
        text_decorations = {BLACK}
        icon_pack = "default"
        icon_decorations = {BLACK}
    elif "style-dark-pack-light" in name:
        text_colors = {BLACK}
        text_decorations = {WHITE}
        icon_pack = "dark"
        icon_decorations = {WHITE}
    else:
        text_colors = {WHITE}
        if "_stale" in name:
            text_colors.add(AMBER)
        text_decorations = {BLACK}
        if "style-mono-pack-dark" in name:
            icon_pack = "mono"
            icon_decorations = {BLACK}
        else:
            icon_pack = "default"
            icon_decorations = {BLACK}

    if "rows-all-off" in name:
        icon_colors: set[int] = set()
        icon_decorations = set()
    elif icon_pack == "mono":
        icon_colors = {MONO_PACK_COLOR}
    elif icon_pack == "dark":
        icon_colors = {DARK_PACK_COLOR}
    else:
        excluded = (
            {background}
            | text_colors
            | text_decorations
            | icon_decorations
        )
        icon_colors = {color for color in colors if color not in excluded}
        # The default pack includes pure white; include it even when it matches
        # a white test background (it passes via its own dark outline/shadow).
        icon_colors.add(WHITE)
    return text_colors, text_decorations, icon_colors, icon_decorations


def element_contrast(
    colors: set[int],
    background: int,
    decorations: set[int],
) -> float | None:
    """Contrast of an element: better of background and own outline/shadow."""
    if not colors:
        return None
    worst = float("inf")
    for color in colors:
        candidates = [contrast_ratio(color, background)]
        for decoration in decorations:
            candidates.append(contrast_ratio(color, decoration))
        best = max(candidates)
        if best < worst:
            worst = best
    return worst


def analyze(path: Path) -> tuple[int, float | None, float | None, int, int]:
    width, height, rgb = read_png(path)
    background, colors = image_colors(width, height, rgb)
    if path.name.startswith("settings_"):
        text_colors = SCREEN_TEXT_COLORS
        text_decorations: set[int] = set()
        icon_colors: set[int] = set()
        icon_decorations: set[int] = set()
    else:
        text_colors, text_decorations, icon_colors, icon_decorations = classify_widget(
            path.name,
            background,
            colors,
        )
    if not path.name.startswith("settings_"):
        for kind, decorations in (
            ("text", text_decorations),
            ("icon", icon_decorations),
        ):
            for decoration in decorations:
                if decoration != background and decoration not in colors:
                    raise MissingDecorationError(
                        f"{path.name}: missing expected {kind} outline/shadow "
                        f"colour {hex_color(decoration)}"
                    )
    text_contrast = element_contrast(text_colors, background, text_decorations)
    icon_contrast = element_contrast(icon_colors, background, icon_decorations)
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
        print(f"FAIL: no golden PNGs found in {goldens}")
        return 1

    print("WCAG contrast gate (better of background and own outline/shadow; minimum 3.0)")
    print()
    print(
        f"{'image':<62} {'background':<10} {'min text':>9} {'min icon':>9} "
        f"{'text colors':>11} {'icon colors':>11}"
    )
    print("-" * 118)
    below = []
    for path in images:
        try:
            background, text_contrast, icon_contrast, text_count, icon_count = analyze(path)
        except MissingDecorationError as error:
            print(f"{path.name:<62} MISSING DECORATION: {error}")
            below.append((path.name, "decoration", 0.0))
            continue
        print(
            f"{path.name:<62} {hex_color(background):<10} "
            f"{format_contrast(text_contrast):>9} {format_contrast(icon_contrast):>9} "
            f"{text_count:>11} {icon_count:>11}"
        )
        if text_contrast is not None and text_contrast < MIN_CONTRAST:
            below.append((path.name, "text", text_contrast))
        if icon_contrast is not None and icon_contrast < MIN_CONTRAST:
            below.append((path.name, "icon", icon_contrast))

    print()
    if below:
        print(f"FAIL: values below {MIN_CONTRAST:.1f}:")
        for name, kind, value in below:
            print(f"  {name}: {kind} {value:.2f}")
        print("FAIL")
        return 1
    print(f"PASS: no text or icon contrast values below {MIN_CONTRAST:.1f}.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
