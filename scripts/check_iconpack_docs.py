#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that the icon pack docs list every example icon exactly and no others.

Usage:
    python3 scripts/check_iconpack_docs.py

Prints PASS or FAIL and exits 0 only when every icon list matches the example
pack.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOC = ROOT / "docs" / "ICONPACK_FORMAT.md"
ICONS_DOC = ROOT / "docs" / "ICONS.md"
HOWTO_DOC = ROOT / "docs" / "ICONPACK_HOWTO.md"
EXAMPLE = ROOT / "docs" / "examples" / "iconpack-example"
FIXED_NAMES = ("pack.json", "README.md", "LICENSE")

WEATHER_TOKEN = re.compile(r"(?<![A-Za-z0-9_])[A-Z][A-Z0-9_]*_(?:day|night)\.png(?![A-Za-z0-9_])")
METRIC_TOKEN = re.compile(r"(?<![A-Za-z0-9_])[a-z][a-z0-9_]*\.png(?![A-Za-z0-9_])")


def code_block_after(text: str, heading: str) -> str | None:
    index = text.find(heading)
    if index < 0:
        return None
    match = re.search(r"```[^\n]*\n(.*?)```", text[index + len(heading):], re.S)
    return match.group(1) if match else None


def main() -> int:
    if not DOC.is_file():
        print(f"FAIL: missing {DOC.relative_to(ROOT)}")
        print("FAIL")
        return 1
    if not EXAMPLE.is_dir():
        print(f"FAIL: missing {EXAMPLE.relative_to(ROOT)}")
        print("FAIL")
        return 1
    expected_weather = sorted(
        path.name for path in (EXAMPLE / "weather").glob("*.png") if path.is_file()
    )
    expected_metrics = sorted(
        path.name for path in (EXAMPLE / "metric").glob("*.png") if path.is_file()
    )
    expected_conditions = sorted(
        name[: -len("_day.png")]
        for name in expected_weather
        if name.endswith("_day.png")
    )
    expected_metric_stems = sorted(name[:-4] for name in expected_metrics)

    failures: list[str] = []

    def fail(message: str) -> None:
        failures.append(message)
        print(f"FAIL: {message}")

    text = DOC.read_text(encoding="utf-8")
    full_weather = set(re.findall(r"(?<![A-Za-z0-9_./-])weather/[A-Za-z0-9_][A-Za-z0-9_.-]*", text))
    full_metric = set(re.findall(r"(?<![A-Za-z0-9_./-])metric/[A-Za-z0-9_][A-Za-z0-9_.-]*", text))
    expected_weather_paths = {f"weather/{name}" for name in expected_weather}
    expected_metric_paths = {f"metric/{name}" for name in expected_metrics}
    if len(expected_weather) != 26:
        fail(f"example pack has {len(expected_weather)} weather files, expected 26")
    if len(expected_metrics) != 13:
        fail(f"example pack has {len(expected_metrics)} metric files, expected 13")
    if full_weather != expected_weather_paths:
        missing = sorted(expected_weather_paths - full_weather)
        extra = sorted(full_weather - expected_weather_paths)
        fail(f"{DOC.relative_to(ROOT)} weather paths differ from example pack (missing {missing}, extra {extra})")
    if full_metric != expected_metric_paths:
        missing = sorted(expected_metric_paths - full_metric)
        extra = sorted(full_metric - expected_metric_paths)
        fail(f"{DOC.relative_to(ROOT)} metric paths differ from example pack (missing {missing}, extra {extra})")

    tree = code_block_after(text, "## Folder tree")
    if tree is None:
        fail(f"{DOC.relative_to(ROOT)} has no folder tree block")
    else:
        tree_weather = set(WEATHER_TOKEN.findall(tree))
        tree_metric = set(METRIC_TOKEN.findall(tree))
        if tree_weather != set(expected_weather):
            fail(f"{DOC.relative_to(ROOT)} folder tree weather files differ from example pack")
        if tree_metric != set(expected_metrics):
            fail(f"{DOC.relative_to(ROOT)} folder tree metric files differ from example pack")
        for name in FIXED_NAMES:
            if name not in tree:
                fail(f"{DOC.relative_to(ROOT)} folder tree omits {name}")

    icons_text = ICONS_DOC.read_text(encoding="utf-8")
    icons_tree = code_block_after(icons_text, "## Icon pack format v1")
    if icons_tree is None:
        fail(f"{ICONS_DOC.relative_to(ROOT)} has no pack folder block")
    else:
        tree_weather = set(WEATHER_TOKEN.findall(icons_tree))
        tree_metric = set(METRIC_TOKEN.findall(icons_tree))
        if not tree_weather or not tree_weather <= set(expected_weather):
            fail(f"{ICONS_DOC.relative_to(ROOT)} folder block has unknown weather files")
        if tree_metric != set(expected_metrics):
            fail(f"{ICONS_DOC.relative_to(ROOT)} folder block metric files differ from example pack")

    weather_section = icons_text.split("### Weather icons", 1)[1].split(
        "**Provider variant rule", 1
    )[0]
    listed_conditions = set(re.findall(r"`([A-Z][A-Z0-9_]+)`", weather_section))
    if listed_conditions != set(expected_conditions):
        fail(f"{ICONS_DOC.relative_to(ROOT)} weather condition list differs from example pack")
    metric_section = icons_text.split("### Metric icons", 1)[1].split(
        "They are served", 1
    )[0]
    listed_metrics = set(re.findall(r"`([a-z][a-z0-9_]*)`", metric_section))
    if listed_metrics != set(expected_metric_stems):
        fail(f"{ICONS_DOC.relative_to(ROOT)} metric icon list differs from example pack")

    v2_section_start = text.find("### Larger weather icons:")
    if v2_section_start < 0:
        fail(f"{DOC.relative_to(ROOT)} has no larger weather icons section")
    else:
        v2_section = text[v2_section_start:].split("\n## ", 1)[0]
        v2_conditions = set(re.findall(r"`([A-Z][A-Z0-9_]+)`", v2_section))
        if not set(expected_conditions) <= v2_conditions:
            fail(
                f"{DOC.relative_to(ROOT)} larger weather icons section does not list all conditions"
            )
        for token in ("largeWeatherSize", "weather-large/", "version 2"):
            if token not in v2_section:
                fail(
                    f"{DOC.relative_to(ROOT)} larger weather icons section omits {token}"
                )

    howto_text = HOWTO_DOC.read_text(encoding="utf-8")
    howto_v2_start = howto_text.find("## Larger weather icons (optional, version 2, from 0.10.0)")
    if howto_v2_start < 0:
        fail(f"{HOWTO_DOC.relative_to(ROOT)} has no larger weather icons section")
    else:
        howto_v2 = howto_text[howto_v2_start:].split("\n## ", 1)[0]
        for token in ("weather-large/", "largeWeatherSize", '"version": 2'):
            if token not in howto_v2:
                fail(
                    f"{HOWTO_DOC.relative_to(ROOT)} larger weather icons section omits {token}"
                )
    prompt = code_block_after(howto_text, "## Copy-and-paste prompt")
    if prompt is None:
        fail(f"{HOWTO_DOC.relative_to(ROOT)} has no prompt block")
    else:
        weather_part = prompt.split("weather/ contains exactly", 1)[1].split(
            "Every weather PNG", 1
        )[0]
        listed_conditions = set(re.findall(r"(?<![A-Za-z0-9_])[A-Z][A-Z0-9_]+(?![A-Za-z0-9_])", weather_part))
        if listed_conditions != set(expected_conditions):
            fail(f"{HOWTO_DOC.relative_to(ROOT)} prompt weather names differ from example pack")
        metric_part = prompt.split("metric/ contains exactly", 1)[1].split(
            "Every PNG", 1
        )[0]
        listed_metrics = {
            name[:-4]
            # The last name ends a sentence, so one dot may follow it.
            for name in re.findall(r"(?<![A-Za-z0-9_.])[a-z][a-z0-9_]*\.png(?!\.?[A-Za-z0-9_])", metric_part)
        }
        if listed_metrics != set(expected_metric_stems):
            fail(f"{HOWTO_DOC.relative_to(ROOT)} prompt metric names differ from example pack")

    if failures:
        print(f"FAIL ({len(failures)} check(s) failed)")
        print("FAIL")
        return 1
    print(
        f"PASS: icon lists in {DOC.name}, {ICONS_DOC.name} and "
        f"{HOWTO_DOC.name} match the example pack"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
