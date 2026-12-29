#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-test for check_release_tag.py with throwaway git repositories."""

from __future__ import annotations

import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "check_release_tag.py"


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
) -> None:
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
        if previous is not None:
            (repo / "app" / "build.gradle.kts").write_text(
                gradle_text(previous[0], previous[1]),
                encoding="utf-8",
            )
            git(repo, "add", ".")
            git(repo, "commit", "-qm", "previous release")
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


def main() -> int:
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
    except Exception as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1
    print("PASS: all check_release_tag.py self-tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
