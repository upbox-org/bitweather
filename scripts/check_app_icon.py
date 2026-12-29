#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check the app icon as it is in the resources (standard library only).

Starts from the two adaptive icons and reads the drawables they name:
- the drawables are exactly what scripts/gen_app_icon.py writes;
- every coordinate lies on the grid of 3 dp;
- foreground and monochrome stay inside the 66 dp circle that every launcher
  shape shows;
- the monochrome is a drawing of its own in one colour, with at least two
  parts that do not touch, so that a themed icon is not one blob.

Usage: python3 scripts/check_app_icon.py [RES_DIR]
"""

from __future__ import annotations

import re
import sys
from pathlib import Path
from xml.etree import ElementTree

sys.dont_write_bytecode = True
import gen_app_icon  # noqa: E402

ANDROID = "{http://schemas.android.com/apk/res/android}"
CANVAS_DP, GRID_DP, SAFE_RADIUS_DP = 108, 3, 33
TOKEN = re.compile(r"([A-Za-z])|(-?\d+(?:\.\d+)?)")

Points = list[tuple[float, float]]


def polygons(data: str) -> list[Points]:
    """The corners of a path made of straight horizontal and vertical lines."""
    result: list[Points] = []
    x = y = 0.0
    command = ""
    numbers: list[float] = []
    for letter, number in TOKEN.findall(data):
        if letter:
            if letter not in "MhHvVz":
                raise ValueError(f"path command {letter} is not a straight pixel edge")
            command = letter
            if letter == "z":
                x, y = result[-1][0]
            continue
        numbers.append(float(number))
        if command == "M" and len(numbers) < 2:
            continue
        if command == "M":
            x, y = numbers
            result.append([])
        elif command in "hH":
            x = numbers[0] + (x if command == "h" else 0)
        else:
            y = numbers[0] + (y if command == "v" else 0)
        result[-1].append((x, y))
        numbers = []
    return result


class Drawable:
    def __init__(self, path: Path) -> None:
        root = ElementTree.parse(path).getroot()
        scale = CANVAS_DP / float(root.get(f"{ANDROID}viewportWidth", "nan"))
        self.colours = {p.get(f"{ANDROID}fillColor") for p in root.iter("path")}
        self.shapes = [[(x * scale, y * scale) for x, y in polygon]
                       for p in root.iter("path")
                       for polygon in polygons(p.get(f"{ANDROID}pathData", ""))]
        self.points = [point for shape in self.shapes for point in shape]

    def filled(self) -> set[tuple[int, int]]:
        """Filled grid cells, tested at the middle of each cell."""
        cells = set()
        size = CANVAS_DP // GRID_DP
        for row in range(size):
            for column in range(size):
                x, y = (column + 0.5) * GRID_DP, (row + 0.5) * GRID_DP
                winding = 0
                for shape in self.shapes:
                    for (x0, y0), (x1, y1) in zip(shape, shape[1:] + shape[:1]):
                        if x0 == x1 and x0 > x and min(y0, y1) < y < max(y0, y1):
                            winding += 1 if y1 > y0 else -1
                if winding:
                    cells.add((column, row))
        return cells


def count_parts(cells: set[tuple[int, int]]) -> int:
    """Parts with a gap all around, also at the corners."""
    left, parts = set(cells), 0
    while left:
        parts += 1
        todo = [left.pop()]
        while todo:
            x, y = todo.pop()
            around = {(x + i, y + j) for i in (-1, 0, 1) for j in (-1, 0, 1)} & left
            left -= around
            todo.extend(around)
    return parts


def problems(res: Path) -> list[str]:
    found: list[str] = []
    expected = gen_app_icon.drawables()
    for name, text in expected.items():
        path = res / "drawable" / name
        if not path.is_file():
            found.append(f"{name} is missing: run scripts/gen_app_icon.py")
        elif path.read_text(encoding="utf-8") != text:
            found.append(f"{name} is not what scripts/gen_app_icon.py writes")

    layers: dict[str, set[str]] = {"background": set(), "foreground": set(), "monochrome": set()}
    for icon in ("ic_launcher.xml", "ic_launcher_round.xml"):
        root = ElementTree.parse(res / "mipmap-anydpi-v26" / icon).getroot()
        for layer, names in layers.items():
            element = root.find(layer)
            name = "" if element is None else element.get(f"{ANDROID}drawable", "")
            names.add(name)
            if name != f"@drawable/ic_launcher_{layer}":
                found.append(f"{icon}: the {layer} is {name or 'missing'}, "
                             f"not @drawable/ic_launcher_{layer}")

    drawings: dict[str, Drawable] = {}
    for layer, names in layers.items():
        for name in sorted(names):
            path = res / "drawable" / f"{name.removeprefix('@drawable/')}.xml"
            if not name.startswith("@drawable/") or not path.is_file():
                continue
            try:
                drawing = drawings[layer] = Drawable(path)
            except (ValueError, IndexError) as error:
                found.append(f"{layer}: {error}")
                continue
            off_grid = [p for p in drawing.points if p[0] % GRID_DP or p[1] % GRID_DP]
            if off_grid:
                found.append(f"{layer}: {len(off_grid)} corners are off the {GRID_DP} dp grid, "
                             f"first at {off_grid[0]} dp")
            middle = CANVAS_DP / 2
            outside = [p for p in drawing.points
                       if (p[0] - middle) ** 2 + (p[1] - middle) ** 2 > SAFE_RADIUS_DP ** 2]
            if layer != "background" and outside:
                found.append(f"{layer}: {len(outside)} corners are outside the "
                             f"{2 * SAFE_RADIUS_DP} dp circle, first at {outside[0]} dp")

    if "monochrome" in drawings:
        monochrome = drawings["monochrome"]
        if len(monochrome.colours) != 1:
            found.append(f"monochrome: {len(monochrome.colours)} colours instead of one")
        parts = count_parts(monochrome.filled())
        if parts < 2:
            found.append(f"monochrome: {parts} separate part(s), at least 2 are needed")
        front = drawings.get("foreground")
        if front and (front.colours, front.shapes) == (monochrome.colours, monochrome.shapes):
            found.append("monochrome: the same drawing as the foreground")
    return found


def main() -> int:
    res = Path(sys.argv[1]) if len(sys.argv) > 1 else gen_app_icon.RES
    found = problems(res)
    for problem in found:
        print(f"FAIL: app icon: {problem}")
    if not found:
        print("PASS: app icon: matches its script, on the grid, inside the circle, "
              "monochrome in separate parts")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
