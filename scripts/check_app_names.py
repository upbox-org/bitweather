#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check user-facing names in docs and the issue form against strings.xml.

Every name printed in **bold** in the "First steps" section of README.md, in
the app steps of docs/ICONPACK_HOWTO.md and in the bug-report field
descriptions, and every option of the weather-source dropdown in
.github/ISSUE_TEMPLATE/bug_report.yml (except "Not sure"), must be the exact
value of a string in app/src/main/res/values/strings.xml.
"""

from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
STRINGS = ROOT / "app" / "src" / "main" / "res" / "values" / "strings.xml"
README = ROOT / "README.md"
HOWTO = ROOT / "docs" / "ICONPACK_HOWTO.md"
ISSUE_FORM = ROOT / ".github" / "ISSUE_TEMPLATE" / "bug_report.yml"
BOLD = re.compile(r"\*\*([^*\n]+)\*\*")


def string_values() -> set[str]:
    root = ElementTree.parse(STRINGS).getroot()
    values: set[str] = set()
    for element in root.findall("string"):
        values.add("".join(element.itertext()).strip())
    return values


def markdown_section(path: Path, heading: str) -> str:
    lines = path.read_text(encoding="utf-8").splitlines()
    start = None
    for index, line in enumerate(lines):
        if line.strip() == heading:
            start = index + 1
            break
    if start is None:
        raise ValueError(f"{path.relative_to(ROOT)}: heading {heading!r} not found")
    end = len(lines)
    for index in range(start, len(lines)):
        if re.match(r"^#{1,6}\s", lines[index]):
            end = index
            break
    return "\n".join(lines[start:end])


def source_options(path: Path) -> list[str]:
    lines = path.read_text(encoding="utf-8").splitlines()
    dropdown = None
    for index, line in enumerate(lines):
        if line.strip() == "id: weather-source":
            for back in range(index, -1, -1):
                if lines[back].lstrip().startswith("- type: dropdown"):
                    dropdown = back
                    break
            break
    if dropdown is None:
        raise ValueError(f"{path.relative_to(ROOT)}: weather-source dropdown not found")
    options: list[str] = []
    in_options = False
    options_indent = 0
    for line in lines[dropdown:]:
        if line.strip().startswith("- type:") and in_options:
            break
        stripped = line.strip()
        if stripped == "options:":
            in_options = True
            options_indent = len(line) - len(line.lstrip())
            continue
        if not in_options:
            continue
        if not stripped:
            continue
        indent = len(line) - len(line.lstrip())
        if not stripped.startswith("- ") or indent <= options_indent:
            break
        value = stripped[2:].strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        options.append(value)
    if not options:
        raise ValueError(f"{path.relative_to(ROOT)}: weather-source options not found")
    return options


def form_description_names(path: Path) -> list[str]:
    names: list[str] = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.lstrip().startswith("description:"):
            names.extend(BOLD.findall(line))
    return names


def main() -> int:
    # "Widget settings" is the launcher's own long-press button label, not an
    # app string.
    allowed = string_values() | {"Widget settings"}
    failures: list[str] = []
    checked = 0

    readme_text = markdown_section(README, "## First steps")
    for name in BOLD.findall(readme_text):
        checked += 1
        if name not in allowed:
            failures.append(f"README.md First steps: **{name}** is not a string in strings.xml")

    howto_text = markdown_section(HOWTO, "## Install through Settings > Icon pack")
    for name in BOLD.findall(howto_text):
        checked += 1
        if name not in allowed:
            failures.append(
                f"docs/ICONPACK_HOWTO.md install steps: **{name}** is not a string in strings.xml"
            )

    for name in form_description_names(ISSUE_FORM):
        checked += 1
        if name not in allowed:
            failures.append(
                f"bug_report.yml field description: **{name}** is not a string in strings.xml"
            )

    options = [option for option in source_options(ISSUE_FORM) if option != "Not sure"]
    for option in options:
        checked += 1
        if option not in allowed:
            failures.append(
                f"bug_report.yml weather-source option {option!r} is not a string in strings.xml"
            )

    if failures:
        for failure in failures:
            print(f"FAIL: {failure}")
        return 1
    print(
        f"PASS: {checked} app names in README First steps, ICONPACK_HOWTO steps, "
        "issue form descriptions and source options match strings.xml"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
