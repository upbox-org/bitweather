#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check assets/fonts.json against the bundled TTF files and font grid output.

Every font in the fixed list must:
* have a TTF file and its licence text next to the font file,
* declare an OFL or OSI licence id,
* carry the matching licence text and its own copyright notice,
* match the pinned SHA-256 of the font file,
* pass scripts/check_font_grid.py,
* have gridUnit, upm and nativePx equal to the checker output,
* have monospace equal to whether all required glyph advances are identical,
* cover every letter in DRAWABLE_RANGES at normal width or through a needed
  fallback entry (unneeded entries and replaced signs fail).

Usage:
    ~/tools/fonttools-venv/bin/python scripts/check_fonts.py

Prints PASS or FAIL and exits 0 only when every check passes.
"""

from __future__ import annotations

import hashlib
import importlib.util
import json
import os
import re
import statistics
import sys
import unicodedata
from pathlib import Path, PurePosixPath
from typing import Dict, List, Optional, Sequence

from check_font_grid import REQUIRED_CHARS, analyze_font, load_static_font

ROOT = Path(__file__).resolve().parent.parent
ASSET_ROOT = ROOT / "app" / "src" / "main" / "assets"
CATALOG_PATH = ASSET_ROOT / "fonts.json"
DATE_PATTERN_PATH = (
    ROOT / "app" / "src" / "main" / "java" / "org" / "upbox" / "weatherwidget"
    / "data" / "WidgetDatePattern.kt"
)

EXPECTED_SHA256 = {
    "press-start-2p": "034c77f1f05ec89421e4a63f0e3a4ca1ecf852cc6d2bf611f126f275728e017d",
    "micro5": "08a08c0d10129d2ecd869ff2f8914fcbf32487d3cbee3568b2a2957866dfdac8",
    "jersey15": "dbe00479d62bb3b9fcf0d28f88a021ffc4bd7b01d6ad5c6f74b5fa371bb210ed",
    "pixeloid-sans": "6c74e947e13eac61b3199cfe85ae78d3b27865aec4b9b4b39a05d34518d3bb3e",
    "proggyclean": "527d2a443ce051f93f7e77b855609722b8cb220a9f104b4aa037be5c90b71324",
    "monocraft": "c3906e842d1b7e99947abcc5ae3c8b409abf8cefd1006cbba1890f1096e132f2",
    "scientifica": "d7a1f4aca83b2a7c8536a60d39eadf0fe1ff511898d36349caa78b9f8b8ae3f8",
    "tiny5": "588626f2c1b164f55927c0d8123f4bc134651aad7d257da68fc19b0824b0d8fa",
    "ark-pixel-10": "4dc4cd4c4f4017856e3e9b1c1f8d2b5c6f0e84159bacb4729a25cd12f7ee864f",
}

# Letters that do not decompose to their base letters in NFD.
FALLBACK_BASE = {
    "Ł": "L", "ł": "l", "Đ": "D", "đ": "d", "Ħ": "H", "ħ": "h",
    "ı": "i", "Ŋ": "N", "ŋ": "n", "Œ": "OE", "œ": "oe", "Ĳ": "IJ",
    "ĳ": "ij", "ß": "ss", "ẞ": "SS", "Æ": "AE", "æ": "ae", "Ø": "O",
    "ø": "o", "Ð": "D", "ð": "d", "Þ": "TH", "þ": "th",
}


def _drawable_chars() -> List[str]:
    text = DATE_PATTERN_PATH.read_text(encoding="utf-8")
    block = text.split("DRAWABLE_RANGES = listOf(", 1)[1].split(")", 1)[0]
    out: List[str] = []
    for match in re.finditer(r"0x([0-9A-Fa-f]+)\s*\.\.\s*0x([0-9A-Fa-f]+)", block):
        out.extend(chr(code) for code in range(int(match.group(1), 16), int(match.group(2), 16) + 1))
    return out


def _is_letter(char: str) -> bool:
    category = unicodedata.category(char)
    return category.startswith("L") and category != "Lm"


def _fallback_base(char: str) -> Optional[str]:
    if char in FALLBACK_BASE:
        return FALLBACK_BASE[char]
    decomposed = unicodedata.normalize("NFD", char)
    parts = [part for part in decomposed if not unicodedata.combining(part)]
    if parts and len(parts) < len(decomposed):
        return "".join(parts)
    return None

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


# Words that are legal boilerplate rather than the copyright holder's name.
NOTICE_STOPWORDS = {
    "a", "all", "an", "and", "are", "as", "at", "author", "authors", "be",
    "by", "com", "copyright", "font", "for", "from", "github", "gmail",
    "http", "https", "in", "is", "its", "license", "licence", "name", "net",
    "of", "on", "or", "org", "reserved", "rights", "software", "that", "the",
    "this", "to", "version", "with", "www",
}


def _name_tokens(text: str) -> set[str]:
    return set(re.findall(r"[a-z0-9]+", text.lower()))


def _notice_tokens(notice: str) -> set[str]:
    return {
        token
        for token in _name_tokens(notice)
        if len(token) > 1 and not token.isdigit() and token not in NOTICE_STOPWORDS
    }


def _licence_contains_notice(license_text: str, notice: str) -> bool:
    """The notice may differ in punctuation, year or URL spelling from the licence."""
    tokens = _name_tokens(license_text)
    required = _notice_tokens(notice)
    return bool(required) and required.issubset(tokens)


def _check_fallbacks(
    checker: "Checker",
    label: str,
    font_path: Path,
    grid_unit: int,
    raw_fallbacks: object,
    is_monospace: bool,
) -> None:
    if not checker.check(
        isinstance(raw_fallbacks, dict),
        f"{label}: fallbacks is an object of character replacements",
    ):
        return
    assert isinstance(raw_fallbacks, dict)
    fallbacks: Dict[str, str] = {}
    valid_types = True
    for key, value in raw_fallbacks.items():
        if (
            not isinstance(key, str)
            or not isinstance(value, str)
            or len(key) != 1
            or not value
        ):
            checker.check(
                False,
                f"{label}: fallback entry {key!r} maps one character to a non-empty string",
            )
            valid_types = False
            continue
        fallbacks[key] = value
    if not valid_types:
        return

    font, _ = load_static_font(font_path, 400.0)
    cmap = font.getBestCmap() or {}
    hmtx = font["hmtx"]
    ascii_advances = []
    for char in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz":
        glyph = cmap.get(ord(char))
        if glyph is not None:
            ascii_advances.append(hmtx[glyph][0] / grid_unit)
    normal_width = statistics.median(ascii_advances)

    def advance(char: str) -> Optional[float]:
        glyph = cmap.get(ord(char))
        if glyph is None:
            return None
        return hmtx[glyph][0] / grid_unit

    needed: Dict[str, str] = {}
    missing_signs: List[str] = []
    for char in _drawable_chars():
        if char == " ":
            continue
        width = advance(char)
        if not _is_letter(char):
            if width is None:
                missing_signs.append(char)
            continue
        base = _fallback_base(char)
        if width is None:
            needed[char] = "missing"
            continue
        base_width = (
            sum(advance(part) or 0.0 for part in base)
            if base is not None
            else normal_width
        )
        too_wide = (
            width != normal_width
            if is_monospace
            else width > 1.5 * max(base_width, normal_width)
        )
        if too_wide:
            limit = normal_width if is_monospace else 1.5 * max(base_width, normal_width)
            needed[char] = f"width {width:g} exceeds {limit:g}"

    missing_entries = sorted(set(needed) - set(fallbacks))
    unused_entries = sorted(set(fallbacks) - set(needed))
    checker.check(
        not missing_entries,
        f"{label}: every missing or too-wide letter has a fallback"
        + (f" (missing: {''.join(missing_entries)})" if missing_entries else ""),
    )
    checker.check(
        not unused_entries,
        f"{label}: no fallback entry is unneeded"
        + (f" (unneeded: {''.join(unused_entries)})" if unused_entries else ""),
    )
    bad_targets = []
    for source, target in sorted(fallbacks.items()):
        expected = _fallback_base(source)
        if expected is None or target != expected:
            bad_targets.append(f"{source}->{target} expected {expected}")
            continue
        for char in target:
            width = advance(char)
            if width is None or (is_monospace and width != normal_width) or (
                not is_monospace and width > 1.5 * normal_width
            ):
                bad_targets.append(f"{source}->{target}")
                break
    checker.check(
        not bad_targets,
        f"{label}: every fallback target is the right base letter in the same font"
        + (f" (bad targets: {', '.join(bad_targets)})" if bad_targets else ""),
    )
    print(
        f"  {label}: {len(fallbacks)} fallback entries, "
        f"{len(missing_signs)} missing signs ({' '.join(missing_signs) or 'none'})"
    )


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
        if isinstance(font_id, str):
            expected_hash = EXPECTED_SHA256.get(font_id)
            checker.check(expected_hash is not None, f"{label}: SHA-256 is pinned")
            if expected_hash is not None:
                actual_hash = hashlib.sha256(font_path.read_bytes()).hexdigest()
                checker.check(
                    actual_hash == expected_hash,
                    f"{label}: SHA-256 of {file_rel} matches the pinned value"
                    + (f" (actual {actual_hash})" if actual_hash != expected_hash else ""),
                )
        if checker.check(license_file.is_file(), f"{label}: licence text {license_rel} exists"):
            license_text = license_file.read_text(encoding="utf-8", errors="replace")
            normalized_license = " ".join(license_text.split())
            if isinstance(license_id, str) and license_id in OFL_LICENSES:
                checker.check(
                    "SIL OPEN FONT LICENSE" in license_text.upper(),
                    f"{label}: licence text is the SIL Open Font License",
                )
            elif license_id == "MIT":
                checker.check(
                    "Permission is hereby granted, free of charge" in normalized_license
                    and "THE SOFTWARE IS PROVIDED" in license_text,
                    f"{label}: licence text is the MIT License",
                )
            if isinstance(license_id, str) and (license_id in OFL_LICENSES or license_id == "MIT"):
                notices = _copyright_notices(font_path)
                checker.check(
                    bool(notices)
                    and any(_licence_contains_notice(license_text, notice) for notice in notices),
                    f"{label}: licence text contains the font's own copyright notice",
                )

        result = analyze_font(font_path)
        checker.check(bool(result["passed"]), f"{label}: passes scripts/check_font_grid.py")
        if result["passed"]:
            checker.check(
                result["grid"] == grid_unit,
                f"{label}: gridUnit {grid_unit} matches check output {result['grid']}",
            )
            _check_fallbacks(
                checker,
                label,
                font_path,
                grid_unit,
                entry.get("fallbacks", {}),
                bool(monospace),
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
    checker.check(
        set(ids) == set(EXPECTED_SHA256),
        "checked font ids match the pinned SHA-256 list",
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
