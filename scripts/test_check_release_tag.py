#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-test for check_release_tag.py with throwaway git repositories."""

from __future__ import annotations

import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Callable

SCRIPT = Path(__file__).resolve().parent / "check_release_tag.py"
EXTRACT_SCRIPT = Path(__file__).resolve().parent / "extract_changelog.py"
SELECTED: set[str] = set()


def git(repo: Path, *args: str) -> subprocess.CompletedProcess[str]:
    proc = subprocess.run(
        ["git", "-C", str(repo), *args],
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"git {' '.join(args)} failed: {proc.stderr.strip()}")
    return proc


def gradle_text(version_name: str, version_code: int) -> str:
    return (
        "android {\n"
        "    defaultConfig {\n"
        f"        versionCode = {version_code}\n"
        f'        versionName = "{version_name}"\n'
        "    }\n"
        "}\n"
    )


def run_case(
    name: str,
    tag: str,
    *,
    previous: tuple[str, int] | None,
    current: tuple[str, int],
    expected_rc: int,
    expected_text: str,
    changelog: str | None = None,
    origin_main: str | None = "HEAD",
    setup: Callable[[Path], None] | None = None,
    gate_stamp: str | None = "HEAD",
) -> None:
    if SELECTED and name not in SELECTED:
        return
    if changelog is None:
        changelog = f"## [{current[0]}] - 2026-12-22\n\n- Test entry.\n"
    with tempfile.TemporaryDirectory(prefix="bitweather-tag-test-") as tmp:
        repo = Path(tmp)
        (repo / "scripts").mkdir()
        (repo / "app").mkdir()
        shutil.copy2(SCRIPT, repo / "scripts" / "check_release_tag.py")
        git(repo, "init", "-q")
        git(repo, "config", "user.name", "Test")
        git(repo, "config", "user.email", "bitweather-test@localhost")
        previous_sha = None
        if previous is not None:
            (repo / "app" / "build.gradle.kts").write_text(
                gradle_text(previous[0], previous[1]),
                encoding="utf-8",
            )
            git(repo, "add", ".")
            git(repo, "commit", "-qm", "previous release")
            previous_sha = git(repo, "rev-parse", "HEAD").stdout.strip()
            git(repo, "tag", "-a", f"v{previous[0]}", "-m", f"previous {previous[0]}")
            (repo / "app" / "build.gradle.kts").write_text(
                gradle_text(current[0], current[1]),
                encoding="utf-8",
            )
            (repo / "CHANGELOG.md").write_text(
                f"# Changelog\n\n{changelog}",
                encoding="utf-8",
            )
            git(repo, "add", ".")
            git(repo, "commit", "-qm", "current release")
        else:
            (repo / "app" / "build.gradle.kts").write_text(
                gradle_text(current[0], current[1]),
                encoding="utf-8",
            )
            (repo / "CHANGELOG.md").write_text(
                f"# Changelog\n\n{changelog}",
                encoding="utf-8",
            )
            git(repo, "add", ".")
            git(repo, "commit", "-qm", "current release")
        if setup is not None:
            setup(repo)
        if gate_stamp == "HEAD":
            (repo / "build").mkdir(exist_ok=True)
            head = git(repo, "rev-parse", "HEAD").stdout.strip()
            (repo / "build" / "check-gate-commit.txt").write_text(
                head + "\n", encoding="utf-8"
            )
        elif gate_stamp == "WRONG":
            (repo / "build").mkdir(exist_ok=True)
            (repo / "build" / "check-gate-commit.txt").write_text(
                "0" * 40 + "\n", encoding="utf-8"
            )
        if origin_main is not None:
            if origin_main == "HEAD":
                origin_sha = git(repo, "rev-parse", "HEAD").stdout.strip()
            elif origin_main == "PREVIOUS":
                if previous_sha is None:
                    raise RuntimeError("origin_main=PREVIOUS needs previous release")
                origin_sha = previous_sha
            else:
                origin_sha = origin_main
            git(repo, "update-ref", "refs/remotes/origin/main", origin_sha)
        proc = subprocess.run(
            [sys.executable, str(repo / "scripts" / "check_release_tag.py"), tag],
            capture_output=True,
            text=True,
            check=False,
        )
        output = proc.stdout + proc.stderr
        if proc.returncode != expected_rc or expected_text not in output:
            raise AssertionError(
                f"{name}: expected exit {expected_rc} and {expected_text!r}, "
                f"got exit {proc.returncode}:\n{output}"
            )
        print(f"PASS: {name}")


def run_extract_case(
    name: str,
    changelog: str,
    version: str,
    *,
    expected_rc: int,
    expected_text: str,
) -> None:
    if SELECTED and name not in SELECTED:
        return
    with tempfile.TemporaryDirectory(prefix="bitweather-changelog-test-") as tmp:
        repo = Path(tmp)
        (repo / "scripts").mkdir()
        shutil.copy2(EXTRACT_SCRIPT, repo / "scripts" / "extract_changelog.py")
        (repo / "CHANGELOG.md").write_text(changelog, encoding="utf-8")
        proc = subprocess.run(
            [sys.executable, str(repo / "scripts" / "extract_changelog.py"), version],
            capture_output=True,
            text=True,
            check=False,
        )
        output = proc.stdout + proc.stderr
        if proc.returncode != expected_rc or expected_text not in output:
            raise AssertionError(
                f"{name}: expected exit {expected_rc} and {expected_text!r}, "
                f"got exit {proc.returncode}:\n{output}"
            )
        print(f"PASS: {name}")


