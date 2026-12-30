#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Palette definitions and GPU-rounding tolerance for widget screenshots.

The emulator's software GPU rounds mixed pixels by at most 8 per channel when
the launcher draws the home page with a matrix that is not a plain
whole-number shift. These resting-state rounding differences are not visible,
so widget comparisons accept a capture pixel when one state palette colour is
within 8/255 per channel of both the reference and the capture pixel (else
exact); settings screens are compared without palette matching.
"""
from __future__ import annotations

import collections
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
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
SNAP_LIMIT = 8
CLOSE_PALETTE_LIMIT = 16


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


# Opaque colours of the old default placeholder maps. The committed Maestro
# references were captured before the approved colour art and are recaptured
# separately; until then they still need the same exact 8/255 palette check.
LEGACY_DEFAULT_COLORS: frozenset[tuple[int, int, int]] = frozenset({
    (11, 21, 32), (47, 127, 191), (78, 168, 222), (143, 168, 192),
    (167, 216, 245), (184, 199, 224), (189, 224, 254), (197, 211, 232),
    (224, 251, 252), (232, 238, 247), (244, 162, 97), (244, 247, 251),
    (255, 183, 3), (255, 209, 102), (255, 243, 176), (255, 255, 255),
})

_PACK_COLOR_CACHE: dict[str, frozenset[tuple[int, int, int]]] = {}


def pack_colors(pack: str) -> frozenset[tuple[int, int, int]]:
    if pack in _PACK_COLOR_CACHE:
        return _PACK_COLOR_CACHE[pack]
    colors: set[tuple[int, int, int]] = set()
    for path in sorted(PACK_DIRS[pack].rglob("*.png")):
        width, height, rgba = _read_rgba_png(path.read_bytes(), str(path))
        assert width and height
        for i in range(0, len(rgba), 4):
            if rgba[i + 3] != 0:
                colors.add((rgba[i], rgba[i + 1], rgba[i + 2]))
    if pack == "default":
        colors |= LEGACY_DEFAULT_COLORS
    result = frozenset(colors)
    _PACK_COLOR_CACHE[pack] = result
    return result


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


def contrast_color_for(colors: set[tuple[int, int, int]] | frozenset[tuple[int, int, int]]) -> tuple[int, int, int]:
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
) -> frozenset[tuple[int, int, int]]:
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
    allowed = {wallpaper, text} | set(pack_colors(pack))
    if not outline_off:
        allowed.add(contrast_color(text))
        allowed.add(contrast_color_for(pack_colors(pack)))
    return frozenset(allowed)


def color_counts(width: int, height: int, rgb: bytes) -> collections.Counter:
    if len(rgb) != width * height * 3:
        raise ValueError(
            f"RGB buffer size {len(rgb)} does not match {width}x{height}"
        )
    return collections.Counter(
        (rgb[i], rgb[i + 1], rgb[i + 2]) for i in range(0, len(rgb), 3)
    )


def palette_for_image(
    name: str, width: int, height: int, rgb: bytes
) -> frozenset[tuple[int, int, int]]:
    return state_palette(name, color_counts(width, height, rgb))


def max_channel_distance(
    a: tuple[int, int, int], b: tuple[int, int, int]
) -> int:
    return max(abs(a[0] - b[0]), abs(a[1] - b[1]), abs(a[2] - b[2]))


def closest_palette_color(
    color: tuple[int, int, int], palette: frozenset[tuple[int, int, int]]
) -> tuple[tuple[int, int, int] | None, int]:
    """Return the nearest palette colour within SNAP_LIMIT and its distance."""
    best: tuple[int, int, int] | None = None
    best_key: tuple[int, int, tuple[int, int, int]] | None = None
    best_distance = SNAP_LIMIT + 1
    for candidate in palette:
        distance = max_channel_distance(color, candidate)
        if distance > SNAP_LIMIT:
            continue
        key = (distance, candidate)
        if best_key is None or key < best_key:
            best = candidate
            best_key = key
            best_distance = distance
    return best, best_distance


def snap_rgb_with_palette(
    rgb: bytes,
    palette: frozenset[tuple[int, int, int]],
    limit: int = SNAP_LIMIT,
) -> bytes:
    """Snap pixels within `limit` per channel of a palette colour to it.

    If a pixel is within the limit of several palette colours the nearest one
    is chosen by per-channel distance, with lexicographic tie-break.
    """
    if not palette:
        return rgb
    cache: dict[int, int] = {}
    out = bytearray(rgb)
    palette_list = tuple(sorted(palette))
    for i in range(0, len(rgb), 3):
        r, g, b = rgb[i], rgb[i + 1], rgb[i + 2]
        key = (r << 16) | (g << 8) | b
        try:
            mapped = cache[key]
        except KeyError:
            best = None
            best_key = None
            for candidate in palette_list:
                dr = abs(r - candidate[0])
                dg = abs(g - candidate[1])
                db = abs(b - candidate[2])
                distance = max(dr, dg, db)
                if distance > limit:
                    continue
                candidate_key = (distance, candidate)
                if best_key is None or candidate_key < best_key:
                    best = candidate
                    best_key = candidate_key
            if best is None:
                mapped = key
            else:
                mapped = (best[0] << 16) | (best[1] << 8) | best[2]
            cache[key] = mapped
        if mapped != key:
            out[i] = (mapped >> 16) & 0xFF
            out[i + 1] = (mapped >> 8) & 0xFF
            out[i + 2] = mapped & 0xFF
    return bytes(out)


def snap_image(
    name: str,
    width: int,
    height: int,
    rgb: bytes,
    limit: int = SNAP_LIMIT,
) -> bytes:
    palette = palette_for_image(name, width, height, rgb)
    return snap_rgb_with_palette(rgb, palette, limit=limit)


def close_palette_pairs(
    palette: frozenset[tuple[int, int, int]],
    limit: int = CLOSE_PALETTE_LIMIT,
) -> list[tuple[tuple[int, int, int], tuple[int, int, int], int]]:
    """Pairs of distinct palette colours closer than `limit` per channel."""
    colors = sorted(palette)
    pairs = []
    for i in range(len(colors)):
        for j in range(i + 1, len(colors)):
            distance = max_channel_distance(colors[i], colors[j])
            if distance < limit:
                pairs.append((colors[i], colors[j], distance))
    return pairs
