#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-test for scripts/check_workflows.py."""

from __future__ import annotations

import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHECK = ROOT / "scripts" / "check_workflows.py"


def workflow(step_lines: list[str], runs_on: str = "ubuntu-26.04") -> str:
    return (
        "name: Test\n"
        "on: workflow_dispatch\n"
        "jobs:\n"
        "  test:\n"
        f"    runs-on: {runs_on}\n"
        "    steps:\n"
        + "\n".join(step_lines)
        + "\n"
    )


def run_case(steps: list[str], *, extra_file: tuple[str, str] | None = None) -> tuple[int, str]:
    with tempfile.TemporaryDirectory(prefix="bitweather-workflow-check-") as td:
        root = Path(td)
        (root / ".github" / "workflows").mkdir(parents=True)
        (root / ".github" / "workflows" / "test.yml").write_text(
            workflow(steps), encoding="utf-8"
        )
        if extra_file is not None:
            path = root / extra_file[0]
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(extra_file[1], encoding="utf-8")
        proc = subprocess.run(
            [sys.executable, str(CHECK), str(root)],
            capture_output=True,
            text=True,
            check=False,
        )
        return proc.returncode, proc.stdout + proc.stderr


def main() -> int:
    mirror = "      - name: Use Maven Central mirror\n        run: bash scripts/ci_maven_mirror.sh"
    gradle = "      - name: Build\n        run: ./gradlew --no-daemon testDebugUnitTest"
    cases = [
        ("missing mirror", [gradle], 1, "without scripts/ci_maven_mirror.sh"),
        ("gradlew before mirror", [gradle, mirror], 1, "before the scripts/ci_maven_mirror.sh"),
        ("combined step", [
            "      - name: Combined\n        run: |\n          bash scripts/ci_maven_mirror.sh\n          ./gradlew --no-daemon testDebugUnitTest",
        ], 1, "in a step of its own"),
        ("good", [mirror, gradle], 0, "PASS: 1 workflow"),
    ]
    for name, steps, want_rc, needle in cases:
        rc, out = run_case(steps)
        if rc != want_rc or needle not in out:
            raise AssertionError(f"{name}: rc={rc}, expected {want_rc}, output:\n{out}")
        print(f"PASS: check_workflows {name}")
    with tempfile.TemporaryDirectory(prefix="bitweather-workflow-check-") as td:
        root = Path(td)
        (root / ".github" / "workflows").mkdir(parents=True)
        (root / ".github" / "workflows" / "test.yml").write_text(
            workflow([mirror, gradle], runs_on="ubuntu-latest"), encoding="utf-8"
        )
        proc = subprocess.run(
            [sys.executable, str(CHECK), str(root)], capture_output=True, text=True, check=False
        )
        out = proc.stdout + proc.stderr
        if proc.returncode == 0 or "uses a moving -latest image" not in out:
            raise AssertionError(f"moving -latest image not rejected:\n{out}")
        print("PASS: check_workflows rejects -latest runner image")
    rc, out = run_case(
        [mirror, gradle],
        extra_file=("settings.gradle.kts", 'maven { url = "https://maven-central.storage-download.googleapis.com/maven2/" }\n'),
    )
    if rc == 0 or "mirror address must not be in repository Gradle files" not in out:
        raise AssertionError(f"mirror address in Gradle file not detected:\n{out}")
    print("PASS: check_workflows rejects mirror address in Gradle files")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
