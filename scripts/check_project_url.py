#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Keeps the project URL in one resource and checks README, issue link and app against it."""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
STRINGS = ROOT / "app/src/main/res/values/strings.xml"


def main() -> int:
    text = STRINGS.read_text(encoding="utf-8")
    matches = re.findall(
        r'<string name="project_url" translatable="false">([^<]+)</string>',
        text,
    )
    if len(matches) != 1:
        print(f"FAIL: expected one translatable=false project_url string, found {len(matches)}")
        return 1
    url = matches[0].strip()
    if not url.startswith("https://github.com/") or url.endswith("/"):
        print(f"FAIL: unexpected project_url {url!r}")
        return 1
    base = re.escape(url)
    errors: list[str] = []
    for relative in ("README.md", ".github/ISSUE_TEMPLATE/config.yml"):
        path = ROOT / relative
        content = path.read_text(encoding="utf-8")
        found = re.findall(base + r"[^\s)\"'<>]*", content)
        if not found:
            errors.append(f"{relative}: no link starting with {url}")
        # Every GitHub link that mentions the project organisation or project
        # repository name must stay under this base.
        for link in re.findall(r"https://github\.com/upbox-org/[^\s)\"'<>]+", content):
            if not link.startswith(url):
                errors.append(f"{relative}: {link} does not start with {url}")
        for link in re.findall(
            r"https://github\.com/[A-Za-z0-9_.-]+/bitweather(?:\.git)?(?:[/?#][^\s)\"'<>]*)?",
            content,
        ):
            if not link.startswith(url):
                errors.append(f"{relative}: {link} does not start with {url}")
    activity = (ROOT / "app/src/main/java/org/upbox/weatherwidget/MainActivity.kt").read_text(
        encoding="utf-8"
    )
    if "R.string.project_url" not in activity:
        errors.append("MainActivity.kt: does not read R.string.project_url")
    if url in activity:
        errors.append("MainActivity.kt: contains the URL literal instead of R.string.project_url")
    if errors:
        for error in errors:
            print(f"FAIL: {error}")
        return 1
    print(f"PASS: project URL {url} matches README, issue link and app resource")
    return 0


if __name__ == "__main__":
    sys.exit(main())
