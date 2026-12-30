#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline proof for the widget palette snap limit and comparisons.

Covers: all committed widget references pass the 8/255 palette check; clean
reference passes; 0.999 scaled and quarter-pixel shifted captures fail; one
3x3 font cell of a letter removed fails; text colour change of 10 in one
channel fails, while a change of 8 passes (the documented known limit); the
snap-only-reference rule accepts the rounded white edge and rejects an exact
wrong palette colour, a pixel 9 away and non-palette differences. Also reports
palette colour pairs closer than 16 per channel.
"""
from __future__ import annotations

import collections
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_widget_colors as colors  # noqa: E402
import screenshots_diff as diff  # noqa: E402
import widget_palette as palette  # noqa: E402

GOLDENS = ROOT / "screenshots" / "maestro"
REGIONS = GOLDENS / "regions.json"
CLEAN_REFERENCE = "style_settings/style_settings_preset_amber.png"


def _pixel(rgb: bytes, width: int, x: int, y: int) -> tuple[int, int, int]:
    i = (y * width + x) * 3
    return rgb[i], rgb[i + 1], rgb[i + 2]


def _set_pixel(out: bytearray, width: int, x: int, y: int, color: tuple[int, int, int]) -> None:
    i = (y * width + x) * 3
    out[i], out[i + 1], out[i + 2] = color


def _sample_bilinear(
    rgb: bytes, width: int, height: int, x: float, y: float
) -> tuple[int, int, int]:
    x0 = int(math.floor(x))
    y0 = int(math.floor(y))
    fx = x - x0
    fy = y - y0
    x1 = min(width - 1, max(0, x0 + 1))
    y1 = min(height - 1, max(0, y0 + 1))
    x0 = min(width - 1, max(0, x0))
    y0 = min(height - 1, max(0, y0))
    p00 = _pixel(rgb, width, x0, y0)
    p10 = _pixel(rgb, width, x1, y0)
    p01 = _pixel(rgb, width, x0, y1)
    p11 = _pixel(rgb, width, x1, y1)
    return tuple(
        int(round(
            p00[c] * (1 - fx) * (1 - fy)
            + p10[c] * fx * (1 - fy)
            + p01[c] * (1 - fx) * fy
            + p11[c] * fx * fy
        ))
        for c in range(3)
    )  # type: ignore[return-value]


def _wallpaper(width: int, height: int, rgb: bytes) -> tuple[int, int, int]:
    counts: collections.Counter = collections.Counter(
        _pixel(rgb, width, x, y)
        for y in range(height)
        for x in range(width)
    )
    return max(counts.items(), key=lambda item: (item[1], item[0]))[0]


def scale_bilinear_099(
    width: int, height: int, rgb: bytes, scale: float = 0.999
) -> bytes:
    wallpaper = _wallpaper(width, height, rgb)
    out = bytearray(bytes(wallpaper) * (width * height))
    out_w = max(1, round(width * scale))
    out_h = max(1, round(height * scale))
    off_x = (width - out_w) // 2
    off_y = (height - out_h) // 2
    for dy in range(out_h):
        src_y = (dy + 0.5) * height / out_h - 0.5
        for dx in range(out_w):
            src_x = (dx + 0.5) * width / out_w - 0.5
            _set_pixel(
                out, width, off_x + dx, off_y + dy,
                _sample_bilinear(rgb, width, height, src_x, src_y),
            )
    return bytes(out)


def shift_quarter_pixel(width: int, height: int, rgb: bytes, dx: float = 0.25) -> bytes:
    wallpaper = _wallpaper(width, height, rgb)
    out = bytearray(len(rgb))
    for y in range(height):
        for x in range(width):
            sx = x - dx
            if sx < 0:
                color = wallpaper
            else:
                color = _sample_bilinear(rgb, width, height, sx, float(y))
            _set_pixel(out, width, x, y, color)
    return bytes(out)


def snap_with_palette(
    width: int, height: int, rgb: bytes, state_palette: frozenset
) -> bytes:
    return palette.snap_rgb_with_palette(rgb, state_palette)


def _assert_same(a: bytes, b: bytes, label: str) -> None:
    equal, changed, total = diff.compare_rgb(a, b)
    if not equal:
        raise AssertionError(f"{label}: expected EQUAL, got {changed}/{total} changed")


def _assert_different(a: bytes, b: bytes, label: str) -> None:
    equal, changed, total = diff.compare_rgb(a, b)
    if equal:
        raise AssertionError(f"{label}: expected DIFFERENT, got EQUAL")


def _assert_mixed(name: str, width: int, height: int, rgb: bytes, label: str) -> int:
    bad, total = colors.check_image(name, width, height, rgb)
    if not bad:
        raise AssertionError(f"{label}: expected mixed colours, got PASS")
    print(f"PASS: {label} fails palette check ({len(bad)} mixed of {total} colours)")
    return len(bad)


def main() -> int:
    regions = json.loads(REGIONS.read_text(encoding="utf-8"))
    widget_names = sorted(
        name for name, meta in regions.items() if meta.get("kind") == "widget"
    )
    close_seen: set[tuple[tuple[int, int, int], tuple[int, int, int], int]] = set()
    for name in widget_names:
        width, height, rgb = diff.read_png(GOLDENS / name)
        bad, total = colors.check_image(name, width, height, rgb)
        if bad:
            raise AssertionError(colors.failure_text(name, bad, total))
        state_palette = palette.palette_for_image(name, width, height, rgb)
        for pair in palette.close_palette_pairs(state_palette):
            close_seen.add(pair)
    for a, b, distance in sorted(close_seen):
        print(
            "NOTE: palette colours closer than 16 per channel "
            f"(a wrong colour can snap to either): {a} and {b} differ by {distance}"
        )
    print(f"PASS: all {len(widget_names)} committed widget references pass the 8/255 check")

    path = GOLDENS / CLEAN_REFERENCE
    width, height, rgb = diff.read_png(path)
    bad, total = colors.check_image(CLEAN_REFERENCE, width, height, rgb)
    if bad:
        raise AssertionError(colors.failure_text(CLEAN_REFERENCE, bad, total))
    state_palette = palette.palette_for_image(CLEAN_REFERENCE, width, height, rgb)
    print(f"PASS: clean reference {CLEAN_REFERENCE} passes palette check ({total} colours)")

    def rule_result(
        mutant: bytes, *, expect_equal: bool, label: str
    ) -> tuple[bool, int, int]:
        equal, changed, total = diff.compare_widget_rgb(mutant, rgb, state_palette)
        if equal != expect_equal:
            expectation = "EQUAL" if expect_equal else "DIFFERENT"
            raise AssertionError(
                f"{label}: expected {expectation} under verify rule, "
                f"got equal={equal} ({changed}/{total} changed px)"
            )
        state = "EQUAL" if equal else "DIFFERENT"
        print(f"PASS: {label} -> {state} under verify rule ({changed}/{total} changed px)")
        return equal, changed, total

    scaled = scale_bilinear_099(width, height, rgb)
    if scaled == rgb:
        raise AssertionError("scaling by 0.999 produced an unchanged image")
    _assert_mixed(CLEAN_REFERENCE, width, height, scaled, "0.999 scaled capture")
    rule_result(scaled, expect_equal=False, label="0.999 scaled capture")

    shifted = shift_quarter_pixel(width, height, rgb)
    _assert_mixed(CLEAN_REFERENCE, width, height, shifted, "quarter-pixel shifted capture")
    rule_result(shifted, expect_equal=False, label="quarter-pixel shifted capture")

    text = palette.AMBER
    cell = None
    for y in range(height - 2):
        for x in range(width - 2):
            if all(_pixel(rgb, width, x + dx, y + dy) == text
                   for dy in range(3) for dx in range(3)):
                cell = (x, y)
                break
        if cell is not None:
            break
    if cell is None:
        raise AssertionError("no 3x3 text cell found in clean reference")
    wallpaper = _wallpaper(width, height, rgb)
    cell_mut = bytearray(rgb)
    cx, cy = cell
    for dy in range(3):
        for dx in range(3):
            _set_pixel(cell_mut, width, cx + dx, cy + dy, wallpaper)
    rule_result(bytes(cell_mut), expect_equal=False, label=f"one 3x3 text cell removed at ({cx},{cy})")

    changed_8 = bytearray(rgb)
    for y in range(height):
        for x in range(width):
            r, g, b = _pixel(rgb, width, x, y)
            if (r, g, b) == text:
                _set_pixel(changed_8, width, x, y, (max(0, r - 8), g, b))
    rule_result(bytes(changed_8), expect_equal=True, label="text colour changed by 8 in one channel (known limit)")

    changed_10 = bytearray(rgb)
    for y in range(height):
        for x in range(width):
            r, g, b = _pixel(rgb, width, x, y)
            if (r, g, b) == text:
                _set_pixel(changed_10, width, x, y, (max(0, r - 10), g, b))
    rule_result(bytes(changed_10), expect_equal=False, label="text colour changed by 10 in one channel")

    # Palette rule: one palette colour within 8 per channel of both the
    # reference and capture pixel is equal; otherwise exact.
    two_name = "style_settings/style_settings_hex_123abc.png"
    tw, th, trgb = diff.read_png(GOLDENS / two_name)
    tp = palette.palette_for_image(two_name, tw, th, trgb)
    rounded = bytearray(trgb)
    for x in (207, 540):
        _set_pixel(rounded, tw, x, 444, (249, 249, 250))
    equal, changed, total = diff.compare_widget_rgb(bytes(rounded), trgb, tp)
    if not equal:
        raise AssertionError(
            f"same white edge rounded to icon colour: expected EQUAL, got {changed}/{total} changed"
        )
    print("PASS: white edge rounded to (249,249,250) is equal (snap only reference)")
    rounded_ref = bytearray(trgb)
    _set_pixel(rounded_ref, tw, 207, 444, (249, 249, 249))
    equal, changed, total = diff.compare_widget_rgb(trgb, bytes(rounded_ref), tp)
    if not equal:
        raise AssertionError(
            f"rounded reference white (249,249,249) vs white capture: expected EQUAL, got {changed}/{total} changed"
        )
    print("PASS: rounded reference white (249,249,249) vs white capture is equal")
    wrong_palette = bytearray(trgb)
    _set_pixel(wrong_palette, tw, 207, 444, (244, 247, 251))
    equal, changed, total = diff.compare_widget_rgb(bytes(wrong_palette), trgb, tp)
    if equal or changed != 1:
        raise AssertionError(
            f"exact wrong palette colour: expected DIFFERENT with 1 changed px, got equal={equal} {changed}/{total}"
        )
    print("PASS: exact wrong palette colour (244,247,251) in place of white fails comparison")
    far = bytearray(trgb)
    _set_pixel(far, tw, 207, 444, (246, 246, 246))
    equal, changed, total = diff.compare_widget_rgb(bytes(far), trgb, tp)
    if equal or changed != 1:
        raise AssertionError(
            f"pixel 9 away from reference: expected DIFFERENT with 1 changed px, got equal={equal} {changed}/{total}"
        )
    print("PASS: pixel 9 away from white fails comparison")
    non_palette_ref = bytes((10, 20, 30)) * 4
    non_palette_src = bytearray(non_palette_ref)
    non_palette_src[4] += 1
    equal, changed, total = diff.compare_widget_rgb(
        bytes(non_palette_src), non_palette_ref, frozenset({(255, 255, 255)})
    )
    if equal or changed != 1:
        raise AssertionError(
            "reference pixel near no palette colour must compare exactly"
        )
    print("PASS: pixel near no palette colour must match exactly")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except AssertionError as exc:
        print(f"FAIL: {exc}")
        sys.exit(1)
