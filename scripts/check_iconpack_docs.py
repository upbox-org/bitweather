#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that every file named in docs/ICONPACK_FORMAT.md exists in the example pack.

Usage:
    python3 scripts/check_iconpack_docs.py

Prints PASS or FAIL and exits 0 only when every named file exists.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOC = ROOT / "docs" / "ICONPACK_FORMAT.md"
EXAMPLE = ROOT / "docs" / "examples" / "iconpack-example"

WEATHER_RE = re.compile(r"weather/[A-Z][A-Z0-9_]*_(?:day|night)\.png")
METRIC_RE = re.compile(r"metric/[a-z_]+\.png")
FIXED_NAMES = ("pack.json", "README.md", "LICENSE")


def main() -> int:
    if not DOC.is_file():
        print(f"FAIL: missing {DOC.relative_to(ROOT)}")
        print("FAIL")
        return 1
    if not EXAMPLE.is_dir():
        print(f"FAIL: missing {EXAMPLE.relative_to(ROOT)}")
        print("FAIL")
        return 1
    text = DOC.read_text(encoding="utf-8")
    weather = set(WEATHER_RE.findall(text))
    metric = set(METRIC_RE.findall(text))
    failures = 0
    if len(weather) != 26:
        print(f"FAIL: doc names {len(weather)} weather files, expected 26")
        failures += 1
    if len(metric) != 13:
        print(f"FAIL: doc names {len(metric)} metric files, expected 13")
        failures += 1
    for path in sorted(weather | metric | set(FIXED_NAMES)):
        if path not in text:
            print(f"FAIL: doc does not mention {path}")
            failures += 1
        elif not (EXAMPLE / path).is_file():
            print(f"FAIL: {path} named in doc is missing from {EXAMPLE.relative_to(ROOT)}")
            failures += 1
        else:
            print(f"PASS: {path} exists in the example pack")
    if failures:
        print(f"FAIL ({failures} check(s) failed)")
        print("FAIL")
        return 1
    print("PASS")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
