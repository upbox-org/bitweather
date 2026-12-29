#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check widget screenshots for colours above the GPU-rounding limit.

The software GPU can round pixels by up to 8 per channel when the launcher
draws its page with a matrix that is not a plain whole-number shift. This is
an invisible resting state. Every pixel in a widget area must be within 8 per
channel of the state palette: wallpaper colour, text colour, text/icon outline
contrast colours, or an opaque colour of the active icon pack PNGs. A colour
further away means the picture was scaled or shifted by part of a pixel.

Usage:
  check_widget_colors.py [--goldens] [NAME ...]
  check_widget_colors.py --source DIR --bounds DIR [NAME ...]
"""
from __future__ import annotations

import argparse
import collections
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import screenshots_diff as diff  # noqa: E402
from widget_palette import (  # noqa: E402
    SNAP_LIMIT,
    max_channel_distance,
    state_palette,
)

GOLDENS = ROOT / "screenshots" / "maestro"
REGIONS = GOLDENS / "regions.json"


def check_image(
    name: str, width: int, height: int, rgb: bytes
) -> tuple[list[tuple[tuple[int, int, int], int, int]], int]:
    if len(rgb) != width * height * 3:
        raise ValueError(
            f"{name}: RGB buffer size {len(rgb)} does not match {width}x{height}"
        )
    colors = collections.Counter(
        (rgb[i], rgb[i + 1], rgb[i + 2]) for i in range(0, len(rgb), 3)
    )
    allowed = state_palette(name, colors)
    bad = []
    for color, count in colors.items():
        distance = min(
            max_channel_distance(color, candidate) for candidate in allowed
        )
        if distance > SNAP_LIMIT:
            bad.append((color, count, distance))
    bad.sort(key=lambda item: (-item[1], -item[2], item[0]))
    return bad, len(colors)


def failure_text(
    name: str,
    bad: list[tuple[tuple[int, int, int], int, int]],
    total_colors: int,
) -> str:
    sample = ", ".join(
        f"{color}x{count} (delta {distance})"
        for color, count, distance in bad[:5]
    )
    if len(bad) > 5:
        sample += f", ... ({len(bad) - 5} more)"
    return (
        "FAIL: mixed colours: the picture was scaled or shifted by part of a "
        f"pixel: {name} has {len(bad)} colour(s) above {SNAP_LIMIT} of "
        f"{total_colors}: {sample}"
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
            print(f"PASS: colours within {SNAP_LIMIT} {name} ({total_colors} colours)")
    if checked == 0 and failures == 0:
        print("FAIL: no widget reference image selected")
        return 1
    if failures:
        print(f"FAIL: {failures} widget reference(s) have mixed colours")
        return 1
    print(f"PASS: widget reference colours within {SNAP_LIMIT} ({checked} images)")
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
            print(f"PASS: colours within {SNAP_LIMIT} {name} ({total_colors} colours)")
    if failures:
        print(f"FAIL: {failures} widget capture(s) have mixed colours")
        return 1
    if checked == 0:
        print(f"PASS: no widget captures to check ({skipped} non-widget skipped)")
    else:
        print(
            f"PASS: widget capture colours within {SNAP_LIMIT} "
            f"({checked} images, {skipped} non-widget skipped)"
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
