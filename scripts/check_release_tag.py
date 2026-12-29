#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check a release tag against app/build.gradle.kts and the previous v* tag."""

from __future__ import annotations

import datetime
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
    lines = changelog_file.read_text(encoding="utf-8").splitlines()
    section_heading = re.compile(rf"^## \[{re.escape(version_name)}\](?:\s|$)")
    heading_index = None
    heading = None
    for index, line in enumerate(lines):
        if section_heading.match(line):
            heading_index = index
            heading = line
            break
    if heading is None or heading_index is None:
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
    heading_pattern = re.compile(
        rf"## \[{re.escape(version_name)}\] - (\d{{4}})-(\d{{2}})-(\d{{2}})"
    )
    heading_match = heading_pattern.fullmatch(heading)
    if heading_match is None:
        print(
            f"FAIL: CHANGELOG.md heading for version {version_name} must be "
            f"exactly '## [{version_name}] - YYYY-MM-DD' with a real date.",
            file=sys.stderr,
        )
        return 1
    year, month, day = (int(part) for part in heading_match.groups())
    try:
        release_date = datetime.date(year, month, day)
    except ValueError:
        print(
            f"FAIL: CHANGELOG.md heading for version {version_name} has "
            f"invalid calendar date '{year:04d}-{month:02d}-{day:02d}'.",
            file=sys.stderr,
        )
        return 1
    section_end = len(lines)
    for index in range(heading_index + 1, len(lines)):
        if lines[index].startswith("## ["):
            section_end = index
            break
    section_text = any(
        line.strip() and not re.match(r"^#{1,6}(?:\s|$)", line.strip())
        for line in lines[heading_index + 1:section_end]
    )
    if not section_text:
        print(
            f"FAIL: CHANGELOG.md section for version {version_name} has no text.",
            file=sys.stderr,
        )
        return 1
    print(
        f"OK: CHANGELOG.md heading for version {version_name} has release date "
        f"{release_date.isoformat()} and the section has text.",
        flush=True,
    )

    tag_ref = git(repo, "rev-parse", "--verify", "--quiet", f"refs/tags/{tag}")
    if tag_ref.returncode == 0:
        peeled = git(
            repo, "rev-parse", "--verify", "--quiet", f"refs/tags/{tag}^{{commit}}"
        )
        commit = peeled.stdout.strip()
        if peeled.returncode != 0 or not commit:
            print(
                f"FAIL: release tag {tag} does not point to a commit.",
                file=sys.stderr,
            )
            return 1
        commit_label = f"tag {tag} commit {commit}"
    else:
        head = git(repo, "rev-parse", "--verify", "--quiet", "HEAD")
        commit = head.stdout.strip()
        if head.returncode != 0 or not commit:
            print(
                "FAIL: HEAD is not known; cannot check the commit against origin/main.",
                file=sys.stderr,
            )
            return 1
        stamp_file = repo / "build" / "check-gate-commit.txt"
        stamp_commit = stamp_file.read_text(encoding="utf-8").strip() if stamp_file.is_file() else ""
        if not re.fullmatch(r"[0-9a-f]{40}", stamp_commit):
            print(
                "FAIL: no full quality gate stamp in build/check-gate-commit.txt; "
                "run bash scripts/check.sh on this commit before tagging.",
                file=sys.stderr,
            )
            return 1
        if stamp_commit != commit:
            print(
                f"FAIL: full quality gate stamp is for commit {stamp_commit}, "
                f"not HEAD {commit}; rerun bash scripts/check.sh on this commit.",
                file=sys.stderr,
            )
            return 1
        commit_label = f"HEAD commit {commit}"
    origin_main = git(
        repo, "rev-parse", "--verify", "--quiet", "origin/main^{commit}"
    )
    origin_sha = origin_main.stdout.strip()
    if origin_main.returncode != 0 or not origin_sha:
        print(
            "FAIL: origin/main is not known; fetch it first with "
            "'git fetch origin main'.",
            file=sys.stderr,
        )
        return 1
    ancestor = git(repo, "merge-base", "--is-ancestor", commit, origin_sha)
    if ancestor.returncode == 1:
        print(
            f"FAIL: {commit_label} is not on origin/main.",
            file=sys.stderr,
        )
        return 1
    if ancestor.returncode != 0:
        print(
            f"FAIL: git merge-base --is-ancestor failed: {ancestor.stderr.strip()}",
            file=sys.stderr,
        )
        return 1
    print(f"OK: {commit_label} is on origin/main.", flush=True)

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
