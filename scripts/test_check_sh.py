#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-test for scripts/check.sh with stub slow steps and throwaway Git repos."""

from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHECK_SH = ROOT / "scripts" / "check.sh"
CHECK_STATIC_SH = ROOT / "scripts" / "check_static.sh"


def git(repo: Path, *args: str) -> str:
    proc = subprocess.run(
        ["git", "-C", str(repo), *args],
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"git {' '.join(args)} failed: {proc.stderr.strip()}")
    return proc.stdout.strip()


def make_repo(tmp: Path) -> tuple[Path, Path]:
    repo = tmp / "repo"
    (repo / "scripts").mkdir(parents=True)
    (repo / "app.txt").write_text("app\n", encoding="utf-8")
    (repo / ".gitignore").write_text("build/\n", encoding="utf-8")
    shutil.copy2(CHECK_SH, repo / "scripts" / "check.sh")
    (repo / "scripts" / "env.sh").write_text(":\n", encoding="utf-8")
    (repo / "scripts" / "check_static.sh").write_text("#!/usr/bin/env bash\nexit 0\n", encoding="utf-8")
    (repo / "scripts" / "screenshots.sh").write_text("#!/usr/bin/env bash\nexit 0\n", encoding="utf-8")
    (repo / "scripts" / "screenshots.sh").chmod(0o755)
    fake_python = tmp / "fake-python"
    fake_python.write_text("#!/usr/bin/env bash\nexit 0\n", encoding="utf-8")
    fake_python.chmod(0o755)
    (repo / "gradlew").write_text(
        """#!/usr/bin/env bash
if [ -n "${GATE_TEST_DIRTY_END:-}" ]; then
    printf 'dirty\\n' >"$GATE_TEST_DIRTY_END"
fi
if [ "${GATE_TEST_NEW_COMMIT:-0}" = 1 ]; then
    printf 'changed\\n' >> app.txt
    git add app.txt
    git commit -q -m "changed during gate"
fi
exit 0
""",
        encoding="utf-8",
    )
    (repo / "gradlew").chmod(0o755)
    git(repo, "init", "-q")
    git(repo, "config", "user.name", "Test")
    git(repo, "config", "user.email", "bitweather-test@localhost")
    git(repo, "add", ".")
    git(repo, "commit", "-qm", "initial")
    return repo, fake_python


def run_case(name: str, *, dirty_start: bool, extra_env: dict[str, str] | None) -> None:
    with tempfile.TemporaryDirectory(prefix="bitweather-check-sh-test-") as td:
        tmp = Path(td)
        repo, fake_python = make_repo(tmp)
        if dirty_start:
            (repo / "app.txt").write_text("modified\n", encoding="utf-8")
        env = dict(os.environ)
        env.update(
            BITWEATHER_PYTHON=str(fake_python),
            BITWEATHER_FONT_PYTHON=str(fake_python),
        )
        if extra_env:
            env.update(extra_env)
        proc = subprocess.run(
            ["bash", "scripts/check.sh"],
            cwd=repo,
            env=env,
            capture_output=True,
            text=True,
            check=False,
        )
        output = proc.stdout + proc.stderr
        if proc.returncode != 0:
            raise AssertionError(f"{name}: expected exit 0, got {proc.returncode}:\n{output}")

        lines = output.strip().splitlines()
        if not lines or lines[-1] != "PASS":
            raise AssertionError(f"{name}: expected last line PASS, got:\n{output}")
        stamp = repo / "build" / "check-gate-commit.txt"
        want_stamp = name == "clean"
        if want_stamp:
            if not stamp.is_file():
                raise AssertionError(f"{name}: missing stamp\n{output}")
            actual = stamp.read_text(encoding="utf-8").strip()
            head = git(repo, "rev-parse", "HEAD")
            if actual != head:
                raise AssertionError(f"{name}: stamp {actual} != HEAD {head}")
            if "NOTE: no release stamp written" in output:
                raise AssertionError(f"{name}: unexpected note:\n{output}")
        else:
            if stamp.exists():
                raise AssertionError(f"{name}: stamp must not be written\n{output}")
            note = [line for line in lines if line.startswith("NOTE: no release stamp written")]
            if len(note) != 1:
                raise AssertionError(f"{name}: expected one no-stamp note:\n{output}")
            if name in ("dirty-start", "dirty-end") and "uncommitted changes" not in note[0]:
                raise AssertionError(f"{name}: wrong note: {note[0]}")
            if name == "other-head" and "HEAD changed during the run" not in note[0]:
                raise AssertionError(f"{name}: wrong note: {note[0]}")
        print(f"PASS: check.sh {name}")


def check_static_scripts_are_stdlib_only() -> None:
    text = CHECK_STATIC_SH.read_text(encoding="utf-8")
    scripts = sorted(set(
        token
        for line in text.splitlines()
        if "run_check" in line and "python3" in line
        for token in line.split()
        if token.startswith("scripts/") and token.endswith(".py")
    ))
    if not scripts:
        raise AssertionError("check_static.sh calls no Python scripts")
    for script in scripts:
        path = ROOT / script
        if not path.is_file():
            raise AssertionError(f"check_static.sh names missing script {script}")
        source = path.read_text(encoding="utf-8")
        for module in ("PI" + "L", "font" + "Tools"):
            if module in source:
                raise AssertionError(
                    f"check_static.sh calls {script}, which uses {module}; "
                    "check_static.sh must run without extra packages"
                )
    print(f"PASS: {len(scripts)} check_static.sh Python scripts use only the standard library")


def main() -> int:
    try:
        check_static_scripts_are_stdlib_only()
        run_case("clean", dirty_start=False, extra_env=None)
        run_case("dirty-start", dirty_start=True, extra_env=None)
        run_case(
            "dirty-end",
            dirty_start=False,
            extra_env={"GATE_TEST_DIRTY_END": "dirty-end.txt"},
        )
        run_case(
            "other-head",
            dirty_start=False,
            extra_env={"GATE_TEST_NEW_COMMIT": "1"},
        )
    except Exception as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1
    print("PASS: all check.sh self-tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