def main() -> int:
    global SELECTED
    if len(sys.argv) > 1:
        SELECTED = set(sys.argv[1:])
    try:
        run_case(
            "matching tag",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=0,
            expected_text="OK: tag v0.8.2 matches versionName 0.8.2.",
        )
        run_case(
            "wrong tag",
            "v0.8.3",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="does not match versionName",
        )
        run_case(
            "same versionCode",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 10),
            expected_rc=1,
            expected_text="must be higher than versionCode 10",
        )
        run_case(
            "lower versionCode",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 9),
            expected_rc=1,
            expected_text="must be higher than versionCode 10",
        )
        run_case(
            "higher versionCode",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=0,
            expected_text="OK: versionCode 11 is higher than versionCode 10",
        )
        run_case(
            "no previous tag",
            "v0.8.2",
            previous=None,
            current=("0.8.2", 11),
            expected_rc=0,
            expected_text="No previous v* release tag; skipping versionCode comparison.",
        )
        run_case(
            "unreleased changelog",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="still marked unreleased",
            changelog="## [0.8.2] - unreleased\n\n- Test entry.\n",
        )
        run_case(
            "missing changelog section",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="no section for version 0.8.2",
            changelog="## [0.8.1] - 2026-12-21\n\n- Old entry.\n",
        )
        run_case(
            "heading without date",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="must be exactly '## [0.8.2] - YYYY-MM-DD'",
            changelog="## [0.8.2]\n\n- Test entry.\n",
        )
        run_case(
            "heading with malformed date",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="must be exactly '## [0.8.2] - YYYY-MM-DD'",
            changelog="## [0.8.2] - 2026-2-3\n\n- Test entry.\n",
        )
        run_case(
            "heading with invalid calendar date",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="invalid calendar date '2026-02-30'",
            changelog="## [0.8.2] - 2026-02-30\n\n- Test entry.\n",
        )
        run_case(
            "section without text",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="has no text",
            changelog="## [0.8.2] - 2026-12-22\n\n\n",
        )
        run_case(
            "section with only sub-headings",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="has no text",
            changelog="## [0.8.2] - 2026-12-22\n\n### Added\n\n### Changed\n",
        )
        run_case(
            "HEAD commit not on origin/main",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="is not on origin/main",
            origin_main="PREVIOUS",
        )

        def existing_tag_on_side_branch(repo: Path) -> None:
            branch = git(repo, "rev-parse", "--abbrev-ref", "HEAD").stdout.strip()
            git(repo, "checkout", "-q", "-b", "side")
            (repo / "side.txt").write_text("side\n", encoding="utf-8")
            git(repo, "add", "side.txt")
            git(repo, "commit", "-qm", "side commit")
            git(repo, "tag", "-a", "v0.8.2", "-m", "side tag")
            git(repo, "checkout", "-q", branch)

        run_case(
            "existing tag commit not on origin/main",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="is not on origin/main",
            setup=existing_tag_on_side_branch,
        )
        run_case(
            "origin/main not known",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="git fetch origin main",
            origin_main=None,
        )
        run_case(
            "new tag without gate stamp",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="no full quality gate stamp",
            gate_stamp=None,
        )
        run_case(
            "new tag with gate stamp for another commit",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=1,
            expected_text="full quality gate stamp is for commit",
            gate_stamp="WRONG",
        )

        def existing_tag(repo: Path) -> None:
            git(repo, "tag", "-a", "v0.8.2", "-m", "current release")

        run_case(
            "existing tag without local gate stamp",
            "v0.8.2",
            previous=("0.8.1", 10),
            current=("0.8.2", 11),
            expected_rc=0,
            expected_text="OK: tag v0.8.2 commit",
            setup=existing_tag,
            gate_stamp=None,
        )
        run_extract_case(
            "extract valid section",
            "# Changelog\n\n## [0.8.2] - 2026-12-22\n\n- Test entry.\n",
            "0.8.2",
            expected_rc=0,
            expected_text="- Test entry.",
        )
        run_extract_case(
            "extract section without text",
            "# Changelog\n\n## [0.8.2] - 2026-12-22\n\n## [0.8.1] - 2026-12-21\n\n- Old.\n",
            "0.8.2",
            expected_rc=1,
            expected_text="has no text",
        )
        run_extract_case(
            "extract section with only sub-headings",
            "# Changelog\n\n## [0.8.2] - 2026-12-22\n\n### Added\n\n### Changed\n",
            "0.8.2",
            expected_rc=1,
            expected_text="has no text",
        )
    except Exception as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1
    print("PASS: all check_release_tag.py self-tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
