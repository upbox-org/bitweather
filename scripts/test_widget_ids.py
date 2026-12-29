#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-test for check_widget_ids.py: every defect it exists for must be red."""

from __future__ import annotations

import shutil
import sys
import tempfile
from pathlib import Path

import check_widget_ids as check

ROOT = Path(__file__).resolve().parent.parent
LAYOUT = f"{check.MAIN}/res/layout/widget_bitweather.xml"


def copy_sources(target: Path) -> None:
    for part in ("app/widget-ids", f"{check.MAIN}/java", f"{check.MAIN}/res"):
        shutil.copytree(ROOT / part, target / part, ignore=shutil.ignore_patterns("*.png"))


def replace(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    if old not in text:
        raise AssertionError(f"{path.name} has no {old!r} to plant a defect in")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def expect(name: str, problems: list[str], *words: str, count: int = 1) -> None:
    if not words and problems:
        raise AssertionError(f"{name}: expected no problem, got {problems}")
    if words and (len(problems) != count or not all(word in problems[0] for word in words)):
        raise AssertionError(f"{name}: expected {count} problem(s), the first with {words}, got {problems}")
    print(f"PASS: {name}" + (f": {problems[0]}" if words else ""))


def with_defect(name: str, file: str, old: str, new: str, *words: str, count: int = 1) -> None:
    with tempfile.TemporaryDirectory(prefix="bitweather-widget-ids-") as td:
        copy_sources(Path(td))
        replace(Path(td) / file, old, new)
        expect(name, check.check_sources(Path(td)), *words, count=count)


def main() -> int:
    stable = check.read_stable(ROOT)
    column = f"0x{stable['id/tap_forecast_d0']:08x}"
    layout = f"0x{stable['layout/widget_bitweather']:08x}"
    expect("the repository", check.check_sources(ROOT))
    with_defect("comments and spacing are no change", LAYOUT, "    <ImageView", "<!-- note -->\n\n  <ImageView")
    with_defect("changed layout with its old number", LAYOUT, 'android:padding="4dp"', 'android:padding="5dp"',
                "changed but its number did not", f"0x{stable['layout/widget_bitweather'] + 1:08x}")
    with_defect("widget id without a number", check.STABLE, f"org.upbox.weatherwidget:id/tap_forecast_d0 = {column}\n", "",
                "id/tap_forecast_d0", "missing")
    with_defect("number moved without a new line", check.STABLE, layout, "0x7f0801ff", "must have the number", layout)
    with_defect("number used twice", check.STABLE, column, f"0x{stable['id/widget_root']:08x}", "used twice")
    with_defect("another layout for the launcher", f"{check.MAIN}/res/xml/bitweather_widget_info.xml",
                "@layout/widget_bitweather", "@layout/spinner_item",
                "layout/spinner_item", "missing", count=2)  # no fixed number and no checksum

    # The form of "aapt2 dump resources"; the real tool runs in check.sh.
    dump = "Package name=org.upbox.weatherwidget id=7f\n" + "".join(
        f"    resource 0x{number:08x} {name}\n      () (id)\n" for name, number in stable.items()
    )
    expect("APK with the fixed numbers", check.check_numbers(stable, check.parse_dump(dump), "app.apk"))
    moved = dump.replace(f"{column} id/tap_forecast_d0", "0x7f0600a4 id/tap_forecast_d0")
    expect("APK with a moved number", check.check_numbers(stable, check.parse_dump(moved), "app.apk"),
           "id/tap_forecast_d0", "0x7f0600a4", column)
    gone = dump.replace(f"{column} id/tap_forecast_d0", f"{column} id/other")
    expect("APK without the name", check.check_numbers(stable, check.parse_dump(gone), "app.apk"), "no number")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except AssertionError as error:
        print(f"FAIL: {error}")
        sys.exit(1)
