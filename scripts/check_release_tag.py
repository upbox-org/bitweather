#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check a release tag against app/build.gradle.kts and the previous v* tag."""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

VERSION_NAME = re.compile(r'^\s*versionName\s*=\s*"([^"]+)"', re.MULTILINE)
VERSION_CODE = re.compile(r"^\s*versionCode\s*=\s*(\d+)\b", re.MULTILINE)
TAG_VERSION = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")


def parse_gradle(text: str, source: str) -> tuple[str, int]:
    name = VERSION_NAME.search(text)
    code = VERSION_CODE.search(text)
    if name is None:
        raise SystemExit(f"{source}: versionName not found")
    if code is None:
        raise SystemExit(f"{source}: versionCode not found")
    return name.group(1), int(code.group(1))


def git(repo: Path, *args: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["git", "-C", str(repo), *args],
        capture_output=True,
        text=True,
        check=False,
    )


def main(argv: list[str]) -> int:
    if len(argv) != 2:
        raise SystemExit(f"usage: {argv[0]} <tag>")
    tag = argv[1]
    if not tag.startswith("v"):
        raise SystemExit(f"release tag must start with 'v', got '{tag}'")
    expected_version = tag[1:]
    repo = Path(__file__).resolve().parent.parent
    gradle_file = repo / "app" / "build.gradle.kts"
    version_name, version_code = parse_gradle(
        gradle_file.read_text(encoding="utf-8"),
        "app/build.gradle.kts",
    )

    if version_name != expected_version:
        print(
            f"FAIL: tag {tag} does not match versionName {version_name!r} "
            f"in app/build.gradle.kts (expected tag v{version_name}).",
            file=sys.stderr,
        )
        return 1
    print(f"OK: tag {tag} matches versionName {version_name}.", flush=True)

    changelog_file = repo / "CHANGELOG.md"
    if not changelog_file.is_file():
        print("FAIL: CHANGELOG.md not found in the repository.", file=sys.stderr)
        return 1
    section_heading = re.compile(rf"^## \[{re.escape(version_name)}\](?:\s|$)")
    heading = None
    for line in changelog_file.read_text(encoding="utf-8").splitlines():
        if section_heading.match(line):
            heading = line
            break
    if heading is None:
        print(
            f"FAIL: CHANGELOG.md has no section for version {version_name}.",
            file=sys.stderr,
        )
        return 1
    if re.search(r"\bunreleased\b", heading, re.IGNORECASE):
        print(
            f"FAIL: CHANGELOG.md section for version {version_name} is still "
            f"marked unreleased; replace 'unreleased' with the release date "
            f"before tagging.",
            file=sys.stderr,
        )
        return 1
    print(
        f"OK: CHANGELOG.md section for version {version_name} is dated.",
        flush=True,
    )

    current_match = TAG_VERSION.match(tag)
    list_result = git(repo, "tag", "--list", "v*")
    if list_result.returncode != 0:
        print(f"FAIL: git tag failed: {list_result.stderr.strip()}", file=sys.stderr)
        return 1
    candidates: list[tuple[tuple[int, int, int], str]] = []
    current_key = tuple(int(part) for part in current_match.groups()) if current_match else None
    for candidate in list_result.stdout.splitlines():
        candidate = candidate.strip()
        if not candidate or candidate == tag:
            continue
        match = TAG_VERSION.match(candidate)
        if match is None:
            continue
        key = tuple(int(part) for part in match.groups())
        if current_key is not None and key >= current_key:
            continue
        candidates.append((key, candidate))
    if not candidates:
        print("No previous v* release tag; skipping versionCode comparison.")
        return 0

    _, previous_tag = max(candidates)
    previous_file = git(repo, "show", f"{previous_tag}:app/build.gradle.kts")
    if previous_file.returncode != 0:
        print(
            f"FAIL: could not read app/build.gradle.kts at previous release tag "
            f"{previous_tag}: {previous_file.stderr.strip()}",
            file=sys.stderr,
        )
        return 1
    previous_name, previous_code = parse_gradle(
        previous_file.stdout,
        f"app/build.gradle.kts at {previous_tag}",
    )
    if version_code <= previous_code:
        print(
            f"FAIL: versionCode {version_code} for {tag} ({version_name}) must be "
            f"higher than versionCode {previous_code} in previous release tag "
            f"{previous_tag} ({previous_name}).",
            file=sys.stderr,
        )
        return 1
    print(
        f"OK: versionCode {version_code} is higher than versionCode {previous_code} "
        f"in previous release tag {previous_tag}.",
        flush=True,
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
