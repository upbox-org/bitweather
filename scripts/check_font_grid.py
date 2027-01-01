#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that a font's used glyph outlines lie exactly on a pixel grid.

The pixel grid unit is the greatest common divisor (GCD) of all absolute
coordinates of the outline points (on-curve and off-curve, including
decomposed composite glyphs) of the used glyphs.  A candidate passes only if:

* every one of the 84 required characters (digits, A-Z, a-z, umlauts and
  ß, degree, punctuation, accents) is present with a non-empty outline,
* every point coordinate is an integer,
* the grid unit is greater than 1 (a 1-unit grid is just the trivial integer
  lattice and is not a pixel font),
* unitsPerEm is an exact multiple of the grid unit, so the native pixel size
  ``unitsPerEm / grid`` is a whole number,
* 100% of the points of all used glyphs are multiples of the grid unit, and
* every used glyph's advance width is also a multiple of the grid unit.

Variable fonts are instanced first (default weight axis value 400, or the
nearest in-range value) before their outlines are inspected.

Usage:
    ~/tools/fonttools-venv/bin/python scripts/check_font_grid.py [FONT.ttf ...]

With no arguments every bundled font in app/src/main/assets/fonts/ is checked
and its grid unit, upm and native px size must match the entry in
app/src/main/assets/fonts.json. The script prints the grid unit and native px
size for every font and exits 0 only when every checked font passes.
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import math
import os
import sys
from functools import reduce
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Tuple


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


_reexec_with_tool_venv("fontTools")

try:
    from fontTools.pens.recordingPen import DecomposingRecordingPen
    from fontTools.ttLib import TTFont
    from fontTools.varLib.instancer import instantiateVariableFont
except ImportError as exc:  # pragma: no cover - help text for humans
    raise SystemExit(
        "fontTools is required. Install it user-locally, e.g. in "
        "~/tools/fonttools-venv: `pip install --no-input fonttools`."
    ) from exc


REQUIRED_CHARS = (
    "0123456789"
    "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    "abcdefghijklmnopqrstuvwxyz"
    "äöüÄÖÜß"
    "°:./-,%+'"
    "éèçñåø"
)

ROOT = Path(__file__).resolve().parent.parent
ASSET_ROOT = ROOT / "app" / "src" / "main" / "assets"
FONT_DIR = ASSET_ROOT / "fonts"
CATALOG_PATH = ASSET_ROOT / "fonts.json"


def default_font_paths() -> List[Path]:
    fonts = sorted(FONT_DIR.glob("*.ttf")) + sorted(FONT_DIR.glob("*.otf"))
    if not fonts:
        raise SystemExit(f"No font found in {FONT_DIR}")
    return fonts


def catalog_entries() -> Dict[str, Dict[str, object]]:
    if not CATALOG_PATH.is_file():
        return {}
    data = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    entries: Dict[str, Dict[str, object]] = {}
    for entry in data.get("fonts", []):
        if not isinstance(entry, dict):
            continue
        file_rel = entry.get("file")
        if isinstance(file_rel, str):
            entries[file_rel] = entry
    return entries


def check_catalog_entry(result: Dict[str, object], entry: Dict[str, object]) -> None:
    """A bundled font must match the grid and nativePx declared in fonts.json."""
    failures = result["failures"]
    assert isinstance(failures, list)
    native = result["native_px"]
    declared_native = entry.get("nativePx")
    if native is None or float(native) != float(declared_native):
        failures.append(
            f"fonts.json nativePx {declared_native} does not match grid check nativePx {native}"
        )
    if result["grid"] != entry.get("gridUnit"):
        failures.append(
            f"fonts.json gridUnit {entry.get('gridUnit')} does not match grid check grid {result['grid']}"
        )
    if result["units_per_em"] != entry.get("upm"):
        failures.append(
            f"fonts.json upm {entry.get('upm')} does not match grid check upm {result['units_per_em']}"
        )
    result["passed"] = not failures


