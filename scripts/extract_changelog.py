#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Print the CHANGELOG.md section for a version (for release notes)."""

from __future__ import annotations

import re
import sys
from pathlib import Path


def extract(changelog: str, version: str) -> str:
    version = version.lstrip("v")
    heading = re.compile(rf"^## \[{re.escape(version)}\](?:\s|$)")
    lines = changelog.splitlines()
    start = None
    for index, line in enumerate(lines):
        if heading.match(line):
            start = index
            break
    if start is None:
        raise SystemExit(f"CHANGELOG.md has no section for version {version}")
    end = len(lines)
    for index in range(start + 1, len(lines)):
        if lines[index].startswith("## ["):
            end = index
            break
    section_lines = lines[start:end]
    has_text = any(
        line.strip() and not re.match(r"^#{1,6}(?:\s|$)", line.strip())
        for line in section_lines[1:]
    )
    if not has_text:
        raise SystemExit(f"CHANGELOG.md section for version {version} has no text")
    section = "\n".join(section_lines).strip()
    if not section:
        raise SystemExit(f"CHANGELOG.md section for version {version} is empty")
    return section


def main(argv: list[str]) -> int:
    if len(argv) != 2:
        raise SystemExit(f"usage: {argv[0]} <version>")
    root = Path(__file__).resolve().parent.parent
    changelog = (root / "CHANGELOG.md").read_text(encoding="utf-8")
    print(extract(changelog, argv[1]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
