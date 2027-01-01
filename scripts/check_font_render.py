#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Prove that the pixel font is crisp at its native pixel size.

The script renders the test string with FreeType, hinting off and antialiasing
off (FT_LOAD_TARGET_MONO), once at the font's native pixel size
(unitsPerEm / grid) and once at 4x that size.  Downsampling the 4x render by 4
with nearest-neighbour sampling must equal the native render pixel for pixel.

With no argument it checks every bundled font in app/src/main/assets/fonts/
against the nativePx declared in fonts.json. With an explicit font path it
checks that single file and writes docs/font-preview.png with a readable 4x
sample sheet.

Usage:
    ~/tools/fonttools-venv/bin/python scripts/check_font_render.py [FONT.ttf]

Requires fontTools and freetype-py (and Pillow to save the preview PNG), all
user-local in ~/tools/fonttools-venv.
"""

from __future__ import annotations

import argparse
import importlib.util
import os
import sys
from pathlib import Path
from typing import List, Optional, Sequence, Tuple


def _reexec_with_tool_venv(*modules: str) -> None:
    """Use the documented user-local tooling venv if modules are missing."""
    if all(importlib.util.find_spec(module) is not None for module in modules):
        return
    candidate = Path.home() / "tools" / "fonttools-venv" / "bin" / "python"
    if candidate.is_file() and Path(sys.executable).absolute() != candidate.absolute():
        os.execv(
            str(candidate),
            [str(candidate), str(Path(__file__).resolve()), *sys.argv[1:]],
        )


_reexec_with_tool_venv("freetype", "PIL", "fontTools")

try:
    import freetype
except ImportError as exc:  # pragma: no cover - help text for humans
    raise SystemExit(
        "freetype-py is required. Install it user-locally, e.g. in "
        "~/tools/fonttools-venv: `pip install --no-input freetype-py`."
    ) from exc

from check_font_grid import analyze_font, catalog_entries, default_font_paths

ROOT = Path(__file__).resolve().parent.parent
PREVIEW_PATH = ROOT / "docs" / "font-preview.png"
TEST_STRING = (
    "0123456789 "
    "ABCDEFGHIJKLMNOPQRSTUVWXYZ "
    "abcdefghijklmnopqrstuvwxyz "
    "äöüÄÖÜß "
    "°:./-,%+' "
    "éèçñåø"
)
PREVIEW_LINES = [
    "0123456789 ABCDEFGHIJKLMNOPQRSTUVWXYZ",
    "abcdefghijklmnopqrstuvwxyz äöüÄÖÜß",
    "°:./- Berlin 4°C Hamburg 8°C",
    "Heute 9°/8° Di., 15. Dez. STALE",
    TEST_STRING,
]


class MonoBitmap:
    def __init__(self, width: int, height: int, pixels: bytearray) -> None:
        self.width = width
        self.height = height
        self.pixels = pixels

    def at(self, x: int, y: int) -> int:
        return self.pixels[y * self.width + x]


def _mono_bits(bitmap: freetype.Bitmap, width: int, rows: int, pitch: int) -> List[List[int]]:
    data = bytes(bitmap.buffer)
    result: List[List[int]] = []
    if rows <= 0 or width <= 0:
        return result
    pitch = abs(pitch)
    for row in range(rows):
        row_start = row * pitch
        line = []
        for col in range(width):
            byte = data[row_start + col // 8]
            line.append((byte >> (7 - (col % 8))) & 1)
        result.append(line)
    return result


def render_text_mono(font_path: Path, text: str, pixel_size: int, pad: int) -> MonoBitmap:
    face = freetype.Face(str(font_path))
    face.set_pixel_sizes(0, pixel_size)
    flags = (
        freetype.FT_LOAD_RENDER
        | freetype.FT_LOAD_NO_HINTING
        | freetype.FT_LOAD_NO_BITMAP
        | freetype.FT_LOAD_TARGET_MONO
    )

    glyphs = []
    pen_fixed = 0
    min_x = 0
    max_x = 0
    max_top = 0
    min_bottom = 0
    first = True
    for char in text:
        face.load_char(char, flags)
        slot = face.glyph
        bitmap = slot.bitmap
        if bitmap.pixel_mode != freetype.FT_PIXEL_MODE_MONO:
            raise SystemExit(
                f"FreeType did not return a monochrome bitmap for {char!r}: "
                f"pixel_mode={bitmap.pixel_mode}"
            )
        pen_px = pen_fixed // 64
        left = pen_px + slot.bitmap_left
        top = slot.bitmap_top
        width = bitmap.width
        rows = bitmap.rows
        bits = _mono_bits(bitmap, width, rows, bitmap.pitch)
        glyphs.append((left, top, width, rows, bits))
        if width > 0 and rows > 0:
            if first:
                min_x, max_x = left, left + width
                max_top, min_bottom = top, top - rows
                first = False
            else:
                min_x = min(min_x, left)
                max_x = max(max_x, left + width)
                max_top = max(max_top, top)
                min_bottom = min(min_bottom, top - rows)
        pen_fixed += slot.advance.x

    if first:
        return MonoBitmap(1, 1, bytearray([0]))

    canvas_width = (max_x - min_x) + 2 * pad
    canvas_height = (max_top - min_bottom) + 2 * pad
    x_offset = pad - min_x
    baseline = pad + max_top
    pixels = bytearray(canvas_width * canvas_height)
    for left, top, width, rows, bits in glyphs:
        for row in range(rows):
            dest_y = baseline - top + row
            for col in range(width):
                if bits[row][col]:
                    dest_x = x_offset + left + col
                    pixels[dest_y * canvas_width + dest_x] = 1
    return MonoBitmap(canvas_width, canvas_height, pixels)


def downsample_nearest_4(source: MonoBitmap) -> MonoBitmap:
    width = source.width // 4
    height = source.height // 4
    pixels = bytearray(width * height)
    for y in range(height):
        for x in range(width):
            # Nearest-neighbour sample at the centre of each 4x4 block.
            pixels[y * width + x] = source.at(x * 4 + 2, y * 4 + 2)
    return MonoBitmap(width, height, pixels)


def save_preview(font_path: Path, native_px: int) -> None:
    try:
        from PIL import Image
    except ImportError as exc:  # pragma: no cover - help text for humans
        raise SystemExit(
            "Pillow is required to write docs/font-preview.png. Install it "
            "user-locally, e.g. in ~/tools/fonttools-venv."
        ) from exc

    size = native_px * 4
    pad = 2
    margin = 20
    gap = 12
    background = (11, 21, 32)
    foreground = (244, 247, 251)

    rendered = [
        render_text_mono(font_path, line, size, pad)
        for line in PREVIEW_LINES
    ]
    width = max(margin * 2 + bitmap.width for bitmap in rendered)
    height = margin * 2 + sum(bitmap.height for bitmap in rendered) + gap * (len(rendered) - 1)
    image = Image.new("RGB", (width, height), background)
    pixels = image.load()
    y = margin
    for bitmap in rendered:
        for row in range(bitmap.height):
            for col in range(bitmap.width):
                if bitmap.at(col, row):
                    pixels[margin + col, y + row] = foreground
        y += bitmap.height + gap
    PREVIEW_PATH.parent.mkdir(parents=True, exist_ok=True)
    image.save(PREVIEW_PATH, format="PNG")
    print(f"preview saved: {PREVIEW_PATH}")


def verify_font(
    font_path: Path,
    declared_native_px: Optional[object] = None,
    *,
    write_preview: bool = False,
) -> bool:
    if not font_path.is_file():
        print(f"Font not found: {font_path}")
        print("  RESULT: FAIL")
        return False

    grid_result = analyze_font(font_path)
    print(f"Font: {font_path}")
    if not grid_result["passed"]:
        print("Grid check failed; run scripts/check_font_grid.py first.")
        for failure in grid_result["failures"]:
            print(f"  reason: {failure}")
        print("  RESULT: FAIL")
        return False
    native_px_float = float(grid_result["native_px"])
    native_px = int(round(native_px_float))
    if abs(native_px_float - native_px) > 1e-9:
        print(f"nativePx is not an integer: {native_px_float}")
        print("  RESULT: FAIL")
        return False
    if declared_native_px is not None and float(declared_native_px) != float(native_px):
        print(
            f"fonts.json nativePx {declared_native_px} does not match "
            f"grid check nativePx {native_px}"
        )
        print("  RESULT: FAIL")
        return False

    native = render_text_mono(font_path, TEST_STRING, native_px, pad=1)
    quad = render_text_mono(font_path, TEST_STRING, native_px * 4, pad=4)
    downsampled = downsample_nearest_4(quad)

    print(f"unitsPerEm: {grid_result['units_per_em']}")
    print(f"grid unit: {grid_result['grid']} font units")
    print(f"nativePx: {native_px} (unitsPerEm / grid = {grid_result['units_per_em']} / {grid_result['grid']})")
    print(f"test string: {TEST_STRING!r}")
    print(
        "renderer: FreeType "
        f"{freetype.version()[0]}.{freetype.version()[1]}.{freetype.version()[2]}, "
        "hinting off (FT_LOAD_NO_HINTING), antialias off (FT_LOAD_TARGET_MONO)"
    )
    print(f"native render: {native.width}x{native.height} px, ink pixels={sum(native.pixels)}")
    print(
        f"4x render: {quad.width}x{quad.height} px, ink pixels={sum(quad.pixels)} "
        f"(expected 4x dimensions: {native.width * 4}x{native.height * 4})"
    )
    print(
        f"nearest downsample of 4x render: {downsampled.width}x{downsampled.height} px"
    )

    dimensions_match = quad.width == native.width * 4 and quad.height == native.height * 4
    mismatch = 0
    if dimensions_match and downsampled.width == native.width and downsampled.height == native.height:
        for y in range(native.height):
            for x in range(native.width):
                if downsampled.at(x, y) != native.at(x, y):
                    mismatch += 1
    else:
        mismatch = native.width * native.height
    print(f"mismatched pixels after nearest downsample: {mismatch}")

    passed = dimensions_match and mismatch == 0 and sum(native.pixels) > 0
    if write_preview:
        save_preview(font_path, native_px)
    print("  RESULT: PASS" if passed else "  RESULT: FAIL")
    return passed


def main(argv: Optional[Sequence[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "font",
        nargs="?",
        type=Path,
        default=None,
        help="Font file to check (default: every bundled font in assets/fonts)",
    )
    args = parser.parse_args(argv)

    bundled = args.font is None
    paths = default_font_paths() if bundled else [args.font]
    catalog = catalog_entries() if bundled else {}
    all_passed = True
    for font_path in paths:
        declared = None
        if bundled:
            entry = catalog.get(f"fonts/{font_path.name}")
            if entry is None:
                print(f"Font: {font_path}")
                print("  reason: bundled font is missing from fonts.json")
                print("  RESULT: FAIL")
                all_passed = False
                print()
                continue
            declared = entry.get("nativePx")
        if not font_path.is_file():
            all_passed = False
            print(f"Font not found: {font_path}")
            print("  RESULT: FAIL")
            print()
            continue
        if not verify_font(
            font_path,
            declared,
            write_preview=not bundled,
        ):
            all_passed = False
        print()

    print("PASS" if all_passed else "FAIL")
    return 0 if all_passed else 1


if __name__ == "__main__":
    sys.exit(main())