def _record_points(pen_value: Sequence[Tuple[str, Tuple[object, ...]]]) -> List[Tuple[float, float]]:
    points: List[Tuple[float, float]] = []
    for _op, args in pen_value:
        for arg in args:
            if arg is None:
                continue
            if (
                isinstance(arg, tuple)
                and len(arg) == 2
                and all(isinstance(value, (int, float)) for value in arg)
            ):
                points.append((arg[0], arg[1]))
    return points


def load_static_font(path: Path, instance_wght: float) -> Tuple[TTFont, Optional[str]]:
    font = TTFont(str(path))
    if "fvar" not in font:
        return font, None

    axes = {axis.axisTag: axis for axis in font["fvar"].axes}
    location: Dict[str, float] = {}
    for tag, axis in axes.items():
        if tag == "wght":
            location[tag] = min(max(instance_wght, axis.minValue), axis.maxValue)
        else:
            location[tag] = axis.defaultValue
    instanced = instantiateVariableFont(font, location, inplace=False)
    note = "variable font instanced first at " + ", ".join(
        f"{tag}={value:g}" for tag, value in sorted(location.items())
    )
    return instanced, note


def analyze_font(path: Path, instance_wght: float = 400.0) -> Dict[str, object]:
    font, instance_note = load_static_font(path, instance_wght)
    units_per_em = int(font["head"].unitsPerEm)
    cmap = font.getBestCmap() or {}
    glyph_set = font.getGlyphSet()
    hmtx = font["hmtx"]

    missing: List[str] = []
    empty: List[str] = []
    unique_glyphs: Dict[str, str] = {}
    all_points: List[Tuple[float, float]] = []
    advances: List[int] = []

    for char in REQUIRED_CHARS:
        codepoint = ord(char)
        glyph_name = cmap.get(codepoint)
        if glyph_name is None or glyph_name not in glyph_set:
            missing.append(char)
            continue
        if glyph_name not in unique_glyphs:
            unique_glyphs[glyph_name] = char
            pen = DecomposingRecordingPen(glyph_set)
            glyph_set[glyph_name].draw(pen)
            glyph_points = _record_points(pen.value)
            if not glyph_points:
                empty.append(char)
            else:
                all_points.extend(glyph_points)
                advances.append(int(hmtx[glyph_name][0]))

    non_integer = [
        point for point in all_points
        if float(point[0]) != int(point[0]) or float(point[1]) != int(point[1])
    ]
    integer_points = [] if non_integer else [
        (int(x), int(y)) for x, y in all_points
    ]

    grid = 0
    if integer_points:
        all_values = [abs(value) for point in integer_points for value in point if value != 0]
        if all_values:
            grid = reduce(math.gcd, all_values)

    on_grid = 0
    if grid > 0:
        for x, y in integer_points:
            if x % grid == 0 and y % grid == 0:
                on_grid += 1

    advances_on_grid = 0
    if grid > 0:
        for advance in advances:
            if advance % grid == 0:
                advances_on_grid += 1

    native_px: Optional[float] = None
    native_px_integer = False
    if grid > 0:
        native_px = units_per_em / grid
        native_px_integer = units_per_em % grid == 0

    failures: List[str] = []
    if missing:
        failures.append("missing required characters: " + "".join(missing))
    if empty:
        failures.append("empty outlines for required characters: " + "".join(empty))
    if non_integer:
        failures.append(f"{len(non_integer)} point coordinates are not integers")
    if grid <= 0:
        failures.append("no outline points found")
    elif grid <= 1:
        failures.append(
            "grid unit is 1 (trivial integer lattice, not a pixel grid); "
            f"native px would be {units_per_em:g}"
        )
    if grid > 1:
        if not native_px_integer:
            failures.append(
                f"unitsPerEm {units_per_em} is not a multiple of grid unit {grid}"
            )
        if integer_points and on_grid != len(integer_points):
            failures.append(
                f"only {on_grid}/{len(integer_points)} points lie on grid {grid}"
            )
        if len(advances) != len(unique_glyphs):
            failures.append(
                f"only {len(advances)}/{len(unique_glyphs)} used glyphs have metrics"
            )
        elif advances_on_grid != len(advances):
            failures.append(
                f"only {advances_on_grid}/{len(advances)} advance widths lie on grid {grid}"
            )
    if missing or empty or not integer_points:
        failures.append("100% of required glyph points could not be checked")

    passed = not failures
    return {
        "path": path,
        "instance_note": instance_note,
        "units_per_em": units_per_em,
        "missing": missing,
        "empty": empty,
        "required_count": len(REQUIRED_CHARS),
        "unique_glyph_count": len(unique_glyphs),
        "point_count": len(all_points),
        "on_grid": on_grid,
        "grid": grid,
        "native_px": native_px,
        "native_px_integer": native_px_integer,
        "advance_count": len(advances),
        "advances_on_grid": advances_on_grid,
        "non_integer": non_integer,
        "failures": failures,
        "passed": passed,
    }


