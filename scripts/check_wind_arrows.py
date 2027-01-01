#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that the wind arrow pixels follow the icon pack table.

The file name is where the wind comes from; the arrow points to where the
wind blows. Each arrow is classified from its own opaque pixels: the head has
more ink than the tail, so the ink centroid lies between the bounding box
centre and the arrow head. Uses only the Python standard library (no Pillow).

Usage:
    python3 scripts/check_wind_arrows.py [PACK_DIR ...]
"""

from __future__ import annotations

import struct
import sys
import zlib
from pathlib import Path
from typing import Dict, List, Tuple

ROOT = Path(__file__).resolve().parent.parent

DEFAULT_PACKS = (
    ROOT / "app/src/main/assets/iconpack",
    ROOT / "app/src/main/assets/iconpack-mono",
    ROOT / "app/src/main/assets/iconpack-dark",
    ROOT / "app/src/main/assets/iconpack-syed",
    ROOT / "docs/examples/iconpack-example",
)

# Name -> arrow direction in the table (file name is where the wind comes from).
EXPECTED: Dict[str, str] = {
    "wind_n": "down",
    "wind_ne": "down left",
    "wind_e": "left",
    "wind_se": "up left",
    "wind_s": "up",
    "wind_sw": "up right",
    "wind_w": "right",
    "wind_nw": "down right",
}

DIRECTION_NAMES: Dict[Tuple[int, int], str] = {
    (0, 1): "down",
    (-1, 1): "down left",
    (-1, 0): "left",
    (-1, -1): "up left",
    (0, -1): "up",
    (1, -1): "up right",
    (1, 0): "right",
    (1, 1): "down right",
    (0, 0): "no clear direction",
}

# Offsets of the cardinal arrows are 0.5 px, diagonal ones at least 0.27 px on
# each axis. Anything smaller is treated as no movement on that axis.
AXIS_EPSILON = 0.1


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


def read_rgba(path: Path) -> Tuple[int, int, bytes]:
    """Decode an 8-bit non-interlaced RGBA PNG into packed RGBA bytes."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"{path}: not a PNG")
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
    if bit_depth != 8 or color_type != 6 or interlace != 0:
        raise ValueError(
            f"{path}: expected 8-bit non-interlaced RGBA PNG, "
            f"got bit depth {bit_depth}, colour type {color_type}, interlace {interlace}"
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
            raise ValueError(f"{path}: unsupported PNG filter {filter_type}")
        rows[y * stride:(y + 1) * stride] = line
        previous = line
    return width, height, bytes(rows)


def arrow_direction(path: Path) -> Tuple[str, float, float, int]:
    width, height, rgba = read_rgba(path)
    points: List[Tuple[int, int]] = []
    for y in range(height):
        for x in range(width):
            if rgba[(y * width + x) * 4 + 3] != 0:
                points.append((x, y))
    if not points:
        raise ValueError(f"{path}: no opaque pixels")
    min_x = min(x for x, _ in points)
    max_x = max(x for x, _ in points)
    min_y = min(y for _, y in points)
    max_y = max(y for _, y in points)
    mean_x = sum(x for x, _ in points) / len(points)
    mean_y = sum(y for _, y in points) / len(points)
    dx = mean_x - (min_x + max_x) / 2.0
    dy = mean_y - (min_y + max_y) / 2.0

    def sign(value: float) -> int:
        if value > AXIS_EPSILON:
            return 1
        if value < -AXIS_EPSILON:
            return -1
        return 0

    return DIRECTION_NAMES[(sign(dx), sign(dy))], dx, dy, len(points)


def main(argv: List[str]) -> int:
    packs = [Path(arg) for arg in argv[1:]] if len(argv) > 1 else list(DEFAULT_PACKS)
    failures = 0
    checked = 0
    for pack in packs:
        for name, expected in EXPECTED.items():
            path = pack / "metric" / f"{name}.png"
            rel = path.relative_to(ROOT) if path.is_relative_to(ROOT) else path
            if not path.is_file():
                print(f"FAIL: {rel}: missing wind arrow")
                failures += 1
                continue
            try:
                actual, dx, dy, ink = arrow_direction(path)
            except ValueError as exc:
                print(f"FAIL: {exc}")
                failures += 1
                continue
            checked += 1
            if actual != expected:
                print(
                    f"FAIL: {rel}: ink points {actual}, expected {expected} "
                    f"(offset dx={dx:+.2f} dy={dy:+.2f}, {ink} ink pixels)"
                )
                failures += 1
            else:
                print(
                    f"PASS: {rel}: ink points {actual} "
                    f"(offset dx={dx:+.2f} dy={dy:+.2f})"
                )
    if failures:
        print(f"FAIL: {failures} wind arrow(s) do not follow the table")
        return 1
    print(f"PASS: all {checked} wind arrows follow the table")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
