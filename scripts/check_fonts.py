#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check assets/fonts.json against the bundled TTF files and font grid output.

Every font in the fixed list must:
* have a TTF file and its OFL licence text next to the font file,
* declare an OFL or OSI licence id,
* pass scripts/check_font_grid.py,
* have gridUnit, upm and nativePx equal to the checker output,
* have monospace equal to whether all required glyph advances are identical.

Usage:
    ~/tools/fonttools-venv/bin/python scripts/check_fonts.py

Prints PASS or FAIL and exits 0 only when every check passes.
"""

from __future__ import annotations

import importlib.util
import json
import os
import sys
from pathlib import Path, PurePosixPath
from typing import Dict, List, Optional, Sequence

from check_font_grid import REQUIRED_CHARS, analyze_font

ROOT = Path(__file__).resolve().parent.parent
ASSET_ROOT = ROOT / "app" / "src" / "main" / "assets"
CATALOG_PATH = ASSET_ROOT / "fonts.json"

REQUIRED_KEYS = (
    "id",
    "name",
    "license",
    "gridUnit",
    "upm",
    "nativePx",
    "monospace",
    "file",
    "licenseFile",
)

OFL_LICENSES = {"OFL-1.1", "OFL-1.0"}
OSI_LICENSES = {
    "0BSD",
    "AFL-3.0",
    "Apache-2.0",
    "Artistic-2.0",
    "BSD-2-Clause",
    "BSD-3-Clause",
    "BSL-1.0",
    "CDDL-1.0",
    "EPL-1.0",
    "GPL-2.0-only",
    "GPL-2.0-or-later",
    "GPL-3.0-only",
    "GPL-3.0-or-later",
    "ISC",
    "LGPL-2.1-only",
    "LGPL-2.1-or-later",
    "LGPL-3.0-only",
    "LGPL-3.0-or-later",
    "MIT",
    "MPL-2.0",
    "Unlicense",
    "Zlib",
}
ALLOWED_LICENSES = OFL_LICENSES | OSI_LICENSES


def _reexec_with_tool_venv(*modules: str) -> None:
    if all(importlib.util.find_spec(module) is not None for module in modules):
        return
    candidate = Path.home() / "tools" / "fonttools-venv" / "bin" / "python"
    if candidate.is_file() and Path(sys.executable).absolute() != candidate.absolute():
        os.execv(
            str(candidate),
            [str(candidate), str(Path(__file__).resolve()), *sys.argv[1:]],
        )


_reexec_with_tool_venv("fontTools")


class Checker:
    def __init__(self) -> None:
        self.failures = 0

    def check(self, ok: bool, message: str) -> bool:
        if ok:
            print(f"PASS: {message}")
        else:
            self.failures += 1
            print(f"FAIL: {message}")
        return ok


def _monospace(font_path: Path) -> bool:
    from fontTools.ttLib import TTFont

    font = TTFont(str(font_path))
    if "fvar" in font:
        # analyze_font instances variable fonts at wght=400; use the same
        # instanced outlines/metrics for the monospace check.
        from check_font_grid import load_static_font

        font, _ = load_static_font(font_path, 400.0)
    cmap = font.getBestCmap() or {}
    hmtx = font["hmtx"]
    advances = []
    seen = set()
    for char in REQUIRED_CHARS:
        glyph = cmap.get(ord(char))
        if glyph is None or glyph in seen:
            continue
        seen.add(glyph)
        advances.append(int(hmtx[glyph][0]))
    return bool(advances) and len(set(advances)) == 1


def _copyright_notices(font_path: Path) -> List[str]:
    from fontTools.ttLib import TTFont

    font = TTFont(str(font_path))
    notices: List[str] = []
    for record in font["name"].names:
        if record.nameID != 0:
            continue
        try:
            value = record.toUnicode()
        except UnicodeDecodeError:
            continue
        value = " ".join(value.split())
        if value and value not in notices:
            notices.append(value)
    return notices


def main(argv: Optional[Sequence[str]] = None) -> int:
    checker = Checker()
    if not CATALOG_PATH.is_file():
        print(f"FAIL: missing {CATALOG_PATH.relative_to(ROOT)}")
        print("FAIL")
        return 1

    try:
        data: Dict[str, object] = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as error:
        print(f"FAIL: cannot parse {CATALOG_PATH.relative_to(ROOT)}: {error}")
        print("FAIL")
        return 1

    if not isinstance(data, dict):
        print("FAIL: fonts.json must contain a JSON object")
        print("FAIL")
        return 1

    default_id = data.get("default")
    fonts = data.get("fonts")
    checker.check(isinstance(default_id, str) and default_id != "", "fonts.json has a default id")
    if not checker.check(
        isinstance(fonts, list) and len(fonts) > 0,
        "fonts.json has a non-empty fonts list",
    ):
        print("FAIL")
        return 1

    ids: List[str] = []
    listed_files = set()
    for index, raw in enumerate(fonts):  # type: ignore[union-attr]
        label = f"fonts[{index}]"
        if not checker.check(isinstance(raw, dict), f"{label} is an object"):
            continue
        entry = raw
        missing = [key for key in REQUIRED_KEYS if key not in entry]
        if not checker.check(not missing, f"{label} has all required keys" + (f" (missing: {', '.join(missing)})" if missing else "")):
            continue

        font_id = entry.get("id")
        name = entry.get("name")
        license_id = entry.get("license")
        grid_unit = entry.get("gridUnit")
        upm = entry.get("upm")
        native_px = entry.get("nativePx")
        monospace = entry.get("monospace")
        file_rel = entry.get("file")
        license_rel = entry.get("licenseFile")
        label = str(font_id) if isinstance(font_id, str) and font_id else label

        checker.check(isinstance(font_id, str) and font_id.strip() != "", f"{label}: id is a non-empty string")
        if isinstance(font_id, str):
            ids.append(font_id)
        checker.check(isinstance(name, str) and name.strip() != "", f"{label}: name is a non-empty string")
        checker.check(
            isinstance(license_id, str) and license_id in ALLOWED_LICENSES,
            f"{label}: license {license_id!r} is an OFL or OSI licence id",
        )
        checker.check(
            type(grid_unit) is int and grid_unit > 1,
            f"{label}: gridUnit is an integer greater than 1",
        )
        checker.check(type(upm) is int and upm > 0, f"{label}: upm is a positive integer")
        checker.check(
            type(native_px) is int and native_px > 1,
            f"{label}: nativePx is an integer greater than 1",
        )
        checker.check(isinstance(monospace, bool), f"{label}: monospace is a boolean")
        if isinstance(grid_unit, int) and isinstance(upm, int) and isinstance(native_px, int):
            checker.check(
                grid_unit * native_px == upm,
                f"{label}: gridUnit * nativePx == upm ({grid_unit} * {native_px} == {upm})",
            )

        font_ok = isinstance(file_rel, str) and file_rel.strip() != ""
        license_ok = isinstance(license_rel, str) and license_rel.strip() != ""
        if not checker.check(font_ok and license_ok, f"{label}: file and licenseFile paths are present"):
            continue
        assert isinstance(file_rel, str) and isinstance(license_rel, str)
        font_rel_path = PurePosixPath(file_rel)
        license_path = PurePosixPath(license_rel)
        checker.check(
            not font_rel_path.is_absolute()
            and ".." not in font_rel_path.parts
            and font_rel_path.suffix.lower() in (".ttf", ".otf"),
            f"{label}: font file {file_rel} is a bundled TTF/OTF path",
        )
        checker.check(
            not license_path.is_absolute()
            and ".." not in license_path.parts
            and license_path.parent == font_rel_path.parent,
            f"{label}: licence text {license_rel} is next to {file_rel}",
        )
        listed_files.add(file_rel)

        font_path = ASSET_ROOT / file_rel
        license_file = ASSET_ROOT / license_rel
        if not checker.check(font_path.is_file(), f"{label}: font file {file_rel} exists"):
            continue
        if checker.check(license_file.is_file(), f"{label}: licence text {license_rel} exists"):
            license_text = license_file.read_text(encoding="utf-8", errors="replace")
            normalized_license = " ".join(license_text.split())
            if isinstance(license_id, str) and license_id in OFL_LICENSES:
                checker.check(
                    "SIL OPEN FONT LICENSE" in license_text.upper(),
                    f"{label}: licence text is the SIL Open Font License",
                )
                notices = _copyright_notices(font_path)
                checker.check(
                    bool(notices)
                    and any(notice in normalized_license for notice in notices),
                    f"{label}: licence text contains the font's own copyright notice",
                )

        result = analyze_font(font_path)
        checker.check(bool(result["passed"]), f"{label}: passes scripts/check_font_grid.py")
        if result["passed"]:
            checker.check(
                result["grid"] == grid_unit,
                f"{label}: gridUnit {grid_unit} matches check output {result['grid']}",
            )
            checker.check(
                result["units_per_em"] == upm,
                f"{label}: upm {upm} matches check output {result['units_per_em']}",
            )
            checker.check(
                result["native_px"] is not None and float(result["native_px"]) == float(native_px),
                f"{label}: nativePx {native_px} matches check output {result['native_px']}",
            )
            actual_monospace = _monospace(font_path)
            checker.check(
                actual_monospace == monospace,
                f"{label}: monospace {str(monospace).lower()} matches TTF advances ({str(actual_monospace).lower()})",
            )

    checker.check(len(ids) == len(set(ids)), "font ids are unique")
    checker.check(
        isinstance(default_id, str) and default_id in ids,
        f"default font id {default_id!r} is in the checked list",
    )
    bundled_fonts = sorted(
        f"fonts/{path.name}"
        for path in (ASSET_ROOT / "fonts").glob("*")
        if path.is_file() and path.suffix.lower() in (".ttf", ".otf")
    )
    checker.check(
        sorted(listed_files) == bundled_fonts,
        "bundled font files match fonts.json entries (no unchecked fonts included)",
    )

    passed = checker.failures == 0
    print("PASS" if passed else "FAIL")
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