def print_result(result: Dict[str, object]) -> None:
    path = result["path"]
    print(f"Font: {path}")
    if result["instance_note"]:
        print(f"  {result['instance_note']}")
    print(f"  unitsPerEm: {result['units_per_em']}")
    missing = result["missing"]
    empty = result["empty"]
    print(
        f"  required glyphs: {result['required_count'] - len(missing)}/"
        f"{result['required_count']} present, {len(empty)} empty, "
        f"{result['unique_glyph_count']} unique glyphs"
    )
    point_count = int(result["point_count"])
    on_grid = int(result["on_grid"])
    percentage = (100.0 * on_grid / point_count) if point_count else 0.0
    print(f"  outline points checked: {point_count}")
    print(f"  points on grid: {on_grid}/{point_count} ({percentage:.4f}%)")
    grid = int(result["grid"])
    native_px = result["native_px"]
    print(f"  grid unit: {grid} font units")
    if native_px is None:
        print("  native px size: n/a (unitsPerEm / grid = n/a)")
    else:
        native_str = f"{native_px:g}"
        print(
            f"  native px size: {native_str} "
            f"(unitsPerEm / grid = {result['units_per_em']} / {grid} = {native_px:g})"
        )
    print(
        f"  advance widths on grid: {result['advances_on_grid']}/"
        f"{result['advance_count']}"
    )
    if result["failures"]:
        for failure in result["failures"]:
            print(f"  reason: {failure}")
    if result["passed"]:
        print("  RESULT: PASS")
    else:
        print("  RESULT: FAIL")


def main(argv: Optional[Sequence[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "fonts",
        nargs="*",
        type=Path,
        help="Font files to check (default: all fonts in app/src/main/assets/fonts)",
    )
    parser.add_argument(
        "--instance-wght",
        type=float,
        default=400.0,
        help="Weight used when instancing a variable font (default: 400)",
    )
    args = parser.parse_args(argv)

    bundled = not args.fonts
    paths = args.fonts or default_font_paths()
    catalog = catalog_entries() if bundled else {}
    results = []
    for path in paths:
        if not path.is_file():
            print(f"Font: {path}")
            print("  RESULT: FAIL")
            print(f"OVERALL: FAIL")
            return 1
        result = analyze_font(path, args.instance_wght)
        if bundled:
            entry = catalog.get(f"fonts/{path.name}")
            if entry is None:
                result["failures"].append(
                    f"bundled font fonts/{path.name} is missing from fonts.json"
                )
                result["passed"] = False
            else:
                check_catalog_entry(result, entry)
        print_result(result)
        results.append(result)
        print()

    passed = bool(results) and all(result["passed"] for result in results)
    print("PASS" if passed else "FAIL")
    return 0 if passed else 1


if __name__ == "__main__":
    sys.exit(main())
