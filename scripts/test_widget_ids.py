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
MANIFEST = f"{check.MAIN}/AndroidManifest.xml"
PROVIDER = f"{check.MAIN}/java/org/upbox/weatherwidget/BitweatherWidgetProvider.kt"


def copy_sources(target: Path) -> None:
    for part in ("app/widget-ids", f"{check.MAIN}/java", f"{check.MAIN}/res"):
        shutil.copytree(ROOT / part, target / part, ignore=shutil.ignore_patterns("*.png"))
    for file in ("app/build.gradle.kts", MANIFEST):
        shutil.copy(ROOT / file, target / file)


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


def with_defect(name: str, file: str, old: str, new: str, *words: str, count: int = 1, also: tuple = ()) -> None:
    """[also] are more (file, old, new) for a defect in several places."""
    with tempfile.TemporaryDirectory(prefix="bitweather-widget-ids-") as td:
        copy_sources(Path(td))
        for place in ((file, old, new), *also):
            replace(Path(td) / place[0], *place[1:])
        expect(name, check.check_sources(Path(td)) + check.check_classes(Path(td)), *words, count=count)


def main() -> int:
    stable = check.read_stable(ROOT)
    column = f"0x{stable['id/tap_forecast_d0']:08x}"
    root = f"0x{stable['id/widget_root']:08x}"
    layout = f"0x{stable['layout/widget_bitweather']:08x}"
    expect("the repository", check.check_sources(ROOT) + check.check_classes(ROOT))
    with_defect("comments and spacing are no change", LAYOUT, "    <ImageView", "<!-- note -->\n\n  <ImageView")
    with_defect("changed layout", LAYOUT, 'android:padding="4dp"', 'android:padding="5dp"',
                "OLD views", "Keep the number of the layout", "DEVELOPMENT.md")

    # A new number for the layout, also when both files agree.
    with_defect("layout with a new number", check.STABLE, layout, "0x7f0801ff", "layout/widget_bitweather", "never changes")
    with_defect("layout with a new number in both files", check.STABLE, layout, "0x7f0801ff",
                "must keep", layout, "empty widget", also=((check.VIEWS, layout, "0x7f0801ff"),))

    with_defect("view with a new number", check.STABLE, column, "0x7f0601ff", "id/tap_forecast_d0", "never changes")
    with_defect("view without a number", check.STABLE, f"org.upbox.weatherwidget:id/tap_forecast_d0 = {column}\n", "",
                "id/tap_forecast_d0", "no number")
    with_defect("number used twice", check.STABLE, column, root, "used twice", also=((check.VIEWS, column, root),))
    with_defect("line for a name that is not in the widget", check.STABLE, "org.upbox",
                "org.upbox.weatherwidget:id/other = 0x7f0601ff\norg.upbox", "id/other", "remove the line")
    with_defect("new view without a line", LAYOUT, "    <ImageView", '    <View android:id="@+id/later" />\n\n    <ImageView',
                "id/later is new", count=2)  # and the changed layout
    with_defect("removed view", LAYOUT, 'android:id="@+id/tap_detail_d"', "", "id/tap_detail_d is gone", "setViewVisibility(GONE)", count=2)
    with_defect("view with another type", LAYOUT, "<ImageView", "<TextView", "was of type ImageView and is now TextView", count=2)

    refusal = ("one layout for good", "layout/widget_bitweather", "layout/spinner_item", "refused")
    with_defect("another first layout", f"{check.MAIN}/res/xml/bitweather_widget_info.xml",
                "@layout/widget_bitweather", "@layout/spinner_item", *refusal)
    with_defect("another layout chosen with if", PROVIDER, "context.packageName, R.layout.widget_bitweather",
                "context.packageName, if (nowMillis > 0) R.layout.widget_bitweather else R.layout.spinner_item",
                *refusal)
    with_defect("another layout in a variable", PROVIDER, "val views = RemoteViews(context.packageName, R.layout.widget_bitweather)",
                "val chosen = R.layout.spinner_item\n        val views = RemoteViews(context.packageName, chosen)",
                *refusal)

    for name in check.FIXED_CLASSES:
        short = name.removeprefix("org.upbox.weatherwidget")
        with_defect(f"renamed {short}", MANIFEST, f'android:name="{short}"', f'android:name="{short}2"', name, "never rename")
    with_defect("moved package", "app/build.gradle.kts", 'namespace = "org.upbox.weatherwidget"', 'namespace = "org.upbox.weather"',
                "never rename", count=len(check.FIXED_CLASSES))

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
